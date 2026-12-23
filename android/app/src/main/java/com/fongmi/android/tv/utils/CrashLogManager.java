package com.fongmi.android.tv.utils;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.api.config.VodConfig;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Persistent crash capture & diagnostics helper.
 * Saves full Java stack traces + device/source context to app-private filesDir so
 * they can be viewed inside Settings or fetched from LAN browser at http://<IP>:9978/crash.
 */
public final class CrashLogManager {

    private static final String LOG_FILE = "kdy_crash_logs.txt";
    private static final String CRASH_PREFIX = "Tag: UncaughtException [";
    private static final int MAX_LOG_BYTES = 180 * 1024;
    private static volatile boolean sInstalled = false;

    private CrashLogManager() {
    }

    public static void install(Context context) {
        if (sInstalled) return;
        sInstalled = true;
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                recordException(context, thread != null ? thread.getName() : "unknown", throwable);
            } catch (Throwable ignored) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable);
            }
        });
    }

    public static void recordException(Context context, String threadName, Throwable throwable) {
        record(context, "UncaughtException [" + threadName + "]", throwable);
    }

    /** 已捕获、未导致闪退的错误：保留在日志里便于排查，但不计入闪退次数 */
    public static void recordHandled(Context context, String source, Throwable throwable) {
        record(context, "HandledError [" + source + "]", throwable);
    }

    private static void record(Context context, String tag, Throwable throwable) {
        if (throwable == null) return;
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        throwable.printStackTrace(pw);
        pw.flush();
        appendEntry(context, tag, sw.toString());
    }

    public static void recordRaw(Context context, String tag, String details) {
        if (TextUtils.isEmpty(details)) return;
        appendEntry(context, tag, details);
    }

    private static synchronized void appendEntry(Context context, String tag, String stackTrace) {
        try {
            File file = getLogFile(context);
            if (file == null) return;
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            String node = "";
            String site = "";
            try {
                node = VodConfig.getDesc();
                if (VodConfig.get().getHome() != null) site = VodConfig.get().getHome().getName();
            } catch (Throwable ignored) {
            }

            StringBuilder entry = new StringBuilder();
            entry.append("========================================\n");
            entry.append("Time: ").append(ts).append("\n");
            entry.append("Tag: ").append(tag).append("\n");
            entry.append("Version: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
            entry.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                    .append(" / Android ").append(Build.VERSION.RELEASE)
                    .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
            entry.append("ABI: ").append(Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "unknown").append("\n");
            if (!TextUtils.isEmpty(node)) entry.append("Node: ").append(node).append("\n");
            if (!TextUtils.isEmpty(site)) entry.append("Site: ").append(site).append("\n");
            entry.append("----------------------------------------\n");
            entry.append(stackTrace).append("\n\n");

            String existing = readInternal(file);
            String combined = entry.toString() + existing;
            if (combined.length() > MAX_LOG_BYTES) {
                combined = combined.substring(0, MAX_LOG_BYTES);
            }
            try (FileOutputStream fos = new FileOutputStream(file, false)) {
                fos.write(combined.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
        } catch (Throwable ignored) {
        }
    }

    public static synchronized String getAllLogs() {
        File file = getLogFile(App.get());
        if (file == null || !file.exists()) return "";
        return readInternal(file);
    }

    public static synchronized int getCrashCount() {
        String logs = getAllLogs();
        if (TextUtils.isEmpty(logs)) return 0;
        int count = 0;
        // 只统计真正的闪退：已捕获的加载错误（含旧版本记录）和 CrashActivity 的重复记录不算
        for (String line : logs.split("\n")) {
            if (!line.startsWith(CRASH_PREFIX)) continue;
            if (line.contains("[SiteViewModel]") || line.contains("[VideoActivity.setPlayer]")) continue;
            count++;
        }
        return count;
    }

    public static synchronized String getLatestPreview(int maxChars) {
        String logs = getAllLogs();
        if (TextUtils.isEmpty(logs)) return "暂无闪退记录，应用运行正常。";
        if (logs.length() <= maxChars) return logs;
        return logs.substring(0, maxChars) + "\n...（完整日志请在浏览器打开上方地址查看）";
    }

    public static synchronized void clear() {
        try {
            File file = getLogFile(App.get());
            if (file != null && file.exists()) file.delete();
        } catch (Throwable ignored) {
        }
    }

    private static File getLogFile(Context context) {
        Context ctx = context != null ? context : App.get();
        if (ctx == null) return null;
        File dir = new File(ctx.getFilesDir(), "diagnostics");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, LOG_FILE);
    }

    private static String readInternal(File file) {
        if (file == null || !file.exists()) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Throwable ignored) {
        }
        return sb.toString();
    }
}
