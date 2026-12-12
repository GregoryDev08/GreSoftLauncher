package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * Segunda pagina de la tarjeta del mapa en el inicio: velocimetro grande y perilla de volumen. Se pasa del mapa a la
 * cabina deslizando el dedo sobre la tarjeta a izquierda o derecha (como el carrusel de StradaOS); unos puntitos
 * indican la pagina. Un toque en el mapa sigue abriendolo a pantalla completa.
 */
final class CabinPage extends FrameLayout {

    private final SpeedGauge gauge;
    private final View page0;   // el mapa (o la tarjeta de Waze): todo lo que ya habia en la tarjeta
    private final TextView dots;
    private boolean cabin;

    static CabinPage attach(Context c, FrameLayout host, View touchLayer) {
        // lo que ya hay en la tarjeta pasa a una "pagina 0" para poder ocultarlo en bloque
        FrameLayout map = new FrameLayout(c);
        while (host.getChildCount() > 0) {
            View v = host.getChildAt(0);
            host.removeViewAt(0);
            map.addView(v, v.getLayoutParams());
        }
        host.addView(map, new FrameLayout.LayoutParams(-1, -1));
        CabinPage p = new CabinPage(c, map);
        host.addView(p, new FrameLayout.LayoutParams(-1, -1));
        p.setVisibility(GONE);
        final GestureDetector gd = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent e, float vx, float vy) {
                if (a == null || e == null) return false;
                float dx = e.getX() - a.getX();
                if (Math.abs(dx) > 60 * c.getResources().getDisplayMetrics().density
                        && Math.abs(dx) > 1.5f * Math.abs(e.getY() - a.getY())) {
                    p.toggle();
                    return true;
                }
                return false;
            }
        });
        View.OnTouchListener l = (v, e) -> {
            gd.onTouchEvent(e);
            return false;
        };
        if (touchLayer != null) touchLayer.setOnTouchListener(l);
        p.setOnTouchListener(l);
        return p;
    }

    private CabinPage(Context c, View mapPage) {
        super(c);
        page0 = mapPage;
        float d = c.getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xF20B1230, 0xF2150B2E});
        setBackground(bg);
        gauge = new SpeedGauge(c, 0xFF22D3EE);
        addView(gauge, new LayoutParams(-1, -1));
        VolumeDial dial = new VolumeDial(c, 0xFF22D3EE);
        addView(dial, new LayoutParams((int) (64 * d), (int) (64 * d), Gravity.BOTTOM | Gravity.END));
        dots = new TextView(c);
        dots.setTextColor(Color.WHITE);
        dots.setTextSize(14);
        dots.setGravity(Gravity.CENTER);
        addView(dots, new LayoutParams(-1, -2, Gravity.BOTTOM));
        showDots();
    }

    void setSpeed(float kmh) {
        gauge.setSpeed(kmh);
    }

    private void showDots() {
        dots.setText(cabin ? "○ ●" : "● ○");
    }

    void toggle() {
        cabin = !cabin;
        setVisibility(cabin ? VISIBLE : GONE);
        page0.setVisibility(cabin ? GONE : VISIBLE);
        showDots();
        if (page0.getParent() instanceof ViewGroup) ((ViewGroup) page0.getParent()).invalidate();
    }
}
