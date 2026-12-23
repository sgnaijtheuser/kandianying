package com.fongmi.android.tv.utils;

import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.github.catvod.net.OkHttp;
import com.github.catvod.utils.Prefers;
import com.github.catvod.utils.Util;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Automatic & manual LAN diagnostic log uploader (Scheme A).
 * Records startup timing breadcrumbs and sends startup diagnostics + persisted crash logs
 * directly to the user's Windows PC local-hub (POST http://<pc-ip>:8787/api/logs -> kandianying/logs/).
 */
public final class DiagLogUploader {

    public static final String PREF_AUTO_SEND = "kdy_auto_send_log";
    public static final String PREF_SERVER_URL = "kdy_log_server_url";
    private static final String PREF_SENT_CRASH = "kdy_sent_crash_signature";
    public static final String DEFAULT_SERVER_URL = "http://192.168.1.14:8787";

    private static final long START_ELAPSED_MS = SystemClock.elapsedRealtime();
    private static final List<String> BREADCRUMBS = new ArrayList<>();
    private static final int MAX_BREADCRUMBS = 80;
    private static volatile boolean sSentStartupCrash = false;

    public interface UploadCallback {
        void onResult(boolean ok, String message);
    }

    private DiagLogUploader() {
    }

    public static boolean isAutoSendEnabled() {
        return Prefers.getBoolean(PREF_AUTO_SEND, true);
    }

    public static void setAutoSendEnabled(boolean enabled) {
        Prefers.put(PREF_AUTO_SEND, enabled);
    }

    public static String getServerUrl() {
        String url = Prefers.getString(PREF_SERVER_URL, DEFAULT_SERVER_URL);
        if (TextUtils.isEmpty(url)) return DEFAULT_SERVER_URL;
        url = url.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://" + url;
        }
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }

    public static void setServerUrl(String url) {
        if (TextUtils.isEmpty(url)) {
            Prefers.put(PREF_SERVER_URL, DEFAULT_SERVER_URL);
        } else {
            Prefers.put(PREF_SERVER_URL, url.trim());
        }
    }

    public static synchronized void trace(String event) {
        long elapsed = SystemClock.elapsedRealtime() - START_ELAPSED_MS;
        String line = String.format(Locale.US, "+%5dms  %s", elapsed, event);
        BREADCRUMBS.add(line);
        if (BREADCRUMBS.size() > MAX_BREADCRUMBS) {
            BREADCRUMBS.remove(0);
        }
    }

    public static long elapsedSinceLaunchMs() {
        return SystemClock.elapsedRealtime() - START_ELAPSED_MS;
    }

    public static void uploadPendingCrashIfAny() {
        if (sSentStartupCrash || !isAutoSendEnabled()) return;
        if (CrashLogManager.getCrashCount() <= 0) return;
        sSentStartupCrash = true;
        // 同一批崩溃记录只上传一次，发送成功后才记下，失败则下次启动重试
        String signature = Util.md5(CrashLogManager.getAllLogs());
        if (signature.equals(Prefers.getString(PREF_SENT_CRASH, ""))) return;
        uploadAsync("crash_report", false, (ok, msg) -> {
            if (ok) Prefers.put(PREF_SENT_CRASH, signature);
        });
    }

    public static void uploadIfSlow(long elapsedMs, String detail) {
        if (!isAutoSendEnabled()) return;
        trace("SLOW_INIT_TRIGGER (" + elapsedMs + "ms): " + detail);
        uploadAsync("slow_init", false, null);
    }

    public static void uploadAsync(String reason, boolean manual, UploadCallback callback) {
        if (!manual && !isAutoSendEnabled()) {
            if (callback != null) App.post(() -> callback.onResult(false, "自动发送日志已关闭"));
            return;
        }
        final String endpoint = getServerUrl() + "/api/logs";
        final String payload = buildReport(reason);
        App.execute(() -> {
            try {
                OkHttpClient client = OkHttp.client(4_000);
                RequestBody body = RequestBody.create(payload, MediaType.parse("text/plain; charset=utf-8"));
                Request req = new Request.Builder()
                        .url(endpoint)
                        .header("X-Log-Reason", TextUtils.isEmpty(reason) ? "diag" : reason)
                        .post(body)
                        .build();
                try (Response res = client.newCall(req).execute()) {
                    boolean ok = res.isSuccessful();
                    String msg = ok
                            ? "诊断日志已发送到电脑 (" + getServerUrl() + ")"
                            : "发送失败 (HTTP " + res.code() + ")";
                    if (callback != null) App.post(() -> callback.onResult(ok, msg));
                }
            } catch (Throwable e) {
                String msg = "无法连接电脑日志服务 (" + getServerUrl() + ")：" + e.getMessage();
                if (callback != null) App.post(() -> callback.onResult(false, msg));
            }
        });
    }

    public static synchronized String buildReport(String reason) {
        StringBuilder sb = new StringBuilder();
        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        sb.append("=== KanDianYing Diagnostic Report ===\n");
        sb.append("Timestamp: ").append(ts).append("\n");
        sb.append("Reason: ").append(reason).append("\n");
        sb.append("Version: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
        sb.append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append(" / Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        try {
            sb.append("Active Node: ").append(VodConfig.getDesc()).append(" | ").append(VodConfig.getUrl()).append("\n");
            if (VodConfig.get().getHome() != null) {
                sb.append("Active Site: ").append(VodConfig.get().getHome().getName())
                        .append(" (key=").append(VodConfig.get().getHome().getKey()).append(")\n");
            }
            sb.append("Total Sites In Node: ").append(VodConfig.get().getSites() != null ? VodConfig.get().getSites().size() : 0).append("\n");
        } catch (Throwable ignored) {
        }
        sb.append("\n--- Startup & Runtime Timeline ---\n");
        for (String b : BREADCRUMBS) {
            sb.append(b).append("\n");
        }
        String crashes = CrashLogManager.getAllLogs();
        sb.append("\n--- Persisted Crash Logs (").append(CrashLogManager.getCrashCount()).append(") ---\n");
        sb.append(TextUtils.isEmpty(crashes) ? "(None)\n" : crashes);
        return sb.toString();
    }
}
