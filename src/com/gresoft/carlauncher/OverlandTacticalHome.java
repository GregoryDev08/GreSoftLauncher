package com.gresoft.carlauncher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Tema "Overland Tactical 4x4": negro mate, gris pizarra y naranja seguridad.
 * Todo es dato real del launcher: altitud, rumbo y coordenadas del GPS, velocidad, odometro, trip, aceite y
 * combustible. No hay inclinometro, barometro, diferencial ni voltaje porque no existen como dato real.
 * El mapa es el del launcher (reubicado aqui mientras el estilo esta activo).
 */
final class OverlandTacticalHome extends PctLayout implements ThemeOverlay {

    static final int BG = 0xFF111312;
    static final int SLATE = 0xFF1C201E;
    static final int EDGE = 0xFF2E3532;
    static final int ORANGE = 0xFFF97316;
    static final int AMBER = 0xFFFBBF24;
    private static final int TEXT = 0xFFE7EAE8;
    private static final int MUTED = 0xFF8D9692;
    private static final String[] DIRS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private final WebHomeActivity a;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final float density;

    private final TextView alt, vehicle, coords, clockDriver;
    private final Compass compass;
    private final ImageView carView;
    private final TextView speedV, odoV, tripV, oilV;
    private final TextView fuelLabel, rangeLabel, reserveLabel;
    private final FuelSeg fuelSeg;
    private final TextView song, artist;
    private final ImageButton btnPlay;
    private final TextView navName;
    private final ImageView navIcon;
    private final RubberKey[] keys = new RubberKey[5];
    private final String[] keySlots = {LauncherPrefs.SHORTCUT_RADIO, LauncherPrefs.SHORTCUT_BT,
            LauncherPrefs.SHORTCUT_NAV, LauncherPrefs.SHORTCUT_LOCAL, null};

    private String carKey;
    private String time = "--:--";
    private long lastLabelAt;

    OverlandTacticalHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        a = activity;
        miniMap = map;
        mapContainer = mapFrame;
        mapArrow = arrow;
        density = activity.getResources().getDisplayMetrics().density;
        setTag("0,0,100,100");
        setClickable(true);
        setBackgroundColor(BG);
        addView(Backdrop.of(activity, R.drawable.bg_overland));

