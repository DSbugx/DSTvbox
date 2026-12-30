package com.github.tvbox.osc.util;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.regex.Pattern;

/**
 * Intercepts and suppresses unsolicited danmu-matching Toasts emitted by third-party spider JARs
 * (e.g. "算法精准：云初令（臻彩） 第16集 13940条 QY") without affecting normal app Toasts.
 */
public final class V75ToastFilter {
    private static final Pattern DANMU_COUNT_PATTERN =
            Pattern.compile("\\d+\\s*条\\s*(QY|TX|YK|MG|BL|AQY|BILI|IQY|弹幕)", Pattern.CASE_INSENSITIVE);
    private static volatile boolean installed = false;

    private V75ToastFilter() {
    }

    public static void install() {
        if (installed) return;
        installed = true;
        try {
            Method getService = Toast.class.getDeclaredMethod("getService");
            getService.setAccessible(true);
            final Object originalService = getService.invoke(null);
            if (originalService == null) return;

            Class<?> iNotificationManager = Class.forName("android.app.INotificationManager");
            Object proxyService = Proxy.newProxyInstance(
                    iNotificationManager.getClassLoader(),
                    new Class<?>[]{iNotificationManager},
                    new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                            if (method != null && "enqueueToast".equals(method.getName()) && args != null && args.length >= 2) {
                                String text = extractToastText(args[1]);
                                if (shouldBlock(text)) {
                                    AppLogRecorder.get().record("V75ToastFilter", "Blocked spider danmu toast: " + text);
                                    return null;
                                }
                            }
                            return method.invoke(originalService, args);
                        }
                    });

            Field sServiceField = Toast.class.getDeclaredField("sService");
            sServiceField.setAccessible(true);
            sServiceField.set(null, proxyService);
        } catch (Throwable ignored) {
            // Gracefully degrade on restricted ROMs
        }
    }

    private static boolean shouldBlock(String text) {
        if (text == null || text.isEmpty()) return false;
        if (text.contains("算法精准")
                || text.contains("算法匹配")
                || text.contains("智能匹配")
                || text.contains("弹幕已")
                || text.contains("弹幕加载")
                || text.contains("条弹幕")) {
            return true;
        }
        return DANMU_COUNT_PATTERN.matcher(text).find();
    }

    private static String extractToastText(Object tnCallback) {
        if (tnCallback == null) return null;
        try {
            Field nextViewField = null;
            Class<?> cls = tnCallback.getClass();
            while (cls != null && nextViewField == null) {
                try {
                    nextViewField = cls.getDeclaredField("mNextView");
                } catch (NoSuchFieldException ignored) {
                    cls = cls.getSuperclass();
                }
            }
            if (nextViewField == null) return null;
            nextViewField.setAccessible(true);
            Object v = nextViewField.get(tnCallback);
            if (v instanceof View) {
                return findFirstText((View) v);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String findFirstText(View view) {
        if (view instanceof TextView) {
            CharSequence cs = ((TextView) view).getText();
            if (cs != null && cs.length() > 0) {
                return cs.toString();
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                String t = findFirstText(vg.getChildAt(i));
                if (t != null) return t;
            }
        }
        return null;
    }
}
