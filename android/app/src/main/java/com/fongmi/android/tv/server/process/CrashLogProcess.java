package com.fongmi.android.tv.server.process;

import android.text.TextUtils;

import com.fongmi.android.tv.server.impl.Process;
import com.fongmi.android.tv.utils.CrashLogManager;

import java.util.Map;

import fi.iki.elonen.NanoHTTPD;

/**
 * Exposes persisted crash logs over LAN at http://<device-ip>:9978/crash
 * so the user can grab exact stack traces from phone/PC browser in 1 second.
 */
public class CrashLogProcess implements Process {

    @Override
    public boolean isRequest(NanoHTTPD.IHTTPSession session, String path) {
        return "/crash".equals(path) || path.startsWith("/crash/");
    }

    @Override
    public NanoHTTPD.Response doResponse(NanoHTTPD.IHTTPSession session, String path, Map<String, String> files) {
        if ("/crash/raw".equals(path)) {
            String logs = CrashLogManager.getAllLogs();
            if (TextUtils.isEmpty(logs)) logs = "No crash logs recorded.";
            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/plain; charset=utf-8", logs);
        }
        if ("/crash/clear".equals(path)) {
            CrashLogManager.clear();
            return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/plain; charset=utf-8", "CLEARED");
        }
        String logs = CrashLogManager.getAllLogs();
        int count = CrashLogManager.getCrashCount();
        String safeLogs = escapeHtml(TextUtils.isEmpty(logs) ? "暂无闪退日志（应用尚未捕获到崩溃记录）。" : logs);
        String html = "<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'/>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'/>"
                + "<title>看电影 · 崩溃诊断日志</title>"
                + "<style>"
                + "body{margin:0;padding:24px;background:#09090B;color:#F4F4F2;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;}"
                + ".wrap{max-width:960px;margin:0 auto;}"
                + "h1{font-size:20px;margin:0 0 8px;}p{color:#A1A1AA;font-size:14px;margin:0 0 16px;}"
                + ".bar{display:flex;gap:10px;margin-bottom:16px;flex-wrap:wrap;}"
                + "button{padding:10px 18px;border-radius:10px;border:none;font-size:14px;font-weight:600;cursor:pointer;}"
                + ".pri{background:#F4F4F2;color:#09090B;}.sec{background:#1C1C20;color:#F4F4F2;}"
                + "pre{background:#111113;border:1px solid rgba(255,255,255,.1);border-radius:12px;padding:16px;overflow:auto;font-size:12px;line-height:1.55;color:#D4D4D8;white-space:pre-wrap;word-break:break-word;}"
                + "</style></head><body><div class='wrap'>"
                + "<h1>看电影 · 崩溃诊断日志</h1>"
                + "<p>当前共记录 <b>" + count + "</b> 次闪退（最新记录在最上方）。点「复制全部日志」发给开发者即可精准定位修复。</p>"
                + "<div class='bar'>"
                + "<button class='pri' onclick='copyLogs()'>复制全部日志</button>"
                + "<button class='sec' onclick='location.href=\"/crash/raw\"'>下载纯文本</button>"
                + "<button class='sec' onclick='clearLogs()'>清空日志</button>"
                + "</div>"
                + "<pre id='logbox'>" + safeLogs + "</pre>"
                + "<script>"
                + "function copyLogs(){const t=document.getElementById('logbox').innerText;if(navigator.clipboard){navigator.clipboard.writeText(t).then(()=>alert('已复制到剪贴板！'));}else{const a=document.createElement('textarea');a.value=t;document.body.appendChild(a);a.select();document.execCommand('copy');a.remove();alert('已复制到剪贴板！');}}"
                + "function clearLogs(){if(confirm('确认清空全部崩溃日志？')){fetch('/crash/clear').then(()=>location.reload());}}"
                + "</script></div></body></html>";
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8", html);
    }

    private String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
