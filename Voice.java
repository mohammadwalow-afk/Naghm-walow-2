package com.walow.nagham;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;

/**
 * المستمع الصوتي. يفضّل التعرف على الجهاز نفسه (بلا إنترنت) ويرجع لخدمة جوجل إذا لم تتوفر العربية.
 * وضع القيادة: يعيد الاستماع تلقائيا، ولا ينفذ إلا الأوامر القصيرة المسموح بها.
 */
public class Voice implements RecognitionListener {
    public interface Sink {
        /** يُنفَّذ نص طلب كامل (زر المايك). تعيد true إذا فُهم. */
        boolean onRequest(String text);
        /** نص في وضع القيادة. تعيد true إذا كان أمرا. */
        boolean onDrive(String text, boolean needWake);
        void onStatus(String s);
        void onListening(boolean on);
    }

    final Context ctx;
    final Sink sink;
    final Handler h = new Handler();
    SpeechRecognizer sr;
    boolean onDevice = true;   // نحاول الجهاز أولا
    boolean drive, wake = true, once, busy, muted;
    int failures;

    /** يكتم صوت «فتح المايك» أثناء الاستماع (إشعارات/نظام فقط، الموسيقى لا تُكتم). */
    void refreshMute() {
        boolean want = drive || once;
        if (want == muted) return;
        muted = want;
        android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        int[] streams = {android.media.AudioManager.STREAM_NOTIFICATION, android.media.AudioManager.STREAM_SYSTEM};
        for (int s : streams) {
            try { am.adjustStreamVolume(s, want ? android.media.AudioManager.ADJUST_MUTE : android.media.AudioManager.ADJUST_UNMUTE, 0); }
            catch (Throwable t) { }
        }
    }

    public Voice(Context c, Sink s) { ctx = c; sink = s; }

    public boolean isDrive() { return drive; }
    public boolean isOnDevice() { return sr != null && onDevice; }

    void make() {
        destroy();
        if (onDevice && Build.VERSION.SDK_INT >= 33) {
            try {
                Class<?> c = SpeechRecognizer.class;
                boolean ok = (Boolean) c.getMethod("isOnDeviceRecognitionAvailable", Context.class).invoke(null, ctx);
                if (ok) sr = (SpeechRecognizer) c.getMethod("createOnDeviceSpeechRecognizer", Context.class).invoke(null, ctx);
            } catch (Throwable t) { sr = null; }
        }
        if (sr == null) {
            onDevice = false;
            if (SpeechRecognizer.isRecognitionAvailable(ctx)) sr = SpeechRecognizer.createSpeechRecognizer(ctx);
        }
        if (sr != null) sr.setRecognitionListener(this);
    }

    void destroy() {
        if (sr != null) { try { sr.cancel(); sr.destroy(); } catch (Throwable t) { } sr = null; }
        busy = false;
    }

    void begin() {
        h.removeCallbacks(restart);
        if (!drive && !once) return;
        if (sr == null) make();
        if (sr == null) {
            sink.onStatus("⚠ لا توجد خدمة تعرف على الصوت في هاتفك");
            drive = false; once = false; sink.onListening(false);
            return;
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.getPackageName());
        try {
            busy = true;
            sr.startListening(i);
        } catch (Throwable t) {
            busy = false;
            destroy();
            if (drive) h.postDelayed(restart, 1500);
        }
    }

    final Runnable restart = new Runnable() { public void run() { begin(); } };

    public void listenOnce() {
        once = true;
        refreshMute();
        sink.onListening(true);
        sink.onStatus("🎙 تكلم الآن…");
        if (busy) { destroy(); }
        begin();
    }

    public void startDrive(boolean needWake) {
        wake = needWake;
        drive = true;
        refreshMute();
        sink.onListening(true);
        sink.onStatus("🎙 وضع القيادة يعمل" + (wake ? " — قل: نغم ثم الأمر" : ""));
        if (!busy) begin();
    }

    public void setWake(boolean w) { wake = w; }

    public void stopDrive() {
        drive = false;
        refreshMute();
        if (!once) { h.removeCallbacks(restart); destroy(); sink.onListening(false); }
        sink.onStatus("وضع القيادة متوقف");
    }

    public void shutdown() { drive = false; once = false; refreshMute(); h.removeCallbacks(restart); destroy(); }

    void next(long delay) {
        busy = false;
        if (drive) h.postDelayed(restart, delay);
        else if (!once) sink.onListening(false);
    }

    /* ===== RecognitionListener ===== */
    public void onReadyForSpeech(Bundle b) { failures = 0; }
    public void onBeginningOfSpeech() { }
    public void onRmsChanged(float v) { }
    public void onBufferReceived(byte[] b) { }
    public void onEndOfSpeech() { }
    public void onPartialResults(Bundle b) { }
    public void onEvent(int t, Bundle b) { }

    public void onResults(Bundle b) {
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        busy = false;
        if (r != null && r.size() > 0) {
            if (once) {
                once = false;
                boolean ok = false;
                for (String t : r) { if (sink.onRequest(t)) { ok = true; break; } }
                if (!ok) sink.onStatus("لم أفهم: «" + r.get(0) + "»");
                refreshMute();
                if (!drive) sink.onListening(false);
            } else if (drive) {
                boolean ok = false;
                for (String t : r) { if (sink.onDrive(t, wake)) { ok = true; break; } }
                sink.onStatus((ok ? "✅ أمر: «" : "سمعت: «") + r.get(0) + "»" + (ok ? "" : " — ليس أمرا"));
            }
        }
        next(250);
    }

    public void onError(int e) {
        busy = false;
        // 12/13: اللغة غير مدعومة على الجهاز ← نرجع لخدمة جوجل
        if ((e == 12 || e == 13 || e == 5) && onDevice) {
            onDevice = false;
            destroy();
            sink.onStatus("التعرف بلا إنترنت غير متاح للعربية، أستخدم خدمة جوجل");
            if (drive || once) h.postDelayed(restart, 400);
            return;
        }
        if (e == 9) {
            drive = false; once = false; refreshMute(); sink.onListening(false);
            sink.onStatus("⚠ أعطِ التطبيق إذن المايك من إعدادات الهاتف");
            return;
        }
        if (once) {
            once = false;
            refreshMute();
            sink.onStatus(e == 7 || e == 6 ? "لم أسمع شيئا" : "تعذر الاستماع (" + e + ")");
            if (!drive) sink.onListening(false);
        }
        if (e == 8 || e == 5) { destroy(); next(1200); return; }
        failures++;
        next(failures > 5 ? 2500 : 300);
    }
}
