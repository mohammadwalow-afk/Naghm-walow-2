package com.walow.nagham;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** قرص دي في دي يدور */
public class DiscView extends View {
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public int accent = 0xFFFF4F9A;

    public DiscView(Context c) { super(c); }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 4;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new SweepGradient(cx, cy, new int[]{0xFFE8E8F4, 0xFF8FB8FF, 0xFFF2C6FF, 0xFFB9FFE2, 0xFFFFE9A8, 0xFFE8E8F4, 0xFF8FB8FF, 0xFFF2C6FF, 0xFFB9FFE2, 0xFFFFE9A8, 0xFFE8E8F4}, null));
        c.drawCircle(cx, cy, r, p);
        p.setShader(null);
        p.setColor(0x33000000);
        for (int i = 1; i < 6; i++) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f); c.drawCircle(cx, cy, r * (0.3f + i * 0.11f), p); }
        p.setStyle(Paint.Style.FILL);
        p.setColor(accent);
        c.drawCircle(cx, cy, r * 0.28f, p);
        p.setColor(0xFF1A1030);
        c.drawCircle(cx, cy, r * 0.09f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(0x66FFFFFF);
        c.drawCircle(cx, cy, r, p);
    }
}
