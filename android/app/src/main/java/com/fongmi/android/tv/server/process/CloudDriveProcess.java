package com.fongmi.android.tv.server.process;

import com.fongmi.android.tv.server.Nano;
import com.fongmi.android.tv.server.impl.Process;
import com.fongmi.android.tv.utils.CloudDriveManager;
import com.google.gson.Gson;

import java.util.HashMap;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;

/**
 * 手机/电脑局域网扫码访问 http://<设备IP>:9978/cloud
 * 统一配置夸克、阿里云盘、UC、115、天翼、百度凭证，一次保存自动同步至全部兼容源。
 */
public class CloudDriveProcess implements Process {

    @Override
    public boolean isRequest(NanoHTTPD.IHTTPSession session, String url) {
        return url.equals("/cloud") || url.equals("/cloud/save") || url.equals("/cloud/status");
    }

    @Override
    public NanoHTTPD.Response doResponse(NanoHTTPD.IHTTPSession session, String url, Map<String, String> files) {
        if (url.equals("/cloud/status")) {
            return NanoHTTPD.newFixedLengthResponse(
                    NanoHTTPD.Response.Status.OK,
                    "application/json; charset=utf-8",
                    new Gson().toJson(CloudDriveManager.getAll()));
        }
        if (url.equals("/cloud/save")) {
            Map<String, String> params = session.getParms();
            if (params.containsKey("quark")) CloudDriveManager.set(CloudDriveManager.KEY_QUARK, params.get("quark"));
            if (params.containsKey("ali")) CloudDriveManager.set(CloudDriveManager.KEY_ALI, params.get("ali"));
            if (params.containsKey("uc")) CloudDriveManager.set(CloudDriveManager.KEY_UC, params.get("uc"));
            if (params.containsKey("p115")) CloudDriveManager.set(CloudDriveManager.KEY_115, params.get("p115"));
            if (params.containsKey("tianyi")) CloudDriveManager.set(CloudDriveManager.KEY_TIANYI, params.get("tianyi"));
            if (params.containsKey("baidu")) CloudDriveManager.set(CloudDriveManager.KEY_BAIDU, params.get("baidu"));
            Map<String, Object> res = new HashMap<>();
            res.put("ok", true);
            res.put("bound", CloudDriveManager.getBoundCount());
            return NanoHTTPD.newFixedLengthResponse(
                    NanoHTTPD.Response.Status.OK,
                    "application/json; charset=utf-8",
                    new Gson().toJson(res));
        }
        return NanoHTTPD.newFixedLengthResponse(
                NanoHTTPD.Response.Status.OK,
                "text/html; charset=utf-8",
                buildHtml());
    }

    private String buildHtml() {
        return "<!DOCTYPE html><html lang='zh-CN'><head><meta charset='UTF-8'/>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1.0'/>"
                + "<title>看电影 · 网盘统一凭证中心</title>"
                + "<style>"
                + "body{margin:0;background:#0b0e16;color:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,sans-serif;padding:20px;}"
                + ".box{max-width:640px;margin:0 auto;background:#131a2a;border:1px solid #26324d;border-radius:16px;padding:20px;}"
                + "h2{margin:0 0 6px;font-size:20px;}p{color:#94a3b8;font-size:13px;line-height:1.6;margin:0 0 18px;}"
                + "label{display:block;font-size:13px;font-weight:600;margin:14px 0 6px;color:#cbd5e1;}"
                + "textarea{width:100%;box-sizing:border-box;min-height:58px;background:#0a0e18;border:1px solid #2b3854;border-radius:10px;color:#fff;padding:10px;font-size:12px;resize:vertical;}"
                + "button{margin-top:18px;width:100%;padding:12px;border:none;border-radius:999px;background:#fff;color:#0b0e16;font-weight:700;font-size:15px;cursor:pointer;}"
                + "#msg{margin-top:12px;text-align:center;font-size:13px;color:#34d399;}"
                + "</style></head><body><div class='box'>"
                + "<h2>看电影 · 网盘统一凭证中心</h2>"
                + "<p>在这里一次填入你的网盘 Cookie / Token，系统仅保存在本设备本地（绝不上传云端），并自动同步分发给所有兼容的影视源（王二小、OK线路、饭太硬、潇洒、拾光等），切换数据源无需重复登录。</p>"
                + "<label>夸克网盘 Cookie (最常用 4K 线路)</label><textarea id='quark' placeholder='粘贴夸克网盘 Cookie...'></textarea>"
                + "<label>阿里云盘 Refresh Token</label><textarea id='ali' placeholder='粘贴阿里云盘 32位 Refresh Token...'></textarea>"
                + "<label>UC 网盘 Cookie</label><textarea id='uc' placeholder='粘贴 UC 网盘 Cookie...'></textarea>"
                + "<label>115 网盘 Cookie</label><textarea id='p115' placeholder='粘贴 115 网盘 Cookie...'></textarea>"
                + "<label>天翼云盘 Cookie</label><textarea id='tianyi' placeholder='粘贴天翼云盘 Cookie...'></textarea>"
                + "<label>百度网盘 Cookie</label><textarea id='baidu' placeholder='粘贴百度网盘 Cookie...'></textarea>"
                + "<button onclick='save()'>保存并同步至全部片源</button>"
                + "<div id='msg'></div></div>"
                + "<script>"
                + "fetch('/cloud/status').then(r=>r.json()).then(d=>{['quark','ali','uc','p115','tianyi','baidu'].forEach(k=>{if(d[k])document.getElementById(k).value=d[k];});});"
                + "function save(){const p=new URLSearchParams();['quark','ali','uc','p115','tianyi','baidu'].forEach(k=>p.append(k,document.getElementById(k).value.trim()));"
                + "fetch('/cloud/save?'+p.toString()).then(r=>r.json()).then(d=>{document.getElementById('msg').textContent='已保存并同步到全部标准路径（已绑定 '+d.bound+' 个网盘）';});}"
                + "</script></body></html>";
    }
}
