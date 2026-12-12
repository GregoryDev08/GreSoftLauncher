package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Caratula grande con el vinilo asomando por un lado; el vinilo gira mientras suena. */
final class CoverView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private final RectF box = new RectF();
    private Bitmap art;
    private BitmapShader shader;
    private boolean playing;
    private float angle;
    private long last;

    CoverView(Context c) {
        super(c);
        setLayerType(LAYER_TYPE_SOFTWARE, null); // sombra de neon
    }

    void setArt(Bitmap b) {
        if (b == art) return;
        art = b;
        shader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        invalidate();
    }

    void setPlaying(boolean on) {
        playing = on;
        last = SystemClock.uptimeMillis();
        invalidate();
    }

    private void fit(float left, float top, float side) {
        float scale = side / Math.min(art.getWidth(), art.getHeight());
        matrix.setScale(scale, scale);
        matrix.postTranslate(left + (side - art.getWidth() * scale) / 2, top + (side - art.getHeight() * scale) / 2);
        shader.setLocalMatrix(matrix);
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth(), h = getHeight(), pad = 14 * d;
        float side = Math.min(h - pad * 2, (w - pad * 2) / 1.34f);
        if (side <= 0) return;
        float left = (w - side * 1.34f) / 2, top = (h - side) / 2;
        long now = SystemClock.uptimeMillis();
        if (playing) angle = (angle + (now - last) * 0.03f) % 360f;
        last = now;

        // vinilo
        float cx = left + side * 0.86f, cy = top + side / 2, r = side * 0.47f;
        c.save();
        c.rotate(angle, cx, cy);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF07070D);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setColor(0xFF2A2A3A);
        for (int i = 1; i <= 8; i++) c.drawCircle(cx, cy, r * (0.45f + i * 0.062f), p);
        p.setStrokeWidth(5 * d);
        p.setColor(0x33FFFFFF);
        box.set(cx - r * 0.8f, cy - r * 0.8f, cx + r * 0.8f, cy + r * 0.8f);
        c.drawArc(box, -60, 55, false, p);
        c.drawArc(box, 120, 55, false, p);
        p.setStyle(Paint.Style.FILL);
        if (shader != null) {
            fit(cx - r * 0.4f, cy - r * 0.4f, r * 0.8f);
            p.setShader(shader);
        } else {
            p.setColor(0xFFDB2777);
        }
        c.drawCircle(cx, cy, r * 0.4f, p);
        p.setShader(null);
        p.setColor(0xFF05050A);
        c.drawCircle(cx, cy, r * 0.05f, p);
        c.restore();

        // caratula
        float radius = 26 * d;
        box.set(left, top, left + side, top + side);
        p.setColor(0xFF120A2A);
        p.setShadowLayer(pad * 0.9f, 0, 4 * d, 0xCCDB2777);
        c.drawRoundRect(box, radius, radius, p);
        p.clearShadowLayer();
        if (shader != null) {
            fit(left, top, side);
            p.setShader(shader);
        } else {
            p.setShader(new LinearGradient(left, top, left + side, top + side,
                    new int[]{0xFFEC4899, 0xFF7C3AED, 0xFF0EA5E9}, null, Shader.TileMode.CLAMP));
        }
        c.drawRoundRect(box, radius, radius, p);
        p.setShader(null);
        if (shader == null) {
            p.setColor(0xEEFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(side * 0.46f);
            c.drawText("♫", box.centerX(), box.centerY() + side * 0.16f, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * d);
        p.setColor(0x88FFFFFF);
        c.drawRoundRect(box, radius, radius, p);

        if (playing && isShown()) postInvalidateDelayed(33);
    }
}
