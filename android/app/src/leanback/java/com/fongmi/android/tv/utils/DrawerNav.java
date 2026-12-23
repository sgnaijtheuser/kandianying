package com.fongmi.android.tv.utils;

import android.view.FocusFinder;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 双标签抽屉的统一遥控器导航（首页左抽屉、播放页右抽屉共用）：
 * 上下选择，左右直接切换标签；焦点始终留在抽屉内，列表刷新后回到原来的位置。
 */
public final class DrawerNav {

    private final ViewGroup panel;
    private final View leftTab;
    private final View rightTab;
    private final ViewGroup list;
    private final BooleanSupplier rightActive;
    private final Consumer<Boolean> switcher;
    private boolean enterList;
    private int restore = -1;

    /**
     * @param rightActive 当前是否为右侧标签
     * @param switcher    切换标签（true = 右侧），其内部渲染须调用 beginRender / endRender
     */
    public DrawerNav(ViewGroup panel, View leftTab, View rightTab, ViewGroup list, BooleanSupplier rightActive, Consumer<Boolean> switcher) {
        this.panel = panel;
        this.leftTab = leftTab;
        this.rightTab = rightTab;
        this.list = list;
        this.rightActive = rightActive;
        this.switcher = switcher;
    }

    /** 抽屉打开时先交给这里处理，返回 true 表示已消费 */
    public boolean onKey(KeyEvent event) {
        int direction = getDirection(event.getKeyCode());
        if (direction == 0 || event.getAction() != KeyEvent.ACTION_DOWN) return false;
        View focus = panel.findFocus();
        if (focus == null) {
            activeTab().requestFocus();
            return true;
        }
        if (direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT) {
            return onHorizontal(focus, direction, event.getRepeatCount() > 0);
        }
        boolean inList = focusedIndex() >= 0;
        // 列表内还有上/下一行时交给 ScrollView，滚出屏幕的行也不会被跳过
        if (inList && FocusFinder.getInstance().findNextFocus(list, focus, direction) != null) return false;
        View next = FocusFinder.getInstance().findNextFocus(panel, focus, direction);
        if (next == null) return true;
        if (next != leftTab && next != rightTab) return false;
        // 从内容区回到标签栏时，固定落在当前标签上，并让列表回到顶部
        if (inList) ((View) list.getParent()).scrollTo(0, 0);
        activeTab().requestFocus();
        return true;
    }

    private boolean onHorizontal(View focus, int direction, boolean repeat) {
        boolean onTab = focus == leftTab || focus == rightTab;
        // 同一行内还有按钮时，先在行内移动
        if (!onTab && FocusFinder.getInstance().findNextFocus((ViewGroup) focus.getParent(), focus, direction) != null) return false;
        boolean right = direction == View.FOCUS_RIGHT;
        if (repeat || right == rightActive.getAsBoolean()) return true;
        enterList = focusedIndex() >= 0;
        restore = -1;
        (right ? rightTab : leftTab).requestFocus();
        switcher.accept(right);
        return true;
    }

    /** 清空列表之前调用：记住位置，并把焦点暂存到当前标签，避免跑到抽屉外面 */
    public void beginRender() {
        int index = focusedIndex();
        if (index < 0) return;
        restore = index;
        activeTab().requestFocus();
    }

    /** 列表填充完成后调用：恢复焦点。期间用户已移动焦点则不打扰 */
    public void endRender() {
        boolean enter = enterList;
        int index = restore;
        enterList = false;
        restore = -1;
        if (!activeTab().hasFocus()) return;
        if (enter) focusCurrent();
        else if (index >= 0) focusNear(index);
    }

    private void focusCurrent() {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child.isFocusable() && child.isSelected() && child.requestFocus()) return;
        }
        focusNear(0);
    }

    private void focusNear(int index) {
        int count = list.getChildCount();
        for (int i = index; i < count; i++) if (list.getChildAt(i).isFocusable() && list.getChildAt(i).requestFocus()) return;
        for (int i = Math.min(index, count) - 1; i >= 0; i--) if (list.getChildAt(i).isFocusable() && list.getChildAt(i).requestFocus()) return;
    }

    private int focusedIndex() {
        View child = list.getFocusedChild();
        return child == null ? -1 : list.indexOfChild(child);
    }

    private View activeTab() {
        return rightActive.getAsBoolean() ? rightTab : leftTab;
    }

    private static int getDirection(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                return View.FOCUS_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return View.FOCUS_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return View.FOCUS_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return View.FOCUS_RIGHT;
            default:
                return 0;
        }
    }
}
