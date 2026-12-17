package com.walow.nagham;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.MediaStore;
import java.util.*;

/** قلب التطبيق: يشغّل الأغاني ويبقى حيا في الخلفية، ويستمع للأوامر. */
public class PlayerService extends Service implements Voice.Sink {
    public interface Ui { void onChange(); void onMsg(String s); }

    public class B extends Binder { PlayerService get() { return PlayerService.this; } }
    final IBinder binder = new B();

    public final List<Song> all = new ArrayList<Song>();
    final LinkedList<Song> pending = new LinkedList<Song>();
    final ArrayList<Song> hist = new ArrayList<Song>();
    public Song cur;
    MediaPlayer mp;
    boolean prepared, want, ducked, interrupted;
    float duck = 1f;
    public Ui ui;
    SharedPreferences sp;
    Handler h = new Handler();
    AudioManager am;
    MediaSession ms;
    public Voice voice;
    public String status = "";
    public boolean listening;
    long sleepAt;
    boolean ok, micFg;

    @Override public IBinder onBind(Intent i) { return binder; }

    @Override public void onCreate() {
        super.onCreate();
        sp = getSharedPreferences("nagham", MODE_PRIVATE);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        Compat.channel(this);
        ms = new MediaSession(this, "NaghamWalow");
        ms.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        ms.setCallback(new MediaSession.Callback() {
            public void onPlay() { resume(); }
            public void onPause() { pause(); }
            public void onSkipToNext() { next(); }
            public void onSkipToPrevious() { prev(); }
            public void onStop() { pause(); }
        });
        ms.setActive(true);
        voice = new Voice(this, this);
        fg();
        scan();
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        String a = i == null ? null : i.getAction();
        if ("PP".equals(a)) toggle();
        else if ("NEXT".equals(a)) next();
        else if ("PREV".equals(a)) prev();
        else if ("QUIT".equals(a)) { quit(); return START_NOT_STICKY; }
        return START_STICKY;
    }

