package com.fongmi.android.tv.utils;

import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import com.github.catvod.utils.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.regex.Pattern;

/**
 * 拦截第三方片源插件自行弹出的系统 Toast（如“弹幕加载成功”）。
 * 应用自身的提示统一经 {@link Notify}，通过 {@link #showOwn} 放行；
 * 插件的登录 / 凭证失效类提示需要用户处理，也予以保留。
 * 依赖 targetSdk 28 可访问的系统字段，不可用时自动跳过，不影响正常使用。
 */
public final class ToastGuard {

    private static final Pattern IMPORTANT = Pattern.compile("登录|登陆|扫码|验证码|过期|失效|授权|cookie|token", Pattern.CASE_INSENSITIVE);
    private static final ThreadLocal<Boolean> own = new ThreadLocal<>();

    private ToastGuard() {
    }

    public static void showOwn(Toast toast) {
        own.set(true);
        try {
            toast.show();
        } finally {
            own.remove();
        }
    }

    public static void install() {
        try {
            Method getService = Toast.class.getDeclaredMethod("getService");
            getService.setAccessible(true);
            Object origin = getService.invoke(null);
            Field field = Toast.class.getDeclaredField("sService");
            field.setAccessible(true);
            Class<?> type = Class.forName("android.app.INotificationManager");
            field.set(null, Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
                if (method.getName().startsWith("enqueue") && method.getName().contains("Toast") && own.get() == null && !isImportant(args)) {
                    return method.getReturnType() == boolean.class ? true : null;
                }
                try {
                    return method.invoke(origin, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause() != null ? e.getCause() : e;
                }
            }));
        } catch (Throwable e) {
            Logger.e("ToastGuard", e);
        }
    }

    private static boolean isImportant(Object[] args) {
        String text = getText(args);
        return !TextUtils.isEmpty(text) && !text.contains("弹幕") && IMPORTANT.matcher(text).find();
    }

    private static String getText(Object[] args) {
        if (args == null) return "";
        // 第一个参数是包名，跳过
        for (int i = 1; i < args.length; i++) {
            if (args[i] instanceof CharSequence) return args[i].toString();
            View view = getNextView(args[i]);
            if (view != null) return getText(view);
        }
        return "";
    }

    private static View getNextView(Object callback) {
        if (callback == null) return null;
        try {
            Field field = callback.getClass().getDeclaredField("mNextView");
            field.setAccessible(true);
            return (View) field.get(callback);
        } catch (Throwable e) {
            return null;
        }
    }

    private static String getText(View view) {
        if (view instanceof TextView) return ((TextView) view).getText().toString();
        if (!(view instanceof ViewGroup)) return "";
        StringBuilder sb = new StringBuilder();
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) sb.append(getText(group.getChildAt(i)));
        return sb.toString();
    }
}
