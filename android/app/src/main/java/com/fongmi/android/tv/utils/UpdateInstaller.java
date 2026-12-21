package com.fongmi.android.tv.utils;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import com.fongmi.android.tv.App;
import com.github.catvod.utils.Logger;

import java.io.File;

/**
 * Android / TV (JMGO Bonfire OS, OPPO ColorOS) APK Update Installer.
 * Uses foreground Activity when available and tries direct ACTION_VIEW / ACTION_INSTALL_PACKAGE
 * first so custom TV ROMs that lack ACTION_MANAGE_UNKNOWN_APP_SOURCES install smoothly.
 */
public class UpdateInstaller {

    private static UpdateInstaller instance;
    private File pendingInstallFile;

    public static UpdateInstaller get() {
        if (instance == null) {
            instance = new UpdateInstaller();
        }
        return instance;
    }

    public boolean hasInstallPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                return App.get().getPackageManager().canRequestPackageInstalls();
            } catch (Throwable ignored) {
                return true;
            }
        }
        return true;
    }

    public boolean requestInstallPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Context ctx = getLaunchContext();
                Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                intent.setData(Uri.parse("package:" + App.get().getPackageName()));
                if (!(ctx instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(intent);
                Logger.d("UpdateInstaller: 已打开安装权限设置页面");
                return true;
            } catch (Throwable e) {
                Logger.e("UpdateInstaller: 无法打开安装权限设置页面: " + e.getMessage());
                return false;
            }
        }
        return false;
    }

    public boolean install(File apkFile) {
        return install(apkFile, false);
    }

    public boolean install(File apkFile, boolean checkPermission) {
        try {
            if (apkFile == null || !apkFile.exists() || !apkFile.isFile()) {
                Logger.e("UpdateInstaller: APK文件不存在");
                return false;
            }
            try {
                apkFile.setReadable(true, false);
            } catch (Throwable ignored) {
            }

            Context ctx = getLaunchContext();
            String authority = App.get().getPackageName() + ".provider";
            Uri apkUri = FileProvider.getUriForFile(App.get(), authority, apkFile);

            // Try 1: Standard ACTION_VIEW from foreground Activity (works on JMGO Bonfire OS & ColorOS!)
            if (tryStartInstaller(ctx, Intent.ACTION_VIEW, apkUri)) {
                this.pendingInstallFile = null;
                return true;
            }

            // Try 2: Legacy ACTION_INSTALL_PACKAGE (works on many Android TV / projector ROMs)
            if (tryStartInstaller(ctx, Intent.ACTION_INSTALL_PACKAGE, apkUri)) {
                this.pendingInstallFile = null;
                return true;
            }

            // Only if both direct installer intents failed and permission is missing, save pending & prompt settings
            if (checkPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !hasInstallPermission()) {
                this.pendingInstallFile = apkFile;
                return false;
            }
            return false;
        } catch (Throwable e) {
            Logger.e("UpdateInstaller: 安装失败: " + e.getMessage());
            if (checkPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !hasInstallPermission()) {
                this.pendingInstallFile = apkFile;
            }
            return false;
        }
    }

    private boolean tryStartInstaller(Context ctx, String action, Uri apkUri) {
        try {
            Intent intent = new Intent(action);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Intent.ACTION_INSTALL_PACKAGE.equals(action)) {
                intent.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
                intent.putExtra(Intent.EXTRA_RETURN_RESULT, false);
            }
            ctx.startActivity(intent);
            Logger.d("UpdateInstaller: 已启动安装程序 (" + action + ")");
            return true;
        } catch (Throwable e) {
            Logger.e("UpdateInstaller: " + action + " 启动失败: " + e.getMessage());
            return false;
        }
    }

    private Context getLaunchContext() {
        Activity a = App.activity();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) return a;
        return App.get();
    }

    public File getPendingInstallFile() {
        return pendingInstallFile;
    }

    public boolean hasPendingInstall() {
        return pendingInstallFile != null && pendingInstallFile.exists() && hasInstallPermission();
    }

    public boolean autoRetryInstall() {
        if (hasPendingInstall()) {
            File file = pendingInstallFile;
            pendingInstallFile = null;
            return install(file, false);
        }
        return false;
    }

    public void clearPendingInstall() {
        this.pendingInstallFile = null;
    }
}
