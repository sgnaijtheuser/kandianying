package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.bean.Class;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把站源返回的一长串分类整理成“大类 + 小类”。
 * 优先用站源提供的上下级关系；没有提供且分类很多时，再按名称归类（如 大陆综艺 -> 综艺）。
 */
public final class CategoryTree {

    /** 分类不多时原样平铺，不按名称归类 */
    private static final int FLAT_LIMIT = 14;

    private static final List<String> VARIETY = Arrays.asList("综艺", "综艺片", "综艺节目");
    private static final List<String> ANIME = Arrays.asList("动漫", "动漫片");
    private static final List<String> SERIES = Arrays.asList("电视剧", "连续剧", "剧集");
    private static final List<String> MOVIE = Arrays.asList("电影", "电影片");
    private static final List<String> SPORT = Arrays.asList("体育", "体育赛事", "体育赛事片");
    private static final List<String> SPORT_ITEMS = Arrays.asList("足球", "篮球", "网球", "斯诺克", "台球", "排球", "羽毛球", "乒乓球");

    private final List<Class> types = new ArrayList<>();
    private final List<Class> tops = new ArrayList<>();
    private final Map<String, List<Class>> children = new LinkedHashMap<>();
    private final Map<String, String> parents = new LinkedHashMap<>();

    public CategoryTree(List<Class> items) {
        Set<String> ids = new HashSet<>();
        for (Class item : items) {
            if (item != null && !item.getTypeName().isEmpty() && ids.add(item.getTypeId())) types.add(item);
        }
        for (Class item : types) {
            String pid = item.getTypePid();
            if (ids.contains(pid) && !pid.equals(item.getTypeId())) parents.put(item.getTypeId(), pid);
        }
        if (parents.isEmpty() && types.size() > FLAT_LIMIT) groupByName();
        for (Class item : types) {
            String top = getTop(item.getTypeId());
            if (top.equals(item.getTypeId())) tops.add(item);
            else children.computeIfAbsent(top, k -> new ArrayList<>()).add(item);
        }
    }

    private void groupByName() {
        Class variety = find(VARIETY), anime = find(ANIME), series = find(SERIES), movie = find(MOVIE), sport = find(SPORT);
        for (Class item : types) {
            Class parent = null;
            String name = item.getTypeName().trim();
            if (name.contains("综艺")) parent = variety;
            else if (name.contains("动漫") || name.contains("动画")) parent = anime;
            else if (name.contains("短剧")) continue;
            else if (name.endsWith("剧")) parent = series;
            else if (name.endsWith("片") && !name.contains("纪录") && !name.contains("记录") && !name.contains("体育")) parent = movie;
            else if (SPORT_ITEMS.contains(name)) parent = sport;
            if (parent != null && parent != item) parents.put(item.getTypeId(), parent.getTypeId());
        }
    }

    private Class find(List<String> names) {
        for (Class item : types) if (names.contains(item.getTypeName().trim())) return item;
        return null;
    }

    /** 所属大类；本身就是大类时返回自己 */
    public String getTop(String typeId) {
        String current = typeId;
        for (int i = 0; i < 5 && parents.containsKey(current); i++) current = parents.get(current);
        // 关系异常（互为上下级）时当作大类，保证每个分类都能显示
        return parents.containsKey(current) ? typeId : current;
    }

    public List<Class> getTops() {
        return tops;
    }

    public List<Class> getChildren(String typeId) {
        List<Class> items = children.get(typeId);
        return items == null ? Collections.emptyList() : items;
    }

    public Class get(String typeId) {
        for (Class item : types) if (item.getTypeId().equals(typeId)) return item;
        return null;
    }

    /** 小类的简称：综艺下的“大陆综艺”显示为“大陆” */
    public static String getShortName(Class parent, Class child) {
        String core = parent.getTypeName().trim();
        String name = child.getTypeName().trim();
        if (core.endsWith("片")) core = core.substring(0, core.length() - 1);
        return name.length() > core.length() && name.endsWith(core) ? name.substring(0, name.length() - core.length()) : name;
    }

    /** 没有推荐内容时依次尝试的分类：大类可能是空的，所以紧跟着试它的第一个小类 */
    public List<String> getTryOrder() {
        List<String> order = new ArrayList<>();
        for (Class top : tops) {
            order.add(top.getTypeId());
            List<Class> items = getChildren(top.getTypeId());
            if (!items.isEmpty()) order.add(items.get(0).getTypeId());
        }
        return order;
    }
}
