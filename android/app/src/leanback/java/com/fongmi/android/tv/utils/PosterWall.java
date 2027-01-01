package com.fongmi.android.tv.utils;

import android.view.View;
import android.view.ViewGroup;

import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.ListRow;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.ui.presenter.FooterPresenter.Footer;
import com.fongmi.android.tv.ui.presenter.VodPresenter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 首页海报墙的内容与翻页状态。行的排列固定为：筛选条件行（可选）+ 海报行 + 底部状态行。
 */
public class PosterWall {

    private final RecyclerView recycler;
    private final ArrayObjectAdapter adapter;
    private final VodPresenter.OnClickListener listener;

    private Set<String> seen = new HashSet<>();
    private ArrayObjectAdapter lastRow;
    private int filterRows;
    private int focusTicket;
    private int lastColumn;
    private int page = 1;
    private boolean more;
    private boolean loading;
    private boolean failed;

    /** 进入文件夹前的画面，返回时原样恢复 */
    public static class State {

        private final List<Object> items = new ArrayList<>();
        private Set<String> seen;
        private ArrayObjectAdapter lastRow;
        private int lastColumn;
        private int page;
        private boolean more;
        private int row;
        private int column;
    }

    public PosterWall(RecyclerView recycler, ArrayObjectAdapter adapter, VodPresenter.OnClickListener listener) {
        this.recycler = recycler;
        this.adapter = adapter;
        this.listener = listener;
    }

    /** 清空海报，保留已展开的筛选条件 */
    public void reset() {
        if (adapter.size() > filterRows) adapter.removeItems(filterRows, adapter.size() - filterRows);
        seen = new HashSet<>();
        lastRow = null;
        page = 1;
        more = false;
        loading = false;
        failed = false;
        focusTicket++;
    }

    /** 只显示一项，例如加载动画或提示 */
    public void showOnly(Object item) {
        reset();
        adapter.add(item);
    }

    // ---------- 筛选 ----------

    public void setFilters(List<ListRow> rows) {
        if (filterRows > 0) adapter.removeItems(0, filterRows);
        filterRows = rows.size();
        if (filterRows > 0) adapter.addAll(0, rows);
    }

    public boolean isFilterOpen() {
        return filterRows > 0;
    }

    // ---------- 翻页 ----------

    public void showFirst(List<Vod> items, Style style, boolean paged, int pageCount) {
        reset();
        append(items, style);
        more = paged && (pageCount == 0 || pageCount > 1);
        if (paged) updateFooter();
    }

    /** 开始加载下一页，返回页码；不需要加载时返回 0 */
    public int beginMore(boolean retry) {
        if (!more || loading || failed && !retry) return 0;
        loading = true;
        failed = false;
        setFooter("正在加载第 " + (page + 1) + " 页…");
        return page + 1;
    }

    public void endMore(List<Vod> items, Style style, int pageCount) {
        loading = false;
        page++;
        // 有的站源超出末页后会一直重复返回同一页，没有新影片就当作到底
        int added = append(items, style);
        more = added > 0 && (pageCount == 0 || page < pageCount);
        updateFooter();
    }

    public void failMore() {
        loading = false;
        failed = true;
        setFooter("第 " + (page + 1) + " 页没加载出来，按 ↓ 重试");
    }

    public void cancelMore() {
        if (!loading) return;
        loading = false;
        updateFooter();
    }

    public boolean isLoading() {
        return loading;
    }

    private void updateFooter() {
        setFooter(more ? "往下翻自动加载更多" : "已经到底了 · 共 " + seen.size() + " 部");
    }

    private boolean hasFooter() {
        return adapter.size() > filterRows && adapter.get(adapter.size() - 1) instanceof Footer;
    }

    private void setFooter(String text) {
        if (hasFooter()) adapter.replace(adapter.size() - 1, new Footer(text));
        else adapter.add(new Footer(text));
    }