        // ----- Barra superior tactica -----
        panel("2,3,30,11.6", 12);
        alt = text("ALT: -- m", "3.4,4,28,5.4,3.0", ORANGE, true, Gravity.CENTER_VERTICAL | Gravity.START);
        vehicle = text("", "3.4,9.2,28,4,2.4", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        panel("34,3,32,11.6", 12);
        compass = new Compass(a);
        compass.setTag("34.6,3.4,30.8,10.8");
        addView(compass);
        panel("68,3,30,11.6", 12);
        coords = text("GPS: sin señal", "69.4,4,27.8,5.4,2.5", ORANGE, true, Gravity.CENTER_VERTICAL | Gravity.END);
        clockDriver = text("", "69.4,9.2,27.8,4,2.4", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);

        // ----- Panel izquierdo: vehiculo y odometria -----
        panel("2,16.4,47,61.6", 14);
        text("VEHÍCULO · ODOMETRÍA", "3.8,17.6,30,3.6,2.1", MUTED, true, Gravity.CENTER_VERTICAL | Gravity.START);
        carView = new ImageView(a);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setTag("6,22,39,32");
        carView.setOnClickListener(v -> HomeDialogs.showCarPicker(a));
        addView(carView);
        speedV = tile("VELOCIDAD", "km/h", "3.4,57,10.4,18", ORANGE, v -> { });
        odoV = tile("ODÓMETRO", "km", "14.6,57,10.4,18", TEXT, v -> HomeDialogs.showOdometer(a));
        tripV = tile("TRIP", "km", "25.8,57,10.4,18", TEXT, v -> HomeDialogs.confirmTripReset(a));
        oilV = tile("ACEITE", "km rest.", "37,57,10.4,18", TEXT, v -> HomeDialogs.showOdometer(a));

        // ----- Panel derecho: mapa -----
        panel("51,16.4,47,34", 14);
        mapContainer.setTag("52,17.6,45,31.6");
        mapContainer.setBackground(solid(0xFF0E1110, 10));
        clip(mapContainer, 10);
        addView(mapContainer);
        mapArrow.setTag("73,30.4,3,5.4");
        mapArrow.setColorFilter(ORANGE);
        addView(mapArrow);
        View mapTouch = new View(a);
        mapTouch.setTag("52,17.6,45,31.6");
        mapTouch.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(mapTouch);
        View navPill = new View(a);
        navPill.setTag("53.4,38.8,24,5.8");
        navPill.setBackground(outline(0xE61C201E, ORANGE, 1.4f, 10));
        addView(navPill);
        navIcon = new ImageView(a);
        navIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        navIcon.setTag("54.2,39.4,2.6,4.6");
        addView(navIcon);
        navName = text("MAPS", "57.4,39.2,19.8,5,2.5", ORANGE, true, Gravity.CENTER_VERTICAL | Gravity.START);

        // ----- Combustible -----
        panel("51,51.6,47,12.2", 12);
        fuelLabel = text("FUEL: --", "52.6,52.4,26,3.6,2.5", ORANGE, true, Gravity.CENTER_VERTICAL | Gravity.START);
        rangeLabel = text("RANGE -- km", "76,52.4,20.6,3.6,2.5", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.END);
        fuelSeg = new FuelSeg(a);
        fuelSeg.setTag("52.6,56.6,43.8,3.2");
        addView(fuelSeg);
        reserveLabel = text("RESERVE: -- L", "62,60,34.4,3.2,2.1", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);
        View fuelTouch = new View(a);
        fuelTouch.setTag("51,51.6,47,12.2");
        fuelTouch.setOnClickListener(v -> HomeDialogs.showFuel(a));
        addView(fuelTouch);

        // ----- Barra multimedia compacta -----
        panel("51,65.2,47,12.8", 12);
        song = text("Nada sonando", "52.8,66.6,25.4,4.8,3.0", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        artist = text("", "52.8,71.6,25.4,4,2.3", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        song.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        View playerTouch = new View(a);
        playerTouch.setTag("52,66,26,11");
        playerTouch.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        addView(playerTouch);
        ImageButton prev = mediaButton(R.drawable.ic_prev, "80.4,68.4,3.8,6.8,0,0.27", false);
        btnPlay = mediaButton(R.drawable.ic_play, "85.2,67.8,4.4,7.8,0,0.25", true);
        ImageButton next = mediaButton(R.drawable.ic_next, "90.6,68.4,3.8,6.8,0,0.27", false);
        prev.setOnClickListener(v -> a.nowPlayingControl(0));
        btnPlay.setOnClickListener(v -> a.nowPlayingControl(1));
        next.setOnClickListener(v -> a.nowPlayingControl(2));

        // ----- Dock: 5 teclas de goma con LED ambar -----
        String[] titles = {"RADIO", "BLUETOOTH", "MAPS", "MUSIC", "APPS"};
        int[] icons = {R.drawable.nv_radio, R.drawable.nv_music_bt, R.drawable.ic_nav, R.drawable.nv_music, R.drawable.nv_grid};
        for (int i = 0; i < 5; i++) {
            final String slot = keySlots[i];
            final String title = titles[i];
            RubberKey k = new RubberKey(a, icons[i], title);
            k.setTag((2f + i * 19.6f) + ",81,18.6,16");
            if (slot == null) {
                k.setSub("Mantén: Ajustes");
                k.setOnClickListener(v -> HomeDialogs.showAppDrawer(a));
                k.setOnLongClickListener(v -> {
                    HomeDialogs.showSettings(a);
                    return true;
                });
            } else {
                k.setOnClickListener(v -> a.openSlot(slot, title));
                k.setOnLongClickListener(v -> {
                    HomeDialogs.showShortcutPicker(a, slot, title, LauncherPrefs.SHORTCUT_NAV.equals(slot) ? a::updateNavBadge : null);
                    return true;
                });
            }
            keys[i] = k;
            addView(k);
            Shortcuts.bind(a, k, slot);
        }

        refresh();
    }

    // ---------- Construccion ----------

    private TextView lastUnit;

    /** Tarjeta de indicador tactico: etiqueta, valor grande y unidad. Devuelve el TextView del valor. */
    private TextView tile(String label, String unit, String tag, int valueColor, final OnClick click) {
        String[] t = tag.split(",");
        float x = Float.parseFloat(t[0]);
        float y = Float.parseFloat(t[1]);
        View bg = new View(a);
        bg.setTag(tag);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, outline(0x33F97316, ORANGE, 1.4f, 10));
        s.addState(new int[]{}, outline(0xFF151816, EDGE, 1.2f, 10));
        bg.setBackground(s);
        bg.setOnClickListener(click::run);
        addView(bg);
        text(label, (x + 0.7f) + "," + (y + 1.2f) + ",9,3.2,1.9", MUTED, true, Gravity.CENTER_VERTICAL | Gravity.START);
        TextView v = text("--", (x + 0.7f) + "," + (y + 5.2f) + ",9,6.4,4.2", valueColor, true,
                Gravity.CENTER_VERTICAL | Gravity.START);
        lastUnit = text(unit, (x + 0.7f) + "," + (y + 12.4f) + ",9,3.2,1.9", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        return v;
    }

    private interface OnClick {
        void run(View v);
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }

    private GradientDrawable solid(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(radiusDp));
        return g;
    }

    private GradientDrawable outline(int fill, int stroke, float widthDp, float radiusDp) {
        GradientDrawable g = solid(fill, radiusDp);
        g.setStroke(Math.max(1, px(widthDp)), stroke);
        return g;
    }

    /** Panel pizarra con borde fino y remates naranjas tenues (estilo placa tactica). */
    private void panel(String tag, float radiusDp) {
        View v = new View(a);
        v.setTag(tag);
        GradientDrawable base = outline((SLATE & 0x00FFFFFF) | 0xD9000000, EDGE, 1.6f, radiusDp);
        GradientDrawable accent = outline(0x00000000, 0x26F97316, 1f, radiusDp - 2);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{base, accent});
        ld.setLayerInset(1, px(3), px(3), px(3), px(3));
        v.setBackground(ld);
        addView(v);
    }

