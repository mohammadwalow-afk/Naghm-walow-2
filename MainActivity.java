package com.walow.nagham;

import android.Manifest;
import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity implements PlayerService.Ui {
    PlayerService svc;
    Handler h = new Handler();
    LinearLayout root;
    GradientDrawable bg;
    DiscView disc;
    ObjectAnimator spin;
    TextView title, artist, tCur, tTot, status, mic;
    SeekBar seek;
    Button bPlay, bFav;
    ListView list;
    EditText input;
    CheckBox cDrive, cWake;
    Spinner sleep;
    boolean favOnly, dragging;
    final List<Song> shown = new ArrayList<Song>();
    BaseAdapter adapter;
    float dp;

    static final int[][] PAL = {
            {0xFF2B1055, 0xFF7597DE, 0xFFD53369}, {0xFF0F2027, 0xFF2C5364, 0xFF4CA1AF},
            {0xFF42275A, 0xFF734B6D, 0xFFE96443}, {0xFF1D4350, 0xFF2BC0E4, 0xFFA43931},
            {0xFF141E30, 0xFF243B55, 0xFF6A11CB}, {0xFF3A1C71, 0xFFD76D77, 0xFFFFAF7B}};

    int dp(int v) { return (int) (v * dp + .5f); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        setTitle("نغم والو");
        try { buildUi(); } catch (Throwable e) { showErr(e); return; }
        if (!showSavedCrash()) {
            try { askPermissions(); } catch (Throwable e) { status.setText("خطأ: " + e); }
        }
    }

    void showErr(Throwable e) {
        java.io.StringWriter w = new java.io.StringWriter();
        e.printStackTrace(new java.io.PrintWriter(w));
        ScrollView sv = new ScrollView(this);
        TextView t = new TextView(this);
        t.setText("حدث خطأ أثناء فتح الواجهة. صوّر هذه الشاشة وأرسلها:\n\n" + w);
        t.setTextSize(11); t.setPadding(dp(12), dp(40), dp(12), dp(12)); t.setTextIsSelectable(true);
        sv.addView(t);
        setContentView(sv);
    }

    /** يعرض سبب آخر انهيار، ولا يشغّل الخدمة إلا بعد أن تضغط «متابعة». */
    boolean showSavedCrash() {
        final android.content.SharedPreferences sp = getSharedPreferences("crash", 0);
        String c = sp.getString("t", null);
        if (c == null) return false;
        sp.edit().remove("t").commit();
        if (c.length() > 1800) c = c.substring(0, 1800);
        new AlertDialog.Builder(this).setTitle("سبب آخر انهيار — صوّره وأرسله").setMessage(c)
                .setCancelable(false)
                .setPositiveButton("متابعة", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        try { askPermissions(); } catch (Throwable e) { status.setText("خطأ: " + e); }
                    }
                }).show();
        return true;
    }

    /* ===== الأذونات ===== */
    void askPermissions() {
        List<String> need = new ArrayList<String>();
        String[] want = {Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"};
        if (Build.VERSION.SDK_INT >= 23)
            for (String p : want) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (need.isEmpty()) startAll();
        else requestPermissions(need.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { startAll(); }

    boolean has(String p) { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    void startAll() {
        try {
            Intent i = new Intent(this, PlayerService.class);
            Compat.startService(this, i);
            bindService(i, conn, BIND_AUTO_CREATE);
        } catch (Throwable e) { status.setText("تعذر بدء الخدمة: " + e); }
    }

    final ServiceConnection conn = new ServiceConnection() {
        public void onServiceConnected(ComponentName n, IBinder s) {
            svc = ((PlayerService.B) s).get();
            svc.ui = MainActivity.this;
            if (svc.all.isEmpty()) svc.scan();
            cDrive.setChecked(svc.voice.isDrive());
            onChange();
            if (!svc.status.isEmpty()) status.setText(svc.status);
        }
        public void onServiceDisconnected(ComponentName n) { svc = null; }
    };

    @Override protected void onDestroy() {
        if (svc != null) { svc.ui = null; try { unbindService(conn); } catch (Throwable t) { } }
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        h.post(tick);
    }

    @Override protected void onPause() {
        h.removeCallbacks(tick);
        super.onPause();
    }

    /* ===== الواجهة ===== */
    TextView tv(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    Button btn(String s, int size) {
        Button b = new Button(this);
        b.setText(s); b.setTextSize(size); b.setTextColor(Color.WHITE); b.setAllCaps(false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x33FFFFFF); g.setCornerRadius(dp(26));
        b.setBackground(g);
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    void buildUi() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON * 0);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(14), dp(30), dp(14), dp(8));
        bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, PAL[0]);
        root.setBackground(bg);
        setContentView(root);
        animateBg();

        TextView name = tv("🎵 نغم والو  v3", 22, Color.WHITE, true);
        name.setGravity(Gravity.CENTER);
        root.addView(name);

        disc = new DiscView(this);
        root.addView(disc, lp(dp(170), dp(170), Gravity.CENTER_HORIZONTAL, 8, 4));
        spin = ObjectAnimator.ofFloat(disc, "rotation", 0, 360);
        spin.setDuration(5000); spin.setInterpolator(new android.view.animation.LinearInterpolator());
        spin.setRepeatCount(ValueAnimator.INFINITE);
        spin.start(); spin.pause();

        title = tv("اضغط ▶ أو قل ما تريد", 18, Color.WHITE, true);
        title.setGravity(Gravity.CENTER); title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        artist = tv("", 14, 0xCCFFFFFF, false);
        artist.setGravity(Gravity.CENTER);
        root.addView(title); root.addView(artist);

        LinearLayout sr = new LinearLayout(this);
        sr.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        sr.setGravity(Gravity.CENTER_VERTICAL);
        tCur = tv("0:00", 12, Color.WHITE, false);
        tTot = tv("0:00", 12, Color.WHITE, false);
        seek = new SeekBar(this);
        sr.addView(tCur);
        sr.addView(seek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        sr.addView(tTot);
        root.addView(sr);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) tCur.setText(Cmd.clock(v)); }
            public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            public void onStopTrackingTouch(SeekBar s) { dragging = false; if (svc != null) svc.seek(s.getProgress()); }
        });

        LinearLayout ctl = new LinearLayout(this);
        ctl.setGravity(Gravity.CENTER);
        ctl.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        Button prev = btn("⏮", 20); bPlay = btn("▶", 24); Button next = btn("⏭", 20);
        bFav = btn("☆", 20);
        ctl.addView(prev, cw()); ctl.addView(bPlay, cw()); ctl.addView(next, cw()); ctl.addView(bFav, cw());
        root.addView(ctl);
        prev.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (svc != null) svc.prev(); } });
        next.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (svc != null) svc.next(); } });
        bPlay.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (svc != null) svc.toggle(); } });
        bFav.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (svc != null && svc.cur != null) svc.setFav(svc.cur, !svc.cur.fav); } });

        LinearLayout vr = new LinearLayout(this);
        vr.setGravity(Gravity.CENTER_VERTICAL);
        input = new EditText(this);
        input.setHint("اكتب طلبك… مثال: فيروز ثم رقم 3");
        input.setHintTextColor(0x88FFFFFF); input.setTextColor(Color.WHITE); input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        mic = tv("🎙", 26, Color.WHITE, false);
        mic.setPadding(dp(14), dp(4), dp(14), dp(4));
        GradientDrawable mg = new GradientDrawable(); mg.setShape(GradientDrawable.OVAL); mg.setColor(0x55FFFFFF);
        mic.setBackground(mg);
        vr.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        vr.addView(mic);
        root.addView(vr);
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int a, android.view.KeyEvent e) {
                String t = input.getText().toString().trim();
                if (svc != null && t.length() > 0) { svc.onRequest(t); input.setText(""); }
                return true;
            }
        });
        mic.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (svc == null) return;
                if (!has(Manifest.permission.RECORD_AUDIO)) { askPermissions(); return; }
                svc.voice.listenOnce();
            }
        });

        LinearLayout opt = new LinearLayout(this);
        opt.setGravity(Gravity.CENTER_VERTICAL);
        cDrive = new CheckBox(this); cDrive.setText("🚗 وضع القيادة"); cDrive.setTextColor(Color.WHITE);
        cWake = new CheckBox(this); cWake.setText("كلمة «نغم»"); cWake.setTextColor(Color.WHITE); cWake.setChecked(true);
        sleep = new Spinner(this);
        ArrayAdapter<String> sa = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item,
                new String[]{"⏰ بدون مؤقت", "15 دقيقة", "30 دقيقة", "45 دقيقة", "60 دقيقة", "90 دقيقة"});
        sa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sleep.setAdapter(sa);
        opt.addView(cDrive); opt.addView(cWake);
        root.addView(opt);
        root.addView(sleep);
        final int[] mins = {0, 15, 30, 45, 60, 90};
        sleep.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            int last = 0;
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { if (pos != last && svc != null) svc.setSleep(mins[pos]); last = pos; }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        cDrive.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) {
                if (svc == null) return;
                if (on && !has(Manifest.permission.RECORD_AUDIO)) { cDrive.setChecked(false); askPermissions(); return; }
                if (on) svc.voice.startDrive(cWake.isChecked()); else svc.voice.stopDrive();
            }
        });
        cWake.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) { if (svc != null) svc.voice.setWake(on); }
        });

        status = tv("", 12, 0xFFFFE9A8, false);
        status.setGravity(Gravity.CENTER);
        root.addView(status);

        LinearLayout lh = new LinearLayout(this);
        final Button all = btn("الكل", 13), fv = btn("★ المفضلة", 13), rescan = btn("↻ تحديث", 13);
        lh.addView(all, cw()); lh.addView(fv, cw()); lh.addView(rescan, cw());
        root.addView(lh);
        all.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { favOnly = false; refreshList(); } });
        fv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { favOnly = true; refreshList(); } });
        rescan.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (svc != null) svc.scan(); } });

        list = new ListView(this);
        list.setDividerHeight(0);
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View v, ViewGroup g) {
                TextView t = v instanceof TextView ? (TextView) v : new TextView(MainActivity.this);
                Song s = shown.get(i);
                t.setTextColor(s == (svc == null ? null : svc.cur) ? 0xFFFFE9A8 : Color.WHITE);
                t.setTextSize(15);
                t.setPadding(dp(8), dp(10), dp(8), dp(10));
                String a = s.artist();
                t.setText((s.fav ? "★ " : "") + s.no + " · " + s.title() + (a.length() > 0 ? "  —  " + a : ""));
                return t;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int i, long id) { if (svc != null) { svc.pending.clear(); svc.play(shown.get(i), true); } }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int i, long id) { menu(shown.get(i)); return true; }
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    LinearLayout.LayoutParams cw() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(52), 1);
        l.setMargins(dp(4), dp(4), dp(4), dp(4));
        return l;
    }

    LinearLayout.LayoutParams lp(int w, int hh, int grav, int top, int bot) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, hh);
        l.gravity = grav; l.topMargin = dp(top); l.bottomMargin = dp(bot);
        return l;
    }

    void menu(final Song s) {
        new AlertDialog.Builder(this).setTitle(s.title())
                .setItems(new String[]{s.fav ? "إزالة من المفضلة" : "★ أضف للمفضلة", "تسمية الأغنية باسم مختصر"},
                        new android.content.DialogInterface.OnClickListener() {
                            public void onClick(android.content.DialogInterface d, int w) {
                                if (w == 0) svc.setFav(s, !s.fav);
                                else {
                                    final EditText e = new EditText(MainActivity.this);
                                    e.setText(s.nick);
                                    new AlertDialog.Builder(MainActivity.this).setTitle("اسم تناديه به").setView(e)
                                            .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                                                public void onClick(android.content.DialogInterface d2, int w2) { svc.setNick(s, e.getText().toString()); }
                                            }).setNegativeButton("إلغاء", null).show();
                                }
                            }
                        }).show();
    }

    void animateBg() {
        final ArgbEvaluator ev = new ArgbEvaluator();
        ValueAnimator a = ValueAnimator.ofFloat(0, PAL.length);
        a.setDuration(PAL.length * 9000L);
        a.setInterpolator(new android.view.animation.LinearInterpolator());
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator v) {
                float x = (Float) v.getAnimatedValue();
                int i = (int) x; float f = x - i;
                int[] A = PAL[i % PAL.length], B2 = PAL[(i + 1) % PAL.length];
                int[] c = new int[3];
                for (int k = 0; k < 3; k++) c[k] = (Integer) ev.evaluate(f, A[k], B2[k]);
                bg.setColors(c);
                if (disc != null) { disc.accent = c[2]; disc.invalidate(); }
            }
        });
        a.start();
    }

    /* ===== تحديث الحالة ===== */
    void refreshList() {
        shown.clear();
        if (svc != null) for (Song s : svc.all) if (!favOnly || s.fav) shown.add(s);
        adapter.notifyDataSetChanged();
    }

    public void onChange() {
        if (svc == null) return;
        refreshList();
        Song c = svc.cur;
        title.setText(c == null ? (svc.all.isEmpty() ? "لا توجد أغان — اضغط ↻ تحديث" : "اضغط ▶ أو قل ما تريد") : c.title());
        title.setSelected(true);
        artist.setText(c == null ? "" : c.artist());
        bPlay.setText(svc.isPlaying() ? "⏸" : "▶");
        bFav.setText(c != null && c.fav ? "★" : "☆");
        mic.setText(svc.listening ? "🔴" : "🎙");
        if (svc.isPlaying()) { if (spin.isPaused()) spin.resume(); } else if (spin.isRunning() && !spin.isPaused()) spin.pause();
    }

    public void onMsg(String s) { status.setText(s); }

    final Runnable tick = new Runnable() {
        public void run() {
            if (svc != null) {
                int d = svc.dur(), p = svc.pos();
                if (!dragging) { seek.setMax(Math.max(d, 1)); seek.setProgress(p); tCur.setText(Cmd.clock(p)); }
                tTot.setText(Cmd.clock(d));
                if (svc.isPlaying() && spin.isPaused()) spin.resume();
            }
            h.postDelayed(this, 500);
        }
    };
}
