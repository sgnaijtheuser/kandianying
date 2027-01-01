package com.fongmi.android.tv.utils;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.widget.ImageViewCompat;

import com.github.catvod.utils.Prefers;

/**
 * 5 Projector-Calibrated Cinema Color Themes selectable at runtime from Settings.
 * All focus/selection states follow one unified Apple tvOS / Material 3 TV rule:
 * - Focused control: Solid high-contrast focusBg + focusText
 * - Selected/Active control: Soft tinted selectedBg + selectedText
 * - Focused poster card: 2.5dp crisp posterRing outline
 */
public final class CinemaTheme {

    public static final String PREF_KEY = "kdy_cinema_theme_id";

    public static final int THEME_NOIR_GOLD = 0;
    public static final int THEME_SAPPHIRE = 1;
    public static final int THEME_WARM_AMBER = 2;
    public static final int THEME_OBSIDIAN_JADE = 3;
    public static final int THEME_CRIMSON = 4;

    public static final class Palette {
        public final int id;
        public final String name;
        public final String desc;
        public final int bg;
        public final int bgGlow;
        public final int drawerBg;
        public final int surface;
        public final int hairline;
        public final int text;
        public final int textMuted;
        public final int textDim;
        public final int accent;
        public final int focusBg;
        public final int focusText;
        public final int focusSubText;
        public final int selectedBg;
        public final int selectedText;
        public final int posterRing;

        Palette(int id, String name, String desc,
                String bg, String bgGlow, String drawerBg, String surface, String hairline,
                String text, String textMuted, String textDim, String accent,
                String focusBg, String focusText, String focusSubText,
                String selectedBg, String selectedText, String posterRing) {
            this.id = id;
            this.name = name;
            this.desc = desc;
            this.bg = Color.parseColor(bg);
            this.bgGlow = Color.parseColor(bgGlow);
            this.drawerBg = Color.parseColor(drawerBg);
            this.surface = Color.parseColor(surface);
            this.hairline = Color.parseColor(hairline);
            this.text = Color.parseColor(text);
            this.textMuted = Color.parseColor(textMuted);
            this.textDim = Color.parseColor(textDim);
            this.accent = Color.parseColor(accent);
            this.focusBg = Color.parseColor(focusBg);
            this.focusText = Color.parseColor(focusText);
            this.focusSubText = Color.parseColor(focusSubText);
            this.selectedBg = Color.parseColor(selectedBg);
            this.selectedText = Color.parseColor(selectedText);
            this.posterRing = Color.parseColor(posterRing);
        }
    }

    public static final Palette[] ALL = new Palette[]{
            new Palette(
                    THEME_NOIR_GOLD,
                    "暗夜流金",
                    "深暖炭黑 + 香槟金聚焦（私人影院胶片质感）",
                    "#FF0C0B0E", "#1CE8C882", "#FF141216", "#FF1D1B21", "#20E8C882",
                    "#FFF6F3EC", "#FFA69F95", "#FF78726A", "#FFE8C882",
                    "#FFE8C882", "#FF120F0A", "#FF4A3D22",
                    "#2BE8C882", "#FFF5DFAA", "#FFE8C882"
            ),
            new Palette(
                    THEME_SAPPHIRE,
                    "深海蓝曜",
                    "午夜靛蓝 + 冰霜银白聚焦 + 冰蓝选中（Apple TV+ 现代通透）",
                    "#FF080D18", "#243B82F6", "#FF0F1626", "#FF182236", "#2294B8F0",
                    "#FFF1F5FB", "#FF94A3B8", "#FF64748B", "#FF60A5FA",
                    "#FFF1F5FB", "#FF080D18", "#FF334155",
                    "#3060A5FA", "#FF93C5FD", "#FF93C5FD"
            ),
            new Palette(
                    THEME_WARM_AMBER,
                    "琥珀暖影",
                    "深烘焙暖灰黑 + 象牙白聚焦 + 暖琥珀（客厅柔光护眼）",
                    "#FF12100F", "#18F59E0B", "#FF191614", "#FF24201D", "#1AF5EFE6",
                    "#FFF5EFE6", "#FFA89F96", "#FF756E67", "#FFF59E0B",
                    "#FFF5EFE6", "#FF14110F", "#FF4B433C",
                    "#2EF59E0B", "#FFFCD34D", "#FFF5EFE6"
            ),
            new Palette(
                    THEME_OBSIDIAN_JADE,
                    "翡翠暗影",
                    "深石墨青黑 + 玉白聚焦 + 极光翡翠青（极简现代设计）",
                    "#FF080E0D", "#1E34D399", "#FF101817", "#FF182422", "#2034D399",
                    "#FFECFDF5", "#FF94A8A3", "#FF607570", "#FF34D399",
                    "#FFECFDF5", "#FF06120E", "#FF29463E",
                    "#2E34D399", "#FF6EE7B7", "#FF6EE7B7"
            ),
            new Palette(
                    THEME_CRIMSON,
                    "胶片绯红",
                    "纯粹影院黑 + 剧场绯红聚焦（IMAX 强聚焦识别）",
                    "#FF0A0A0D", "#20E11D48", "#FF121217", "#FF1C1C23", "#18FFFFFF",
                    "#FFF4F4F6", "#FF9CA3AF", "#FF6B7280", "#FFF87171",
                    "#FFE11D48", "#FFFFFFFF", "#FFFECDD3",
                    "#36E11D48", "#FFFDA4AF", "#FFF43F5E"
            )
    };

