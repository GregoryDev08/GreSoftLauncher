package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Barra de progreso del reproductor dibujada como una onda senoidal con degradado neon.
 * - La parte reproducida va en naranja/rosa y la restante en violeta/cian.
 * - La amplitud se anima suave mientras suena (PLAYING) y se estabiliza en pausa (PAUSED).
 * - Un toque o arrastre hace seek: al soltar llama a {@link OnSeekListener#onSeek(float)}.
 */
public class WaveformProgressView extends View {

    public interface OnSeekListener {
        /** fraction: 0..1 de la duracion total. */
        void onSeek(float fraction);
    }

    private static final float WAVES = 3.2f;       // ciclos de la senoidal a lo ancho
    private static final float AMP_PLAYING = 1f;
    private static final float AMP_PAUSED = 0.12f;

    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private Shader playedShader;
    private Shader restShader;
    private int shaderW = -1;

    private float progress;
    private float amp = AMP_PAUSED;
    private float phase;
    private boolean playing;
    private boolean seekable;
    private boolean canSeek = true;
    private boolean dragging;
    private float dragFraction;
    private boolean animating;
    private long lastFrame;
    private OnSeekListener listener;

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            long now = System.nanoTime();
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1e9f);
            lastFrame = now;
            float target = playing ? AMP_PLAYING : AMP_PAUSED;
            amp += (target - amp) * Math.min(1f, dt * 4f);
            phase += dt * (playing ? 4.2f : 0.6f * amp);
            invalidate();
            if (playing || Math.abs(target - amp) > 0.01f) {
                postOnAnimation(this);
            } else {
                animating = false;
                lastFrame = 0;
            }
        }
    };

    public WaveformProgressView(Context c) {
        super(c);
        init();
    }

    public WaveformProgressView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    public WaveformProgressView(Context c, AttributeSet a, int style) {
        super(c, a, style);
        init();
    }

    private void init() {
        wave.setStyle(Paint.Style.STROKE);
        wave.setStrokeCap(Paint.Cap.ROUND);
        wave.setStrokeJoin(Paint.Join.ROUND);
        knob.setColor(0xFFFFFFFF);
        halo.setColor(0x66FF4D8D);
    }

    public void setOnSeekListener(OnSeekListener l) {
        listener = l;
    }

    /** Progreso 0..1 (se ignora mientras el usuario arrastra). */
    public void setProgress(float f) {
        if (f < 0f) f = 0f;
        if (f > 1f) f = 1f;
        if (dragging || f == progress) return;
        progress = f;
        invalidate();
    }

    public void setPlaying(boolean p) {
        if (p == playing) return;
        playing = p;
        startAnim();
    }

    /** Si es false (fuente sin posicion/duracion) el toque no hace seek. */
    public void setSeekable(boolean s) {
        seekable = s;
    }

    /**
     * Si la fuente no admite seek (PlaybackState sin ACTION_SEEK_TO, como Bluetooth AVRCP) se sigue
     * animando la onda y mostrando el progreso, pero se ignoran los toques y arrastres.
     */
    public void setCanSeek(boolean can) {
        canSeek = can;
        if (!can && dragging) {
            dragging = false;
            invalidate();
        }
    }

    private void startAnim() {
        if (!animating && isAttachedToWindow()) {
            animating = true;
            lastFrame = 0;
            postOnAnimation(frame);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startAnim();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        animating = false;
        super.onDetachedFromWindow();
    }

    private float waveY(float x, int w, float mid, float a) {
        float t = x / w;
        float env = 0.35f + 0.65f * (float) Math.sin(Math.PI * t);
        return mid + (float) Math.sin(t * 2f * Math.PI * WAVES + phase) * a * env;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (shaderW != w) {
            shaderW = w;
            playedShader = new LinearGradient(0, 0, w * 0.5f, 0, 0xFFFF8A2A, 0xFFFF4D8D, Shader.TileMode.CLAMP);
            restShader = new LinearGradient(w * 0.5f, 0, w, 0, 0xFF8A6BFF, 0xFF3AD7FF, Shader.TileMode.CLAMP);
        }
        float f = dragging ? dragFraction : progress;
        float px = f * w;
        float mid = h / 2f;
        float a = h * 0.36f * amp;

        path.reset();
        for (float x = 0; x <= w; x += 3f) {
            float y = waveY(x, w, mid, a);
            if (x == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        wave.setStrokeWidth(Math.max(2f, h * 0.075f));

        c.save();
        c.clipRect(0, 0, px, h);
        wave.setShader(playedShader);
        wave.setAlpha(255);
        c.drawPath(path, wave);
        c.restore();

        c.save();
        c.clipRect(px, 0, w, h);
        wave.setShader(restShader);
        wave.setAlpha(190);
        c.drawPath(path, wave);
        c.restore();

        float r = Math.max(3f, h * 0.11f);
        float ky = waveY(px, w, mid, a);
        c.drawCircle(px, ky, r * 1.9f, halo);
        c.drawCircle(px, ky, r, knob);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getWidth() <= 0) return false;
        if (!seekable || !canSeek) return true; // se consume el toque, pero no se mueve el marcador
        float f = Math.max(0f, Math.min(1f, e.getX() / getWidth()));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                dragFraction = f;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                dragFraction = f;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                dragging = false;
                progress = f;
                invalidate();
                if (listener != null) listener.onSeek(f);
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }
}
