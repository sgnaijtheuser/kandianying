package com.fongmi.android.tv.utils;

import android.text.Html;
import android.text.TextUtils;

import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.github.catvod.utils.Prefers;
import com.github.catvod.utils.Util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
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
        if ("null".equalsIgnoreCase(s) || "暂无".equals(s) || "暂无评分".equals(s) || "无评分".equals(s)) return "";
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

    public static boolean isMagnetSite(Site site) {
        if (site == null) return false;
        String name = site.getName() == null ? "" : site.getName().toLowerCase();
        String api = site.getApi() == null ? "" : site.getApi().toLowerCase();
        return name.contains("磁力") || name.contains("magnet") || api.contains("xb6v") || api.contains("magnet");
    }

    public static boolean isAdVod(Vod v) {
        if (v == null) return true;
        String name = v.getVodName() == null ? "" : v.getVodName();
        String remarks = v.getVodRemarks() == null ? "" : v.getVodRemarks();
        String combined = name + " " + remarks;
        return combined.contains("公众号")
                || combined.contains("防失联")
                || combined.contains("扫码关注")
                || combined.contains("免费分享")
                || combined.contains("切勿上当")
                || combined.contains("请勿付费")
                || combined.contains("受骗购买");
    }

    private static String deadKey(String nodeUrl) {
        return "kdy_dead_sites_" + Util.md5(nodeUrl == null ? "" : nodeUrl);
    }

    public static void markSiteEmpty(String nodeUrl, String siteKey) {
        if (TextUtils.isEmpty(nodeUrl) || TextUtils.isEmpty(siteKey)) return;
        String pref = deadKey(nodeUrl);
        Set<String> set = new HashSet<>();
        String cur = Prefers.getString(pref, "");
        if (!cur.isEmpty()) set.addAll(Arrays.asList(cur.split(",")));
        set.add(siteKey);
        Prefers.put(pref, TextUtils.join(",", set));
    }

    public static boolean isSiteMarkedEmpty(String nodeUrl, String siteKey) {
        if (TextUtils.isEmpty(nodeUrl) || TextUtils.isEmpty(siteKey)) return false;
        String cur = Prefers.getString(deadKey(nodeUrl), "");
        if (cur.isEmpty()) return false;
        for (String s : cur.split(",")) if (siteKey.equals(s)) return true;
        return false;
    }

    public static void clearDeadSites(String nodeUrl) {
        if (TextUtils.isEmpty(nodeUrl)) return;
        Prefers.put(deadKey(nodeUrl), "");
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
        text = text.replaceAll("\\s{2,}", " ").trim();
        // Strip scraped trailing "收起" / "展开" / "...收起" UI artifacts from sites
        text = text.replaceAll("[…\\.\\s]*(?:收起|展开|详情|全部)\\s*$", "").trim();
        return text;
    }
}
