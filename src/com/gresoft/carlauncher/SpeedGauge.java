package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Velocimetro circular de 0 a 220 km/h dibujado con Canvas (sin imagenes, casi sin memoria). */
final class SpeedGauge extends View {

    private static final float MAX = 220f, START = 135f, SWEEP = 270f;
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG), tick = new Paint(Paint.ANTI_ALIAS_FLAG),
            txt = new Paint(Paint.ANTI_ALIAS_FLAG), needle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float shown, target;
    private final int accent;

    SpeedGauge(Context c, int accent) {
        super(c);
        this.accent = accent;
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        tick.setStrokeWidth(3f);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        needle.setStrokeWidth(6f);
        needle.setStrokeCap(Paint.Cap.ROUND);
    }

    void setSpeed(float kmh) {
        target = Math.max(0f, Math.min(MAX, kmh));
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas c) {
        shown += (target - shown) * 0.18f;
        boolean moving = Math.abs(target - shown) > 0.3f;
        if (!moving) shown = target;
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f - 18f, cx = w / 2f, cy = h / 2f;
        float sw = r * 0.09f;
        arc.setStrokeWidth(sw);
        box.set(cx - r, cy - r, cx + r, cy + r);
        arc.setColor(0x33FFFFFF);
        c.drawArc(box, START, SWEEP, false, arc);
        arc.setColor(accent);
        c.drawArc(box, START, SWEEP * shown / MAX, false, arc);
        txt.setColor(0xCCFFFFFF);
        txt.setTextSize(r * 0.1f);
        for (int v = 0; v <= 220; v += 20) {
            double a = Math.toRadians(START + SWEEP * v / MAX);
            float x1 = cx + (float) Math.cos(a) * (r - sw * 1.2f), y1 = cy + (float) Math.sin(a) * (r - sw * 1.2f);
            float x2 = cx + (float) Math.cos(a) * (r - sw * 2.2f), y2 = cy + (float) Math.sin(a) * (r - sw * 2.2f);
            tick.setColor(0x88FFFFFF);
            c.drawLine(x1, y1, x2, y2, tick);
            float tx = cx + (float) Math.cos(a) * (r - sw * 3.6f), ty = cy + (float) Math.sin(a) * (r - sw * 3.6f);
            c.drawText(String.valueOf(v), tx, ty + r * 0.035f, txt);
        }
        double a = Math.toRadians(START + SWEEP * shown / MAX);
        needle.setColor(accent);
        c.drawLine(cx, cy, cx + (float) Math.cos(a) * (r - sw * 4.2f), cy + (float) Math.sin(a) * (r - sw * 4.2f), needle);
        txt.setColor(0xFFFFFFFF);
        txt.setTextSize(r * 0.5f);
        c.drawText(String.valueOf(Math.round(shown)), cx, cy + r * 0.62f, txt);
        txt.setColor(0x99FFFFFF);
        txt.setTextSize(r * 0.14f);
        c.drawText("km/h", cx, cy + r * 0.82f, txt);
        if (moving) postInvalidateOnAnimation();
    }
}
