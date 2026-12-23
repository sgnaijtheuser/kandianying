package com.fongmi.android.tv.utils;

import android.text.TextUtils;

import com.github.catvod.utils.Path;
import com.github.catvod.utils.Prefers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 统一网盘凭证共享中心（一次绑定，全源自动透传）。
 *
 * 1. 所有凭证仅保存在本机 Prefers 与 /sdcard/TV/，绝不上传云端。
 * 2. 保存时自动写入主流 TVBox/FongMi 源约定的标准文件名（quark_cookie.txt、token.txt、uc_cookie.txt 等）。
 * 3. 在 9978 /cache 与 /file 接口自动拦截响应，当任意新源请求网盘凭证时自动把已存凭证传过去。
 * 4. 在任意源里扫码登录写入 /cache 时，自动捕获并同步给其他所有源共享。
 */
public class CloudDriveManager {

    public static final String KEY_QUARK = "kdy_cloud_quark";
    public static final String KEY_ALI = "kdy_cloud_ali";
    public static final String KEY_UC = "kdy_cloud_uc";
    public static final String KEY_115 = "kdy_cloud_115";
    public static final String KEY_TIANYI = "kdy_cloud_tianyi";
    public static final String KEY_BAIDU = "kdy_cloud_baidu";

    // 限定为独立的词，避免 validate、quality 或一串数字被误认成网盘凭证
    private static final Pattern ALI_PATTERN = Pattern.compile("(^|[^a-z])ali([^a-z]|$)|ali(yun|pan|drive|token|cookie|refresh)");
    private static final Pattern P115_PATTERN = Pattern.compile("(^|[^0-9])115([^0-9]|$)");

    private static final String[] QUARK_FILES = {"quark_cookie.txt", "quark.txt", "quark_token.txt"};
    private static final String[] ALI_FILES = {"token.txt", "alitoken.txt", "ali_token.txt", "aliyun_token.txt"};
    private static final String[] UC_FILES = {"uc_cookie.txt", "uc.txt", "uc_token.txt"};
    private static final String[] P115_FILES = {"115_cookie.txt", "115.txt"};
    private static final String[] TIANYI_FILES = {"cloud_cookie.txt", "tianyi.txt", "tianyi_cookie.txt"};
    private static final String[] BAIDU_FILES = {"baidu_cookie.txt", "baidu.txt"};

    public static String get(String key) {
        return Prefers.getString(key, "").trim();
    }

    public static void set(String key, String value) {
        String v = value == null ? "" : value.trim();
        String old = get(key);
        Prefers.put(key, v);
        if (v.isEmpty()) removeKeyFiles(key, old);
        syncKeyToFiles(key, v);
    }

    public static Map<String, String> getAll() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("quark", get(KEY_QUARK));
        map.put("ali", get(KEY_ALI));
        map.put("uc", get(KEY_UC));
        map.put("p115", get(KEY_115));
        map.put("tianyi", get(KEY_TIANYI));
        map.put("baidu", get(KEY_BAIDU));
        return map;
    }

    public static int getBoundCount() {
        int c = 0;
        for (String v : getAll().values()) if (!TextUtils.isEmpty(v)) c++;
        return c;
    }

    public static void syncAllToFiles() {
        syncKeyToFiles(KEY_QUARK, get(KEY_QUARK));
        syncKeyToFiles(KEY_ALI, get(KEY_ALI));
        syncKeyToFiles(KEY_UC, get(KEY_UC));
        syncKeyToFiles(KEY_115, get(KEY_115));
        syncKeyToFiles(KEY_TIANYI, get(KEY_TIANYI));
        syncKeyToFiles(KEY_BAIDU, get(KEY_BAIDU));
    }

    private static void syncKeyToFiles(String key, String value) {
        if (TextUtils.isEmpty(value)) return;
        String[] names = filesForKey(key);
        if (names == null) return;
        try {
            File tvDir = Path.tv();
            for (String fn : names) {
                Path.write(new File(tvDir, fn), value.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
        }
    }

    /** 解绑时删除之前同步出去的凭证文件；内容不一致的是片源自己写入的，保留 */
    private static void removeKeyFiles(String key, String old) {
        String[] names = filesForKey(key);
        if (names == null || TextUtils.isEmpty(old)) return;
        for (String fn : names) {
            File file = new File(Path.tv(), fn);
            if (file.isFile() && old.equals(Path.read(file).trim())) file.delete();
        }
    }

    private static String[] filesForKey(String key) {
        switch (key) {
            case KEY_QUARK: return QUARK_FILES;
            case KEY_ALI: return ALI_FILES;
            case KEY_UC: return UC_FILES;
            case KEY_115: return P115_FILES;
            case KEY_TIANYI: return TIANYI_FILES;
            case KEY_BAIDU: return BAIDU_FILES;
            default: return null;
        }
    }

    /** When any spider requests /cache?do=get&key=..., automatically supply unified credential if matched. */
    public static String resolveForCacheKey(String rawKey) {
        String prefKey = matchPrefKey(rawKey);
        return prefKey != null ? get(prefKey) : "";
    }

    /** When any spider saves a token via /cache?do=set, auto-capture & broadcast to all other sources! */
    public static void captureFromCacheSet(String rawKey, String value) {
        if (TextUtils.isEmpty(value) || value.trim().length() < 8) return;
        String prefKey = matchPrefKey(rawKey);
        if (prefKey != null) {
            set(prefKey, value.trim());
        }
    }

    /** When any spider requests /file/... for a known token filename that doesn't exist on disk, supply it! */
    public static String resolveForLocalPath(String path) {
        if (TextUtils.isEmpty(path)) return "";
        String lower = path.toLowerCase();
        if (!lower.endsWith(".txt")) return "";
        String fileName = lower.contains("/") ? lower.substring(lower.lastIndexOf('/') + 1) : lower;
        if (matchesAny(fileName, QUARK_FILES)) return get(KEY_QUARK);
        if (matchesAny(fileName, ALI_FILES)) return get(KEY_ALI);
        if (matchesAny(fileName, UC_FILES)) return get(KEY_UC);
        if (matchesAny(fileName, P115_FILES)) return get(KEY_115);
        if (matchesAny(fileName, TIANYI_FILES)) return get(KEY_TIANYI);
        if (matchesAny(fileName, BAIDU_FILES)) return get(KEY_BAIDU);
        return "";
    }

    private static boolean matchesAny(String target, String[] candidates) {
        for (String c : candidates) if (c.equals(target)) return true;
        return false;
    }

    private static String matchPrefKey(String rawKey) {
        if (TextUtils.isEmpty(rawKey)) return null;
        String k = rawKey.toLowerCase();
        if (k.contains("quark") || k.contains("夸克")) return KEY_QUARK;
        if (ALI_PATTERN.matcher(k).find() || k.equals("token") || k.contains("阿里")) return KEY_ALI;
        if (k.contains("uc_cookie") || k.equals("uc") || k.contains("uc_token")) return KEY_UC;
        if (P115_PATTERN.matcher(k).find()) return KEY_115;
        if (k.contains("tianyi") || k.contains("cloud189") || k.contains("天翼")) return KEY_TIANYI;
        if (k.contains("baidu") || k.contains("百度")) return KEY_BAIDU;
        return null;
    }
}
