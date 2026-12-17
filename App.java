package com.walow.nagham;

import android.app.Application;
import java.io.PrintWriter;
import java.io.StringWriter;

/** يحفظ سبب أي انهيار ليعرضه التطبيق عند التشغيل التالي. */
public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter w = new StringWriter();
                    e.printStackTrace(new PrintWriter(w));
                    getSharedPreferences("crash", 0).edit().putString("t", w.toString()).commit();
                } catch (Throwable x) { }
                if (old != null) old.uncaughtException(t, e);
            }
        });
    }
}
