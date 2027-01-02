package com.fongmi.android.tv.utils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 筛选条件的中文名称。部分站源直接把接口代号（class、area、by…）当名称返回，这里换成中文；
 * 站源自己给了中文的一律原样使用，认不出的英文（NBA、Netflix…）也保持原样。
 */
public class FilterText {

    public static final String ALL = "全部";

    private static final Map<String, String> TITLES = new HashMap<>();
    private static final Map<String, String> SORTS = new HashMap<>();

    static {
        put(TITLES, "类型", "class", "classes", "type", "types", "genre", "genres", "category", "categories", "cate", "cateid", "cid", "tid", "typeid", "style", "plot", "subtype");
        put(TITLES, "标签", "tag", "tags", "label", "labels", "keyword");
        put(TITLES, "地区", "area", "areas", "region", "country", "zone", "district", "mainarea");
        put(TITLES, "年份", "year", "years", "date", "time");
        put(TITLES, "语言", "lang", "language", "languages");
        put(TITLES, "排序", "by", "sort", "sorts", "sortby", "order", "orderby", "sorttype", "rank");
        put(TITLES, "字母", "letter", "letters", "initial");
        put(TITLES, "演员", "star", "stars", "actor", "actors");
        put(TITLES, "导演", "director", "directors");
        put(TITLES, "状态", "state", "status", "isend", "completed", "finish", "serial");
        put(TITLES, "版本", "version", "versions");
        put(TITLES, "清晰度", "quality", "resolution", "definition");
        put(TITLES, "时长", "duration");
        put(TITLES, "评分", "score", "rating");
        put(TITLES, "平台", "platform", "channel", "tv");
        put(TITLES, "付费", "pay", "paytype", "fee", "vip", "ispurchase", "chargeinfo");
        put(TITLES, "出品", "company", "producer");
        put(TITLES, "来源", "source", "from");

        put(SORTS, "最新", "time", "new", "newest", "latest", "date", "addtime", "update", "updatetime", "pubdate");
        put(SORTS, "最热", "hits", "hit", "hot", "popular", "popularity", "view", "views", "play");
        put(SORTS, "日人气", "hitsday");
        put(SORTS, "周人气", "hitsweek");
        put(SORTS, "月人气", "hitsmonth");
        put(SORTS, "评分", "score", "rating", "rate", "douban", "doubanscore");
        put(SORTS, "点赞", "up", "like", "likes");
        put(SORTS, "年份", "year");
        put(SORTS, "推荐", "recommend", "level");
        put(SORTS, "默认", "default", "id");
    }

    private static void put(Map<String, String> map, String text, String... codes) {
        for (String code : codes) map.put(code, text);
    }

    /** 条件名称：优先站源给的中文，其次按名称、代号对照，认不出时显示站源原文 */
    public static String title(String key, String name) {
        String raw = name == null ? "" : name.trim();
        if (hasChinese(raw)) return raw;
        String text = TITLES.get(normalize(raw));
        if (text == null) text = TITLES.get(normalize(key));
        if (text != null) return text;
        if (!raw.isEmpty()) return raw;
        return hasChinese(key) ? key.trim() : "其他";
    }

    /** 选项名称：只翻译“全部”和排序代号，片名、平台等英文不动 */
    public static String option(String title, String name, String value) {
        String raw = name == null ? "" : name.trim();
        if (raw.isEmpty()) raw = value == null ? "" : value.trim();
        if (raw.isEmpty() || raw.equalsIgnoreCase("all")) return ALL;
        if (!"排序".equals(title)) return raw;
        String text = SORTS.get(normalize(raw));
        return text == null ? raw : text;
    }

    public static boolean isAll(String text) {
        String raw = text == null ? "" : text.trim();
        return raw.isEmpty() || raw.equals(ALL) || raw.equals("不限") || raw.equalsIgnoreCase("all");
    }

    /**
     * 部分站源把整串选项（"2026,2025,2024"）塞进一个选项里，拆成 {名称, 值}；不是这种情况返回 null。
     * 名称是一个词、值才带逗号的（近三年 = 2026,2025,2024）是站源有意为之，不拆。
     */
    public static List<String[]> split(String name, String value) {
        String[] names = parts(name);
        if (names.length < 2) return null;
        String[] values = value == null || value.trim().isEmpty() ? names : parts(value);
        if (values.length != names.length) return null;
        List<String[]> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < names.length; i++) {
            String n = names[i].trim();
            String v = values[i].trim();
            if (n.isEmpty()) continue;
            if (isAll(n)) v = "";
            if (seen.add(n)) items.add(new String[]{n, v});
        }
        return items;
    }

    private static String[] parts(String text) {
        return text == null ? new String[0] : text.trim().split("[,，、|;；]");
    }

    private static String normalize(String text) {
        if (text == null) return "";
        String code = text.trim().toLowerCase(Locale.ROOT);
        if (code.startsWith("extend_")) code = code.substring(7);
        if (code.startsWith("vod_")) code = code.substring(4);
        return code.replaceAll("[\\s_\\-]+", "");
    }

    private static boolean hasChinese(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) >= 0x4E00 && text.charAt(i) <= 0x9FFF) return true;
        return false;
    }
}