    private CinemaTheme() {
    }

    public static int getThemeId() {
        int id = Prefers.getInt(PREF_KEY, THEME_NOIR_GOLD);
        if (id < 0 || id >= ALL.length) return THEME_NOIR_GOLD;
        return id;
    }

    public static void setThemeId(int id) {
        if (id < 0 || id >= ALL.length) id = THEME_NOIR_GOLD;
        Prefers.put(PREF_KEY, id);
    }

    public static Palette current() {
        return ALL[getThemeId()];
    }

    public static Drawable canvasBg() {
        Palette p = current();
        GradientDrawable base = new GradientDrawable();
        base.setColor(p.bg);
        GradientDrawable glow = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{p.bgGlow, Color.TRANSPARENT, Color.TRANSPARENT}
        );
        return new LayerDrawable(new Drawable[]{base, glow});
    }

    public static Drawable ghostBtnBg() {
        Palette p = current();
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, roundRect(p.focusBg, 10));
        sld.addState(new int[]{android.R.attr.state_selected}, roundRect(p.selectedBg, 10));
        sld.addState(new int[]{}, roundRect(Color.TRANSPARENT, 10));
        return sld;
    }

    public static Drawable drawerItemBg() {
        return ghostBtnBg();
    }

    public static Drawable secondaryBtnBg() {
        Palette p = current();
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, roundRect(p.focusBg, 10));
        sld.addState(new int[]{}, roundRect(p.surface, 10));
        return sld;
    }

    public static Drawable glassCircleBg() {
        Palette p = current();
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, roundRect(p.focusBg, 999));
        sld.addState(new int[]{}, roundRect(0x1FFFFFFF, 999));
        return sld;
    }

    public static Drawable settingRowBg() {
        Palette p = current();
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, roundRect(p.focusBg, 10));
        sld.addState(new int[]{android.R.attr.state_activated}, roundRect(p.selectedBg, 10));
        sld.addState(new int[]{}, roundRect(p.surface, 10));
        return sld;
    }

    public static Drawable posterFocusBg() {
        Palette p = current();
        StateListDrawable sld = new StateListDrawable();
        GradientDrawable focused = new GradientDrawable();
        focused.setColor(Color.TRANSPARENT);
        focused.setCornerRadius(ResUtil.dp2px(10));
        focused.setStroke(ResUtil.dp2px(3), p.posterRing);
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{}, new GradientDrawable());
        return sld;
    }

    public static Drawable drawerPanelBg() {
        Palette p = current();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.drawerBg);
        return bg;
    }

    public static Drawable detailFadeBg() {
        Palette p = current();
        int mid = (p.drawerBg & 0x00FFFFFF) | 0xB8000000;
        return new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x18000000, mid, p.drawerBg}
        );
    }

    public static Drawable dialogBg() {
        Palette p = current();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.drawerBg);
        bg.setCornerRadius(ResUtil.dp2px(16));
        bg.setStroke(ResUtil.dp2px(1), p.hairline);
        return bg;
    }

    public static ColorStateList pillTextColors() {
        Palette p = current();
        return new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{android.R.attr.state_selected},
                        new int[]{android.R.attr.state_activated},
                        new int[]{}
                },
                new int[]{p.focusText, p.selectedText, p.selectedText, p.text}
        );
    }

    public static ColorStateList tabTextColors() {
        Palette p = current();
        return new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{android.R.attr.state_selected},
                        new int[]{}
                },
                new int[]{p.focusText, p.selectedText, p.textMuted}
        );
    }

    /** 筛选选项：已选的用主题强调色，与焦点（反白）区分开 */
    public static ColorStateList filterTextColors() {
        Palette p = current();
        return new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{android.R.attr.state_activated},
                        new int[]{}
                },
                new int[]{p.focusText, p.accent, p.text}
        );
    }

    public static ColorStateList pillSubTextColors() {
        Palette p = current();
        return new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_focused},
                        new int[]{}
                },
                new int[]{p.focusSubText, p.textMuted}
        );
    }

    public static ColorStateList iconTintColors() {
        return pillTextColors();
    }

    public static void styleButtonOrNav(View view, boolean isSecondary) {
        if (view == null) return;
        view.setBackground(isSecondary ? secondaryBtnBg() : ghostBtnBg());
        applyTextAndIcons(view, false, false);
    }

    /**
     * Header bar ghost buttons: default text & icon color matches Category Tabs (muted),
     * avoiding overly bright white text in the header while keeping crisp focus contrast.
     */
    public static void styleHeaderNav(View view) {
        if (view == null) return;
        view.setBackground(ghostBtnBg());
        applyTextAndIcons(view, false, true);
    }

    public static void styleSettingRowsRecursively(View root) {
        if (root == null) return;
        Palette p = current();
        if (root.isFocusable() && (root instanceof ViewGroup || root instanceof ImageView)) {
            int pl = root.getPaddingLeft();
            int pt = root.getPaddingTop();
            int pr = root.getPaddingRight();
            int pb = root.getPaddingBottom();
            if (root instanceof ImageView) {
                root.setBackground(settingRowBg());
                root.setPadding(pl, pt, pr, pb);
                ImageViewCompat.setImageTintList((ImageView) root, iconTintColors());
                return;
            }
            if (root instanceof ViewGroup) {
                root.setBackground(settingRowBg());
                root.setPadding(pl, pt, pr, pb);
                applyTextAndIcons(root, true, false);
                return;
            }
        }
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                styleSettingRowsRecursively(vg.getChildAt(i));
            }
        } else if (root instanceof TextView) {
            ((TextView) root).setTextColor(p.text);
        }
    }

    private static void applyTextAndIcons(View container, boolean subtextOnSecond, boolean mutedDefault) {
        ColorStateList primaryColors = mutedDefault ? tabTextColors() : pillTextColors();
        if (container instanceof TextView) {
            ((TextView) container).setTextColor(primaryColors);
            return;
        }
        if (!(container instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) container;
        int tvIndex = 0;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View c = vg.getChildAt(i);
            if (c instanceof TextView) {
                c.setDuplicateParentStateEnabled(true);
                ((TextView) c).setTextColor((subtextOnSecond && tvIndex > 0) ? pillSubTextColors() : primaryColors);
                tvIndex++;
            } else if (c instanceof ImageView) {
                c.setDuplicateParentStateEnabled(true);
                ImageViewCompat.setImageTintList((ImageView) c, primaryColors);
            } else if (c instanceof ViewGroup) {
                applyTextAndIcons(c, subtextOnSecond, mutedDefault);
            }
        }
    }

    private static GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(ResUtil.dp2px(radiusDp));
        return d;
    }

    private static GradientDrawable roundRectPad(int color, int radiusDp, int padHDp, int padVDp) {
        GradientDrawable d = roundRect(color, radiusDp);
        d.setPadding(ResUtil.dp2px(padHDp), ResUtil.dp2px(padVDp), ResUtil.dp2px(padHDp), ResUtil.dp2px(padVDp));
        return d;
    }
}
