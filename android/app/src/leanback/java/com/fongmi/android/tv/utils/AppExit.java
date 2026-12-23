package com.fongmi.android.tv.utils;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Process;
import android.os.SystemClock;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.service.DownloadService;
import com.fongmi.android.tv.service.PlaybackService;
import com.fongmi.android.tv.service.UpdateService;
import com.fongmi.android.tv.ui.dialog.ObsidianDialog;
import com.github.catvod.utils.Logger;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 统一的“退出应用”流程（首页与设置页共用）。
 *
 * 顺序：先关闭界面，再在后台线程备份与清理，最后结束进程。
 * 清理会进入原生库（迅雷 / P2P），可能阻塞，因此绝不能放在主线程或关闭界面之前；
 * 结束进程由独立线程按时限执行，不受清理卡住的影响。
 */
public final class AppExit {

    /** 留给系统关闭界面与停止服务的最短时间，过早结束进程可能导致界面被系统重新拉起 */
    private static final long MIN_WAIT_MS = 500;
    /** 备份与清理的最长时限，超时直接结束进程 */
    private static final long MAX_WAIT_MS = 2500;

    private static final AtomicBoolean exiting = new AtomicBoolean(false);

    private AppExit() {
    }

    public static boolean isExiting() {
        return exiting.get();
    }

    public static void confirm(Activity activity) {
        ObsidianDialog.show(
                activity,
                "退出看电影",
                "确定要退出应用并关闭后台服务吗？",
                null,
                "退出应用",
                () -> exit(activity),
                "取消",
                null,
                true
        );
    }

    private static void exit(Activity activity) {
        if (!exiting.compareAndSet(false, true)) return;
        startKiller();
        closeTasks(activity);
        stopServices();
    }

    private static void startKiller() {
        CountDownLatch done = new CountDownLatch(2);
        startThread("exit-cleanup", () -> cleanup(done));
        startThread("exit-killer", () -> {
            long start = SystemClock.elapsedRealtime();
            try {
                AppDatabase.backup(new Callback() {
                    @Override
                    public void success() {
                        done.countDown();
                    }

                    @Override
                    public void error() {
                        done.countDown();
                    }
                });
                done.await(MAX_WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (Throwable e) {
                Logger.e("AppExit", e);
            }
            SystemClock.sleep(Math.max(0, MIN_WAIT_MS - (SystemClock.elapsedRealtime() - start)));
            Process.killProcess(Process.myPid());
        });
    }

    private static void startThread(String name, Runnable runnable) {
        new Thread(runnable, name).start();
    }

    private static void cleanup(CountDownLatch done) {
        run(() -> Server.get().stop());
        run(() -> Source.get().exit());
        done.countDown();
    }

    private static void closeTasks(Activity activity) {
        run(activity::finishAffinity);
        // 从其他应用打开时可能存在多个任务栈，finishAffinity 只处理当前栈，残留的栈会被系统重新拉起
        run(() -> {
            ActivityManager manager = (ActivityManager) App.get().getSystemService(Context.ACTIVITY_SERVICE);
            for (ActivityManager.AppTask task : manager.getAppTasks()) run(task::finishAndRemoveTask);
        });
    }

    private static void stopServices() {
        run(PlaybackService::stop);
        // DownloadService 为 START_STICKY，不主动停止的话进程结束后会被系统重启
        run(() -> App.get().stopService(new Intent(App.get(), DownloadService.class)));
        run(() -> App.get().stopService(new Intent(App.get(), UpdateService.class)));
    }

    private static void run(Runnable runnable) {
        try {
            runnable.run();
        } catch (Throwable e) {
            Logger.e("AppExit", e);
        }
    }
}
