package com.gresoft.carlauncher;

import android.Manifest;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.location.Location;
import android.location.LocationManager;
import android.os.Environment;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.mapsforge.map.android.graphics.AndroidGraphicFactory;
import org.mapsforge.map.rendertheme.XmlRenderTheme;
import org.mapsforge.map.rendertheme.XmlRenderThemeMenuCallback;
import org.osmdroid.config.Configuration;
import org.osmdroid.mapsforge.MapsForgeTileProvider;
import org.osmdroid.mapsforge.MapsForgeTileSource;
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.CustomZoomButtonsController;
import org.osmdroid.views.MapView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mapa en vivo (osmdroid). Usa ecuador.map (Mapsforge, sin internet) y, si no existe y el usuario lo permite,
 * teselas de OpenStreetMap en linea. Sirve de minimapa en el inicio y de base para la pantalla de mapa.
 */
final class MiniMap {

    private static final String TAG = "MiniMap";
    private static final String OFFLINE_MAP = "/sdcard/osmdroid/ecuador.map";
    private static final String THEME_FILE = "mapsforge/default.xml";
    private static boolean graphicFactoryReady;
    private static final double ZOOM_SLOW = 16.5;
    private static final double ZOOM_MID = 16.0;
    private static final double ZOOM_FAST = 15.5;
    private static final double FALLBACK_LAT = -0.9346;   // Latacunga
    private static final double FALLBACK_LON = -78.6156;
    private static final float MIN_BEARING_SPEED = 1.5f;

    private final Context ctx;
    private MapView map;
    private TextView statusBadge;
    private Boolean night;
    private ColorMatrixColorFilter nightFilter;
    private boolean offline;
    private long failedStamp = -1;
    private double zoom = ZOOM_MID;
    private double zoomAdj;      // ajuste manual (botones + / -) sobre el zoom automatico por velocidad
    private Location lastLoc;

    private final boolean mini;
    private boolean follow = true;
    private boolean online;
    private RouteOverlay routeOverlay;
    private final NavState.Listener navListener = this::showNavigation;

    MiniMap(Context c, FrameLayout container) {
        this(c, container, true);
    }

