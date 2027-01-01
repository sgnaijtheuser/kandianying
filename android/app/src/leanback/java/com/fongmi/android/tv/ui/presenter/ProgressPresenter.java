package com.fongmi.android.tv.ui.presenter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.leanback.widget.Presenter;

import com.fongmi.android.tv.databinding.AdapterProgressBinding;

public class ProgressPresenter extends Presenter {

    /** 正在加载：彩虹猫 + 当前步骤 */
    public static final String LOADING = "progress";
    /** 加载结束但没有内容：只显示原因和下一步操作 */
    public static final String MESSAGE = "message";

    @Override
    public Presenter.ViewHolder onCreateViewHolder(ViewGroup parent) {
        return new ViewHolder(AdapterProgressBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(Presenter.ViewHolder viewHolder, Object object) {
        AdapterProgressBinding binding = ((ViewHolder) viewHolder).binding;
        binding.cat.getRoot().setVisibility(MESSAGE.equals(object) ? View.GONE : View.VISIBLE);
        binding.status.refresh();
    }

    @Override
    public void onUnbindViewHolder(Presenter.ViewHolder viewHolder) {
    }

    public static class ViewHolder extends Presenter.ViewHolder {

        private final AdapterProgressBinding binding;

        public ViewHolder(@NonNull AdapterProgressBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
