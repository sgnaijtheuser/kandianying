package com.fongmi.android.tv.utils;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.impl.Callback;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Logger;
import com.github.catvod.utils.Prefers;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Response;

/**
 * 看电影 (KanDianYing) - 自动找源、同步与失效自动切源管理器。
 *
 * 从 GitHub Actions 定时测活生成的 sources/vod_lines.json 与 sources/live.m3u 拉取最新可用源，
 * 内置国内多镜像自动降级（ghfast / gh-proxy / jsDelivr / GitHub Raw），不依赖局域网电脑开机。
 */
public class AutoSourceManager {

    private static final String REPO = Github.REPO;
    private static final String RAW_BASE = "https://raw.githubusercontent.com/" + REPO + "/main/sources/";

    private static final String[] VOD_CANDIDATES = {
            RAW_BASE + "vod_lines.json",
            "https://cdn.jsdelivr.net/gh/" + REPO + "@main/sources/vod_lines.json",
            "https://ghfast.top/" + RAW_BASE + "vod_lines.json",
            "https://gh-proxy.com/" + RAW_BASE + "vod_lines.json"
    };

    private static final String[] LIVE_CANDIDATES = {
            RAW_BASE + "live.m3u",
            "https://cdn.jsdelivr.net/gh/" + REPO + "@main/sources/live.m3u",
            "https://ghfast.top/" + RAW_BASE + "live.m3u",
            "https://gh-proxy.com/" + RAW_BASE + "live.m3u"
    };

    private static final String PREF_LAST_SYNC = "kdy_last_source_sync_ms";
    private static final String PREF_PINNED_DEFAULT = "kdy_pinned_default_url";
    private static final String PREF_NODE_ORDER = "kdy_node_order";
    private static final String PREF_CLOUD_URLS = "kdy_cloud_urls";
    private static final long SYNC_INTERVAL_MS = 4 * 60 * 60 * 1000L; // 4 hours
    private static final int MAX_FAILOVER_ATTEMPTS = 3;

    private static final AtomicBoolean syncing = new AtomicBoolean(false);
    private static final Set<String> failedUrlsInSession = new HashSet<>();
    private static int failoverCount = 0;

    public interface SyncListener {
        void onComplete(int syncedCount, boolean activeChanged, String message);
    }

    public static String getPinnedDefaultUrl() {
        return Prefers.getString(PREF_PINNED_DEFAULT, "");
    }

    public static boolean isPinnedDefault(String url) {
        String pinned = getPinnedDefaultUrl();
        return !TextUtils.isEmpty(pinned) && pinned.equals(url);
    }

    public static void pinDefaultSource(Config config) {
        if (config == null || config.isEmpty()) return;
        Prefers.put(PREF_PINNED_DEFAULT, config.getUrl());
        config.update();
    }

    public static void clearPinnedDefault() {
        Prefers.put(PREF_PINNED_DEFAULT, "");
    }

