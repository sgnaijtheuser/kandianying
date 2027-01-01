package com.fongmi.android.tv.utils;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.FocusFinder;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.ui.dialog.ObsidianDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 筛选抽屉的内容与遥控器导航：左栏选条件，右栏选该条件的选项。
 * 焦点移到某个条件上，右栏就换成它的选项；按确认立即生效，抽屉保持打开。
 */
public class FilterDrawer {

    private static final String ALL = "全部";

    private final ViewGroup groups;
    private final ViewGroup options;
    private final Listener listener;

    private List<Filter> filters = new ArrayList<>();
    private Map<String, String> extend;
    private int current;

    public interface Listener {

        /** @param value 为 null 表示不限制这个条件 */
        void onSelect(Filter filter, String value);

        void onClear();
    }

    public FilterDrawer(ViewGroup groups, ViewGroup options, Listener listener) {
        this.groups = groups;
        this.options = options;
        this.listener = listener;
    }

    public void show(List<Filter> items, Map<String, String> extend) {
        this.extend = extend;
        filters = new ArrayList<>();
        for (Filter item : items) if (!TextUtils.isEmpty(item.getKey()) && !item.getValue().isEmpty()) filters.add(item);
        groups.removeAllViews();
        for (int i = 0; i < filters.size(); i++) groups.addView(createGroup(i));
        groups.addView(createClear());
        current = -1;
        showOptions(0);
        ((View) groups.getParent()).scrollTo(0, 0);
    }

    public void focus() {
        if (groups.getChildCount() > 0) groups.getChildAt(0).requestFocus();
    }

    /** 条件变化后刷新选中状态，不重建控件，焦点保持不动 */
    public void update(Map<String, String> extend) {
        this.extend = extend;
        for (int i = 0; i < filters.size(); i++) {
            TextView value = (TextView) ((ViewGroup) groups.getChildAt(i)).getChildAt(1);
            String text = getSelectedName(filters.get(i), extend);
            value.setText(text.isEmpty() ? ALL : text);
            value.setActivated(!text.isEmpty());
        }
        if (current < 0) return;
        String selected = nonNull(extend.get(filters.get(current).getKey()));
        for (int i = 0; i < options.getChildCount(); i++) {
            ViewGroup row = (ViewGroup) options.getChildAt(i);
            for (int j = 0; j < row.getChildCount(); j++) {
                View view = row.getChildAt(j);
                if (view instanceof TextView) view.setActivated(selected.equals(nonNull((String) view.getTag())));
            }
        }
    }

    public static String getTitle(Filter filter) {
        if (!filter.getName().isEmpty()) return filter.getName();
        switch (filter.getKey()) {
            case "class":
                return "类型";
            case "area":
                return "地区";
            case "year":
                return "年份";
            case "lang":
                return "语言";
            case "by":
            case "sort":
                return "排序";
            default:
                return "其他";
        }
    }

    /** 当前选项的名称，不限时返回空 */
    public static String getSelectedName(Filter filter, Map<String, String> extend) {
        String selected = nonNull(extend.get(filter.getKey()));
        if (selected.isEmpty()) return "";
        for (Value value : filter.getValue()) if (selected.equals(value.getV())) return value.getN();
        return selected;
    }

    private static String nonNull(String text) {
        return text == null ? "" : text;
    }

    // ---------- 内容 ----------

    private void showOptions(int index) {
        if (index == current || index >= filters.size()) return;
        current = index;
        Filter filter = filters.get(index);
        for (int i = 0; i < groups.getChildCount(); i++) groups.getChildAt(i).setSelected(i == index);
        options.removeAllViews();
        ((View) options.getParent()).scrollTo(0, 0);

        List<Value> values = new ArrayList<>(filter.getValue());
        boolean hasAll = false;
        int length = 0;
        for (Value value : values) {
            hasAll |= value.getV().isEmpty();
            length = Math.max(length, value.getN().length());
        }
        boolean added = !hasAll && TextUtils.isEmpty(filter.getInit());
        // 站源没有提供“全部”时补一个，用来取消这个条件
        if (added) values.add(0, new Value(ALL, ""));
        int column = length <= 4 ? 3 : length <= 8 ? 2 : 1;
        LinearLayout row = null;
        for (int i = 0; i < values.size(); i++) {
            if (i % column == 0) options.addView(row = createRow());
            Value value = values.get(i);
            row.addView(createOption(filter, value, added && i == 0 ? null : value.getV()), createCell());
        }
        // 最后一行补空位，保证每个选项一样宽
        for (int i = values.size(); i % column != 0; i++) row.addView(new View(row.getContext()), createCell());
        update(extend);
    }

