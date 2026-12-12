package com.gresoft.carlauncher;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * Pantalla de conduccion: velocimetro grande y el mapa (tarjeta de Waze / Maps o mapa propio) a pantalla completa.
 * Se abre deslizando el inicio hacia la izquierda; deslizar hacia la derecha o "Inicio" vuelve.
 */
public class DriveActivity extends DashActivity implements LocationListener {

    private SpeedGauge gauge;
    private MiniMap map;
    private LocationManager lm;
    private GestureDetector swipe;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = page(R.drawable.bg_cyber, null);
        topBar(page, "Conducción");
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));

        gauge = new SpeedGauge(this, CYAN);
        row.addView(gauge, new LinearLayout.LayoutParams(0, -1, 1f));

        FrameLayout mapHost = new FrameLayout(this);
        mapHost.setBackground(gradient(0x88111033, 0x55070716, 22));
        mapHost.setClipToOutline(true);
        mapHost.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(android.view.View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(22));
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1.25f);
        lp.leftMargin = px(8);
        row.addView(mapHost, lp);
        mapHost.setTag("drive");
        map = new MiniMap(this, mapHost);

        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent e, float vx, float vy) {
                if (a != null && e != null && e.getX() - a.getX() > px(120)
                        && Math.abs(e.getX() - a.getX()) > 2 * Math.abs(e.getY() - a.getY())) {
                    finish();
                    return true;
                }
                return false;
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        swipe.onTouchEvent(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map != null) map.onResume();
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null) onLocationChanged(last);
        } catch (SecurityException | IllegalArgumentException ignored) {
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            lm.removeUpdates(this);
        } catch (RuntimeException ignored) {
        }
        if (map != null) map.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (map != null) map.onDestroy();
    }

    @Override
    public void onLocationChanged(Location l) {
        gauge.setSpeed(l.hasSpeed() ? l.getSpeed() * 3.6f : 0f);
        if (map != null) map.onLocation(l);
    }

    @Override
    public void onStatusChanged(String p, int s, Bundle e) {
    }

    @Override
    public void onProviderEnabled(String p) {
    }

    @Override
    public void onProviderDisabled(String p) {
    }
}
