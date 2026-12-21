package com.fongmi.android.tv.ui.activity;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;

import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.bean.Live;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.databinding.ActivitySettingBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.impl.ConfigCallback;
import com.fongmi.android.tv.impl.DohCallback;
import com.fongmi.android.tv.impl.LiveCallback;
import com.fongmi.android.tv.impl.ProxyCallback;
import com.fongmi.android.tv.impl.SiteCallback;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.dialog.ConfigDialog;
import com.fongmi.android.tv.ui.dialog.DohDialog;
import com.fongmi.android.tv.ui.dialog.HistoryDialog;
import com.fongmi.android.tv.ui.dialog.LiveDialog;
import com.fongmi.android.tv.ui.dialog.ObsidianDialog;
import com.fongmi.android.tv.ui.dialog.ProxyDialog;
import com.fongmi.android.tv.ui.dialog.RestoreDialog;
import com.fongmi.android.tv.ui.dialog.SiteDialog;
import com.fongmi.android.tv.ui.dialog.SyncSettingsDialog;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.utils.AutoSourceManager;
import com.fongmi.android.tv.utils.CinemaTheme;
import com.fongmi.android.tv.utils.CloudDriveManager;
import com.fongmi.android.tv.utils.CrashLogManager;
import com.fongmi.android.tv.utils.DiagLogUploader;
import com.fongmi.android.tv.utils.DisplayTextCleaner;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.QRCode;
import com.fongmi.android.tv.utils.FileUtil;
import com.fongmi.android.tv.utils.Github;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.UrlUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.github.catvod.bean.Doh;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Path;
import com.permissionx.guolindev.PermissionX;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

public class SettingActivity extends BaseActivity implements ConfigCallback, SiteCallback, LiveCallback, DohCallback, ProxyCallback {

