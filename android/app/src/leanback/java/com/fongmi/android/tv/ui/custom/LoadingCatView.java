package com.fongmi.android.tv.ui.custom;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.utils.ResUtil;
import com.github.catvod.utils.Logger;

/**
 * 彩虹小猫加载动画。
 * 用系统的 AnimatedImageDrawable 播放：解码和绘制都不占主线程，加载时主线程繁忙也不会卡顿。
 */
public class LoadingCatView extends AppCompatImageView {

    private static final int WIDTH = 300;
    private static final int HEIGHT = 138;

    public LoadingCatView(@NonNull Context context) {
        this(context, null);
    }

    public LoadingCatView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TypedArray array = context.obtainStyledAttributes(attrs, R.styleable.LoadingCatView);
        boolean small = array.getBoolean(R.styleable.LoadingCatView_loadingSmall, false);
        array.recycle();
        setScaleType(ScaleType.FIT_CENTER);
        load(small ? R.raw.loading_cat_small : R.raw.loading_cat);
    }

    private void load(int resId) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        try {
            setImageDrawable(ImageDecoder.decodeDrawable(ImageDecoder.createSource(getResources(), resId)));
        } catch (Throwable e) {
            Logger.e("LoadingCatView", e);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY && MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }
        // 所有页面统一用同一尺寸，只有实在放不下时才等比缩小，避免溢出
        int width = ResUtil.dp2px(WIDTH);
        int height = ResUtil.dp2px(HEIGHT);
        float scale = Math.min(limit(widthMeasureSpec, width), limit(heightMeasureSpec, height));
        setMeasuredDimension(Math.round(width * scale), Math.round(height * scale));
    }

    private float limit(int spec, int desired) {
        if (MeasureSpec.getMode(spec) == MeasureSpec.UNSPECIFIED) return 1f;
        return Math.min(1f, (float) MeasureSpec.getSize(spec) / desired);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        Drawable drawable = getDrawable();
        if (!(drawable instanceof AnimatedImageDrawable)) return;
        AnimatedImageDrawable animated = (AnimatedImageDrawable) drawable;
        if (isVisible) {
            animated.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
            animated.start();
        } else {
            animated.stop();
        }
    }
}