    void quit() {
        voice.shutdown();
        releaseMp();
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() {
        voice.shutdown();
        releaseMp();
        ms.release();
        super.onDestroy();
    }

    /* ===== مسح الأغاني ===== */
    public void scan() {
        all.clear();
        try {
            Cursor c = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.ARTIST,
                            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA},
                    MediaStore.Audio.Media.DURATION + ">30000", null, null);
            if (c != null) {
                Set<String> favs = sp.getStringSet("fav", new HashSet<String>());
                while (c.moveToNext()) {
                    String path = c.getString(4) == null ? "" : c.getString(4).toLowerCase(Locale.ROOT);
                    if (path.contains("/ringtones/") || path.contains("/notifications/") || path.contains("/alarms/")
                            || path.contains("voice notes") || path.contains("/recordings/") || path.contains("whatsapp audio")) continue;
                    Song s = new Song();
                    s.id = c.getLong(0);
                    s.file = c.getString(1) == null ? "" : c.getString(1);
                    String a = c.getString(2);
                    s.artistTag = (a == null || a.contains("unknown")) ? "" : a;
                    s.dur = c.getLong(3);
                    s.nick = sp.getString("n_" + s.id, "");
                    s.fav = favs.contains(String.valueOf(s.id));
                    all.add(s);
                }
                c.close();
            }
        } catch (Throwable t) { say("تعذر قراءة الأغاني: " + t.getMessage()); }
        Collections.sort(all, new Comparator<Song>() {
            public int compare(Song a, Song b) { return natural(Cmd.norm(a.title()), Cmd.norm(b.title())); }
        });
        for (int i = 0; i < all.size(); i++) all.get(i).no = i + 1;
        changed();
    }

    /** ترتيب طبيعي: 2 قبل 10 */
    static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                int i2 = i, j2 = j;
                while (i2 < a.length() && Character.isDigit(a.charAt(i2))) i2++;
                while (j2 < b.length() && Character.isDigit(b.charAt(j2))) j2++;
                String p = a.substring(i, i2).replaceFirst("^0+(?=.)", ""), q = b.substring(j, j2).replaceFirst("^0+(?=.)", "");
                if (p.length() != q.length()) return p.length() - q.length();
                int d = p.compareTo(q);
                if (d != 0) return d;
                i = i2; j = j2;
            } else {
                if (x != y) return x - y;
                i++; j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }

    /* ===== التشغيل ===== */
    void releaseMp() {
        if (mp != null) { try { mp.release(); } catch (Throwable t) { } mp = null; }
        prepared = false;
    }

    public void play(Song s, boolean push) {
        if (s == null) return;
        if (cur != null && push && cur != s) { hist.add(cur); if (hist.size() > 60) hist.remove(0); }
        releaseMp();
        cur = s;
        want = true;
        am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        try {
            mp = new MediaPlayer();
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setDataSource(this, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, s.id));
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer m) { prepared = true; applyVol(); if (want) m.start(); refresh(); }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer m) { next(); }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer m, int w, int e) { say("تعذر تشغيل: " + (cur == null ? "" : cur.title())); h.post(new Runnable() { public void run() { next(); } }); return true; }
            });
            mp.prepareAsync();
        } catch (Throwable t) { say("تعذر تشغيل الأغنية"); }
        refresh();
    }

    public void next() {
        Song n = pending.isEmpty() ? autoNext() : pending.removeFirst();
        if (n != null) play(n, true);
    }

    Song autoNext() {
        if (all.isEmpty()) return null;
        int i = cur == null ? -1 : all.indexOf(cur);
        return all.get((i + 1) % all.size());
    }

    public void prev() {
        if (mp != null && prepared && mp.getCurrentPosition() > 4000) { mp.seekTo(0); return; }
        if (!hist.isEmpty()) play(hist.remove(hist.size() - 1), false);
        else if (mp != null && prepared) mp.seekTo(0);
    }

    public void pause() {
        want = false;
        if (mp != null && prepared && mp.isPlaying()) mp.pause();
        refresh();
    }

    public void resume() {
        if (cur == null) { next(); return; }
        want = true;
        am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        if (mp != null && prepared) mp.start();
        refresh();
    }

    public void toggle() { if (isPlaying()) pause(); else resume(); }
    public boolean isPlaying() { try { return mp != null && prepared && mp.isPlaying(); } catch (Throwable t) { return false; } }
    public int pos() { try { return mp != null && prepared ? mp.getCurrentPosition() : 0; } catch (Throwable t) { return 0; } }
    public int dur() { try { return mp != null && prepared ? mp.getDuration() : 0; } catch (Throwable t) { return 0; } }
    public void seek(int ms) { if (mp != null && prepared) mp.seekTo(ms); }

    void applyVol() { if (mp != null) try { mp.setVolume(duck, duck); } catch (Throwable t) { } }

    /** رفع/خفض صوت الهاتف نفسه */
    void sysVol(boolean up) {
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
    }

    final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        public void onAudioFocusChange(int f) {
            // أثناء الاستماع (وضع القيادة أو المايك) لا نتوقف ولا نخفض الصوت بسبب مستمعنا نفسه
            if (f != AudioManager.AUDIOFOCUS_GAIN && voice != null && (listening || voice.isDrive())) {
                duck = 1f; applyVol();
                if (want && mp != null && prepared && !isPlaying()) { try { mp.start(); } catch (Throwable t) { } refresh(); }
                return;
            }
            if (f == AudioManager.AUDIOFOCUS_LOSS) { pause(); }
            else if (f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                // المايك الخاص بنا قد يطلب التركيز، فلا نتوقف بسببه بل نخفض الصوت قليلا
                if (listening || f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) { duck = .4f; applyVol(); }
                else if (isPlaying()) { interrupted = true; mp.pause(); refresh(); }
            } else if (f == AudioManager.AUDIOFOCUS_GAIN) {
                duck = 1f; applyVol();
                if (interrupted && want) { interrupted = false; if (mp != null && prepared) mp.start(); refresh(); }
            }
        }
    };

    /* ===== المفضلة والأسماء ===== */
    public void setFav(Song s, boolean v) {
        s.fav = v;
        Set<String> f = new HashSet<String>();
        for (Song x : all) if (x.fav) f.add(String.valueOf(x.id));
        sp.edit().putStringSet("fav", f).apply();
        changed();
    }

    public void setNick(Song s, String n) {
        s.nick = n == null ? "" : n.trim();
        sp.edit().putString("n_" + s.id, s.nick).apply();
        changed();
    }

    /* ===== المؤقت ===== */
    final Runnable sleepRun = new Runnable() {
        public void run() { sleepAt = 0; pause(); say("😴 انتهى المؤقت وتوقفت الموسيقى"); changed(); }
    };

    public void setSleep(int min) {
        h.removeCallbacks(sleepRun);
        if (min <= 0) { sleepAt = 0; say("أُلغي المؤقت"); }
        else { sleepAt = System.currentTimeMillis() + min * 60000L; h.postDelayed(sleepRun, min * 60000L); say("⏰ ستتوقف الموسيقى بعد " + min + " دقيقة"); }
        changed();
    }

    public long sleepLeft() { return sleepAt == 0 ? 0 : Math.max(0, sleepAt - System.currentTimeMillis()); }

    /* ===== الأوامر ===== */
    void doCmd(String k) {
        if (k.equals("stop")) pause();
        else if (k.equals("play")) resume();
        else if (k.equals("next")) next();
        else if (k.equals("prev")) prev();
        else if (k.equals("up")) sysVol(true);
        else if (k.equals("down")) sysVol(false);
    }

    static String label(String k) {
        if (k.equals("stop")) return "⏸ إيقاف";
        if (k.equals("play")) return "▶ متابعة";
        if (k.equals("next")) return "⏭ التالية";
        if (k.equals("prev")) return "⏮ السابقة";
        if (k.equals("up")) return "🔊 رفع الصوت";
        return "🔉 خفض الصوت";
    }

    /** طلب كامل من المستخدم (مايك أو كتابة). */
    public boolean onRequest(final String text) {
        if (Cmd.cancelTimer(text)) { setSleep(0); return true; }
        int m = Cmd.sleepMinutes(text, false);
        if (m > 0) { setSleep(m); return true; }
        String k = Cmd.driveCmd(text, false);
        if (k != null) { doCmd(k); say(label(k)); return true; }
        String n = Cmd.norm(text);
        if (n.contains("مفضل") && n.matches(".*(اضف|ضيف|حط|احفظ|اضافه).*")) {
            if (cur != null) { setFav(cur, true); say("★ أُضيفت للمفضلة: " + cur.title()); return true; }
        }
        Cmd.Result r = Cmd.parse(text, all);
        if (r.found.isEmpty()) { say("لم أجد: «" + text + "»"); return false; }
        pending.clear();
        for (int i = 1; i < r.found.size(); i++) pending.add(r.found.get(i));
        play(r.found.get(0), true);
        say("▶ " + r.found.size() + " أغنية" + (r.missing.isEmpty() ? "" : " — لم أجد: " + join(r.missing)));
        return true;
    }

    static String join(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) { if (b.length() > 0) b.append("، "); b.append(s); }
        return b.toString();
    }

    /** نص سمعه وضع القيادة: أوامر قصيرة فقط. */
    public boolean onDrive(String text, boolean needWake) {
        String k = Cmd.driveCmd(text, needWake);
        if (k != null) { doCmd(k); say(label(k)); return true; }
        if (Cmd.cancelTimer(text) && Cmd.afterWake(text, needWake) != null) { setSleep(0); return true; }
        int m = Cmd.sleepMinutes(text, needWake);
        if (m > 0 && Cmd.afterWake(text, needWake) != null) { setSleep(m); return true; }
        return false;
    }

    public void onStatus(String s) { say(s); }

    public void onListening(boolean on) {
        listening = on;
        if (!on) { duck = 1f; applyVol(); }
        micFg = on || voice.isDrive();
        fg();
        changed();
    }

    /** يبدأ/يحدّث الخدمة الأمامية. نوع المايك لا يُضاف إلا بعد منح إذن المايك فعلا. */
    void fg() {
        Notification n = notif();
        if (Build.VERSION.SDK_INT >= 29) {
            int type = 2; // mediaPlayback
            if (micFg && checkSelfPermission("android.permission.RECORD_AUDIO") == android.content.pm.PackageManager.PERMISSION_GRANTED) type |= 128;
            try {
                Service.class.getMethod("startForeground", int.class, Notification.class, int.class).invoke(this, 7, n, type);
                return;
            } catch (Throwable t) { }
        }
        try { startForeground(7, n); } catch (Throwable t) { say("تعذر بدء الخدمة: " + t); }
    }

    void say(String s) { status = s; if (ui != null) ui.onMsg(s); }
    void changed() { if (ui != null) ui.onChange(); }

    /* ===== الإشعار وجلسة الوسائط ===== */
    void refresh() {
        PlaybackState.Builder b = new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP)
                .setState(isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, pos(), 1f);
        ms.setPlaybackState(b.build());
        try { ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(7, notif()); } catch (Throwable t) { }
        changed();
    }

    PendingIntent act(String a, int code) {
        Intent i = new Intent(this, PlayerService.class).setAction(a);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getService(this, code, i, fl);
    }

    Notification notif() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        Notification.Builder b = Compat.builder(this)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(cur == null ? "نغم والو" : cur.title())
                .setContentText(cur == null ? "جاهز" : cur.artist())
                .setContentIntent(open)
                .setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        b.addAction(android.R.drawable.ic_media_previous, "السابقة", act("PREV", 1));
        b.addAction(isPlaying() ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, "تشغيل/إيقاف", act("PP", 2));
        b.addAction(android.R.drawable.ic_media_next, "التالية", act("NEXT", 3));
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "إغلاق", act("QUIT", 4));
        b.setStyle(new Notification.MediaStyle().setMediaSession(ms.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }
}