    private int append(List<Vod> items, Style style) {
        List<Vod> fresh = new ArrayList<>();
        for (Vod item : items) {
            if (DisplayTextCleaner.isAdVod(item)) continue;
            if (seen.add(item.getVodId() + "\n" + item.getVodName())) fresh.add(item);
        }
        int column = Math.max(1, Product.getColumn(style));
        int index = 0;
        // 先补满上一页没排满的最后一行
        if (lastRow != null && lastColumn == column && lastRow.size() < column) {
            index = Math.min(column - lastRow.size(), fresh.size());
            if (index > 0) lastRow.addAll(lastRow.size(), new ArrayList<>(fresh.subList(0, index)));
        }
        List<ListRow> rows = new ArrayList<>();
        for (; index < fresh.size(); index += column) {
            lastRow = new ArrayObjectAdapter(new VodPresenter(listener, style));
            lastRow.setItems(new ArrayList<>(fresh.subList(index, Math.min(index + column, fresh.size()))), null);
            rows.add(new ListRow(lastRow));
        }
        lastColumn = column;
        if (!rows.isEmpty()) adapter.addAll(hasFooter() ? adapter.size() - 1 : adapter.size(), rows);
        return fresh.size();
    }

    // ---------- 位置 ----------

    /** 焦点所在行，不在海报墙内返回 -1 */
    public int getRow(View focus) {
        View item = focus == null || focus == recycler ? null : recycler.findContainingItemView(focus);
        return item == null ? -1 : recycler.getChildAdapterPosition(item);
    }

    /** 焦点已经接近末尾（最后两行海报） */
    public boolean isNearEnd(View focus) {
        int row = getRow(focus);
        return row >= filterRows && row >= adapter.size() - 3;
    }

    public boolean isLastRow(View focus) {
        int row = getRow(focus);
        return row >= filterRows && row == adapter.size() - 2;
    }

    public State save(View focus) {
        State state = new State();
        for (int i = filterRows; i < adapter.size(); i++) state.items.add(adapter.get(i));
        state.seen = seen;
        state.lastRow = lastRow;
        state.lastColumn = lastColumn;
        state.page = page;
        state.more = more;
        state.row = Math.max(0, getRow(focus) - filterRows);
        View item = focus == null ? null : recycler.findContainingItemView(focus);
        HorizontalGridView grid = findGrid(item);
        state.column = grid == null ? 0 : Math.max(0, grid.getSelectedPosition());
        return state;
    }

    public void restore(State state) {
        reset();
        adapter.addAll(filterRows, state.items);
        seen = state.seen;
        lastRow = state.lastRow;
        lastColumn = state.lastColumn;
        page = state.page;
        more = state.more;
        if (hasFooter()) updateFooter();
        focus(filterRows + state.row, state.column);
    }

    /** 内容清空期间让列表自己拿着焦点，避免焦点跳到顶部导航 */
    public void holdFocus() {
        int old = recycler.getDescendantFocusability();
        recycler.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        recycler.requestFocus();
        recycler.setDescendantFocusability(old);
    }

    public void focusFirst() {
        focus(filterRows, 0);
    }

    /** 焦点移到指定海报；刚填充的行还没有布局，需要稍等 */
    public void focus(int row, int column) {
        recycler.scrollToPosition(row);
        int ticket = ++focusTicket;
        recycler.post(() -> tryFocus(row, column, ticket, 12));
    }

    private void tryFocus(int row, int column, int ticket, int left) {
        if (ticket != focusTicket) return;
        RecyclerView.ViewHolder holder = recycler.findViewHolderForAdapterPosition(row);
        HorizontalGridView grid = holder == null ? null : findGrid(holder.itemView);
        if (grid != null && grid.getChildCount() > 0) {
            grid.setSelectedPosition(column);
            if (grid.requestFocus()) return;
        }
        if (left > 0) recycler.postDelayed(() -> tryFocus(row, column, ticket, left - 1), 50);
    }

    private static HorizontalGridView findGrid(View view) {
        if (view instanceof HorizontalGridView) return (HorizontalGridView) view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            HorizontalGridView grid = findGrid(group.getChildAt(i));
            if (grid != null) return grid;
        }
        return null;
    }
}
