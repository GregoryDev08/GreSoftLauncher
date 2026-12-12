package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.view.View;

/** Disco giratorio con la caratula y un anillo de espectro que late con la musica. */
final class DiscView extends View {

    private static final int BARS = 72;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix matrix = new Matrix();
    private final float[] level = new float[BARS];
    private Bitmap art;
    private BitmapShader shader;
    private Visualizer visualizer;
    private byte[] wave;
    private boolean playing;
    private float angle;
    private long last;

    DiscView(Context c) {
        super(c);
    }

    void setArt(Bitmap b) {
        if (b == art) return;
        art = b;
        shader = b == null ? null : new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        invalidate();
    }

    void setPlaying(boolean on, int audioSession) {
        playing = on;
        if (on && visualizer == null) attach(audioSession);
        last = SystemClock.uptimeMillis();
        invalidate();
    }

    /** Lee la forma de onda real; si el equipo no lo permite, el anillo se anima por su cuenta. */
    private void attach(int session) {
        try {
            visualizer = new Visualizer(session);
            visualizer.setEnabled(false);
            visualizer.setCaptureSize(Visualizer.getCaptureSizeRange()[0]);
            wave = new byte[visualizer.getCaptureSize()];
            visualizer.setEnabled(true);
        } catch (RuntimeException e) {
            visualizer = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (visualizer != null) {
            visualizer.release();
            visualizer = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float max = Math.min(cx, cy);
        if (max <= 0) return;
        float radius = max * 0.68f;
        long now = SystemClock.uptimeMillis();
        if (playing) angle = (angle + (now - last) * 0.018f) % 360f;
        last = now;

        boolean real = playing && visualizer != null && visualizer.getWaveForm(wave) == Visualizer.SUCCESS;
        for (int i = 0; i < BARS; i++) {
            float target = 0.06f;
            if (real) {
                int v = (wave[i * wave.length / BARS] & 0xFF) - 128;
                target = Math.max(0.06f, Math.min(1f, Math.abs(v) / 70f));
            } else if (playing) {
                target = (float) (0.35 + 0.3 * Math.sin(now / 170.0 + i * 0.55) * Math.sin(now / 410.0 + i * 0.21));
            }
            level[i] += (target - level[i]) * 0.35f;
        }

        // halo
        p.setShader(new RadialGradient(cx, cy, max, (UiPalette.accent & 0x00FFFFFF) | 0x55000000,
                0x00000000, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, max, p);
        p.setShader(null);

        // anillo de espectro
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(max * 0.028f);
        for (int i = 0; i < BARS; i++) {
            double a = Math.PI * 2 * i / BARS - Math.PI / 2;
            float r1 = radius + max * 0.05f;
            float r2 = r1 + max * 0.24f * level[i];
            p.setColor(i % 2 == 0 ? UiPalette.accent : 0xFF22D3EE);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, p);
        }

        // disco
        c.save();
        c.rotate(angle, cx, cy);
        p.setStyle(Paint.Style.FILL);
        if (shader != null) {
            float scale = radius * 2 / Math.min(art.getWidth(), art.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate(cx - art.getWidth() * scale / 2, cy - art.getHeight() * scale / 2);
            shader.setLocalMatrix(matrix);
            p.setShader(shader);
            c.drawCircle(cx, cy, radius, p);
            p.setShader(null);
        } else {
            p.setColor(0xFF0B0F1A);
            c.drawCircle(cx, cy, radius, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            for (int i = 1; i <= 6; i++) {
                p.setColor(0xFF1F2937);
                c.drawCircle(cx, cy, radius * (0.4f + i * 0.095f), p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(UiPalette.accent);
            c.drawCircle(cx, cy, radius * 0.34f, p);
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(radius * 0.34f);
            c.drawText("♫", cx, cy + radius * 0.12f, p);
        }
        // brillo y eje
        p.setColor(0x22FFFFFF);
        c.drawArc(cx - radius * 0.92f, cy - radius * 0.92f, cx + radius * 0.92f, cy + radius * 0.92f,
                -130, 50, true, p);
        p.setColor(0xFF05070C);
        c.drawCircle(cx, cy, radius * 0.08f, p);
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(max * 0.014f);
        p.setColor(0xFFE5E7EB);
        c.drawCircle(cx, cy, radius, p);

        if (playing && isShown()) postInvalidateDelayed(33);
    }
}