    /** mini = false: mapa tactil para la pantalla completa (la ruta la dibuja quien lo usa). */
    MiniMap(Context c, FrameLayout container, boolean mini) {
        this.mini = mini;
        ctx = c.getApplicationContext();
        // Con Waze o Google Maps como navegador no se carga el mapa propio (ahorra memoria): se muestra la
        // tarjeta con la maniobra y el tiempo restante que publica esa app.
        if (mini && WazeCard.enabled(ctx)) {
            WazeCard.attach(c, container, mini && container.getTag() == null ? 56 : 12);
            return;
        }
        try {
            org.osmdroid.config.IConfigurationProvider cfg = Configuration.getInstance();
            cfg.setUserAgentValue(ctx.getPackageName());
            File base = new File(ctx.getCacheDir(), "osmdroid");
            File tiles = new File(base, "tiles");
            //noinspection ResultOfMethodCallIgnored
            tiles.mkdirs();
            cfg.setOsmdroidBasePath(base);
            cfg.setOsmdroidTileCache(tiles);
            cfg.setTileFileSystemCacheMaxBytes(80L * 1024 * 1024);
            cfg.setTileFileSystemCacheTrimBytes(60L * 1024 * 1024);

            map = new MapView(c);
            map.setUseDataConnection(false);
            map.setMultiTouchControls(!mini);
            // El mapa se mueve entre el diseno clasico y los temas: sin esto osmdroid lo destruye al sacarlo
            map.setDestroyMode(false);
            map.setTilesScaledToDpi(true);
            map.setHorizontalMapRepetitionEnabled(false);
            map.setVerticalMapRepetitionEnabled(false);
            map.getZoomController().setVisibility(CustomZoomButtonsController.Visibility.NEVER);
            map.getController().setZoom(zoom);
            map.getController().setCenter(initialPoint(ctx));
            container.addView(map, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            statusBadge = new TextView(c);
            statusBadge.setTextColor(0xFFFFFFFF);
            statusBadge.setBackgroundColor(0xCC100B24);
            statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            statusBadge.setGravity(Gravity.CENTER);
            statusBadge.setPadding(12, 6, 12, 6);
            statusBadge.setVisibility(View.GONE);
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            container.addView(statusBadge, badgeLp);

            if (mini) {
                routeOverlay = new RouteOverlay(NavState.get(ctx), c.getResources().getDisplayMetrics().density, false);
                map.getOverlays().add(routeOverlay);
                NavState.get(ctx).addListener(navListener);
            }
            applySource();
        } catch (Throwable t) {
            Log.e(TAG, "osmdroid no se pudo iniciar", t);
            map = null;
            TextView tv = new TextView(c);
            tv.setText("Mapa no disponible");
            tv.setTextColor(0xCCFFFFFF);
            tv.setGravity(Gravity.CENTER);
            container.addView(tv, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
    }

    // ---------- Fuente de mosaicos: ecuador.map (offline) ----------

    private List<File> candidateFiles() {
        List<File> list = new ArrayList<>();
        File appExt = ctx.getExternalFilesDir(null);
        if (appExt != null) {
            list.add(new File(appExt, "ecuador.map"));
            list.add(new File(appExt, "osmdroid/ecuador.map"));
        }
        list.add(new File(OFFLINE_MAP));
        File ext = Environment.getExternalStorageDirectory();
        if (ext != null) {
            list.add(new File(ext, "osmdroid/ecuador.map"));
            list.add(new File(ext, "ecuador.map"));
            list.add(new File(ext, "Download/ecuador.map"));
        }
        list.add(new File("/sdcard/ecuador.map"));
        list.add(new File("/sdcard/Download/ecuador.map"));

        File[] dirs = {appExt, new File("/sdcard/osmdroid"), ext != null ? new File(ext, "osmdroid") : null};
        for (File d : dirs) {
            if (d == null || !d.isDirectory()) continue;
            File[] files = d.listFiles();
            if (files == null) continue;
            for (File item : files) {
                if (item.isFile() && item.getName().toLowerCase(Locale.ROOT).endsWith(".map")) {
                    list.add(item);
                }
            }
        }
        return list;
    }

    private File findMapFile() {
        String why = "Sin mapa offline (copia ecuador.map en /sdcard/osmdroid/)";
        for (File f : candidateFiles()) {
            try {
                if (!f.exists()) continue;
                if (!f.isFile() || f.length() <= 0) {
                    why = f.getName() + " vacio";
                } else if (!f.canRead()) {
                    why = "Sin permiso para leer " + f.getPath();
                } else {
                    return f;
                }
            } catch (SecurityException e) {
                why = "Sin permiso de almacenamiento";
            }
        }
        if (!offline && failedStamp == -1) Log.w(TAG, "Mapa offline no disponible: " + why);
        missingReason = why;
        return null;
    }

    private String missingReason = "";

    private void showStatus(String msg) {
        if (statusBadge == null) return;
        statusBadge.setText(msg);
        statusBadge.setVisibility(View.VISIBLE);
    }

    private void hideStatus() {
        if (statusBadge != null) statusBadge.setVisibility(View.GONE);
    }

    MapView view() {
        return map;
    }

    boolean following() {
        return follow;
    }

    void setFollow(boolean on) {
        follow = on;
    }

    void northUp() {
        if (map != null) map.setMapOrientation(0f);
    }

    /** Con una ruta activa, el minimapa muestra la distancia y el tiempo que faltan. */
    private void showNavigation() {
        if (map == null) return;
        NavState nav = NavState.get(ctx);
        if (nav.destination() != null) {
            String step = nav.instruction();
            showStatus(step.isEmpty() ? nav.summary() : step);
        } else {
            hideStatus();
            applySource();
        }
        map.invalidate();
    }

    private void applySource() {
        if (map == null) return;
        File f = findMapFile();
        if (f == null) {
            boolean allowed = new LauncherPrefs(ctx).onlineMap();
            map.setUseDataConnection(allowed);
            if (allowed) {
                if (!online) {
                    map.setTileSource(org.osmdroid.tileprovider.tilesource.TileSourceFactory.MAPNIK);
                    online = true;
                    applyFilter();
                }
            }
            if (mini && NavState.get(ctx).destination() != null) {
                showStatus(NavState.get(ctx).summary());
            } else if (allowed) {
                hideStatus();
            } else {
                showStatus(missingReason);
            }
        }
        if (f != null) {
            long stamp = f.lastModified() + f.length();
            if (offline || stamp == failedStamp) return;
            map.setUseDataConnection(false);
            if (useMapsforge(f)) {
                offline = true;
                hideStatus();
                applyFilter();
                map.invalidate();
                return;
            }
            failedStamp = stamp;
        }
    }

    private boolean useMapsforge(File f) {
        try {
            if (!graphicFactoryReady) {
                AndroidGraphicFactory.createInstance((Application) ctx.getApplicationContext());
                graphicFactoryReady = true;
            }
            // Verificar que el XML del tema abre correctamente antes de crear el proveedor
            try (InputStream test = ctx.getAssets().open(THEME_FILE)) {
                if (test.read() < 0) throw new IOException("Tema vacio: " + THEME_FILE);
            }
            XmlRenderTheme theme = new AssetTheme(ctx.getApplicationContext(), THEME_FILE);
            MapsForgeTileSource source =
                    MapsForgeTileSource.createFromFiles(new File[]{f}, theme, "rendertheme");
            MapsForgeTileProvider provider =
                    new MapsForgeTileProvider(new SimpleRegisterReceiver(ctx), source, null);
            map.setTileProvider(provider);
            map.setUseDataConnection(false);
            map.getController().setZoom(zoom);
            Log.i(TAG, "Mapa offline cargado (" + (f.length() / (1024 * 1024)) + " MB): " + f.getPath()
                    + " con tema " + THEME_FILE);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "FALLO al cargar " + f.getPath() + ": " + t.getMessage(), t);
            showStatus("Error mapa: " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** Abre un flujo nuevo de AssetManager cada vez que RenderThemeFuture solicita el XML. */
    private static final class AssetTheme implements XmlRenderTheme {
        private final Context appCtx;
        private final String assetPath;
        private XmlRenderThemeMenuCallback menuCallback;

        AssetTheme(Context appCtx, String assetPath) {
            this.appCtx = appCtx;
            this.assetPath = assetPath;
        }

        @Override
        public XmlRenderThemeMenuCallback getMenuCallback() {
            return menuCallback;
        }

        @Override
        public String getRelativePathPrefix() {
            return "";
        }

        @Override
        public InputStream getRenderThemeAsStream() {
            try {
                return appCtx.getAssets().open(assetPath);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        @Override
        public void setMenuCallback(XmlRenderThemeMenuCallback menuCallback) {
            this.menuCallback = menuCallback;
        }
    }

    // ---------- Posicion inicial ----------

    private static GeoPoint initialPoint(Context ctx) {
        try {
            if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
                if (lm != null) {
                    Location best = null;
                    for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                        Location l = null;
                        try {
                            l = lm.getLastKnownLocation(p);
                        } catch (Exception ignored) { }
                        if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    }
                    if (best != null) return new GeoPoint(best.getLatitude(), best.getLongitude());
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "sin ultima ubicacion", e);
        }
        return new GeoPoint(FALLBACK_LAT, FALLBACK_LON);
    }

    // ---------- Tema dia / noche ----------

    private static ColorMatrixColorFilter buildNightFilter() {
        ColorMatrix m = new ColorMatrix(new float[]{
                -1, 0, 0, 0, 255,
                0, -1, 0, 0, 255,
                0, 0, -1, 0, 255,
                0, 0, 0, 1, 0});
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(0.35f);
        m.postConcat(sat);
        ColorMatrix tint = new ColorMatrix(new float[]{
                0.80f, 0, 0, 0, 0,
                0, 0.86f, 0, 0, 6,
                0, 0, 1.00f, 0, 16,
                0, 0, 0, 1, 0});
        m.postConcat(tint);
        return new ColorMatrixColorFilter(m);
    }

    private void applyFilter() {
        if (map == null) return;
        try {
            boolean n = night != null && night;
            if (n && nightFilter == null) nightFilter = buildNightFilter();
            map.getOverlayManager().getTilesOverlay().setColorFilter(n ? nightFilter : null);
            map.invalidate();
        } catch (Throwable t) {
            Log.e(TAG, "no se pudo aplicar el filtro de tema", t);
        }
    }

    void setNight(boolean n) {
        if (map == null || (night != null && night == n)) return;
        night = n;
        applyFilter();
    }

    // ---------- GPS y ciclo de vida ----------

    void onLocation(Location l) {
        if (map == null || l == null) return;
        try {
            if (mini) NavState.get(ctx).onLocation(l);
            if (!follow) return;
            map.getController().setCenter(new GeoPoint(l.getLatitude(), l.getLongitude()));
            if (l.hasBearing() && l.hasSpeed() && l.getSpeed() > MIN_BEARING_SPEED) {
                map.setMapOrientation(-l.getBearing());
            }
            float kmh = l.hasSpeed() ? l.getSpeed() * 3.6f : 0f;
            lastLoc = l;
            double z = (kmh < 25f ? ZOOM_SLOW : kmh < 65f ? ZOOM_MID : ZOOM_FAST) + zoomAdj;
            if (z != zoom) {
                zoom = z;
                map.getController().setZoom(zoom);
            }
        } catch (Throwable t) {
            Log.e(TAG, "onLocation", t);
        }
    }

    /** Boton + / - del tema Split-Drive: cambia el zoom en pasos de 0.5 (entre -3 y +2 del automatico). */
    void zoomStep(int dir) {
        if (map == null) return;
        zoomAdj = Math.max(-3.0, Math.min(2.0, zoomAdj + dir * 0.5));
        zoom = Math.max(3.0, Math.min(19.0, zoom + dir * 0.5));
        try {
            map.getController().setZoom(zoom);
        } catch (Throwable t) {
            Log.e(TAG, "zoomStep", t);
        }
    }

    /** Brujula/centrado: norte arriba, zoom automatico y centrado en la ultima posicion. */
    void recenter() {
        if (map == null) return;
        zoomAdj = 0;
        try {
            map.setMapOrientation(0f);
            if (lastLoc != null) {
                map.getController().setCenter(new GeoPoint(lastLoc.getLatitude(), lastLoc.getLongitude()));
                onLocation(lastLoc);
            }
        } catch (Throwable t) {
            Log.e(TAG, "recenter", t);
        }
    }

    void reloadSource() {
        failedStamp = -1;
        applySource();
        if (map != null) map.invalidate();
    }

    void onResume() {
        if (map == null) return;
        applySource();
        map.onResume();
    }

    void onPause() {
        if (map != null) map.onPause();
    }

    void onDestroy() {
        NavState.get(ctx).removeListener(navListener);
        if (map != null) {
            try {
                map.onDetach();
            } catch (Throwable ignored) { }
            map = null;
        }
    }
}
