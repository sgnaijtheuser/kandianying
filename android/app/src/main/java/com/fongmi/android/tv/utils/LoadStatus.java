package com.fongmi.android.tv.utils;

import android.os.SystemClock;
import android.text.TextUtils;

/**
 * 首页加载进度：记录“正在打开谁、做到哪一步、已经等了多久”，由彩虹猫下方的文字定时读取。
 * 步骤会在后台线程更新，这里只保存状态，不接触界面。
 */
public final class LoadStatus {

    private static volatile boolean active;
    private static volatile boolean node;
    private static volatile String name = "";
    private static volatile String step = "";
    private static volatile String note = "";
    private static volatile String title = "";
    private static volatile String hint = "";
    private static volatile long start;
    private static volatile long deadline;

    private LoadStatus() {
    }

    /** 开始打开一个数据源节点 */
    public static void beginNode(String nodeName, String firstStep) {
        begin(true, nodeName, firstStep, 0);
    }

    /** 开始打开一个站源或分类，超过 timeout 毫秒会自动放弃 */
    public static void beginSite(String siteName, String firstStep, long timeout) {
        begin(false, siteName, firstStep, timeout);
    }

    private static void begin(boolean isNode, String target, String firstStep, long timeout) {
        long now = SystemClock.elapsedRealtime();
        node = isNode;
        name = target == null ? "" : target;
        step = firstStep;
        note = "";
        start = now;
        deadline = timeout > 0 ? now + timeout : 0;
        active = true;
    }

    public static void step(String text) {
        if (active) step = text;
    }

    public static void name(String text) {
        if (active) name = text == null ? "" : text;
    }

    /** 附加说明，例如刚才为什么自动换了站源；下一次 begin 时清空 */
    public static void note(String text) {
        note = text == null ? "" : text;
    }

    public static void end() {
        active = false;
    }

    /** 加载已经结束但没有内容可看：说明原因和下一步操作 */
    public static void message(String text, String nextStep) {
        active = false;
        title = text;
        hint = nextStep;
    }

    public static boolean isActive() {
        return active;
    }

    public static String getTitle() {
        if (!active) return title;
        return TextUtils.isEmpty(name) ? step : "「" + name + "」" + step;
    }

    public static String getHint() {
        if (!active) return hint;
        String text = getWaitHint();
        return TextUtils.isEmpty(note) ? text : note + "\n" + text;
    }

    private static String getWaitHint() {
        long now = SystemClock.elapsedRealtime();
        long waited = (now - start) / 1000;
        if (waited < 3) return "请稍等";
        String prefix = "已等 " + waited + " 秒，";
        if (waited < 8) return prefix + "一般 10 秒内能打开";
        if (waited < 15) return prefix + "比平时慢，可以再等一会儿";
        if (node) return prefix + "这个节点很慢，不想等可以按菜单键换一个";
        long left = deadline == 0 ? 0 : (deadline - now) / 1000;
        if (left <= 0) return prefix + "很可能打不开，可以按菜单键换一个站源";
        return prefix + "很可能打不开，最多再等 " + left + " 秒；也可以按菜单键换一个";
    }
}
