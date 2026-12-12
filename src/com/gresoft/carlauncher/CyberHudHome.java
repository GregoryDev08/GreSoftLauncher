package com.gresoft.carlauncher;

import android.content.Context;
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
import android.os.Handler;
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
 * Tema "Cyber-Motorsport HUD": cabina de competicion con telemetria 100% real del launcher.
 * Barra LED superior = velocidad GPS (0-180 km/h); centro = velocidad, rumbo, hora y conductor sobre una
 * carretera nocturna en perspectiva; izquierda = 4 hexagonos (combustible, odometro, trip, aceite);
 * derecha = mapa (reubicado desde la pantalla clasica) y reproductor; abajo = interruptores de acceso.
 * No hay RPM, marcha, voltaje, refrigerante ni fuerza G: no existen como dato real en el launcher.
 */
final class CyberHudHome extends PctLayout implements ThemeOverlay {

    static final int BG = 0xFF05070C;
    static final int RED = 0xFFFF2E4C;
    static final int BLUE = 0xFF38BDF8;
    static final int GREEN = 0xFF22C55E;
    static final int YELLOW = 0xFFFACC15;
    private static final int PANEL = 0xD90B1019;
    private static final int TEXT = 0xFFF1F5F9;
    private static final int MUTED = 0xFF94A3B8;
    private static final float MAX_KMH = 180f;
    private static final String[] CARDINALS = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};

    private final WebHomeActivity a;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final float density;
    private final Handler handler = new Handler();

    private final ShiftBar shiftBar;
    private final Road road;
    private final TextView speed, heading, timeTv, driver;
    private final Hex hexFuel, hexOdo, hexTrip, hexOil;
    private final TextView mapHeading, song, artist, timeLine;
    private final WaveformProgressView wave;
    private final ImageButton btnPlay;
    private final ImageView carView;
    private String carKey;
    private boolean active;

    CyberHudHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        a = activity;
        miniMap = map;
        mapContainer = mapFrame;
        mapArrow = arrow;
        density = activity.getResources().getDisplayMetrics().density;
        setTag("0,0,100,100");
        setClickable(true);
        setBackgroundColor(BG);
        addView(Backdrop.of(activity, R.drawable.bg_cyber));

        // ----- Carretera nocturna en perspectiva (detras de todo) -----
        road = new Road(a);
        road.setTag("0,15,100,71");
        addView(road);

        // ----- Barra LED superior: velocidad GPS -----
        shiftBar = new ShiftBar(a);
        shiftBar.setTag("3,2.4,94,11.4");
        addView(shiftBar);

        // ----- Bloque central -----
        View box = new View(a);
        box.setTag("26,17,42,15.4");
        box.setBackground(neon(0xE6080B12, RED, 14));
        addView(box);
        heading = text("--", "27.6,18.4,13.4,5.4,4.2", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        driver = text("", "27.6,24.2,13.4,3.6,2.1", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        timeTv = text("--:--", "27.6,28,13.4,3.8,2.9", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        speed = text("0", "41.4,18.2,17.6,13,10.6", TEXT, true, Gravity.CENTER);
        text("km/h", "59,25.4,7.6,4.4,2.8", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);

        // ----- Vehiculo sobre la carretera -----
        carView = new ImageView(a);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setTag("23,39,42,43");
        carView.setOnClickListener(v -> HomeDialogs.showCarPicker(a));
        addView(carView);

        // ----- Columna izquierda: hexagonos -----
        hexFuel = hex("FUEL LEVEL", "3.4,15.6,13.6,16", RED, v -> HomeDialogs.showFuel(a));
        hexOdo = hex("ODOMETER", "3.4,32.6,13.6,16", BLUE, v -> HomeDialogs.showOdometer(a));
        hexTrip = hex("TRIP DIST", "3.4,49.6,13.6,16", RED, v -> HomeDialogs.confirmTripReset(a));
        hexOil = hex("OIL LIFE", "3.4,66.6,13.6,16", BLUE, v -> HomeDialogs.showOdometer(a));

        // ----- Columna derecha: mapa -----
        View mapFrameBg = new View(a);
        mapFrameBg.setTag("70,17,28,31");
        mapFrameBg.setBackground(neon(PANEL, BLUE, 14));
        addView(mapFrameBg);
        mapContainer.setTag("70.5,17.8,27,29.4");
        mapContainer.setBackground(solid(0xFF0F172A, 10));
        clip(mapContainer, 10);
        addView(mapContainer);
        mapArrow.setTag("82.2,29.2,3.2,5.7");
        mapArrow.setColorFilter(RED);
        addView(mapArrow);
        View mapTouch = new View(a);
        mapTouch.setTag("70.5,17.8,27,29.4");
        mapTouch.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(mapTouch);
        mapHeading = text("RADAR · --", "72,18.8,14,3.8,2.3", BLUE, true, Gravity.CENTER_VERTICAL | Gravity.START);
        mapHeading.setBackgroundColor(0x99000000);
        mapHeading.setPadding(px(6), 0, px(6), 0);

        // ----- Columna derecha: reproductor -----
        View media = new View(a);
        media.setTag("70,50,28,34");
        media.setBackground(neon(PANEL, RED, 14));
        addView(media);
        song = text("Nada sonando", "71.6,51.6,24,4.6,3.2", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        artist = text("", "71.6,56.2,24,3.6,2.3", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        song.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        song.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        wave = new WaveformProgressView(a);
        wave.setTag("71.6,60.4,25,9");
        wave.setCanSeek(false);
        addView(wave);
        timeLine = text("--:-- / --:--", "71.6,70,25,3.4,2.2", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);
        ImageButton prev = mediaButton(R.drawable.ic_prev, "75.4,74.2,4,7,0,0.26", false);
        btnPlay = mediaButton(R.drawable.ic_play, "81.2,73.6,4.6,8.2,0,0.25", true);
        ImageButton next = mediaButton(R.drawable.ic_next, "87,74.2,4,7,0,0.26", false);
        prev.setOnClickListener(v -> a.nowPlayingControl(0));
        btnPlay.setOnClickListener(v -> a.nowPlayingControl(1));
        next.setOnClickListener(v -> a.nowPlayingControl(2));

        // ----- Barra inferior: interruptores -----
        String[] names = {"NAV", "RADIO", "PHONE", "BT AUDIO", "LOCAL", "EQ", "APPS", "AJUSTES"};
        String[] slots = {LauncherPrefs.SHORTCUT_NAV, LauncherPrefs.SHORTCUT_RADIO, LauncherPrefs.SHORTCUT_PHONE,
                LauncherPrefs.SHORTCUT_BT, LauncherPrefs.SHORTCUT_LOCAL, LauncherPrefs.SHORTCUT_EQ, null, ""};
        for (int i = 0; i < names.length; i++) {
            final String slot = slots[i];
            final String label = names[i];
            SwitchKey k = new SwitchKey(a, label, i % 2 == 0 ? RED : BLUE);
            k.setTag((2.6f + i * 12.1f) + ",87.6,11.4,10.2");
            if (slot == null) {
                k.setOnClickListener(v -> HomeDialogs.showAppDrawer(a));
            } else if (slot.isEmpty()) {
                k.setOnClickListener(v -> HomeDialogs.showSettings(a));
            } else {
                k.setOnClickListener(v -> a.openSlot(slot, label));
                k.setOnLongClickListener(v -> {
                    HomeDialogs.showShortcutPicker(a, slot, label, slot.equals(LauncherPrefs.SHORTCUT_NAV) ? a::updateNavBadge : null);
                    return true;
                });
            }
            addView(k);
            Shortcuts.bind(a, k, slot);
        }

        refresh();
    }

    // ---------- Construccion ----------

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
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(radiusDp));
        g.setStroke(Math.max(1, px(widthDp)), stroke);
        return g;
    }

    private Drawable neon(int fill, int color, float radiusDp) {
        GradientDrawable halo = outline(0x00000000, (color & 0x00FFFFFF) | 0x33000000, 5, radiusDp + 2);
        GradientDrawable core = outline(fill, color, 1.6f, radiusDp);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{halo, core});
        ld.setLayerInset(1, px(2), px(2), px(2), px(2));
        return ld;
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

    private Hex hex(String label, String tag, int color, final OnClick click) {
        Hex h = new Hex(a, label, color);
        h.setTag(tag);
        h.setOnClickListener(click::run);
        addView(h);
        return h;
    }

    private interface OnClick {
        void run(View v);
    }

    private ImageButton mediaButton(int icon, String tag, boolean primary) {
        ImageButton b = new ImageButton(a);
        b.setTag(tag);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(TEXT);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, outline(0x66FF2E4C, RED, 2, 40));
        s.addState(new int[]{}, outline(primary ? 0x33FF2E4C : 0xFF121826, primary ? RED : 0xFF263147, primary ? 2 : 1.2f, 40));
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
        setActive(false);
        removeView(mapContainer);
        removeView(mapArrow);
        mapContainer.setBackground(null);
        mapContainer.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        mapContainer.setClipToOutline(false);
    }

    @Override
    public void refresh() {
        refreshCar();
        LauncherPrefs p = a.prefs;
        String drv = p.driver();
        driver.setText(drv == null || drv.isEmpty() ? "" : drv);

        float l = p.liters();
        float cap = Math.max(1f, p.tankCapacity());
        float frac = Math.min(1f, Math.max(0f, l / cap));
        boolean low = l <= p.fuelReserveLiters();
        hexFuel.set(Math.round(frac * 100f) + "%", "RANGE " + p.estimatedRangeKm() + " km", frac, low ? YELLOW : -1);

        hexOdo.set(String.valueOf(Odometer.currentKm(a)), "km", -1f, -1);
        hexTrip.set(String.format(Locale.US, "%.1f", p.trip()), "km · toca: reiniciar", -1f, -1);

        int remaining = Odometer.remainingKm(a);
        int interval = Math.max(1, Odometer.intervalKm(a));
        float oil = Math.min(1f, Math.max(0f, remaining / (float) interval));
        boolean warn = remaining <= LauncherPrefs.OIL_WARN_KM;
        String state = remaining < 0 ? "VENCIDO" : warn ? "CAMBIAR PRONTO" : "OK";
        hexOil.set(remaining + "", "km · " + state, oil, warn ? YELLOW : -1);
    }

    @Override
    public void invalidateCar() {
        carKey = null;
        refreshCar();
    }

    /** Recarga la imagen del vehiculo (variante, pack o foto propia) solo si cambio. */
    private void refreshCar() {
        String key = a.prefs.useCustomCarPhoto()
                ? "custom#" + LauncherPrefs.customCarPhotoFile(a).lastModified()
                : a.prefs.effectiveCarVariant();
        if (key.equals(carKey)) return;
        Bitmap bm = a.luxuryCarBitmap();
        carView.setImageBitmap(bm);
        if (bm != null) carKey = key;
    }

    @Override
    public void setSpeed(int kmh) {
        speed.setText(String.valueOf(kmh));
        shiftBar.setSpeed(kmh);
        road.setSpeed(kmh);
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        timeTv.setText(time);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) { }

    @Override
    public void setWeather(Weather w) { }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        song.setText(title);
        artist.setText(subtitle);
        wave.setPlaying(playing);
        btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        wave.setProgress(fraction);
        timeLine.setText(elapsed + " / " + remaining);
    }

    @Override
    public void onLocation(Location l) {
        if (l == null || !l.hasBearing()) return;
        float b = (l.getBearing() % 360f + 360f) % 360f;
        String h = CARDINALS[Math.round(b / 45f) % 8] + " " + Math.round(b) + "°";
        heading.setText(h);
        mapHeading.setText("RADAR · " + h);
    }

    @Override
    public void setActive(boolean on) {
        active = on;
        handler.removeCallbacks(frame);
        if (on) handler.post(frame);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(frame);
    }

    /** Anima las marcas de la carretera segun la velocidad (solo si el vehiculo avanza). */
    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            road.step();
            handler.postDelayed(this, 40);
        }
    };

    // ---------- Vistas dibujadas ----------

    /** Barra LED tipo shift-light: 0..180 km/h, verde -> amarillo -> rojo carmesi. */
    static final class ShiftBar extends View {
        private static final int LEDS = 48;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int kmh;

        ShiftBar(Context c) {
            super(c);
            txt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            txt.setTextAlign(Paint.Align.CENTER);
        }

        void setSpeed(int v) {
            if (v != kmh) {
                kmh = v;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float labelW = W * 0.075f;
            float barX = labelW;
            float barW = W - labelW - W * 0.005f;
            float barH = H * 0.46f;
            r.set(barX - 4, 0, barX + barW + 4, barH + 8);
            p.setColor(0xFF0B1019);
            c.drawRoundRect(r, 8, 8, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(0xFF1E293B);
            c.drawRoundRect(r, 8, 8, p);
            p.setStyle(Paint.Style.FILL);
            float seg = barW / LEDS;
            int lit = Math.round(Math.min(MAX_KMH, Math.max(0, kmh)) / MAX_KMH * LEDS);
            for (int i = 0; i < LEDS; i++) {
                float f = i / (float) (LEDS - 1);
                int col = f < 0.5f ? GREEN : f < 0.75f ? YELLOW : RED;
                p.setColor(i < lit ? col : (col & 0x00FFFFFF) | 0x22000000);
                float x = barX + i * seg;
                r.set(x + seg * 0.14f, 4, x + seg * 0.86f, barH + 4);
                c.drawRoundRect(r, 3, 3, p);
            }
            txt.setColor(0xFFCBD5E1);
            txt.setTextAlign(Paint.Align.LEFT);
            txt.setTextSize(H * 0.3f);
            c.drawText("GPS", 2, H * 0.34f, txt);
            txt.setColor(0xFF64748B);
            txt.setTextSize(H * 0.2f);
            c.drawText("km/h", 2, H * 0.58f, txt);
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setColor(0xFF94A3B8);
            txt.setTextSize(H * 0.24f);
            for (int v = 0; v <= 180; v += 30) {
                float x = barX + (v / MAX_KMH) * barW;
                if (v == 180) x -= seg;
                c.drawText(String.valueOf(v), x, H * 0.97f, txt);
            }
        }
    }

    /** Widget hexagonal con borde neon: etiqueta, valor grande, subtitulo y barra opcional. */
    static final class Hex extends View {
        private final String label;
        private final int color;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();
        private String value = "--", sub = "";
        private float bar = -1f;
        private int barColor = -1;

        Hex(Context c, String label, int color) {
            super(c);
            this.label = label;
            this.color = color;
            line.setStyle(Paint.Style.STROKE);
            txt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            txt.setTextAlign(Paint.Align.CENTER);
        }

        void set(String v, String s, float barFraction, int barCol) {
            if (v.equals(value) && s.equals(sub) && barFraction == bar && barCol == barColor) return;
            value = v;
            sub = s;
            bar = barFraction;
            barColor = barCol;
            invalidate();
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
            float in = Math.max(3f, H * 0.03f);
            float k = W * 0.25f; // punta lateral
            path.reset();
            path.moveTo(k, in);
            path.lineTo(W - k, in);
            path.lineTo(W - in, H / 2f);
            path.lineTo(W - k, H - in);
            path.lineTo(k, H - in);
            path.lineTo(in, H / 2f);
            path.close();
            fill.setColor(isPressed() ? (color & 0x00FFFFFF) | 0x55000000 : 0xF0080B12);
            c.drawPath(path, fill);
            line.setColor((color & 0x00FFFFFF) | 0x44000000);
            line.setStrokeWidth(in * 2.6f);
            c.drawPath(path, line);
            line.setColor(color);
            line.setStrokeWidth(in * 0.9f);
            c.drawPath(path, line);

            txt.setColor(0xFFCBD5E1);
            txt.setTextSize(H * 0.105f);
            c.drawText(label, W / 2f, H * 0.25f, txt);
            txt.setColor(0xFFFFFFFF);
            float vs = H * 0.27f;
            txt.setTextSize(vs);
            float maxW = W * 0.62f;
            while (txt.measureText(value) > maxW && vs > H * 0.12f) {
                vs -= 1f;
                txt.setTextSize(vs);
            }
            c.drawText(value, W / 2f, H * 0.53f, txt);
            txt.setColor(0xFF94A3B8);
            float ss = H * 0.095f;
            txt.setTextSize(ss);
            while (txt.measureText(sub) > W * 0.64f && ss > H * 0.05f) {
                ss -= 0.5f;
                txt.setTextSize(ss);
            }
            c.drawText(sub, W / 2f, H * 0.67f, txt);
            if (bar >= 0f) {
                float bw = W * 0.5f;
                float x0 = (W - bw) / 2f;
                int n = 10;
                float seg = bw / n;
                int lit = Math.round(bar * n);
                int col = barColor != -1 ? barColor : color;
                for (int i = 0; i < n; i++) {
                    fill.setColor(i < lit ? col : (col & 0x00FFFFFF) | 0x2A000000);
                    r.set(x0 + i * seg + 1.5f, H * 0.74f, x0 + (i + 1) * seg - 1.5f, H * 0.80f);
                    c.drawRect(r, fill);
                }
            }
        }
    }

    /** Interruptor de aviacion: etiqueta, palanca con aro neon y dos barras LED. */
    static final class SwitchKey extends View implements Shortcuts.Face {
        private final String original;
        private String label;
        private Drawable appIcon;
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        SwitchKey(Context c, String label, int color) {
            super(c);
            this.original = label;
            this.label = label;
            this.color = color;
            setClickable(true);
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
            p.setShader(new LinearGradient(0, 0, 0, H, 0xFF161C28, 0xFF0A0E16, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, H * 0.1f, H * 0.1f, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f);
            p.setColor(on ? color : 0xFF2A3447);
            c.drawRoundRect(r, H * 0.1f, H * 0.1f, p);
            p.setStyle(Paint.Style.FILL);

            p.setColor(0xFFE2E8F0);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(H * 0.19f);
            c.drawText(android.text.TextUtils.ellipsize(label, new android.text.TextPaint(p), W * 0.9f,
                    android.text.TextUtils.TruncateAt.END).toString(), W / 2f, H * 0.28f, p);

            // Palanca: aro + vastago (arriba = activo al presionar)
            float cx = W * 0.27f;
            float cy = H * 0.64f;
            float rad = H * 0.2f;
            if (appIcon != null) {
                int s = (int) (rad * 2.6f);
                appIcon.setBounds((int) (cx - s / 2f), (int) (cy - s / 2f), (int) (cx + s / 2f), (int) (cy + s / 2f));
                appIcon.draw(c);
            } else {
            p.setColor(0xFF05070C);
            c.drawCircle(cx, cy, rad * 1.25f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(H * 0.045f);
            p.setColor(color);
            c.drawCircle(cx, cy, rad, p);
            p.setStrokeWidth(H * 0.07f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(on ? color : 0xFFB6BDD0);
            c.drawLine(cx, cy, cx, cy + (on ? -rad * 0.9f : rad * 0.9f), p);
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
            }

            // Barras LED
            float bx = W * 0.46f;
            float bw = W * 0.42f;
            for (int i = 0; i < 2; i++) {
                int col = i == 0 ? RED : BLUE;
                boolean lit = on || i == 0 == (color == RED);
                p.setColor(lit ? col : (col & 0x00FFFFFF) | 0x33000000);
                float y = H * (0.50f + i * 0.22f);
                r.set(bx, y, bx + bw, y + H * 0.12f);
                c.drawRoundRect(r, H * 0.05f, H * 0.05f, p);
            }
        }

        @Override
        public void setFace(String name, Drawable icon) {
            label = name != null ? name : original;
            appIcon = icon;
            invalidate();
        }
    }

    /** Carretera nocturna en perspectiva con lineas HUD; las marcas centrales avanzan con la velocidad. */
    static final class Road extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private int kmh;
        private float offset;

        Road(Context c) {
            super(c);
        }

        void setSpeed(int v) {
            kmh = v;
        }

        void step() {
            if (kmh > 2) {
                offset = (offset + 0.012f + kmh / 180f * 0.05f) % 1f;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float hy = H * 0.34f;
            float vx = W * 0.5f;
            p.setStyle(Paint.Style.FILL);

            // Bordes de la calzada y lineas laterales (convergen al punto de fuga)
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, W * 0.003f));
            float[] bottoms = {W * 0.18f, W * 0.82f};
            for (int i = 0; i < 2; i++) {
                p.setColor(i == 0 ? 0xAAFF2E4C : 0xAA38BDF8);
                c.drawLine(vx + (i == 0 ? -W * 0.01f : W * 0.01f), hy, bottoms[i], H, p);
                p.setColor(i == 0 ? 0x55FF2E4C : 0x5538BDF8);
                float outer = i == 0 ? W * 0.02f : W * 0.98f;
                c.drawLine(vx + (i == 0 ? -W * 0.03f : W * 0.03f), hy, outer, H, p);
            }
            // Marcas centrales con perspectiva (chevrons que avanzan)
            p.setStyle(Paint.Style.FILL);
            int n = 7;
            for (int i = 0; i < n; i++) {
                float t = ((i + offset) / n);       // 0 lejos .. 1 cerca
                float tp = t * t;                    // perspectiva
                float y = hy + (H - hy) * tp;
                float w = W * (0.004f + 0.045f * tp);
                float len = (H - hy) * (0.01f + 0.07f * tp);
                p.setColor((0x00FFFFFF & BLUE) | ((int) (60 + 180 * tp) << 24));
                path.reset();
                path.moveTo(vx - w, y);
                path.lineTo(vx, y - len);
                path.lineTo(vx + w, y);
                path.lineTo(vx, y - len * 0.45f);
                path.close();
                c.drawPath(path, p);
            }
        }
    }
}
