package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.view.View;

/** Barras de ecualizador: usan el audio real si el equipo lo permite; si no, se animan al sonar algo. */
final class SpectrumView extends View {

    private static final int BARS = 48;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] level = new float[BARS];
    private Visualizer visualizer;
    private byte[] wave;
    private boolean playing;

    SpectrumView(Context c) {
        super(c);
    }

    void setPlaying(boolean on) {
        playing = on;
        if (on && visualizer == null) attach();
        invalidate();
    }

    private void attach() {
        try {
            visualizer = new Visualizer(0);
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
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        p.setShader(new LinearGradient(0, 0, w, 0, new int[]{0xFFEC4899, 0xFFA855F7, 0xFF22D3EE},
                null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), step = w / BARS;
        long now = SystemClock.uptimeMillis();
        boolean real = playing && visualizer != null && visualizer.getWaveForm(wave) == Visualizer.SUCCESS;
        float energy = 0;
        if (real) {
            for (byte b : wave) energy += Math.abs((b & 0xFF) - 128);
            real = energy / wave.length > 1; // algunos equipos entregan siempre silencio
        }
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(step * 0.55f);
        boolean moving = false;
        for (int i = 0; i < BARS; i++) {
            float target = 0.06f;
            if (real) {
                int v = (wave[i * wave.length / BARS] & 0xFF) - 128;
                target = Math.max(0.06f, Math.min(1f, Math.abs(v) / 60f));
            } else if (playing) {
                target = (float) (0.45 + 0.4 * Math.sin(now / 160.0 + i * 0.5) * Math.sin(now / 370.0 + i * 0.23));
            }
            level[i] += (target - level[i]) * 0.4f;
            moving |= Math.abs(target - level[i]) > 0.01f;
            float x = step * i + step / 2, half = Math.max(1f, level[i] * (h - step) / 2);
            c.drawLine(x, h / 2 - half, x, h / 2 + half, p);
        }
        if ((playing || moving) && isShown()) postInvalidateDelayed(33);
    }
}