    private LinearLayout createRow() {
        LinearLayout row = new LinearLayout(options.getContext());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ResUtil.dp2px(38));
        params.bottomMargin = ResUtil.dp2px(8);
        row.setLayoutParams(params);
        return row;
    }

    private LinearLayout.LayoutParams createCell() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        params.setMarginEnd(ResUtil.dp2px(8));
        return params;
    }

    private TextView createText(Context context, String text, int size) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(size);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        view.setTypeface(ObsidianDialog.appFont(context));
        return view;
    }

    private View createOption(Filter filter, Value value, String result) {
        TextView view = createText(options.getContext(), value.getN().isEmpty() ? ALL : value.getN(), 14);
        view.setTag(result);
        view.setGravity(Gravity.CENTER);
        view.setPadding(ResUtil.dp2px(4), 0, ResUtil.dp2px(4), 0);
        view.setBackground(getOptionBg());
        view.setTextColor(CinemaTheme.filterTextColors());
        view.setFocusable(true);
        view.setClickable(true);
        view.setOnClickListener(v -> listener.onSelect(filter, result));
        return view;
    }

    private View createGroup(int index) {
        LinearLayout view = new LinearLayout(groups.getContext());
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(9), ResUtil.dp2px(12), ResUtil.dp2px(9));
        view.setLayoutParams(createGroupParams(0));
        view.setBackground(CinemaTheme.drawerItemBg());
        view.setFocusable(true);
        view.setClickable(true);

        TextView title = createText(view.getContext(), getTitle(filters.get(index)), 15);
        title.setDuplicateParentStateEnabled(true);
        title.setTextColor(CinemaTheme.tabTextColors());
        view.addView(title);

        TextView value = createText(view.getContext(), ALL, 12);
        value.setTextColor(getValueColors());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = ResUtil.dp2px(5);
        view.addView(value, params);

        view.setOnFocusChangeListener((v, focused) -> {
            if (focused) showOptions(index);
            if (focused) value.setTextColor(CinemaTheme.current().focusSubText);
            else value.setTextColor(getValueColors());
        });
        view.setOnClickListener(v -> focusOption());
        return view;
    }

    private ColorStateList getValueColors() {
        CinemaTheme.Palette palette = CinemaTheme.current();
        return new ColorStateList(new int[][]{{android.R.attr.state_activated}, {}}, new int[]{palette.accent, palette.textDim});
    }

    private View createClear() {
        TextView view = createText(groups.getContext(), "清除全部", 14);
        view.setPadding(ResUtil.dp2px(12), ResUtil.dp2px(11), ResUtil.dp2px(12), ResUtil.dp2px(11));
        view.setLayoutParams(createGroupParams(10));
        view.setBackground(CinemaTheme.drawerItemBg());
        view.setTextColor(CinemaTheme.tabTextColors());
        view.setFocusable(true);
        view.setClickable(true);
        view.setOnClickListener(v -> listener.onClear());
        return view;
    }

    private LinearLayout.LayoutParams createGroupParams(int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = ResUtil.dp2px(top);
        params.bottomMargin = ResUtil.dp2px(6);
        return params;
    }

    private static StateListDrawable getOptionBg() {
        CinemaTheme.Palette palette = CinemaTheme.current();
        StateListDrawable drawable = new StateListDrawable();
        drawable.addState(new int[]{android.R.attr.state_focused}, getShape(palette.focusBg, 0));
        drawable.addState(new int[]{android.R.attr.state_activated}, getShape(palette.accent & 0x00FFFFFF | 0x26000000, palette.accent & 0x00FFFFFF | 0x80000000));
        drawable.addState(new int[]{}, getShape(0x0AFFFFFF, 0));
        return drawable;
    }

    private static GradientDrawable getShape(int color, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(ResUtil.dp2px(10));
        if (stroke != 0) shape.setStroke(ResUtil.dp2px(1), stroke);
        return shape;
    }

    // ---------- 遥控器 ----------

    /** 抽屉打开时先交给这里处理，返回 true 表示已消费；焦点不会跑出抽屉 */
    public boolean onKey(KeyEvent event) {
        int direction = getDirection(event.getKeyCode());
        if (direction == 0) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        boolean inOptions = options.getFocusedChild() != null;
        if (!inOptions && groups.getFocusedChild() == null) {
            focus();
            return true;
        }
        if (!inOptions && direction == View.FOCUS_RIGHT) {
            focusOption();
            return true;
        }
        ViewGroup list = inOptions ? options : groups;
        View next = direction == View.FOCUS_LEFT && !inOptions ? null : FocusFinder.getInstance().findNextFocus(list, list.findFocus(), direction);
        if (next != null) next.requestFocus();
        else if (inOptions && direction == View.FOCUS_LEFT && event.getRepeatCount() == 0) groups.getChildAt(current).requestFocus();
        return true;
    }

    /** 进入右栏，停在已选的选项上 */
    private void focusOption() {
        View first = null;
        for (int i = 0; i < options.getChildCount(); i++) {
            ViewGroup row = (ViewGroup) options.getChildAt(i);
            for (int j = 0; j < row.getChildCount(); j++) {
                View view = row.getChildAt(j);
                if (!view.isFocusable()) continue;
                if (first == null) first = view;
                if (view.isActivated() && view.requestFocus()) return;
            }
        }
        if (first != null) first.requestFocus();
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