    private ActivitySettingBinding mBinding;
    private String[] quality;
    private String[] size;
    private int type;

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, SettingActivity.class));
    }

    private String getSwitch(boolean value) {
        return getString(value ? R.string.setting_on : R.string.setting_off);
    }

    private String getProxy(String proxy) {
        return proxy.isEmpty() ? getString(R.string.none) : UrlUtil.scheme(proxy);
    }

    private int getDohIndex() {
        return Math.max(0, VodConfig.get().getDoh().indexOf(Doh.objectFrom(Setting.getDoh())));
    }

    private String[] getDohList() {
        List<String> list = new ArrayList<>();
        for (Doh item : VodConfig.get().getDoh()) list.add(item.getName());
        return list.toArray(new String[0]);
    }

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivitySettingBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void initView() {
        mBinding.vod.requestFocus();
        mBinding.vodUrl.setText(VodConfig.getDesc());
        mBinding.liveUrl.setText(LiveConfig.getDesc());
        mBinding.wallUrl.setText(WallConfig.getDesc());
        mBinding.versionText.setText("v" + BuildConfig.VERSION_NAME + " · 点击检查");
        mBinding.sourceSyncText.setText(AutoSourceManager.getLastSyncTimeFormatted() + " · 点击同步");
        refreshCloudDriveSummary();
        refreshAutoLogSummary();
        refreshCrashSummary();
        applyCurrentThemeToSetting();
        setUpdateSourceText();
        setCacheText();
        setOtherText();
    }

    private void setOtherText() {
        mBinding.dohText.setText(getDohList()[getDohIndex()]);
        mBinding.proxyText.setText(getProxy(Setting.getProxy()));
        // mBinding.incognitoText.setText(getSwitch(Setting.isIncognito())); // 无痕模式已禁用
        mBinding.liveTabVisibleText.setText(getSwitch(Setting.isLiveTabVisible()));
        mBinding.sizeText.setText((size = ResUtil.getStringArray(R.array.select_size))[Setting.getSize()]);
        mBinding.qualityText.setText((quality = ResUtil.getStringArray(R.array.select_quality))[Setting.getQuality()]);
        setLiveSettingsVisibility();
    }

    private void setLiveSettingsVisibility() {
        boolean isLiveTabVisible = !Setting.isLiveTabVisible(); // 注意：这里取反，因为开关是"隐藏直播"
        mBinding.live.setVisibility(isLiveTabVisible ? View.VISIBLE : View.GONE);
        mBinding.liveHome.setVisibility(isLiveTabVisible ? View.VISIBLE : View.GONE);
        mBinding.liveHistory.setVisibility(isLiveTabVisible ? View.VISIBLE : View.GONE);
    }

    private void setCacheText() {
        FileUtil.getCacheSize(new Callback() {
            @Override
            public void success(String result) {
                mBinding.cacheText.setText(result);
            }
        });
    }

    @Override
    protected void initEvent() {
        mBinding.vod.setOnClickListener(this::onVod);
        mBinding.live.setOnClickListener(this::onLive);
        mBinding.sourceSync.setOnClickListener(this::onSourceSync);
        mBinding.cloudDrive.setOnClickListener(this::onCloudDrive);
        mBinding.cinemaTheme.setOnClickListener(this::onCinemaTheme);
        mBinding.autoLog.setOnClickListener(this::onAutoLog);
        mBinding.crashLog.setOnClickListener(this::onCrashLog);
        mBinding.exitApp.setOnClickListener(this::onExitApp);
        mBinding.wall.setOnClickListener(this::onWall);
        mBinding.proxy.setOnClickListener(this::onProxy);
        mBinding.cache.setOnClickListener(this::onCache);
        mBinding.backup.setOnClickListener(this::onBackup);
        mBinding.player.setOnClickListener(this::onPlayer);
        mBinding.restore.setOnClickListener(this::onRestore);
        mBinding.version.setOnClickListener(this::onVersion);
        mBinding.updateSource.setOnClickListener(this::onUpdateSource);
        mBinding.vod.setOnLongClickListener(this::onVodEdit);
        mBinding.vodHome.setOnClickListener(this::onVodHome);
        mBinding.live.setOnLongClickListener(this::onLiveEdit);
        mBinding.liveHome.setOnClickListener(this::onLiveHome);
        mBinding.wall.setOnLongClickListener(this::onWallEdit);
        mBinding.vodHistory.setOnClickListener(this::onVodHistory);
        mBinding.version.setOnLongClickListener(this::onVersionDev);
        mBinding.liveHistory.setOnClickListener(this::onLiveHistory);
        mBinding.wallDefault.setOnClickListener(this::setWallDefault);
        mBinding.wallRefresh.setOnClickListener(this::setWallRefresh);
        // mBinding.incognito.setOnClickListener(this::setIncognito); // 无痕模式已禁用
        mBinding.liveTabVisible.setOnClickListener(this::setLiveTabVisible);
        mBinding.quality.setOnClickListener(this::setQuality);
        mBinding.size.setOnClickListener(this::setSize);
        mBinding.doh.setOnClickListener(this::setDoh);
    }

    private void onSourceSync(View view) {
        mBinding.sourceSyncText.setText("正在同步云端最新测活源...");
        AutoSourceManager.bootstrapIfNeeded(true, (count, activeChanged, message) -> {
            mBinding.sourceSyncText.setText(AutoSourceManager.getLastSyncTimeFormatted() + " · 点击同步");
            mBinding.vodUrl.setText(VodConfig.getDesc());
            if (!TextUtils.isEmpty(message)) Notify.show(message);
            if (activeChanged) RefreshEvent.config();
        });
    }

    private void refreshCloudDriveSummary() {
        int bound = CloudDriveManager.getBoundCount();
        mBinding.cloudDriveText.setText(bound > 0
                ? "已绑定 " + bound + " 个网盘 · 全源自动共享"
                : "夸克 / 阿里 / UC / 115 · 一次配置全源共享");
    }

    private void refreshAutoLogSummary() {
        boolean on = DiagLogUploader.isAutoSendEnabled();
        String host = DiagLogUploader.getServerUrl().replace("http://", "").replace("https://", "");
        mBinding.autoLogText.setText(on ? ("已开启 · " + host) : "已关闭 · 点击设置");
    }

    private void onAutoLog(View view) {
        boolean enabled = DiagLogUploader.isAutoSendEnabled();
        android.widget.LinearLayout list = new android.widget.LinearLayout(this);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        final androidx.appcompat.app.AlertDialog[] holder = new androidx.appcompat.app.AlertDialog[1];

        View optToggle = ObsidianDialog.buildOptionCard(
                this,
                enabled ? "关闭自动发送诊断日志" : "开启自动发送诊断日志（推荐）",
                "开启后，发生闪退或启动缓慢时会自动将日志发送到电脑 kandianying/logs/ 目录",
                enabled,
                () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    DiagLogUploader.setAutoSendEnabled(!enabled);
                    refreshAutoLogSummary();
                    Notify.show(!enabled ? "已开启自动发送诊断日志" : "已关闭自动发送诊断日志");
                });
        list.addView(optToggle);

        View optNow = ObsidianDialog.buildOptionCard(
                this,
                "立即发送一次诊断日志到电脑",
                "立刻把本次启动耗时与崩溃堆栈发送到 " + DiagLogUploader.getServerUrl(),
                () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    Notify.show("正在发送诊断日志...");
                    DiagLogUploader.uploadAsync("manual", true, (ok, msg) -> Notify.show(msg));
                });
        list.addView(optNow);

        View optHost = ObsidianDialog.buildOptionCard(
                this,
                "修改电脑日志接收地址",
                "当前地址：" + DiagLogUploader.getServerUrl() + "（电脑需运行 local-hub/server.py）",
                () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    showEditLogServerDialog();
                });
        list.addView(optHost);

        holder[0] = ObsidianDialog.show(
                this,
                "自动发送诊断日志",
                null,
                list,
                null,
                null,
                "返回",
                null,
                false
        );
        optToggle.post(optToggle::requestFocus);
    }

    private void showEditLogServerDialog() {
        EditText input = new EditText(this);
        input.setText(DiagLogUploader.getServerUrl());
        input.setSingleLine(true);
        input.setTextColor(CinemaTheme.current().text);
        input.setHint("例如 http://192.168.1.14:8787");
        input.setHintTextColor(CinemaTheme.current().textDim);
        input.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(10), ResUtil.dp2px(12), ResUtil.dp2px(10));
        input.setBackground(CinemaTheme.settingRowBg());

        ObsidianDialog.show(
                this,
                "设置电脑日志接收地址",
                "请输入电脑的局域网 IP 与端口（默认 8787）：",
                input,
                "保存",
                () -> {
                    DiagLogUploader.setServerUrl(input.getText().toString());
                    refreshAutoLogSummary();
                    Notify.show("已保存：" + DiagLogUploader.getServerUrl());
                },
                "取消",
                null,
                false
        );
    }

    private void refreshCrashSummary() {
        int count = CrashLogManager.getCrashCount();
        mBinding.crashLogText.setText(count > 0 ? "已记录 " + count + " 次闪退 · 点击查看" : "暂无闪退 · 点击查看");
    }

    private void applyCurrentThemeToSetting() {
        CinemaTheme.Palette p = CinemaTheme.current();
        mBinding.getRoot().setBackground(CinemaTheme.canvasBg());
        if (getWindow() != null) getWindow().setBackgroundDrawable(CinemaTheme.canvasBg());
        mBinding.cinemaThemeText.setText(p.name + " · 点击切换");
        CinemaTheme.styleSettingRowsRecursively(mBinding.getRoot());
    }

    private void onCinemaTheme(View view) {
        int currentId = CinemaTheme.getThemeId();
        android.widget.LinearLayout list = new android.widget.LinearLayout(this);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        final androidx.appcompat.app.AlertDialog[] holder = new androidx.appcompat.app.AlertDialog[1];
        View focusTarget = null;

        for (CinemaTheme.Palette palette : CinemaTheme.ALL) {
            boolean selected = (palette.id == currentId);
            String title = (selected ? "● " : "") + palette.name + (selected ? "（当前）" : "");
            View card = ObsidianDialog.buildOptionCard(this, title, palette.desc, selected, () -> {
                if (holder[0] != null) holder[0].dismiss();
                CinemaTheme.setThemeId(palette.id);
                applyCurrentThemeToSetting();
                Notify.show("已切换配色：" + palette.name);
            });
            // Add color swatch dot to the left of each theme option
            if (card instanceof android.widget.LinearLayout) {
                android.widget.LinearLayout row = new android.widget.LinearLayout(this);
                row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setFocusable(true);
                row.setClickable(true);
                row.setSelected(selected);
                row.setBackground(CinemaTheme.drawerItemBg());
                int padH = ResUtil.dp2px(12);
                int padV = ResUtil.dp2px(10);
                row.setPadding(padH, padV, padH, padV);
                android.widget.LinearLayout.LayoutParams rlp = new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = ResUtil.dp2px(8);
                row.setLayoutParams(rlp);

                android.view.View swatch = new android.view.View(this);
                android.graphics.drawable.GradientDrawable sbg = new android.graphics.drawable.GradientDrawable();
                sbg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                sbg.setColor(palette.focusBg);
                sbg.setStroke(ResUtil.dp2px(2), palette.bg);
                swatch.setBackground(sbg);
                android.widget.LinearLayout.LayoutParams slp = new android.widget.LinearLayout.LayoutParams(ResUtil.dp2px(22), ResUtil.dp2px(22));
                slp.setMarginEnd(ResUtil.dp2px(12));
                row.addView(swatch, slp);

                card.setFocusable(false);
                card.setClickable(false);
                card.setBackground(null);
                card.setPadding(0, 0, 0, 0);
                card.setDuplicateParentStateEnabled(true);
                row.addView(card, new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                row.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    CinemaTheme.setThemeId(palette.id);
                    applyCurrentThemeToSetting();
                    Notify.show("已切换配色：" + palette.name);
                });
                if (selected) focusTarget = row;
                list.addView(row);
            }
        }

        holder[0] = ObsidianDialog.show(
                this,
                "影院主题配色",
                "专为 4K 投影白墙调校，选择后立即生效：",
                list,
                null,
                null,
                "返回",
                null,
                false
        );
        View ft = focusTarget != null ? focusTarget : (list.getChildCount() > 0 ? list.getChildAt(0) : null);
        if (ft != null) ft.post(ft::requestFocus);
    }

    private void onCrashLog(View view) {
        String crashUrl = Server.get().getAddress() + "/crash";
        int count = CrashLogManager.getCrashCount();
        android.graphics.Typeface tf = ObsidianDialog.appFont(this);

        android.widget.LinearLayout root = new android.widget.LinearLayout(this);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);

        android.widget.LinearLayout topRow = new android.widget.LinearLayout(this);
        topRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        topRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setImageBitmap(QRCode.getBitmap(crashUrl, 160, 1));
        topRow.addView(qr, new android.widget.LinearLayout.LayoutParams(ResUtil.dp2px(124), ResUtil.dp2px(124)));

        android.widget.TextView hint = new android.widget.TextView(this);
        hint.setTypeface(tf);
        hint.setText("共记录 " + count + " 次闪退。\n\n电脑或手机连同一 Wi-Fi 打开：\n" + crashUrl + "\n点「复制全部日志」发给开发者即可定位。");
        hint.setTextColor(android.graphics.Color.parseColor("#FFD4D4D8"));
        hint.setTextSize(13);
        hint.setLineSpacing(ResUtil.dp2px(3), 1f);
        android.widget.LinearLayout.LayoutParams hlp = new android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hlp.setMarginStart(ResUtil.dp2px(16));
        topRow.addView(hint, hlp);
        root.addView(topRow);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFocusable(true);
        android.widget.LinearLayout.LayoutParams svlp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, ResUtil.dp2px(140));
        svlp.topMargin = ResUtil.dp2px(12);
        sv.setLayoutParams(svlp);
        android.graphics.drawable.GradientDrawable sbg = new android.graphics.drawable.GradientDrawable();
        sbg.setColor(android.graphics.Color.parseColor("#FF09090B"));
        sbg.setCornerRadius(ResUtil.dp2px(10));
        sv.setBackground(sbg);

        android.widget.TextView logTv = new android.widget.TextView(this);
        logTv.setText(CrashLogManager.getLatestPreview(1800));
        logTv.setTextColor(android.graphics.Color.parseColor("#FFA1A1AA"));
        logTv.setTextSize(11);
        logTv.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(10), ResUtil.dp2px(12), ResUtil.dp2px(10));
        sv.addView(logTv);
        root.addView(sv);

        ObsidianDialog.show(
                this,
                "崩溃诊断日志",
                null,
                root,
                "关闭",
                null,
                "清空日志",
                () -> {
                    CrashLogManager.clear();
                    refreshCrashSummary();
                    Notify.show("已清空崩溃日志");
                },
                true
        );
    }

    private void onExitApp(View view) {
        try {
            AppDatabase.backup();
            Server.get().stop();
            Source.get().exit();
        } catch (Throwable ignored) {
        }
        finishAffinity();
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void onCloudDrive(View view) {
        Site scanSite = null;
        List<Site> allSites = VodConfig.get().getSites();
        if (allSites != null) {
            for (Site s : allSites) {
                if (s == null || TextUtils.isEmpty(s.getKey())) continue;
                String name = s.getName() == null ? "" : s.getName();
                String api = s.getApi() == null ? "" : s.getApi();
                if (api.contains("KungFu404") || name.contains("Token") || name.contains("配置") || (name.contains("我的") && name.contains("网盘"))) {
                    scanSite = s;
                    break;
                }
            }
        }
        final Site finalScanSite = scanSite;

        android.widget.LinearLayout container = new android.widget.LinearLayout(this);
        container.setOrientation(android.widget.LinearLayout.VERTICAL);

        final androidx.appcompat.app.AlertDialog[] holder = new androidx.appcompat.app.AlertDialog[1];

        View opt1 = ObsidianDialog.buildOptionCard(
                this,
                "电脑网页 / 手机扫码统一绑定（推荐）",
                "用电脑浏览器或手机扫码打开网页，填一次夸克 / 阿里 / UC / 115 / 百度 Cookie，切换任何片源都自动生效",
                () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    showCloudQrDialog();
                });
        container.addView(opt1);

        if (finalScanSite != null) {
            View opt2 = ObsidianDialog.buildOptionCard(
                    this,
                    "打开当前片源自带扫码页（" + DisplayTextCleaner.cleanName(finalScanSite.getName()) + "）",
                    "直接在电视上用网盘 App 扫码登录，登录后自动共享给其他片源",
                    () -> {
                        if (holder[0] != null) holder[0].dismiss();
                        Site prev = VodConfig.get().getHome();
                        if (prev != null && !TextUtils.isEmpty(prev.getKey()) && !prev.getKey().equals(finalScanSite.getKey())) {
                            HomeActivity.sReturnSiteKey = prev.getKey();
                        }
                        VodConfig.get().setHome(finalScanSite);
                        RefreshEvent.config();
                        RefreshEvent.video();
                        Notify.show("已进入「" + DisplayTextCleaner.cleanName(finalScanSite.getName()) + "」，扫码后按返回键即可回到影片主页");
                        finish();
                    });
            container.addView(opt2);
        }

        View opt3 = ObsidianDialog.buildOptionCard(
                this,
                "查看各网盘绑定状态",
                "已绑定 " + CloudDriveManager.getBoundCount() + " / 6 个网盘（查看哪些网盘已配置）",
                () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    showCloudStatusDialog();
                });
        container.addView(opt3);

        holder[0] = ObsidianDialog.show(
                this,
                "网盘登录配置",
                null,
                container,
                null,
                null,
                "返回",
                null,
                false
        );
        opt1.post(opt1::requestFocus);
    }

    private void showCloudStatusDialog() {
        java.util.Map<String, String> all = CloudDriveManager.getAll();
        String[][] labels = {
                {"quark", "夸克网盘（最常用 4K 源）"},
                {"ali", "阿里云盘"},
                {"uc", "UC 网盘"},
                {"p115", "115 网盘"},
                {"tianyi", "天翼云盘"},
                {"baidu", "百度网盘"}
        };
        StringBuilder sb = new StringBuilder();
        for (String[] pair : labels) {
            boolean bound = !TextUtils.isEmpty(all.get(pair[0]));
            sb.append(bound ? "● 已绑定   " : "○ 未绑定   ").append(pair[1]).append("\n");
        }
        sb.append("\n所有凭证仅存放在本机，不会上传到任何服务器。");

        ObsidianDialog.show(
                this,
                "网盘绑定状态",
                sb.toString().trim(),
                null,
                "去网页 / 扫码绑定",
                this::showCloudQrDialog,
                "返回",
                null,
                true
        );
    }

    private void showCloudQrDialog() {
        String cloudUrl = Server.get().getAddress() + "/cloud";
        android.graphics.Typeface tf = ObsidianDialog.appFont(this);
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);

        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setImageBitmap(QRCode.getBitmap(cloudUrl, 240, 1));
        android.widget.LinearLayout.LayoutParams qlp = new android.widget.LinearLayout.LayoutParams(ResUtil.dp2px(196), ResUtil.dp2px(196));
        qr.setLayoutParams(qlp);
        box.addView(qr);

        android.widget.TextView urlTv = new android.widget.TextView(this);
        urlTv.setTypeface(tf);
        urlTv.setText("电脑或手机连接同一个 Wi-Fi，扫码或浏览器打开：\n" + cloudUrl + "\n（填完点保存，无需重启立即生效）");
        urlTv.setTextColor(android.graphics.Color.parseColor("#FFD4D4D8"));
        urlTv.setTextSize(13);
        urlTv.setLineSpacing(ResUtil.dp2px(3), 1f);
        urlTv.setGravity(android.view.Gravity.CENTER);
        urlTv.setPadding(0, ResUtil.dp2px(12), 0, 0);
        box.addView(urlTv);

        ObsidianDialog.show(
                this,
                "电脑 / 手机统一绑定网盘",
                null,
                box,
                "完成",
                this::refreshCloudDriveSummary,
                "本机浏览器打开",
                () -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(cloudUrl)));
                    } catch (Throwable ignored) {
                    }
                },
                true
        );
    }

    @Override
    public void setConfig(Config config) {
        if (config.getUrl().startsWith("file") && !PermissionX.isGranted(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            PermissionX.init(this).permissions(Manifest.permission.WRITE_EXTERNAL_STORAGE).request((allGranted, grantedList, deniedList) -> load(config));
        } else {
            load(config);
        }
    }

    private void load(Config config) {
        switch (config.getType()) {
            case 0:
                Notify.progress(this);
                VodConfig.load(config, getCallback(0));
                mBinding.vodUrl.setText(config.getDesc());
                break;
            case 1:
                Notify.progress(this);
                LiveConfig.load(config, getCallback(1));
                mBinding.liveUrl.setText(config.getDesc());
                break;
            case 2:
                Notify.progress(this);
                WallConfig.load(config, getCallback(2));
                mBinding.wallUrl.setText(config.getDesc());
                break;
        }
    }

    private Callback getCallback(int type) {
        return new Callback() {
            @Override
            public void success(String result) {
                Notify.show(result);
            }

            @Override
            public void success() {
                setConfig(type);
            }

            @Override
            public void error(String msg) {
                Notify.show(msg);
                setConfig(type);
            }
        };
    }

    private void setConfig(int type) {
        switch (type) {
            case 0:
                setCacheText();
                Notify.dismiss();
                RefreshEvent.video();
                RefreshEvent.config();
                RefreshEvent.history();
                mBinding.vodUrl.setText(VodConfig.getDesc());
                mBinding.liveUrl.setText(LiveConfig.getDesc());
                mBinding.wallUrl.setText(WallConfig.getDesc());
                break;
            case 1:
                setCacheText();
                Notify.dismiss();
                mBinding.liveUrl.setText(LiveConfig.getDesc());
                break;
            case 2:
                setCacheText();
                Notify.dismiss();
                mBinding.wallUrl.setText(WallConfig.getDesc());
                break;
        }
    }

    @Override
    public void setSite(Site item) {
        VodConfig.get().setHome(item);
        RefreshEvent.video();
    }

    @Override
    public void onChanged() {
    }

    @Override
    public void setLive(Live item) {
        LiveConfig.get().setHome(item);
    }

    private void onVod(View view) {
        ConfigDialog.create(this).type(type = 0).show();
    }

    private void onLive(View view) {
        ConfigDialog.create(this).type(type = 1).show();
    }

    private void onWall(View view) {
        ConfigDialog.create(this).type(type = 2).show();
    }

    private boolean onVodEdit(View view) {
        ConfigDialog.create(this).type(type = 0).edit().show();
        return true;
    }

    private boolean onLiveEdit(View view) {
        ConfigDialog.create(this).type(type = 1).edit().show();
        return true;
    }

    private boolean onWallEdit(View view) {
        ConfigDialog.create(this).type(type = 2).edit().show();
        return true;
    }

    private void onVodHome(View view) {
        SiteDialog.create(this).action().show();
    }

    private void onLiveHome(View view) {
        LiveDialog.create(this).action().show();
    }

    private void onVodHistory(View view) {
        HistoryDialog.create(this).type(type = 0).show();
    }

    private void onLiveHistory(View view) {
        HistoryDialog.create(this).type(type = 1).show();
    }

    private void onPlayer(View view) {
        SettingPlayerActivity.start(this);
    }

    private void onVersion(View view) {
        Notify.show("正在检查最新版本...");
        Updater.get().start(this, true);
    }

    private boolean onVersionDev(View view) {
        Notify.show("正在检查最新版本...");
        Updater.get().start(this, true);
        return true;
    }

    private void onUpdateSource(View view) {
        String[] names = Github.sourceNames();
        int[] values = Github.SOURCE_VALUES;
        int index = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == Setting.getUpdateSource()) index = i;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.setting_update_source)
                .setSingleChoiceItems(names, index, (dialog, which) -> {
                    dialog.dismiss();
                    if (values[which] == Github.SOURCE_CUSTOM) {
                        showMirrorInput();
                    } else {
                        Setting.putUpdateSource(values[which]);
                        setUpdateSourceText();
                    }
                })
                .setNegativeButton(R.string.dialog_negative, null)
                .show();
    }

    private void showMirrorInput() {
        EditText input = new EditText(this);
        input.setHint(R.string.update_source_hint);
        input.setText(Setting.getUpdateMirror());
        input.setSelection(input.getText().length());
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_source_custom)
                .setView(input)
                .setPositiveButton(R.string.dialog_positive, (dialog, which) -> {
                    String prefix = input.getText().toString().trim();
                    if (prefix.isEmpty() || !prefix.startsWith("http")) {
                        Notify.show(R.string.update_source_hint);
                        return;
                    }
                    if (!prefix.endsWith("/")) prefix += "/";
                    Setting.putUpdateMirror(prefix);
                    Setting.putUpdateSource(Github.SOURCE_CUSTOM);
                    setUpdateSourceText();
                })
                .setNegativeButton(R.string.dialog_negative, null)
                .show();
    }

    private void setUpdateSourceText() {
        mBinding.updateSourceText.setText(Github.sourceSummary());
    }

    private void setWallDefault(View view) {
        WallConfig.refresh(Setting.getWall() == 4 ? 1 : Setting.getWall() + 1);
    }

    private void setWallRefresh(View view) {
        Notify.progress(this);
        WallConfig.get().load(new Callback() {
            @Override
            public void success() {
                Notify.dismiss();
                setCacheText();
            }
        });
    }

    // 无痕模式已禁用
    // private void setIncognito(View view) {
    //     Setting.putIncognito(!Setting.isIncognito());
    //     mBinding.incognitoText.setText(getSwitch(Setting.isIncognito()));
    // }

    private void setLiveTabVisible(View view) {
        boolean isChecked = !Setting.isLiveTabVisible();
        Setting.putLiveTabVisible(isChecked);
        mBinding.liveTabVisibleText.setText(getSwitch(isChecked));
        RefreshEvent.config();
        setLiveSettingsVisibility();
    }

    private void setQuality(View view) {
        int index = Setting.getQuality();
        Setting.putQuality(index = index == quality.length - 1 ? 0 : ++index);
        mBinding.qualityText.setText(quality[index]);
        RefreshEvent.image();
    }

    private void setSize(View view) {
        int index = Setting.getSize();
        Setting.putSize(index = index == size.length - 1 ? 0 : ++index);
        mBinding.sizeText.setText(size[index]);
        RefreshEvent.size();
    }

    private void setDoh(View view) {
        DohDialog.create(this).index(getDohIndex()).show();
    }

    @Override
    public void setDoh(Doh doh) {
        Source.get().stop();
        OkHttp.get().setDoh(doh);
        Notify.progress(getActivity());
        Setting.putDoh(doh.toString());
        mBinding.dohText.setText(doh.getName());
        // Config 读数据库移到后台线程，读完后回主线程加载配置
        App.execute(() -> {
            Config config = Config.vod();
            App.post(() -> VodConfig.load(config, getCallback(0)));
        });
    }

    private void onProxy(View view) {
        ProxyDialog.create(this).show();
    }

    @Override
    public void setProxy(String proxy) {
        Source.get().stop();
        Setting.putProxy(proxy);
        OkHttp.get().setProxy(proxy);
        Notify.progress(getActivity());
        mBinding.proxyText.setText(getProxy(proxy));
        // Config 读数据库移到后台线程，读完后回主线程加载配置
        App.execute(() -> {
            Config config = Config.vod();
            App.post(() -> VodConfig.load(config, getCallback(0)));
        });
    }

    private void onCache(View view) {
        FileUtil.clearCache(new Callback() {
            @Override
            public void success() {
                setCacheText();
            }
        });
    }

    private void onBackup(View view) {
        PermissionX.init(this).permissions(Manifest.permission.WRITE_EXTERNAL_STORAGE).request((allGranted, grantedList, deniedList) -> AppDatabase.backup(new Callback() {
            @Override
            public void success() {
                Notify.show(R.string.backup_success);
            }

            @Override
            public void error() {
                Notify.show(R.string.backup_fail);
            }
        }));
    }

    private void onRestore(View view) {
        PermissionX.init(this).permissions(Manifest.permission.WRITE_EXTERNAL_STORAGE).request((allGranted, grantedList, deniedList) -> RestoreDialog.create(this).show(new Callback() {
            @Override
            public void success() {
                Notify.show(R.string.restore_success);
                Notify.progress(getActivity());
                setOtherText();
                initConfig();
            }

            @Override
            public void error() {
                Notify.show(R.string.restore_fail);
            }
        }));
    }

    private void initConfig() {
        // 把配置的 Room 读取移到后台线程，避免主线程访问数据库
        App.execute(() -> {
            Config wall = Config.wall();
            Config live = Config.live();
            Config vod = Config.vod();
            App.post(() -> {
                WallConfig.get().init(wall);
                LiveConfig.get().init(live).load();
                VodConfig.get().init(vod).load(getCallback(0));
            });
        });
    }

    @Override
    public void onRefreshEvent(RefreshEvent event) {
        super.onRefreshEvent(event);
        if (event.getType() == RefreshEvent.Type.CONFIG) {
            // Config refresh handling
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onServerEvent(com.fongmi.android.tv.event.ServerEvent event) {
        if (event.getType() == com.fongmi.android.tv.event.ServerEvent.Type.SYNC_SUCCESS) {
            // 扫码同步成功，关闭设置页面返回首页
            finish();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || requestCode != FileChooser.REQUEST_PICK_FILE) return;
        if (data == null || data.getData() == null) return;
        String path = FileChooser.getPathFromUri(this, data.getData());
        if (path == null) return;
        String filePath = "file:/" + path.replace(Path.rootPath(), "");
        App.execute(() -> {
            Config config = Config.find(filePath, type);
            App.post(() -> setConfig(config));
        });
    }
}