    private void clip(View v, final float radiusDp) {
        final float r = px(radiusDp);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        v.setClipToOutline(true);
    }

    private TextView text(String s, String tag, int color, boolean bold, int gravity) {
        TextView t = new TextView(a);
        t.setTag(tag);
        t.setText(s);
        t.setTextColor(color);
        t.setGravity(gravity);
        t.setIncludeFontPadding(false);
        t.setMaxLines(1);
        t.setTypeface(Typeface.create("sans-serif-condensed", bold ? Typeface.BOLD : Typeface.NORMAL));
        addView(t);
        return t;
    }

    private ImageButton mediaButton(int icon, String tag, boolean primary) {
        ImageButton b = new ImageButton(a);
        b.setTag(tag);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(primary ? ORANGE : TEXT);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, outline(0x55F97316, ORANGE, 2, 40));
        s.addState(new int[]{}, outline(primary ? 0x22F97316 : 0xFF151816, primary ? ORANGE : EDGE, 1.6f, 40));
        b.setBackground(s);
        addView(b);
        return b;
    }

    // ---------- ThemeOverlay ----------

    @Override
    public View asView() {
        return this;
    }

    @Override
    public void release() {
        removeView(mapContainer);
        removeView(mapArrow);
        mapContainer.setBackground(null);
        mapContainer.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        mapContainer.setClipToOutline(false);
    }

    @Override
    public void refresh() {
        LauncherPrefs p = a.prefs;
        vehicle.setText(p.vehicleName());
        String drv = p.driver();
        clockDriver.setText(drv == null || drv.isEmpty() ? time : time + "  ·  " + drv);

        odoV.setText(String.valueOf(Odometer.currentKm(a)));
        tripV.setText(String.format(Locale.US, "%.1f", p.trip()));
        int oil = Odometer.remainingKm(a);
        oilV.setText(String.valueOf(oil));
        oilV.setTextColor(oil <= LauncherPrefs.OIL_WARN_KM ? 0xFFF87171 : TEXT);

        float l = p.liters();
        float cap = Math.max(1f, p.tankCapacity());
        float frac = Math.min(1f, Math.max(0f, l / cap));
        float reserve = p.fuelReserveLiters();
        fuelSeg.set(frac, Math.min(1f, reserve / cap));
        fuelLabel.setText(String.format(Locale.US, "FUEL: %d%% · %.1f L", Math.round(frac * 100f), l));
        fuelLabel.setTextColor(l <= reserve ? 0xFFF87171 : ORANGE);
        rangeLabel.setText("RANGE " + p.estimatedRangeKm() + " km");
        reserveLabel.setText(String.format(Locale.US, "RESERVE: %.1f L", reserve));

        refreshCar();
        long now = System.currentTimeMillis();
        if (now - lastLabelAt > 30_000L) {
            lastLabelAt = now;
            for (int i = 0; i < 5; i++) {
                if (keySlots[i] != null) keys[i].setSub(appLabel(p.shortcutTarget(keySlots[i])));
            }
        }
    }

    private String appLabel(String target) {
        if (target == null || target.isEmpty()) return "Sin asignar";
        if (LauncherPrefs.TARGET_PLAYER.equals(target)) return "Reproductor";
        if (LauncherPrefs.TARGET_MAP.equals(target)) return "Mapa GreSoft";
        if (LauncherPrefs.TARGET_BT.equals(target)) return "BT GreSoft";
        if (LauncherPrefs.TARGET_RADIO.equals(target)) return "Radio GreSoft";
        String pkg = target.contains("/") ? target.substring(0, target.indexOf('/')) : target;
        try {
            PackageManager pm = a.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return "No instalada";
        }
    }

    private void refreshCar() {
        String key = a.prefs.useCustomCarPhoto()
                ? "custom#" + LauncherPrefs.customCarPhotoFile(a).lastModified()
                : a.prefs.effectiveCarVariant();
        if (key.equals(carKey)) return;
        Bitmap bm = a.luxuryCarBitmap();
        if (bm != null) {
            carView.setImageBitmap(bm);
            carKey = key;
        } else {
            carView.setImageDrawable(null);
        }
    }

    @Override
    public void invalidateCar() {
        carKey = null;
        refreshCar();
    }

    @Override
    public void setSpeed(int kmh) {
        speedV.setText(String.valueOf(kmh));
    }

    @Override
    public void setClock(CharSequence t, CharSequence day) {
        time = t.toString();
        String drv = a.prefs.driver();
        clockDriver.setText(drv == null || drv.isEmpty() ? time : time + "  ·  " + drv);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) {
        navIcon.setImageDrawable(icon);
        navName.setText(name.toString().toUpperCase(Locale.getDefault()));
    }

    @Override
    public void setWeather(Weather w) { }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        song.setText(title);
        artist.setText(subtitle);
        btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) { }

    private static String dms(double v, boolean lat) {
        String hemi = lat ? (v >= 0 ? "N" : "S") : (v >= 0 ? "E" : "W");
        v = Math.abs(v);
        int d = (int) v;
        double m = (v - d) * 60;
        int mi = (int) m;
        int s = (int) Math.round((m - mi) * 60);
        if (s == 60) {
            s = 0;
            mi++;
        }
        return String.format(Locale.US, "%d°%02d'%02d\" %s", d, mi, s, hemi);
    }

    @Override
    public void onLocation(Location l) {
        if (l == null) return;
        if (l.hasAltitude()) {
            double m = l.getAltitude();
            alt.setText(String.format(Locale.US, "ALT: %,d m (%,d FT)", Math.round(m), Math.round(m * 3.28084)));
        }
        coords.setText(dms(l.getLatitude(), true) + "  ·  " + dms(l.getLongitude(), false));
        if (l.hasBearing()) compass.setBearing((l.getBearing() % 360f + 360f) % 360f);
    }

    // ---------- Vistas dibujadas ----------

    /** Brujula horizontal: cinta de rumbo que se desplaza con el rumbo GPS real, con marcador y lectura. */
    static final class Compass extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tri = new Path();
        private float bearing = Float.NaN;

        Compass(Context c) {
            super(c);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
        }

        void setBearing(float b) {
            if (Float.isNaN(bearing) || Math.abs(b - bearing) > 0.4f) {
                bearing = b;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float ppd = W / 110f;               // pixeles por grado (ventana de 110 deg)
            float base = H * 0.46f;
            float center = Float.isNaN(bearing) ? 0f : bearing;
            for (int d = -60; d <= 60; d++) {
                float ang = Math.round(center) + d;
                int a5 = ((int) ang % 360 + 360) % 360;
                if (a5 % 5 != 0) continue;
                float x = W / 2f + (ang - center) * ppd;
                boolean card = a5 % 45 == 0;
                boolean mid = a5 % 15 == 0;
                p.setColor(card ? ORANGE : 0xFF6F7975);
                p.setStrokeWidth(card ? 3f : 2f);
                float len = card ? H * 0.0f : mid ? H * 0.16f : H * 0.09f;
                if (!card) c.drawLine(x, base, x, base - len, p);
                if (card) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(a5 % 90 == 0 ? TEXT : MUTED);
                    p.setTextSize(H * 0.30f);
                    c.drawText(DIRS[a5 / 45], x, base - H * 0.02f, p);
                }
            }
            // Marcador naranja y lectura
            tri.reset();
            tri.moveTo(W / 2f - H * 0.07f, 0);
            tri.lineTo(W / 2f + H * 0.07f, 0);
            tri.lineTo(W / 2f, H * 0.12f);
            tri.close();
            p.setColor(ORANGE);
            p.setStyle(Paint.Style.FILL);
            c.drawPath(tri, p);
            p.setTextSize(H * 0.30f);
            String t = Float.isNaN(bearing) ? "--°"
                    : DIRS[Math.round(bearing / 45f) % 8] + " " + Math.round(bearing) + "°";
            c.drawText(t, W / 2f, H * 0.90f, p);
        }
    }

    /** Barra segmentada naranja de combustible con marca de reserva. */
    static final class FuelSeg extends View {
        private static final int SEGS = 24;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float fraction, reserve;

        FuelSeg(Context c) {
            super(c);
        }

        void set(float f, float res) {
            f = Math.max(0f, Math.min(1f, f));
            if (f != fraction || res != reserve) {
                fraction = f;
                reserve = res;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            r.set(0, 0, W, H);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF0C0E0D);
            c.drawRoundRect(r, 6, 6, p);
            float pad = 3f;
            float seg = (W - pad * 2) / SEGS;
            int lit = Math.round(fraction * SEGS);
            if (fraction > 0f && lit == 0) lit = 1;
            for (int i = 0; i < SEGS; i++) {
                float t = i / (float) (SEGS - 1);
                int col = t < 0.5f ? ORANGE : AMBER;
                p.setColor(i < lit ? col : 0xFF262B28);
                float x = pad + i * seg;
                r.set(x + 1.5f, pad, x + seg - 1.5f, H - pad);
                c.drawRoundRect(r, 3, 3, p);
            }
            p.setColor(0xFFF87171);
            float rx = pad + reserve * (W - pad * 2);
            c.drawRect(rx - 1.5f, 0, rx + 1.5f, H, p);
        }
    }

    /** Tecla de goma antideslizante: icono naranja, titulo, subtitulo (app asignada) y LED ambar. */
    static final class RubberKey extends View implements Shortcuts.Face {
        private final Drawable originalIcon;
        private final String originalTitle;
        private Drawable icon;
        private String title;
        private String sub = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        RubberKey(Context c, int iconRes, String title) {
            super(c);
            this.title = title;
            this.originalTitle = title;
            Drawable d = c.getDrawable(iconRes);
            icon = d == null ? null : d.mutate();
            if (icon != null) icon.setTint(ORANGE);
            originalIcon = icon;
            setClickable(true);
        }

        void setSub(String s) {
            if (!s.equals(sub)) {
                sub = s;
                invalidate();
            }
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            invalidate(); // las teclas se dibujan a mano: repintar el estado pulsado
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            boolean on = isPressed();
            r.set(2, 2, W - 2, H - 2);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, 0, 0, H, on ? 0xFF2A2420 : 0xFF2B302E, 0xFF161918, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, H * 0.16f, H * 0.16f, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(on ? 3f : 2f);
            p.setColor(on ? ORANGE : 0xFF3A423F);
            c.drawRoundRect(r, H * 0.16f, H * 0.16f, p);
            // Nervaduras de goma
            p.setStrokeWidth(2f);
            p.setColor(0xFF202523);
            for (int i = 0; i < 3; i++) {
                float y = H * (0.80f + i * 0.045f);
                c.drawLine(W * 0.1f, y, W * 0.9f, y, p);
            }
            p.setStyle(Paint.Style.FILL);
            // LED ambar (arriba a la derecha)
            p.setColor(on ? 0xFFFFD28A : ORANGE);
            r.set(W * 0.80f, H * 0.12f, W * 0.93f, H * 0.19f);
            c.drawRoundRect(r, 4, 4, p);
            // Icono
            float is = H * 0.34f;
            if (icon != null) {
                int ix = (int) (W * 0.08f);
                int iy = (int) (H * 0.36f);
                icon.setBounds(ix, iy, ix + (int) is, iy + (int) is);
                icon.draw(c);
            }
            float tx = W * 0.08f + is + W * 0.05f;
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.setTextAlign(Paint.Align.LEFT);
            p.setColor(ORANGE);
            p.setTextSize(H * 0.20f);
            c.drawText(android.text.TextUtils.ellipsize(title, new android.text.TextPaint(p), W * 0.95f - tx,
                    android.text.TextUtils.TruncateAt.END).toString(), tx, H * 0.52f, p);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
            p.setColor(0xFFC9CFCC);
            float ts = H * 0.15f;
            p.setTextSize(ts);
            float avail = W * 0.94f - tx;
            while (p.measureText(sub) > avail && ts > H * 0.08f) {
                ts -= 0.5f;
                p.setTextSize(ts);
            }
            c.drawText(sub, tx, H * 0.70f, p);
        }

        @Override
        public void setFace(String name, Drawable appIcon) {
            title = name != null ? name : originalTitle;
            icon = appIcon != null ? appIcon : originalIcon;
            invalidate();
        }
    }
}
