package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Dial de sintonia: la escala se desliza bajo una aguja fija; se puede arrastrar. */
final class RadioDialView extends View {

    interface OnTune {
        void onTune(float value);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int accent;
    private float min = 87.5f, max = 108f, step = 0.1f, value = 87.5f;
    private float downX, downValue;
    private OnTune listener;

    RadioDialView(Context c, int accent) {
        super(c);
        this.accent = accent;
        setLayerType(LAYER_TYPE_SOFTWARE, null); // brillo de la aguja
    }

    void setListener(OnTune l) {
        listener = l;
    }

    void set(float min, float max, float step, float value) {
        this.min = min;
        this.max = max;
        this.step = step;
        this.value = value;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downValue = value;
            getParent().requestDisallowInterceptTouchEvent(true);
        } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            float v = downValue - (e.getX() - downX) / spacing() * step;
            v = Math.max(min, Math.min(max, min + Math.round((v - min) / step) * step));
            if (Math.abs(v - value) > step / 2 && listener != null) listener.onTune(v);
        }
        return true;
    }

    /** Pixeles entre dos marcas. */
    private float spacing() {
        return Math.max(10f, getWidth() / 45f);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), gap = spacing();
        float density = getResources().getDisplayMetrics().density;
        int marks = Math.round((max - min) / step);
        int current = Math.round((value - min) / step);
        int half = (int) (w / gap / 2) + 2;
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(14 * density);
        for (int i = Math.max(0, current - half); i <= Math.min(marks, current + half); i++) {
            float x = w / 2 + (i - current) * gap;
            float v = min + i * step;
            // FM: numero en cada MHz; AM: cada 100 kHz
            boolean major = step < 1 ? Math.round(v * 10) % 10 == 0 : Math.round(v) % 100 == 0;
            boolean mid = step < 1 ? Math.round(v * 10) % 5 == 0 : Math.round(v) % 50 == 0;
            float len = major ? h * 0.42f : mid ? h * 0.3f : h * 0.18f;
            p.setColor(0xFFFFFFFF);
            p.setAlpha((int) (255 * Math.max(0.15f, 1 - Math.abs(x - w / 2) / (w * 0.55f))));
            p.setStrokeWidth((major ? 2.5f : 1.5f) * density);
            c.drawLine(x, h * 0.62f - len, x, h * 0.62f, p);
            if (major) c.drawText(String.valueOf(Math.round(v)), x, h * 0.92f, p);
        }
        p.setColor(accent);
        p.setStrokeWidth(4 * density);
        p.setShadowLayer(10 * density, 0, 0, accent);
        c.drawLine(w / 2, h * 0.06f, w / 2, h * 0.68f, p);
        c.drawCircle(w / 2, h * 0.08f, 5 * density, p);
        p.clearShadowLayer();
    }
}