    public static String getLastSyncTimeFormatted() {
        try {
            long ts = Long.parseLong(Prefers.getString(PREF_LAST_SYNC, "0"));
            if (ts <= 0L) return "尚未同步 · 点击立即更新";
            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault());
            return sdf.format(new java.util.Date(ts));
        } catch (Exception e) {
            return "尚未同步";
        }
    }

    public static void resetFailoverCounter() {
        failoverCount = 0;
        failedUrlsInSession.clear();
    }

    /**
     * 启动时调用：如果尚未配置源，或距上次自动同步超过 4 小时，则在后台静默拉取最新可用源。
     * 注意：此方法内部在后台线程执行数据库读写与网络请求，最终在主线程回调 onReady。
     */
    public static void bootstrapIfNeeded(boolean force, SyncListener listener) {
        bootstrapIfNeeded(force, false, listener);
    }

    /** 云端同步的源名称都带地区标签；没有标签的是用户自己添加的，不参与失效判断与自动替换 */
    private static boolean isAutoSource(Config config) {
        String name = config.getName() == null ? "" : config.getName();
        return name.startsWith("[海外直连]") || name.startsWith("[仅国内]") || name.equals("自动精选源");
    }

    /**
     * @param preferBest 用户主动选择“恢复自动优选”，即使当前是自己添加的源也切换到最优源
     */
    public static void bootstrapIfNeeded(boolean force, boolean preferBest, SyncListener listener) {
        if (!syncing.compareAndSet(false, true)) {
            if (listener != null) App.post(() -> listener.onComplete(0, false, "正在同步最新源..."));
            return;
        }
        App.execute(() -> {
            int syncedCount = 0;
            boolean activeChanged = false;
            String message = "";
            try {
                Config currentVod = Config.vod();
                Config currentLive = Config.live();
                boolean needBootstrap = currentVod.isEmpty();
                long lastSync = 0L;
                try {
                    lastSync = Long.parseLong(Prefers.getString(PREF_LAST_SYNC, "0"));
                } catch (Exception ignored) {
                }
                boolean stale = (System.currentTimeMillis() - lastSync) > SYNC_INTERVAL_MS;

                if (force || needBootstrap || stale) {
                    List<String[]> remoteVods = fetchRemoteVodLines();
                    if (!remoteVods.isEmpty()) {
                        syncedCount = remoteVods.size();
                        // 网络请求期间用户可能已切换节点，写入前重新读取
                        currentVod = Config.vod();
                        Set<String> validUrlSet = new HashSet<>();
                        for (int i = remoteVods.size() - 1; i >= 0; i--) {
                            String[] pair = remoteVods.get(i);
                            validUrlSet.add(pair[0]);
                            // 手动同步时清掉检测结果，所有站源重新检测；平时每 24 小时自动复查
                            if (force) SiteHealth.clear(pair[0]);
                            Config.find(pair[0], pair[1], 0).save();
                        }
                        Prefers.put(PREF_CLOUD_URLS, TextUtils.join("\n", validUrlSet));
                        boolean currentDead = !currentVod.isEmpty() && isAutoSource(currentVod) && !validUrlSet.contains(currentVod.getUrl());
                        String pinnedUrl = getPinnedDefaultUrl();
                        boolean hasPinned = !TextUtils.isEmpty(pinnedUrl);
                        if (hasPinned) {
                            // Respect user's pinned default source; never overwrite it automatically
                            if (currentVod.isEmpty()) {
                                Config pinnedCfg = Config.find(pinnedUrl, 0);
                                if (!pinnedCfg.isEmpty()) {
                                    pinnedCfg.update();
                                    activeChanged = true;
                                }
                            }
                        } else if (needBootstrap || currentDead || (force && (preferBest || isAutoSource(currentVod)))) {
                            String[] best = remoteVods.get(0);
                            Config.find(best[0], best[1], 0).update();
                            activeChanged = true;
                        }
                        // 当前源按更新时间判定，新增的云端源时间更新，需把当前源重新置顶，否则下次启动会被换掉
                        if (!activeChanged && !currentVod.isEmpty()) Config.find(currentVod.getUrl(), 0).update();
                        Prefers.put(PREF_LAST_SYNC, String.valueOf(System.currentTimeMillis()));
                        message = "已自动同步 " + syncedCount + " 个可用影视/网盘源";
                    } else if (force) {
                        message = "暂未拉取到云端新源，继续使用本地缓存源";
                    }

                    if (currentLive.isEmpty() || force) {
                        String liveUrl = pickReachableLiveUrl();
                        if (!TextUtils.isEmpty(liveUrl)) {
                            Config.find(liveUrl, "看电影 · 自动全量直播", 1).update();
                        }
                    }
                }
            } catch (Exception e) {
                Logger.e("AutoSourceManager", e);
                if (force) message = "同步源失败：" + e.getMessage();
            } finally {
                syncing.set(false);
                final int finalCount = syncedCount;
                final boolean finalChanged = activeChanged;
                final String finalMsg = message;
                if (listener != null) {
                    App.post(() -> listener.onComplete(finalCount, finalChanged, finalMsg));
                }
            }
        });
    }

    /**
     * 节点列表的显示顺序：位置固定，不随使用时间变化，新节点排在最后；
     * 云端已经剔除的失效节点不再显示（正在使用和设为默认的除外）。需在后台线程调用。
     */
    public static List<Config> getNodes() {
        List<Config> all = Config.getAll(0);
        // 首次使用时按入库顺序排列，云端同步是倒序写入的，编号越大越靠前
        all.sort((a, b) -> Integer.compare(b.getId(), a.getId()));
        List<String> order = new ArrayList<>();
        for (String url : Prefers.getString(PREF_NODE_ORDER, "").split("\n")) if (!url.isEmpty()) order.add(url);
        List<Config> sorted = new ArrayList<>();
        for (String url : order) for (Config item : all) if (url.equals(item.getUrl())) sorted.add(item);
        for (Config item : all) if (!item.isEmpty() && !order.contains(item.getUrl())) sorted.add(item);
        List<String> urls = new ArrayList<>();
        for (Config item : sorted) urls.add(item.getUrl());
        if (!urls.equals(order)) Prefers.put(PREF_NODE_ORDER, TextUtils.join("\n", urls));

        Set<String> cloud = new HashSet<>(java.util.Arrays.asList(Prefers.getString(PREF_CLOUD_URLS, "").split("\n")));
        cloud.remove("");
        if (cloud.isEmpty()) return sorted;
        String current = VodConfig.getUrl();
        sorted.removeIf(item -> isAutoSource(item) && !cloud.contains(item.getUrl()) && !item.getUrl().equals(current) && !isPinnedDefault(item.getUrl()));
        return sorted;
    }

    /**
     * 当前源加载失败时，自动切换到本地已同步列表中的下一个可用源（最多自动尝试 3 次）。
     */
    public static boolean tryFailover(Callback callback) {
        if (failoverCount >= MAX_FAILOVER_ATTEMPTS) return false;
        String currentUrl = VodConfig.getUrl();
        if (!TextUtils.isEmpty(currentUrl)) failedUrlsInSession.add(currentUrl);
        failoverCount++;

        App.execute(() -> {
            List<Config> all = getNodes();
            Config next = null;
            for (Config c : all) {
                if (c != null && !c.isEmpty() && !failedUrlsInSession.contains(c.getUrl())) {
                    next = c;
                    break;
                }
            }
            if (next != null) {
                final Config target = next.update();
                App.post(() -> {
                    Notify.show("当前源失效，已自动切换：" + target.getDesc());
                    VodConfig.load(target, callback);
                });
            } else {
                // 没有可切换的源：停止继续尝试并回报错误，避免界面一直停在加载中
                App.post(() -> {
                    failoverCount = MAX_FAILOVER_ATTEMPTS;
                    callback.error("当前源加载失败，且没有其他可用源");
                });
            }
        });
        return true;
    }

    /**
     * 确保直播配置已就绪。
     */
    public static void ensureLiveLoaded() {
        App.execute(() -> {
            Config live = Config.live();
            if (live.isEmpty()) {
                String liveUrl = pickReachableLiveUrl();
                if (!TextUtils.isEmpty(liveUrl)) {
                    Config updated = Config.find(liveUrl, "看电影 · 自动全量直播", 1).update();
                    App.post(() -> LiveConfig.get().init(updated).load());
                }
            }
        });
    }

    private static List<String[]> fetchRemoteVodLines() {
        List<String[]> list = new ArrayList<>();
        OkHttpClient client = OkHttp.client(10_000);
        for (String url : VOD_CANDIDATES) {
            try (Response res = OkHttp.newCall(client, url, url).execute()) {
                if (!res.isSuccessful() || res.body() == null) continue;
                String body = res.body().string();
                JSONObject json = new JSONObject(body);
                JSONArray urls = json.optJSONArray("urls");
                if (urls == null || urls.length() == 0) continue;
                for (int i = 0; i < urls.length(); i++) {
                    JSONObject item = urls.optJSONObject(i);
                    if (item == null) continue;
                    String u = item.optString("url", "").trim();
                    String n = item.optString("name", "自动精选源").trim();
                    if (!u.isEmpty()) list.add(new String[]{u, n});
                }
                if (!list.isEmpty()) return list;
            } catch (Exception e) {
                Logger.d("AutoSourceManager mirror failed: " + url + " -> " + e.getMessage());
            }
        }
        return list;
    }

    private static String pickReachableLiveUrl() {
        OkHttpClient client = OkHttp.client(6_000);
        for (String url : LIVE_CANDIDATES) {
            try (Response res = OkHttp.newCall(client, url, url).execute()) {
                if (res.isSuccessful()) return url;
            } catch (Exception ignored) {
            }
        }
        return LIVE_CANDIDATES[0];
    }
}
