package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fongmi.android.tv.utils.LoadStatus;

/** 彩虹猫下方的加载说明：第一行是正在做什么，第二行是已等多久、要不要继续等 */
public class LoadStatusView extends LinearLayout {

    private static final long INTERVAL = 300;

    private final TextView title;
    private final TextView hint;
    private final Runnable ticker = this::tick;

    public LoadStatusView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        title = create(18, 0xFFF4F4F2);
        hint = create(14, 0xFFA1A1AA);
        hint.setLineSpacing(0, 1.3f);
        hint.setPadding(0, Math.round(8 * getResources().getDisplayMetrics().density), 0, 0);
    }

    private TextView create(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        addView(view, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        return view;
    }

    private void tick() {
        refresh();
        postDelayed(ticker, INTERVAL);
    }

    public void refresh() {
        setText(title, LoadStatus.getTitle());
        setText(hint, LoadStatus.getHint());
    }

    private void setText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        removeCallbacks(ticker);
        if (isVisible) tick();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }
}
