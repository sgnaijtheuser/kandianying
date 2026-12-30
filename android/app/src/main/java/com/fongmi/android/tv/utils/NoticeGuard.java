package com.fongmi.android.tv.utils;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.Drawable;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import com.fongmi.android.tv.App;
import com.github.catvod.utils.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 自动关闭第三方片源插件弹出的公告窗口（“仅供学习交流”“完全免费”之类）。
 * 弹窗出现时当前页面会失去焦点，以此为时机检查，无需常驻轮询。
 * 含输入框、网页或二维码的窗口需要用户操作，一律不处理。
 */
public final class NoticeGuard {

    private static final Pattern NOTICE = Pattern.compile("仅供.{0,8}(?:学习|交流|测试)|商业用途|不收取|完全免费|免费分享|接口免费|免责声明|(?:内容|资源|数据).{0,6}来自.{0,3}网络|(?:请勿|切勿|谨防).{0,3}(?:受骗|上当|付费)|倒卖|公众号");
    private static final Pattern CONFIRM = Pattern.compile("确定|确认|好的?|关闭|同意|(?:我)?(?:已经?)?知道了|(?i:ok)");
    private static final int[] DELAYS = {0, 60, 200, 500, 1200, 3000};

    private NoticeGuard() {
    }

    /** 每个页面创建后调用一次 */
    public static void watch(Activity activity) {
        // 等 onCreate 执行完再取 DecorView，避免影响页面自身的窗口设置
        App.post(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) attach(activity);
        });
    }

    private static void attach(Activity activity) {
        View decor = activity.getWindow().getDecorView();
        decor.getViewTreeObserver().addOnWindowFocusChangeListener(new ViewTreeObserver.OnWindowFocusChangeListener() {
            @Override
            public void onWindowFocusChanged(boolean hasFocus) {
                if (hasFocus) return;
                // 有的插件先弹窗再填文字，因此多查几次
                for (int delay : DELAYS) App.post(() -> {
                    if (!activity.isDestroyed() && !decor.hasWindowFocus()) sweep();
                }, delay);
            }
        });
    }

    /** 判断一段文字是否为插件公告；命中多少种说法就返回多少 */
    static int score(String text) {
        List<String> hits = new ArrayList<>();
        Matcher matcher = NOTICE.matcher(text);
        while (matcher.find()) if (!hits.contains(matcher.group())) hits.add(matcher.group());
        return hits.size();
    }

    private static void sweep() {
        try {
            Class<?> type = Class.forName("android.view.WindowManagerGlobal");
            Object global = type.getMethod("getInstance").invoke(null);
            Field field = type.getDeclaredField("mViews");
            field.setAccessible(true);
            for (Object item : new ArrayList<>((List<?>) field.get(global))) if (item instanceof ViewGroup) check((ViewGroup) item);
        } catch (Throwable e) {
            Logger.e("NoticeGuard", e);
        }
    }

    private static void check(ViewGroup root) {
        // 透明度为 0 表示正在关闭中
        if (root.getVisibility() != View.VISIBLE || root.getAlpha() == 0f || !root.isAttachedToWindow()) return;
        Window window = getWindow(root);
        Window.Callback callback = window == null ? null : window.getCallback();
        if (callback instanceof Activity) return;
        boolean own = hasOwnId(root);
        // 取不到窗口信息又含有本应用控件，可能是应用页面，不处理
        if (own && window == null) return;
        Content content = new Content();
        content.collect(root);
        if (content.interactive || score(content.text.toString()) < (own ? 2 : 1)) return;
        Logger.d("NoticeGuard: 关闭插件公告");
        close(root, callback, content);
    }

    private static void close(ViewGroup root, Window.Callback callback, Content content) {
        root.setAlpha(0f);
        // 只有一个确认按钮时替用户点掉，让插件记住已读
        if (content.buttons.size() == 1) {
            try {
                content.buttons.get(0).performClick();
            } catch (Throwable e) {
                Logger.e("NoticeGuard", e);
            }
        }
        App.post(() -> {
            if (!root.isAttachedToWindow()) return;
            try {
                if (callback instanceof Dialog) {
                    ((Dialog) callback).dismiss();
                } else {
                    root.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
                    root.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
                }
            } catch (Throwable e) {
                Logger.e("NoticeGuard", e);
            }
            // 确实关不掉就恢复显示，避免留下看不见却占着遥控器的窗口
            App.post(() -> {
                if (root.isAttachedToWindow()) root.setAlpha(1f);
            }, 300);
        }, 80);
    }

    private static Window getWindow(View root) {
        try {
            Field field = root.getClass().getDeclaredField("mWindow");
            field.setAccessible(true);
            return (Window) field.get(root);
        } catch (Throwable e) {
            return null;
        }
    }

    private static boolean hasOwnId(View view) {
        if ((view.getId() >>> 24) == 0x7f) return true;
        if (!(view instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) if (hasOwnId(group.getChildAt(i))) return true;
        return false;
    }

    private static class Content {

        private final StringBuilder text = new StringBuilder();
        private final List<View> buttons = new ArrayList<>();
        private boolean interactive;

        private void collect(View view) {
            if (view.getVisibility() != View.VISIBLE) return;
            if (view instanceof EditText || view instanceof WebView) {
                interactive = true;
            } else if (view instanceof TextView) {
                String value = ((TextView) view).getText().toString().trim();
                text.append(value).append('\n');
                if (view.hasOnClickListeners() && CONFIRM.matcher(value).matches()) buttons.add(view);
            } else if (view instanceof ImageView) {
                if (isQrLike((ImageView) view)) interactive = true;
            } else if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i));
            }
        }

        /** 较大的正方形图片按二维码对待 */
        private boolean isQrLike(ImageView view) {
            Drawable drawable = view.getDrawable();
            if (drawable == null) return false;
            int width = drawable.getIntrinsicWidth();
            int height = drawable.getIntrinsicHeight();
            return width >= 100 && height >= 100 && Math.abs(width - height) <= width / 10;
        }
    }
}
