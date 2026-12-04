package com.gresoft.carlauncher;

import android.Manifest;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

/**
 * GPS odometer for the oil-change reminder (the car's CAN box does not report mileage).
 *
 * The user sets the dashboard reading once; from then on distance is added like a real odometer:
 * speed (Doppler, as reported by the GPS chip) x elapsed time between fixes, falling back to the straight
 * distance between fixes when the chip gives no speed. Parked drift and poor-accuracy fixes are ignored.
 * Totals are flushed to SharedPreferences every ~10 m (or every 3 s while moving) so TRIP and the
 * odometer on the home screen follow the car with almost no delay.
 *
 * The service is always alive (even with Waze in front), so it also drives the SCV (volume by speed).
 */
public class Odometer extends Service implements LocationListener {

    private static final String TAG = "Odometer";
    static final int DEFAULT_INTERVAL_KM = 5000;
    static final int WARN_KM = 500;

    private static final float MAX_ACCURACY_M = 30f;
    private static final float MIN_MOVING_MS = 1.0f;       // 3.6 km/h
    private static final float FLUSH_METERS = 10f;
    private static final long FLUSH_EVERY_MS = 3000;
    private static final long STALE_FIX_MS = 6000;

    private LocationManager lm;
    private Location last;          // ultimo fix aceptado para el odometro
    private Location lastAny;       // ultimo fix recibido (para la velocidad del SCV)
    private float pendingMeters;
    private long lastFlushAt;
    private long lastFixAt;
    private boolean registered;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable heartbeat = new Runnable() {
        @Override
        public void run() {
            // Sin senal de GPS: velocidad 0 para que el SCV pueda restaurar el volumen.
            if (lastFixAt != 0 && SystemClock.elapsedRealtime() - lastFixAt > STALE_FIX_MS) {
                SpeedVolume.get(Odometer.this).onSpeed(0f);
            }
            if (pendingMeters > 0 && SystemClock.elapsedRealtime() - lastFlushAt > FLUSH_EVERY_MS) flush();
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        register();
        handler.postDelayed(heartbeat, 2000);
    }

    /** Pide el GPS (1 s, sin distancia minima); se reintenta en cada startService por si el permiso llego tarde. */
    private void register() {
        if (registered) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            registered = true;
        } catch (Exception e) {
            Log.w(TAG, "no GPS", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        register();
        return START_STICKY;
    }

    @Override
    public void onLocationChanged(Location l) {
        long now = SystemClock.elapsedRealtime();
        lastFixAt = now;

        // SCV: siempre, con la velocidad real (GPS o distancia/tiempo), antes de cualquier filtro del odometro.
        float kmhNow = SpeedVolume.speedKmh(l, lastAny);
        lastAny = l;
        SpeedVolume.get(this).onSpeed(kmhNow < 3f ? 0f : kmhNow);

        if (!l.hasAccuracy() || l.getAccuracy() > MAX_ACCURACY_M) return;
        if (last != null) {
            float dt = (l.getElapsedRealtimeNanos() - last.getElapsedRealtimeNanos()) / 1e9f;
            if (dt <= 0f) dt = Math.max(1f, (l.getTime() - last.getTime()) / 1000f);
            float straight = last.distanceTo(l);
            float meters;
            boolean moving;
            if (l.hasSpeed() && dt <= 5f) {
                // Como un velocimetro real: velocidad Doppler x tiempo (mas fino que la cuerda entre fixes).
                moving = l.getSpeed() >= MIN_MOVING_MS;
                meters = moving ? l.getSpeed() * dt : 0f;
            } else {
                float v = straight / Math.max(dt, 0.5f);
                moving = v >= MIN_MOVING_MS * 1.5f;
                meters = moving ? straight : 0f;
            }
            // Saltos imposibles (mas de 200 km/h) se descartan.
            if (moving && meters / Math.max(dt, 0.5f) * 3.6f < 200f) pendingMeters += meters;
        }
        last = l;
        if (pendingMeters >= FLUSH_METERS || (pendingMeters > 0 && now - lastFlushAt > FLUSH_EVERY_MS)) flush();
    }

    private void flush() {
        if (pendingMeters <= 0) return;
        SharedPreferences p = prefs(this);
        p.edit().putFloat("gps_km", p.getFloat("gps_km", 0) + pendingMeters / 1000f).apply();
        pendingMeters = 0;
        lastFlushAt = SystemClock.elapsedRealtime();
    }

    public void onStatusChanged(String p, int s, Bundle b) { }
    public void onProviderEnabled(String p) { }
    public void onProviderDisabled(String p) { }

    @Override
    public void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        flush();
        lm.removeUpdates(this);
        registered = false;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------- Shared state ----------

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("odometer", Context.MODE_PRIVATE);
    }

    static boolean isConfigured(Context c) {
        return prefs(c).contains("base_km");
    }

    /** Estimated dashboard reading: the value the user entered plus GPS distance since. */
    static int currentKm(Context c) {
        SharedPreferences p = prefs(c);
        return Math.round(p.getInt("base_km", 0) + p.getFloat("gps_km", 0));
    }

    static void setCurrentKm(Context c, int km) {
        prefs(c).edit().putInt("base_km", km).putFloat("gps_km", 0).apply();
    }

    static int lastChangeKm(Context c) {
        return prefs(c).getInt("last_change_km", currentKm(c));
    }

    static void setLastChangeKm(Context c, int km) {
        prefs(c).edit().putInt("last_change_km", km).apply();
    }

    static int intervalKm(Context c) {
        return prefs(c).getInt("interval_km", DEFAULT_INTERVAL_KM);
    }

    static void setIntervalKm(Context c, int km) {
        prefs(c).edit().putInt("interval_km", km).apply();
    }

    /** Km left until the next oil change (negative when overdue). */
    static int remainingKm(Context c) {
        return lastChangeKm(c) + intervalKm(c) - currentKm(c);
    }
}
