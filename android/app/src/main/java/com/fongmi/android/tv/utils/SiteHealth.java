package com.fongmi.android.tv.utils;

import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.model.SiteViewModel;
import com.github.catvod.utils.Logger;
import com.github.catvod.utils.Prefers;
import com.github.catvod.utils.Util;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * 站源体检：在后台逐个打开当前节点的站源，记下哪些有内容、哪些没内容或打不开。
 * 结果按节点保存，24 小时内不重复检测；用户正在加载或离开首页时自动暂停。
 */
public final class SiteHealth {

    public static final String OK = "o";
    public static final String EMPTY = "e";
    public static final String FAIL = "x";

    /** 没有推荐内容时，最多尝试前几个分类 */
    public static final int MAX_CATEGORY = 4;

    /** 上次检测时程序中途退出，可能是这个站源的插件崩溃：再发生一次就不再自动打开 */
    private static final String SUSPECT = "c";

    private static final String PREF = "kdy_site_health_";
    private static final String PREF_FLIGHT = "kdy_site_flight";
    private static final long RECHECK_HOURS = 24;
    private static final int WORKERS = 3;
    private static final int MAX_STUCK = 8;
    private static final long TIMEOUT = 15_000;
    private static final long FRESH = 60_000;
    private static final Pattern LOGIN = Pattern.compile("登录|登陆|扫码|授权|cookie|token", Pattern.CASE_INSENSITIVE);

    /** 节点地址 -> (站源 key -> "状态:检测时间(小时)") */
    private static final Map<String, Map<String, String>> records = new ConcurrentHashMap<>();
    private static volatile boolean paused;
    private static volatile Session session;

    private SiteHealth() {
    }

    // ---------- 查询 ----------

    /** 当前应用没有对应的运行环境（如 Python 插件），这类站源永远打不开 */
    public static boolean isUnsupported(Site site) {
        if (site.getType() != 3) return false;
        String api = site.getApi();
        return api.contains(".py") || !(api.contains(".js") || api.startsWith("csp_"));
    }

    public static boolean isHidden(String url, Site site) {
        return isUnsupported(site) || isBad(url, site.getKey());
    }

    public static boolean isOk(String url, String key) {
        return OK.equals(getState(url, key));
    }

    private static boolean isBad(String url, String key) {
        String state = getState(url, key);
        return EMPTY.equals(state) || FAIL.equals(state);
    }

    public static String getState(String url, String key) {
        if (TextUtils.isEmpty(url) || TextUtils.isEmpty(key)) return "";
        String value = getRecord(url).get(key);
        return value == null ? "" : value.substring(0, 1);
    }

    /** 已检测出可用的站源数，从未检测过返回 -1 */
    public static int getOkCount(String url) {
        Map<String, String> record = getRecord(url);
        if (record.isEmpty()) return -1;
        int count = 0;
        for (String value : record.values()) if (value.startsWith(OK)) count++;
        return count;
    }

    public static boolean hasContent(Result result) {
        if (result == null) return false;
        for (Vod vod : result.getList()) if (!DisplayTextCleaner.isAdVod(vod)) return true;
        return false;
    }

    /** 站源本身正常，只是要先登录网盘才有内容 */
    public static boolean needLogin(Result result) {
        return result != null && LOGIN.matcher(result.getMsg()).find();
    }

    // ---------- 记录 ----------

    private static Map<String, String> getRecord(String url) {
        Map<String, String> record = records.get(url);
        if (record != null) return record;
        Map<String, String> loaded = new ConcurrentHashMap<>();
        try {
            String text = Prefers.getString(getPref(url), "");
            if (!text.isEmpty()) {
                JSONObject object = new JSONObject(text);
                for (Iterator<String> it = object.keys(); it.hasNext(); ) {
                    String key = it.next();
                    String value = object.optString(key);
                    if (value.indexOf(':') == 1) loaded.put(key, value);
                }
            }
        } catch (Exception e) {
            Logger.e("SiteHealth", e);
        }
        Map<String, String> previous = records.putIfAbsent(url, loaded);
        return previous == null ? loaded : previous;
    }

