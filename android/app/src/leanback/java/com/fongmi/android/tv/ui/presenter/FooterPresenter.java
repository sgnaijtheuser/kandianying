package com.fongmi.android.tv.ui.presenter;

import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.leanback.widget.Presenter;

import com.fongmi.android.tv.utils.ResUtil;

/** 海报墙底部的翻页状态：正在加载第几页 / 已经到底 */
public class FooterPresenter extends Presenter {

    public static class Footer {

        private final String text;

        public Footer(String text) {
            this.text = text;
        }
    }

    @Override
    public ViewHolder onCreateViewHolder(ViewGroup parent) {
        TextView view = new TextView(parent.getContext());
        view.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        view.setPadding(0, ResUtil.dp2px(4), 0, ResUtil.dp2px(8));
        view.setGravity(Gravity.CENTER);
        view.setTextColor(0xFFA1A1AA);
        view.setTextSize(14);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(ViewHolder viewHolder, Object item) {
        ((TextView) viewHolder.view).setText(((Footer) item).text);
    }

    @Override
    public void onUnbindViewHolder(ViewHolder viewHolder) {
    }
}
