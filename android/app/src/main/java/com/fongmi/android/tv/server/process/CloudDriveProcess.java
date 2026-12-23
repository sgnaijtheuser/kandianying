package com.fongmi.android.tv.server.process;

import com.fongmi.android.tv.server.Nano;
import com.fongmi.android.tv.server.impl.Process;
import com.fongmi.android.tv.utils.CloudDriveManager;
import com.google.gson.Gson;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;

/**
 * 手机/电脑局域网扫码访问 http://<设备IP>:9978/cloud
 * 统一配置夸克、阿里云盘、UC、115、天翼、百度凭证，一次保存自动同步至全部兼容源。
 */
public class CloudDriveProcess implements Process {

    private static final Map<String, String> KEYS = new LinkedHashMap<>();

    static {
        KEYS.put("quark", CloudDriveManager.KEY_QUARK);
        KEYS.put("ali", CloudDriveManager.KEY_ALI);
        KEYS.put("uc", CloudDriveManager.KEY_UC);
        KEYS.put("p115", CloudDriveManager.KEY_115);
        KEYS.put("tianyi", CloudDriveManager.KEY_TIANYI);
        KEYS.put("baidu", CloudDriveManager.KEY_BAIDU);
    }

    @Override
    public boolean isRequest(NanoHTTPD.IHTTPSession session, String url) {
        return url.equals("/cloud") || url.equals("/cloud/save") || url.equals("/cloud/unbind") || url.equals("/cloud/status");
    }

    @Override
    public NanoHTTPD.Response doResponse(NanoHTTPD.IHTTPSession session, String url, Map<String, String> files) {
        if (url.equals("/cloud/status")) {
            // 只告知是否已绑定，绝不回传凭证内容
            Map<String, Boolean> status = new LinkedHashMap<>();
            for (Map.Entry<String, String> entry : CloudDriveManager.getAll().entrySet()) status.put(entry.getKey(), !entry.getValue().isEmpty());
            return NanoHTTPD.newFixedLengthResponse(
                    NanoHTTPD.Response.Status.OK,
                    "application/json; charset=utf-8",
                    new Gson().toJson(status));
        }
        if (url.equals("/cloud/save")) {
            Map<String, String> params = session.getParms();
            // 留空表示不修改，解绑走 /cloud/unbind
            for (Map.Entry<String, String> entry : KEYS.entrySet()) {
                String value = params.get(entry.getKey());
                if (value != null && !value.trim().isEmpty()) CloudDriveManager.set(entry.getValue(), value);
            }
            return bound();
        }
        if (url.equals("/cloud/unbind")) {
            String key = KEYS.get(session.getParms().get("key"));
            if (key != null) CloudDriveManager.set(key, "");
            return bound();
        }
        return NanoHTTPD.newFixedLengthResponse(
                NanoHTTPD.Response.Status.OK,
                "text/html; charset=utf-8",
                buildHtml());
    }

    private NanoHTTPD.Response bound() {
        Map<String, Object> res = new HashMap<>();
        res.put("ok", true);
        res.put("bound", CloudDriveManager.getBoundCount());
        return NanoHTTPD.newFixedLengthResponse(
                NanoHTTPD.Response.Status.OK,
                "application/json; charset=utf-8",
                new Gson().toJson(res));
    }

    private String field(String key, String label, String hint) {
        return "<label>" + label + "<span id='s_" + key + "'></span><a id='u_" + key + "' onclick=\"unbind('" + key + "')\">解绑</a></label>"
                + "<textarea id='" + key + "' placeholder='" + hint + "'></textarea>";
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
                + ".on{color:#34d399;margin-left:8px;}.off{color:#64748b;margin-left:8px;}a{color:#f87171;margin-left:12px;cursor:pointer;display:none;}"
                + "#msg{margin-top:12px;text-align:center;font-size:13px;color:#34d399;}"
                + "</style></head><body><div class='box'>"
                + "<h2>看电影 · 网盘统一凭证中心</h2>"
                + "<p>在这里一次填入你的网盘 Cookie / Token，系统仅保存在本设备本地（绝不上传云端），并自动同步分发给所有兼容的影视源（王二小、OK线路、饭太硬、潇洒、拾光等），切换数据源无需重复登录。已绑定的内容不会在这里显示，留空表示不修改。</p>"
                + field("quark", "夸克网盘 Cookie (最常用 4K 线路)", "粘贴夸克网盘 Cookie...")
                + field("ali", "阿里云盘 Refresh Token", "粘贴阿里云盘 32位 Refresh Token...")
                + field("uc", "UC 网盘 Cookie", "粘贴 UC 网盘 Cookie...")
                + field("p115", "115 网盘 Cookie", "粘贴 115 网盘 Cookie...")
                + field("tianyi", "天翼云盘 Cookie", "粘贴天翼云盘 Cookie...")
                + field("baidu", "百度网盘 Cookie", "粘贴百度网盘 Cookie...")
                + "<button onclick='save()'>保存并同步至全部片源</button>"
                + "<div id='msg'></div></div>"
                + "<script>"
                + "const ks=['quark','ali','uc','p115','tianyi','baidu'],$=i=>document.getElementById(i);"
                + "function show(d){ks.forEach(k=>{$('s_'+k).textContent=d[k]?'已绑定':'未绑定';$('s_'+k).className=d[k]?'on':'off';$('u_'+k).style.display=d[k]?'inline':'none';});}"
                + "function load(){return fetch('/cloud/status').then(r=>r.json()).then(show);}"
                + "function fail(){$('msg').textContent='操作失败，请确认设备已开机并在同一 Wi-Fi';}"
                + "function post(u,p){return fetch(u,{method:'POST',body:p}).then(r=>r.json());}"
                + "function save(){const p=new URLSearchParams();ks.forEach(k=>{const v=$(k).value.trim();if(v)p.append(k,v);});"
                + "if(!p.toString()){$('msg').textContent='没有填写新的凭证，未做修改';return;}"
                + "post('/cloud/save',p).then(d=>{ks.forEach(k=>$(k).value='');$('msg').textContent='已保存并同步（共绑定 '+d.bound+' 个网盘）';return load();}).catch(fail);}"
                + "function unbind(k){if(!confirm('确认解绑这个网盘？'))return;"
                + "post('/cloud/unbind',new URLSearchParams({key:k})).then(d=>{$('msg').textContent='已解绑（剩余 '+d.bound+' 个网盘）';return load();}).catch(fail);}"
                + "load().catch(fail);"
                + "</script></body></html>";
    }
}
