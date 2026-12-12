package com.gresoft.carlauncher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.view.MotionEvent;
import android.view.View;

/**
 * Perilla de volumen: se gira arrastrando el dedo sobre el aro (270 grados) y un toque en el centro silencia.
 * Controla el volumen de musica de Android (el mismo que usa la radio), y se actualiza si cambia con los botones
 * del volante o de la pantalla.
 */
final class VolumeDial extends View {

    private static final float START = 135f, SWEEP = 270f;
    private final AudioManager am;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG),
            knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int accent;
    private int lastNonZero = -1;
    private boolean dragging;

    private final BroadcastReceiver changed = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (!dragging) invalidate();
        }
    };

    VolumeDial(Context c, int accent) {
        super(c);
        this.accent = accent;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTypeface(Typeface.DEFAULT_BOLD);
        txt.setColor(0xFFFFFFFF);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getContext().registerReceiver(changed, new IntentFilter("android.media.VOLUME_CHANGED_ACTION"));
    }

    @Override
    protected void onDetachedFromWindow() {
        try {
            getContext().unregisterReceiver(changed);
        } catch (RuntimeException ignored) {
        }
        super.onDetachedFromWindow();
    }

    private int max() {
        return Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f - 10f, cx = w / 2f, cy = h / 2f;
        int vol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        float f = vol / (float) max();
        ring.setStrokeWidth(r * 0.16f);
        box.set(cx - r, cy - r, cx + r, cy + r);
        ring.setColor(0x33FFFFFF);
        c.drawArc(box, START, SWEEP, false, ring);
        ring.setColor(vol == 0 ? 0x88FFFFFF : accent);
        c.drawArc(box, START, SWEEP * f, false, ring);
        double a = Math.toRadians(START + SWEEP * f);
        knob.setColor(0xFFFFFFFF);
        c.drawCircle(cx + (float) Math.cos(a) * r, cy + (float) Math.sin(a) * r, r * 0.13f, knob);
        txt.setTextSize(r * 0.55f);
        c.drawText(vol == 0 ? "🔇" : String.valueOf(Math.round(f * 100)), cx, cy + r * 0.2f, txt);
        txt.setTextSize(r * 0.2f);
        c.drawText("VOL", cx, cy + r * 0.62f, txt);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float dx = e.getX() - cx, dy = e.getY() - cy;
        double dist = Math.hypot(dx, dy);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                if (dist < Math.min(getWidth(), getHeight()) * 0.22) {
                    toggleMute();
                    return true;
                }
                dragging = true;
                // fall through
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return true;
                double ang = Math.toDegrees(Math.atan2(dy, dx));
                double rel = ((ang - START) % 360 + 360) % 360;
                if (rel > SWEEP) rel = rel - SWEEP < (360 - SWEEP) / 2 ? SWEEP : 0; // zona muerta: pega al extremo mas cercano
                int vol = (int) Math.round(rel / SWEEP * max());
                am.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    private void toggleMute() {
        int vol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (vol > 0) {
            lastNonZero = vol;
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        } else {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, lastNonZero > 0 ? lastNonZero : max() / 2, 0);
        }
        invalidate();
    }
}
