package com.walow.nagham;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/** استدعاءات واجهات أحدث عبر الانعكاس حتى يُبنى التطبيق بأي نسخة SDK. */
public class Compat {
    public static final String CHANNEL = "nagham_play";

    public static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Class<?> cc = Class.forName("android.app.NotificationChannel");
            Object ch = cc.getConstructor(String.class, CharSequence.class, int.class).newInstance(CHANNEL, "تشغيل نغم", 2);
            cc.getMethod("setShowBadge", boolean.class).invoke(ch, false);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationManager.class.getMethod("createNotificationChannel", cc).invoke(nm, ch);
        } catch (Throwable t) { }
    }

    public static Notification.Builder builder(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Constructor<Notification.Builder> k = Notification.Builder.class.getConstructor(Context.class, String.class);
                return k.newInstance(c, CHANNEL);
            } catch (Throwable t) { }
        }
        return new Notification.Builder(c);
    }

    public static void startService(Context c, Intent i) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Method m = Context.class.getMethod("startForegroundService", Intent.class);
                m.invoke(c, i);
            } else c.startService(i);
        } catch (Throwable t) {
            try { c.startService(i); } catch (Throwable t2) { }
        }
    }
}
