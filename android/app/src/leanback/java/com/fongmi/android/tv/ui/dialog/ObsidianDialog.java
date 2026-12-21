package com.fongmi.android.tv.ui.dialog;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.res.ResourcesCompat;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.utils.CinemaTheme;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Unified Cinema TV Dialog with Noto Sans SC typography and live CinemaTheme palette
 * — immune to MaterialButton backgroundTint overrides and safe against BadTokenException.
 */
public final class ObsidianDialog {

    private ObsidianDialog() {
    }

    public static Typeface appFont(Context ctx) {
        try {
            return ResourcesCompat.getFont(ctx, R.font.kdy_font);
        } catch (Throwable ignored) {
            return Typeface.DEFAULT;
        }
    }

    public static AlertDialog show(
            Context ctx,
            String title,
            String message,
            View customBody,
            String positiveText,
            Runnable onPositive,
            String negativeText,
            Runnable onNegative,
            boolean focusPositiveByDefault
    ) {
        if (ctx instanceof Activity) {
            Activity a = (Activity) ctx;
            if (a.isFinishing() || a.isDestroyed()) return null;
        }
        CinemaTheme.Palette p = CinemaTheme.current();
        Typeface tf = appFont(ctx);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = ResUtil.dp2px(22);
        root.setPadding(pad, ResUtil.dp2px(20), pad, ResUtil.dp2px(18));

        if (!TextUtils.isEmpty(title)) {
            TextView tvTitle = new TextView(ctx);
            tvTitle.setText(title);
            tvTitle.setTypeface(tf, Typeface.BOLD);
            tvTitle.setTextColor(p.text);
            tvTitle.setTextSize(19);
            root.addView(tvTitle);
        }

        if (!TextUtils.isEmpty(message)) {
            TextView tvMsg = new TextView(ctx);
            tvMsg.setText(message);
            tvMsg.setTypeface(tf);
            tvMsg.setTextColor(p.textMuted);
            tvMsg.setTextSize(14);
            tvMsg.setLineSpacing(ResUtil.dp2px(4), 1f);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = ResUtil.dp2px(10);
            root.addView(tvMsg, mlp);
        }

        if (customBody != null) {
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.topMargin = ResUtil.dp2px(12);
            root.addView(customBody, blp);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx)
                .setView(root)
                .create();
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);

        if (!TextUtils.isEmpty(positiveText) || !TextUtils.isEmpty(negativeText)) {
            LinearLayout btnBar = new LinearLayout(ctx);
            btnBar.setOrientation(LinearLayout.HORIZONTAL);
            btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            barLp.topMargin = ResUtil.dp2px(18);
            root.addView(btnBar, barLp);

            TextView negBtn = null;
            TextView posBtn = null;

            if (!TextUtils.isEmpty(negativeText)) {
                negBtn = buildPillButton(ctx, tf, negativeText);
                negBtn.setOnClickListener(v -> {
                    try { dialog.dismiss(); } catch (Throwable ignored) {}
                    if (onNegative != null) onNegative.run();
                });
                btnBar.addView(negBtn);
            }

            if (!TextUtils.isEmpty(positiveText)) {
                posBtn = buildPillButton(ctx, tf, positiveText);
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ResUtil.dp2px(40));
                if (negBtn != null) plp.setMarginStart(ResUtil.dp2px(10));
                posBtn.setLayoutParams(plp);
                posBtn.setOnClickListener(v -> {
                    try { dialog.dismiss(); } catch (Throwable ignored) {}
                    if (onPositive != null) onPositive.run();
                });
                btnBar.addView(posBtn);
            }

            final View focusTarget = focusPositiveByDefault
                    ? (posBtn != null ? posBtn : negBtn)
                    : (negBtn != null ? negBtn : posBtn);
            if (focusTarget != null && (customBody == null || !hasFocusableChild(customBody))) {
                focusTarget.post(focusTarget::requestFocus);
            }
        }

        try {
            dialog.show();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(CinemaTheme.dialogBg());
            }
        } catch (Throwable ignored) {
        }
        return dialog;
    }

    private static boolean hasFocusableChild(View view) {
        if (view == null) return false;
        if (view.isFocusable()) return true;
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (hasFocusableChild(vg.getChildAt(i))) return true;
            }
        }
        return false;
    }

    public static TextView buildPillButton(Context ctx, Typeface tf, String text) {
        TextView btn = new TextView(ctx);
        btn.setText(text);
        btn.setTypeface(tf, Typeface.BOLD);
        btn.setIncludeFontPadding(false);
        btn.setTextSize(14);
        btn.setGravity(Gravity.CENTER);
        btn.setFocusable(true);
        btn.setClickable(true);
        btn.setBackground(CinemaTheme.secondaryBtnBg());
        btn.setTextColor(CinemaTheme.pillTextColors());
        int padH = ResUtil.dp2px(20);
        btn.setPadding(padH, 0, padH, 0);
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ResUtil.dp2px(40)));
        return btn;
    }

    public static View buildOptionCard(Context ctx, String titleText, String descText, boolean selected, Runnable onClick) {
        Typeface tf = appFont(ctx);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setFocusable(true);
        card.setClickable(true);
        card.setSelected(selected);
        card.setBackground(CinemaTheme.drawerItemBg());
        int padH = ResUtil.dp2px(14);
        int padV = ResUtil.dp2px(11);
        card.setPadding(padH, padV, padH, padV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = ResUtil.dp2px(8);
        card.setLayoutParams(lp);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(titleText);
        tvTitle.setTypeface(tf, Typeface.BOLD);
        tvTitle.setTextSize(15);
        tvTitle.setDuplicateParentStateEnabled(true);
        tvTitle.setTextColor(CinemaTheme.pillTextColors());
        card.addView(tvTitle);

        if (!TextUtils.isEmpty(descText)) {
            TextView tvDesc = new TextView(ctx);
            tvDesc.setText(descText);
            tvDesc.setTypeface(tf);
            tvDesc.setTextSize(12);
            tvDesc.setLineSpacing(ResUtil.dp2px(2), 1f);
            tvDesc.setDuplicateParentStateEnabled(true);
            tvDesc.setTextColor(CinemaTheme.pillSubTextColors());
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = ResUtil.dp2px(4);
            card.addView(tvDesc, dlp);
        }

        card.setOnClickListener(v -> onClick.run());
        return card;
    }

    public static View buildOptionCard(Context ctx, String titleText, String descText, Runnable onClick) {
        return buildOptionCard(ctx, titleText, descText, false, onClick);
    }
}