    private static String getPref(String url) {
        return PREF + Util.md5(url);
    }

    private static long nowHours() {
        return TimeUnit.MILLISECONDS.toHours(System.currentTimeMillis());
    }

    private static boolean isDue(String url, String key) {
        String value = getRecord(url).get(key);
        if (value == null) return true;
        try {
            return Math.abs(nowHours() - Long.parseLong(value.substring(2))) >= RECHECK_HOURS;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    public static void markOk(String url, String key) {
        mark(url, key, OK, nowHours());
    }

    /** 用户打开时发现没内容：先隐藏，但下次后台检测仍会复查，避免一次网络波动造成误判 */
    public static void markEmpty(String url, String key) {
        mark(url, key, EMPTY, 0);
    }

    private static void mark(String url, String key, String state, long hours) {
        if (TextUtils.isEmpty(url) || TextUtils.isEmpty(key)) return;
        getRecord(url).put(key, state + ":" + hours);
        save(url);
    }

    private static synchronized void save(String url) {
        Prefers.put(getPref(url), new JSONObject(getRecord(url)).toString());
    }

    public static void clear(String url) {
        if (TextUtils.isEmpty(url)) return;
        getRecord(url).clear();
        Prefers.put(getPref(url), "");
    }

    // ---------- 后台检测 ----------

    public static synchronized void start(String url, List<Site> sites, Runnable onChange) {
        stop();
        if (TextUtils.isEmpty(url)) return;
        checkFlight();
        List<Task> suspects = new ArrayList<>();
        Queue<Task> queue = new ConcurrentLinkedQueue<>();
        for (Site site : sites) {
            if (DisplayTextCleaner.isJunkSite(site) || DisplayTextCleaner.isConfigSite(site) || isUnsupported(site)) continue;
            if (!isDue(url, site.getKey())) continue;
            if (SUSPECT.equals(getState(url, site.getKey()))) suspects.add(new Task(site, false));
            else queue.add(new Task(site, false));
        }
        queue.addAll(suspects);
        if (queue.isEmpty()) return;
        session = new Session(url, queue, onChange);
        session.start();
    }

    /** 第三方插件有可能让整个应用崩溃，记下正在检测的站源，避免下次启动又在同一处崩溃 */
    private static void checkFlight() {
        String[] items = Prefers.getString(PREF_FLIGHT, "").split("\n");
        Prefers.put(PREF_FLIGHT, "");
        for (int i = 1; i < items.length; i++) {
            if (SUSPECT.equals(getState(items[0], items[i]))) mark(items[0], items[i], FAIL, nowHours());
            else mark(items[0], items[i], SUSPECT, 0);
        }
    }

    public static synchronized void stop() {
        if (session != null) session.cancel();
        session = null;
    }

    public static void setPaused(boolean value) {
        paused = value;
    }

    public static boolean isRunning() {
        Session current = session;
        return current != null && !current.isFinished();
    }

    /** 正在检测时返回 "12/99"，否则返回空 */
    public static String getProgress() {
        Session current = session;
        return current == null || current.isFinished() ? "" : current.done.get() + "/" + current.total;
    }

    private static class Task {

        private final Site site;
        private final boolean retry;

        private Task(Site site, boolean retry) {
            this.site = site;
            this.retry = retry;
        }
    }

    private static class Session {

        private final String url;
        private final int total;
        private final Queue<Task> queue;
        private final Runnable onChange;
        private final ExecutorService workers;
        private final ExecutorService calls;
        private final AtomicInteger done = new AtomicInteger();
        private final AtomicInteger running = new AtomicInteger();
        private final AtomicInteger alive = new AtomicInteger(WORKERS);
        private final List<String[]> pending = new ArrayList<>();
        private final List<String> flight = new ArrayList<>();
        private volatile boolean cancelled;
        private long lastOk;

        private Session(String url, Queue<Task> queue, Runnable onChange) {
            this.url = url;
            this.queue = queue;
            this.total = queue.size();
            this.onChange = onChange;
            this.workers = Executors.newFixedThreadPool(WORKERS, Session::newThread);
            this.calls = Executors.newCachedThreadPool(Session::newThread);
        }

        private static Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "site-health");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        }

        private void start() {
            for (int i = 0; i < WORKERS; i++) workers.execute(this::work);
            workers.shutdown();
        }

        private void cancel() {
            cancelled = true;
            workers.shutdownNow();
            calls.shutdownNow();
            synchronized (flight) {
                flight.clear();
                Prefers.put(PREF_FLIGHT, "");
            }
        }

        /** 必须立即落盘，否则崩溃时来不及写入 */
        private void setFlight(String key, boolean add) {
            synchronized (flight) {
                if (cancelled) return;
                if (add) flight.add(key);
                else flight.remove(key);
                String text = flight.isEmpty() ? "" : url + "\n" + TextUtils.join("\n", flight);
                Prefers.getPrefers().edit().putString(PREF_FLIGHT, text).commit();
            }
        }

        private boolean isFinished() {
            return cancelled || alive.get() <= 0;
        }

        private void work() {
            try {
                while (!cancelled) {
                    // 用户正在等内容、离开首页，或有较多插件卡住时先让路
                    while (paused || LoadStatus.isActive() || running.get() >= WORKERS + MAX_STUCK) Thread.sleep(500);
                    Task task = queue.poll();
                    if (task == null) break;
                    setFlight(task.site.getKey(), true);
                    String state = probe(task.site);
                    setFlight(task.site.getKey(), false);
                    if (cancelled) return;
                    if (FAIL.equals(state) && !task.retry) queue.add(new Task(task.site, true));
                    else commit(task.site.getKey(), state);
                }
            } catch (InterruptedException ignored) {
            } catch (Throwable e) {
                // 切换节点时线程池已关闭，提交会被拒绝
                if (!cancelled) Logger.e("SiteHealth", e);
            } finally {
                if (alive.decrementAndGet() == 0 && !cancelled) finish();
            }
        }

        private String probe(Site site) throws InterruptedException {
            Future<String> future = calls.submit(() -> {
                running.incrementAndGet();
                try {
                    return check(site);
                } finally {
                    running.decrementAndGet();
                }
            });
            try {
                return future.get(TIMEOUT, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                throw e;
            } catch (Exception e) {
                future.cancel(true);
                return FAIL;
            }
        }

        private String check(Site site) throws Exception {
            Result home = SiteViewModel.fetchHome(site, false);
            if (hasContent(home)) return OK;
            // 需要登录网盘才有内容的站源要留着，否则用户没有机会登录
            if (needLogin(home)) return OK;
            int count = 0;
            for (String typeId : new CategoryTree(home.getTypes()).getTryOrder()) {
                if (++count > MAX_CATEGORY || Thread.interrupted()) break;
                Result category = SiteViewModel.fetchCategory(site, typeId, "1", true, new java.util.HashMap<>(), false);
                if (hasContent(category) || needLogin(category)) return OK;
            }
            return EMPTY;
        }

        /** 坏结果先攒着，等到有站源成功打开、证明网络正常后才写入，断网时不会把全部站源误判为失效 */
        private void commit(String key, String state) {
            synchronized (pending) {
                if (OK.equals(state)) {
                    lastOk = System.currentTimeMillis();
                    getRecord(url).put(key, OK + ":" + nowHours());
                    flush();
                } else {
                    pending.add(new String[]{key, state});
                }
            }
            done.incrementAndGet();
            App.post(onChange);
        }

        private void flush() {
            for (String[] item : pending) getRecord(url).put(item[0], item[1] + ":" + nowHours());
            pending.clear();
            save(url);
        }

        private void finish() {
            synchronized (pending) {
                if (System.currentTimeMillis() - lastOk < FRESH) flush();
                pending.clear();
            }
            calls.shutdown();
            App.post(onChange);
        }
    }
}
