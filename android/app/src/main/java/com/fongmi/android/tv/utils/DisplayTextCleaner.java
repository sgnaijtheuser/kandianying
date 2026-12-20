package com.fongmi.android.tv.utils;

import android.text.Html;
import android.text.TextUtils;

import com.fongmi.android.tv.bean.Site;

import java.util.regex.Pattern;

/**
 * UI 展示层文本清洗工具（不破坏底层站源 Key / URL）。
 * 1. 剥离第三方站源名中杂乱的 Emoji 和框线符号（如 🐮【免费分享】🐮 -> 免费分享）
 * 2. 识别公告/更新日期/配置类假站点，避免污染观影列表
 * 3. 过滤 "评分: 0" 等无意义零分角标
 * 4. 拦截第三方源弹出的广告/防骗 Toast
 */
public class DisplayTextCleaner {

    // Strip supplementary-plane emojis, dingbats, variation selectors, and decorative pipes
    private static final Pattern EMOJI_PATTERN = Pattern.compile(
            "[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{FE00}-\\x{FE0F}\\x{200D}]+");
    private static final Pattern SEPARATOR_PATTERN = Pattern.compile("[丨┃|｜]+");
    private static final Pattern ZERO_RATING_PATTERN = Pattern.compile(
            "^(?:评分\\s*[:：]?\\s*)?0(?:\\.0+)?\\s*分?$");

    public static String cleanName(String raw) {
        if (TextUtils.isEmpty(raw)) return "";
        String s = EMOJI_PATTERN.matcher(raw).replaceAll("");
        s = s.replace("【", " ").replace("】", " ");
        s = SEPARATOR_PATTERN.matcher(s).replaceAll(" · ");
        s = s.replaceAll("\\s{2,}", " ").trim();
        // Trim leading/trailing stray dots
        while (s.startsWith("·") || s.startsWith("-")) s = s.substring(1).trim();
        while (s.endsWith("·") || s.endsWith("-")) s = s.substring(0, s.length() - 1).trim();
        return s.isEmpty() ? raw.trim() : s;
    }

    public static String cleanRemarks(String raw) {
        if (TextUtils.isEmpty(raw)) return "";
        String s = raw.trim();
        if (ZERO_RATING_PATTERN.matcher(s).matches()) return "";
        if ("null".equalsIgnoreCase(s) || "暂无".equals(s)) return "";
        return s;
    }

    public static boolean isJunkSite(Site site) {
        if (site == null || TextUtils.isEmpty(site.getKey())) return true;
        String api = site.getApi() == null ? "" : site.getApi();
        if (api.contains("LocalFile") || api.contains("KungFu404") || api.contains("Market") || api.contains("Push")) {
            return true;
        }
        String name = site.getName() == null ? "" : site.getName();
        return name.contains("更新日期")
                || name.contains("配置")
                || name.contains("切勿上当")
                || name.contains("免费分享") && name.contains("公告")
                || name.contains("公众号") && !name.contains("豆瓣")
                || name.contains("设置Token")
                || name.contains("商店");
    }

    public static boolean isAdToast(String msg) {
        if (TextUtils.isEmpty(msg)) return true;
        return msg.contains("免费分享")
                || msg.contains("接口免费")
                || msg.contains("请勿受骗")
                || msg.contains("切勿上当")
                || msg.contains("谨防上当")
                || msg.contains("请勿付费")
                || msg.contains("倒卖")
                || msg.contains("公众号");
    }

    public static String cleanHtml(String raw) {
        if (TextUtils.isEmpty(raw)) return "";
        String text = Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString();
        return text.replaceAll("\\s{2,}", " ").trim();
    }
}
