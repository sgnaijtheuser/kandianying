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
import com.fongmi.android.tv.ui.dialog.ProxyDialog;
import com.fongmi.android.tv.ui.dialog.RestoreDialog;
import com.fongmi.android.tv.ui.dialog.SiteDialog;
import com.fongmi.android.tv.ui.dialog.SyncSettingsDialog;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.utils.AutoSourceManager;
import com.fongmi.android.tv.utils.CloudDriveManager;
import com.fongmi.android.tv.utils.CrashLogManager;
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
        mBinding.versionText.setText(BuildConfig.VERSION_NAME);
        mBinding.sourceSyncText.setText(AutoSourceManager.getLastSyncTimeFormatted() + " · 点击同步");
        refreshCloudDriveSummary();
        refreshCrashSummary();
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

    private void refreshCrashSummary() {
        int count = CrashLogManager.getCrashCount();
        mBinding.crashLogText.setText(count > 0 ? "已记录 " + count + " 次闪退 · 点击查看" : "暂无闪退 · 点击查看");
    }

    private void onCrashLog(View view) {
        String crashUrl = Server.get().getAddress() + "/crash";
        int count = CrashLogManager.getCrashCount();

        android.widget.LinearLayout root = new android.widget.LinearLayout(this);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = ResUtil.dp2px(20);
        root.setPadding(pad, ResUtil.dp2px(12), pad, ResUtil.dp2px(8));

        android.widget.LinearLayout topRow = new android.widget.LinearLayout(this);
        topRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        topRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setImageBitmap(QRCode.getBitmap(crashUrl, 160, 1));
        topRow.addView(qr, new android.widget.LinearLayout.LayoutParams(ResUtil.dp2px(128), ResUtil.dp2px(128)));

        android.widget.TextView hint = new android.widget.TextView(this);
        hint.setText("共记录 " + count + " 次闪退。\n\n手机或电脑在同一 Wi-Fi 下扫码或打开：\n" + crashUrl + "\n即可一键复制完整报错日志发给开发者定位。");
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
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, ResUtil.dp2px(150));
        svlp.topMargin = ResUtil.dp2px(14);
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

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("崩溃诊断日志")
                .setView(root)
                .setPositiveButton("关闭", null)
                .setNegativeButton("清空日志", (d, w) -> {
                    CrashLogManager.clear();
                    refreshCrashSummary();
                    Notify.show("已清空崩溃日志");
                })
                .create();
        dialog.show();
        styleDarkDialog(dialog);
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
        int padH = ResUtil.dp2px(18);
        container.setPadding(padH, ResUtil.dp2px(8), padH, ResUtil.dp2px(12));

        final androidx.appcompat.app.AlertDialog[] holder = new androidx.appcompat.app.AlertDialog[1];

        View opt1 = buildDialogOptionCard(
                "手机扫码统一绑定（推荐）",
                "用手机扫二维码，在网页里填一次夸克 / 阿里 / UC / 115 / 百度 Cookie，切换任何片源都自动生效",
                () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    showCloudQrDialog();
                });
        container.addView(opt1);

        if (finalScanSite != null) {
            View opt2 = buildDialogOptionCard(
                    "打开当前片源自带扫码页（" + DisplayTextCleaner.cleanName(finalScanSite.getName()) + "）",
                    "直接在电视上用微信/网盘 App 扫码登录，登录后也会自动共享给其他片源",
                    () -> {
                        if (holder[0] != null) holder[0].dismiss();
                        VodConfig.get().setHome(finalScanSite);
                        RefreshEvent.video();
                        Notify.show("已进入「" + DisplayTextCleaner.cleanName(finalScanSite.getName()) + "」，扫码登录即可");
                        finish();
                    });
            container.addView(opt2);
        }

        View opt3 = buildDialogOptionCard(
                "查看各网盘绑定状态",
                "已绑定 " + CloudDriveManager.getBoundCount() + " / 6 个网盘（查看哪些网盘已经填好凭证）",
                () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    showCloudStatusDialog();
                });
        container.addView(opt3);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("网盘登录配置")
                .setView(container)
                .setNegativeButton("返回", null)
                .create();
        holder[0] = dialog;
        dialog.show();
        styleDarkDialog(dialog);
        opt1.post(opt1::requestFocus);
    }

    private View buildDialogOptionCard(String titleText, String descText, Runnable onClick) {
        android.widget.LinearLayout card = new android.widget.LinearLayout(this);
        card.setOrientation(android.widget.LinearLayout.VERTICAL);
        card.setFocusable(true);
        card.setClickable(true);
        card.setBackgroundResource(R.drawable.bg_drawer_item);
        int padH = ResUtil.dp2px(14);
        int padV = ResUtil.dp2px(12);
        card.setPadding(padH, padV, padH, padV);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ResUtil.dp2px(8);
        card.setLayoutParams(lp);

        android.widget.TextView tvTitle = new android.widget.TextView(this);
        tvTitle.setText(titleText);
        tvTitle.setTextSize(15);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        tvTitle.setDuplicateParentStateEnabled(true);
        tvTitle.setTextColor(getColorStateList(R.color.color_pill_text));
        card.addView(tvTitle);

        android.widget.TextView tvDesc = new android.widget.TextView(this);
        tvDesc.setText(descText);
        tvDesc.setTextSize(12);
        tvDesc.setLineSpacing(ResUtil.dp2px(2), 1f);
        tvDesc.setDuplicateParentStateEnabled(true);
        tvDesc.setTextColor(getColorStateList(R.color.color_pill_subtext));
        android.widget.LinearLayout.LayoutParams dlp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = ResUtil.dp2px(4);
        card.addView(tvDesc, dlp);

        card.setOnClickListener(v -> onClick.run());
        return card;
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
        sb.append("\n提示：所有凭证仅存放在本机，不会上传到任何服务器。");

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("网盘绑定状态")
                .setMessage(sb.toString().trim())
                .setPositiveButton("去扫码配置", (d, w) -> showCloudQrDialog())
                .setNegativeButton("返回", null)
                .create();
        dialog.show();
        styleDarkDialog(dialog);
    }

    private void showCloudQrDialog() {
        String cloudUrl = Server.get().getAddress() + "/cloud";
        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        int pad = ResUtil.dp2px(22);
        box.setPadding(pad, ResUtil.dp2px(12), pad, ResUtil.dp2px(8));

        android.widget.ImageView qr = new android.widget.ImageView(this);
        qr.setImageBitmap(QRCode.getBitmap(cloudUrl, 240, 1));
        android.widget.LinearLayout.LayoutParams qlp = new android.widget.LinearLayout.LayoutParams(ResUtil.dp2px(200), ResUtil.dp2px(200));
        qr.setLayoutParams(qlp);
        box.addView(qr);

        android.widget.TextView urlTv = new android.widget.TextView(this);
        urlTv.setText("手机与电视连接同一个 Wi-Fi，扫码或浏览器打开：\n" + cloudUrl + "\n（填完点保存，无需重启即可生效）");
        urlTv.setTextColor(android.graphics.Color.parseColor("#FFD4D4D8"));
        urlTv.setTextSize(13);
        urlTv.setGravity(android.view.Gravity.CENTER);
        urlTv.setPadding(0, ResUtil.dp2px(12), 0, 0);
        box.addView(urlTv);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("手机扫码统一绑定网盘")
                .setView(box)
                .setPositiveButton("本机浏览器打开", (d, w) -> {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(cloudUrl)));
                    } catch (Throwable ignored) {
                    }
                })
                .setNegativeButton("完成", (d, w) -> refreshCloudDriveSummary())
                .create();
        dialog.show();
        styleDarkDialog(dialog);
    }

    private void styleDarkDialog(androidx.appcompat.app.AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setColor(android.graphics.Color.parseColor("#FF111113"));
            bg.setCornerRadius(ResUtil.dp2px(16));
            bg.setStroke(ResUtil.dp2px(1), android.graphics.Color.parseColor("#1FFFFFFF"));
            dialog.getWindow().setBackgroundDrawable(bg);
        }
        android.widget.TextView titleTv = dialog.findViewById(androidx.appcompat.R.id.alertTitle);
        if (titleTv != null) titleTv.setTextColor(android.graphics.Color.parseColor("#FFF4F4F2"));
        android.widget.TextView msgTv = dialog.findViewById(android.R.id.message);
        if (msgTv != null) msgTv.setTextColor(android.graphics.Color.parseColor("#FFD4D4D8"));
        int[] btnIds = {android.content.DialogInterface.BUTTON_POSITIVE, android.content.DialogInterface.BUTTON_NEGATIVE, android.content.DialogInterface.BUTTON_NEUTRAL};
        for (int id : btnIds) {
            android.widget.Button btn = dialog.getButton(id);
            if (btn != null) {
                btn.setBackgroundResource(R.drawable.bg_secondary_btn);
                btn.setTextColor(getColorStateList(R.color.color_pill_text));
                btn.setPadding(ResUtil.dp2px(16), ResUtil.dp2px(6), ResUtil.dp2px(16), ResUtil.dp2px(6));
            }
        }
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
        Updater.get().start(this, true);
    }

    private boolean onVersionDev(View view) {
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
