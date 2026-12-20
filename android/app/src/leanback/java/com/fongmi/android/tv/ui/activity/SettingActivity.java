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

    private void onCloudDrive(View view) {
        List<Site> tokenSites = new ArrayList<>();
        List<Site> allSites = VodConfig.get().getSites();
        if (allSites != null) {
            for (Site s : allSites) {
                if (s == null || TextUtils.isEmpty(s.getKey())) continue;
                String name = s.getName() == null ? "" : s.getName();
                String api = s.getApi() == null ? "" : s.getApi();
                if (api.contains("KungFu404") || name.contains("Token") || name.contains("配置") || (name.contains("我的") && name.contains("网盘"))) {
                    tokenSites.add(s);
                }
            }
        }
        List<String> items = new ArrayList<>();
        items.add("统一网盘凭证中心（手机扫码一次配置，全源共享）");
        for (Site s : tokenSites) {
            items.add("打开当前源「" + DisplayTextCleaner.cleanName(s.getName()) + "」（扫码登录并自动共享）");
        }
        items.add("手机扫码局域网推送（端口 9978）");

        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, items) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof android.widget.TextView) {
                    android.widget.TextView tv = (android.widget.TextView) v;
                    tv.setTextColor(android.graphics.Color.parseColor("#E6EEF8"));
                    tv.setTextSize(15);
                    tv.setPadding(ResUtil.dp2px(22), ResUtil.dp2px(14), ResUtil.dp2px(22), ResUtil.dp2px(14));
                }
                return v;
            }
        };

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("网盘登录配置（全源共享）")
                .setAdapter(adapter, (d, which) -> {
                    if (which == 0) {
                        showCloudQrDialog();
                    } else if (which <= tokenSites.size()) {
                        Site target = tokenSites.get(which - 1);
                        VodConfig.get().setHome(target);
                        RefreshEvent.video();
                        Notify.show("已进入「" + DisplayTextCleaner.cleanName(target.getName()) + "」，扫码登录后将自动同步给其他源");
                        finish();
                    } else {
                        PushActivity.start(this);
                    }
                })
                .setNegativeButton("关闭", null)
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
        urlTv.setText("局域网浏览器访问或扫码：\n" + cloudUrl + "\n（一次填入夸克/阿里/UC/115，自动同步所有主流源）");
        urlTv.setTextColor(android.graphics.Color.parseColor("#B8C4DC"));
        urlTv.setTextSize(13);
        urlTv.setGravity(android.view.Gravity.CENTER);
        urlTv.setPadding(0, ResUtil.dp2px(12), 0, 0);
        box.addView(urlTv);

        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("统一网盘凭证中心")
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
        android.widget.Button posBtn = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
        if (posBtn != null) posBtn.setTextColor(android.graphics.Color.parseColor("#FFF4F4F2"));
        android.widget.Button negBtn = dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE);
        if (negBtn != null) negBtn.setTextColor(android.graphics.Color.parseColor("#FF8E8E93"));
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
