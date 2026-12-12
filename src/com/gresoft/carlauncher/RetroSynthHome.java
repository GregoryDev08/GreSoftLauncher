package com.gresoft.carlauncher;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.media.audiofx.Visualizer;
import android.os.Handler;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Tema "Retro 80s Synthwave": tablero digital ochentero (neon cian / magenta / ambar sobre negro).
 * Izquierda: velocimetro de 7 segmentos, combustible en arco segmentado, vida del aceite, odometro y trip.
 * Centro: analizador de espectro (Visualizer real si hay permiso, animacion ritmica si no) y cassette.
 * Derecha: el mapa del launcher (reubicado aqui) con rumbo, y reloj LED ambar. Abajo: teclas con LED.
 * Solo presenta datos que le empuja {@link WebHomeActivity}; no cambia GPS, combustible, voz ni OTA.
 */
final class RetroSynthHome extends PctLayout implements ThemeOverlay {

    static final int BG = 0xFF06070D;
    static final int CYAN = 0xFF00F0FF;
    static final int MAGENTA = 0xFFFF2A85;
    static final int AMBER = 0xFFFFB800;
    private static final int PANEL_FILL = 0xD60A0C14;
    private static final String[] CARDINALS = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};
    private static final long FRAME_MS = 40;

    private final WebHomeActivity a;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final float density;
    private final Handler handler = new Handler();

    private final SevenSeg speedSeg, odoSeg, tripSeg, clockSeg;
    private final FuelArc fuelArc;
    private final SegBar oilBar;
    private final TextView fuelPct, fuelLiters, oilPct, oilKm;
    private final TextView heading, dateTv, tempTv;
    private final Spectrum spectrum;
    private final Cassette cassette;
    private final TextView keyPrev, keyPlay, keyNext;

    private boolean active, playing, attached;
    private Visualizer viz;
    private final float[] vizLevels = new float[Spectrum.BANDS];
    private volatile long vizAt;

    RetroSynthHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        a = activity;
        miniMap = map;
        mapContainer = mapFrame;
        mapArrow = arrow;
        density = activity.getResources().getDisplayMetrics().density;
        setTag("0,0,100,100");
        setClickable(true);
        setBackgroundColor(BG);
        addView(Backdrop.of(activity, R.drawable.bg_retro));

        // ===== Panel izquierdo: instrumentacion =====
        panel("1.5,3,31.5,81", CYAN);
        BracketView brackets = new BracketView(a);
        brackets.setTag("2.8,5,28.9,20");
        addView(brackets);
        speedSeg = new SevenSeg(a, MAGENTA, 3);
        speedSeg.setTag("8.4,6.6,15.6,16.5");
        speedSeg.setText("0");
        addView(speedSeg);
        text("KM/H", "24.6,13.2,6.2,5,3.6", MAGENTA, true, Gravity.CENTER_VERTICAL | Gravity.START);

        text("FUEL", "3.6,29.4,8,4,3.0", CYAN, true, Gravity.CENTER_VERTICAL | Gravity.START);
        fuelArc = new FuelArc(a);
        fuelArc.setTag("3.6,33.4,15,45");
        addView(fuelArc);
        text("E", "3.6,77,2,4,2.6", AMBER, true, Gravity.CENTER);
        text("F", "17.8,31,2,4,2.6", CYAN, true, Gravity.CENTER);
        fuelPct = text("--%", "9.6,59.2,9,6.4,4.8", AMBER, true, Gravity.CENTER_VERTICAL | Gravity.END);
        fuelLiters = text("-- L", "9.6,66,9,4,2.6", CYAN, true, Gravity.CENTER_VERTICAL | Gravity.END);
        View fuelTouch = new View(a);
        fuelTouch.setTag("3.6,29,16,52");
        fuelTouch.setOnClickListener(v -> HomeDialogs.showFuel(a));
        addView(fuelTouch);

        oilBar = new SegBar(a);
        oilBar.setTag("21,34,2.6,45");
        addView(oilBar);
        text("OIL LIFE", "24.4,33.6,8,3.6,2.2", CYAN, true, Gravity.CENTER_VERTICAL | Gravity.START);
        oilPct = text("--%", "24.4,37.4,8,5.4,4.2", AMBER, true, Gravity.CENTER_VERTICAL | Gravity.START);
        oilKm = text("", "24.4,43,8,3.4,2.0", CYAN, false, Gravity.CENTER_VERTICAL | Gravity.START);
        text("ODO km", "24.4,52,8,3.4,2.2", CYAN, true, Gravity.CENTER_VERTICAL | Gravity.START);
        odoSeg = new SevenSeg(a, AMBER, 6);
        odoSeg.setTag("24.4,55.4,8,4.8");
        addView(odoSeg);
        text("TRIP km", "24.4,63,8,3.4,2.2", CYAN, true, Gravity.CENTER_VERTICAL | Gravity.START);
        tripSeg = new SevenSeg(a, MAGENTA, 6);
        tripSeg.setTag("24.4,66.4,8,4.8");
        addView(tripSeg);
        View odoTouch = new View(a);
        odoTouch.setTag("24.4,52,8,10");
        odoTouch.setOnClickListener(v -> HomeDialogs.showOdometer(a));
        addView(odoTouch);
        View tripTouch = new View(a);
        tripTouch.setTag("24.4,63,8,9");
        tripTouch.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        addView(tripTouch);

        // ===== Panel central: espectro + cassette =====
        panel("34.5,3,31,36", MAGENTA);
        spectrum = new Spectrum(a);
        spectrum.setTag("35.6,4.4,28.8,33.2");
        addView(spectrum);

        panel("34.5,41,31,43", MAGENTA);
        cassette = new Cassette(a);
        cassette.setTag("35.4,42.2,29.2,29");
        addView(cassette);
        keyPrev = consoleKey("PREV", "37.6,73.2,8.2,8.8", AMBER, v -> a.nowPlayingControl(0));
        keyPlay = consoleKey("PLAY", "46.4,73.2,9.2,8.8", CYAN, v -> a.nowPlayingControl(1));
        keyNext = consoleKey("NEXT", "56.2,73.2,8.2,8.8", AMBER, v -> a.nowPlayingControl(2));

        // ===== Panel derecho: mapa + reloj =====
        panel("67.5,3,31,46", CYAN);
        text("MAPA · NAV", "68.7,3.9,13,4,2.3", CYAN, true, Gravity.CENTER_VERTICAL | Gravity.START);
        heading = text("HEADING: --", "80.5,3.9,17.2,4,2.3", CYAN, false, Gravity.CENTER_VERTICAL | Gravity.END);
        mapContainer.setTag("68.2,8.6,29.6,39.2");
        mapContainer.setBackground(solid(0xFF0F172A, 10));
        clip(mapContainer, 10);
        addView(mapContainer);
        mapArrow.setTag("81.5,25.4,3.2,5.7");
        mapArrow.setColorFilter(CYAN);
        addView(mapArrow);
        View mapTouch = new View(a);
        mapTouch.setTag("68.2,8.6,29.6,39.2");
        mapTouch.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(mapTouch);

        panel("67.5,51,31,33", AMBER);
        clockSeg = new SevenSeg(a, AMBER, 4);
        clockSeg.setTag("69,54,28,16");
        clockSeg.setText("00:00");
        addView(clockSeg);
        dateTv = text("", "69,72.4,18,4.4,2.8", AMBER, true, Gravity.CENTER_VERTICAL | Gravity.START);
        tempTv = text("", "86,72.4,11.6,4.4,2.8", AMBER, true, Gravity.CENTER_VERTICAL | Gravity.END);
        View dateTouch = new View(a);
        dateTouch.setTag("69,72.4,18,4.4");
        dateTouch.setOnClickListener(v -> CalendarDialog.show(a));
        addView(dateTouch);

        // ===== Dock inferior =====
        String[] names = {"RADIO", "BT AUDIO", "PHONE", "NAV", "APPS", "AJUSTES"};
        int[] colors = {AMBER, CYAN, MAGENTA, CYAN, AMBER, MAGENTA};
        String[] slots = {LauncherPrefs.SHORTCUT_RADIO, LauncherPrefs.SHORTCUT_BT, LauncherPrefs.SHORTCUT_PHONE,
                LauncherPrefs.SHORTCUT_NAV, null, ""};
        for (int i = 0; i < 6; i++) dockKey(1.5f + i * 16.2f, names[i], colors[i], slots[i]);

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

    /** Caja con borde neon: halo exterior tenue + borde fino brillante. */
    private Drawable neon(int fill, int color, float radiusDp) {
        GradientDrawable halo = outline(0x00000000, (color & 0x00FFFFFF) | 0x33000000, 5, radiusDp + 2);
        GradientDrawable core = outline(fill, color, 1.6f, radiusDp);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{halo, core});
        ld.setLayerInset(1, px(2), px(2), px(2), px(2));
        return ld;
    }

    private void panel(String tag, int color) {
        View v = new View(a);
        v.setTag(tag);
        v.setBackground(neon(PANEL_FILL, color, 14));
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
        t.setShadowLayer(px(4), 0, 0, (color & 0x00FFFFFF) | 0x99000000);
        addView(t);
        return t;
    }

    private interface OnClick {
        void run(View v);
    }

    /** Tecla fisica retroiluminada del cassette (PREV / PLAY / NEXT). */
    private TextView consoleKey(String label, String tag, int color, OnClick click) {
        TextView t = new TextView(a);
        t.setTag(tag + ",2.6");
        t.setText(label);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        t.setShadowLayer(px(4), 0, 0, (color & 0x00FFFFFF) | 0x99000000);
        t.setBackground(keyBg(color));
        t.setOnClickListener(click::run);
        addView(t);
        return t;
    }

    private StateListDrawable keyBg(int color) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, outline((color & 0x00FFFFFF) | 0x66000000, color, 2, 8));
        s.addState(new int[]{}, outline(0xFF151823, (color & 0x00FFFFFF) | 0xAA000000, 1.5f, 8));
        return s;
    }

    private void dockKey(float x, String label, final int color, final String slot) {
        final TextView key = new TextView(a);
        key.setTag(x + ",87.4,15.4,9.6,3.4");
        key.setText(label);
        key.setTextColor(color);
        key.setGravity(Gravity.CENTER);
        key.setIncludeFontPadding(false);
        key.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        key.setShadowLayer(px(4), 0, 0, (color & 0x00FFFFFF) | 0x99000000);
        key.setBackground(keyBg(color));
        if (slot == null) {
            key.setOnClickListener(v -> HomeDialogs.showAppDrawer(a));
        } else if (slot.isEmpty()) {
            key.setOnClickListener(v -> HomeDialogs.showSettings(a));
        } else {
            key.setOnClickListener(v -> a.openSlot(slot, label));
            key.setOnLongClickListener(v -> {
                HomeDialogs.showShortcutPicker(a, slot, label, null);
                return true;
            });
        }
        addView(key);
        Shortcuts.bind(a, key, slot);
        View led = new View(a);
        led.setTag((x + 1.3f) + ",90.6,0.8,1.4");
        led.setBackground(solid(color, 20));
        addView(led);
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
        LauncherPrefs p = a.prefs;
        float l = p.liters();
        float cap = Math.max(1f, p.tankCapacity());
        float frac = Math.min(1f, Math.max(0f, l / cap));
        fuelArc.setFraction(frac);
        fuelPct.setText(Math.round(frac * 100f) + "%");
        fuelPct.setTextColor(l <= p.fuelReserveLiters() ? MAGENTA : AMBER);
        fuelLiters.setText(String.format(Locale.US, "%.1f L", l));

        int remaining = Odometer.remainingKm(a);
        int interval = Math.max(1, Odometer.intervalKm(a));
        float oil = Math.min(1f, Math.max(0f, remaining / (float) interval));
        oilBar.setFraction(oil);
        oilPct.setText(Math.round(oil * 100f) + "%");
        oilPct.setTextColor(remaining <= LauncherPrefs.OIL_WARN_KM ? MAGENTA : AMBER);
        oilKm.setText(remaining >= 0 ? remaining + " km" : "VENCIDO");

        odoSeg.setText(String.valueOf(Odometer.currentKm(a)));
        tripSeg.setText(String.format(Locale.US, "%.1f", p.trip()));
    }

    @Override
    public void invalidateCar() { }

    @Override
    public void setSpeed(int kmh) {
        speedSeg.setText(String.valueOf(kmh));
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        clockSeg.setText(time.toString());
        dateTv.setText(day);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) { }

    @Override
    public void setWeather(Weather w) {
        if (w != null) tempTv.setText(w.temp + "°C");
    }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean isPlaying) {
        cassette.setTrack(title.toString(), subtitle.toString());
        keyPlay.setText(isPlaying ? "PAUSE" : "PLAY");
        if (isPlaying != playing) {
            playing = isPlaying;
            refreshViz();
        }
        cassette.setPlaying(isPlaying);
        spectrum.setPlaying(isPlaying);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        cassette.setElapsed(elapsed.toString());
    }

    @Override
    public void onLocation(Location l) {
        if (l != null && l.hasBearing()) {
            float b = (l.getBearing() % 360f + 360f) % 360f;
            heading.setText(String.format(Locale.US, "HEADING: %s %d°", CARDINALS[Math.round(b / 45f) % 8], Math.round(b)));
        }
    }

    // ---------- Animacion y Visualizer ----------

    @Override
    public void setActive(boolean on) {
        active = on;
        if (on) startTicker();
        else handler.removeCallbacks(frame);
        refreshViz();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        if (active) startTicker();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        handler.removeCallbacks(frame);
        stopViz();
    }

    private void startTicker() {
        handler.removeCallbacks(frame);
        handler.post(frame);
    }

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            boolean live = viz != null && System.currentTimeMillis() - vizAt < 400;
            spectrum.step(live ? vizLevels : null);
            cassette.step();
            handler.postDelayed(this, FRAME_MS);
        }
    };

    /** Mantiene el Visualizer solo mientras hay audio sonando, la capa esta visible y existe permiso. */
    private void refreshViz() {
        if (active && playing && viz == null) startViz();
        else if ((!active || !playing) && viz != null) stopViz();
    }

    private void startViz() {
        if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        try {
            Visualizer v = new Visualizer(0); // mezcla de salida del sistema
            int[] range = Visualizer.getCaptureSizeRange();
            v.setCaptureSize(Math.max(range[0], Math.min(range[1], 512)));
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer vis, byte[] waveform, int samplingRate) { }

                @Override
                public void onFftDataCapture(Visualizer vis, byte[] fft, int samplingRate) {
                    int bins = fft.length / 2 - 1;
                    if (bins < Spectrum.BANDS) return;
                    float energy = 0f;
                    for (int b = 0; b < Spectrum.BANDS; b++) {
                        int lo = (int) Math.round(Math.pow(bins, b / (double) Spectrum.BANDS));
                        int hi = (int) Math.round(Math.pow(bins, (b + 1) / (double) Spectrum.BANDS));
                        lo = Math.max(1, lo);
                        hi = Math.max(lo + 1, Math.min(bins, hi));
                        double sum = 0;
                        for (int k = lo; k < hi; k++) {
                            double re = fft[2 * k];
                            double im = fft[2 * k + 1];
                            sum += Math.hypot(re, im);
                        }
                        double mag = sum / (hi - lo);
                        float lvl = (float) Math.min(1.0, Math.log10(1 + mag) / 2.0);
                        vizLevels[b] = lvl;
                        energy += lvl;
                    }
                    // Sin energia real (salida silenciosa o bloqueada) se mantiene la animacion simulada.
                    if (energy > 0.15f) vizAt = System.currentTimeMillis();
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true);
            v.setEnabled(true);
            viz = v;
        } catch (Throwable t) {
            Log.w("RetroSynth", "Visualizer no disponible; se usa animacion simulada", t);
            viz = null;
        }
    }

    private void stopViz() {
        Visualizer v = viz;
        viz = null;
        if (v == null) return;
        try {
            v.setEnabled(false);
            v.release();
        } catch (Throwable ignored) { }
    }

    // ---------- Vistas dibujadas ----------

    private static Paint fillPaint(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        return p;
    }

    /** Corchetes neon que enmarcan el velocimetro (magenta por fuera, ambar por dentro). */
    static final class BracketView extends View {
        private final Paint outer = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        BracketView(Context c) {
            super(c);
            outer.setStyle(Paint.Style.STROKE);
            outer.setStrokeJoin(Paint.Join.MITER);
            outer.setColor(MAGENTA);
            inner.setStyle(Paint.Style.STROKE);
            inner.setColor(AMBER);
        }

        private void bracket(Canvas c, float x0, float dir, float h, Paint p, float inset) {
            float t = h * 0.12f;
            path.reset();
            path.moveTo(x0 + dir * t * 2.2f, inset);
            path.lineTo(x0 + dir * inset, inset + t);
            path.lineTo(x0 + dir * inset, h - inset - t);
            path.lineTo(x0 + dir * t * 2.2f, h - inset);
            c.drawPath(path, p);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float sw = Math.max(3f, h * 0.025f);
            outer.setStrokeWidth(sw);
            inner.setStrokeWidth(sw * 0.7f);
            bracket(c, 0, 1, h, outer, sw);
            bracket(c, w, -1, h, outer, sw);
            bracket(c, 0, 1, h, inner, sw * 3.2f);
            bracket(c, w, -1, h, inner, sw * 3.2f);
        }
    }

    /** Display de 7 segmentos (digitos, ':' y '.') con segmentos apagados tenues y halo neon. */
    static final class SevenSeg extends View {
        //                              a  b  c  d  e  f  g
        private static final int[] MASK = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
        private final int color;
        private final int cells;
        private final Paint on = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint off = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path seg = new Path();
        private String value = "";

        SevenSeg(Context c, int color, int cells) {
            super(c);
            this.color = color;
            this.cells = cells;
            on.setColor(color);
            off.setColor((color & 0x00FFFFFF) | 0x26000000);
            glow.setColor((color & 0x00FFFFFF) | 0x40000000);
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeJoin(Paint.Join.ROUND);
        }

        void setText(String s) {
            if (!s.equals(value)) {
                value = s;
                invalidate();
            }
        }

        private void hseg(float x0, float x1, float yc, float t) {
            seg.reset();
            seg.moveTo(x0, yc);
            seg.lineTo(x0 + t / 2, yc - t / 2);
            seg.lineTo(x1 - t / 2, yc - t / 2);
            seg.lineTo(x1, yc);
            seg.lineTo(x1 - t / 2, yc + t / 2);
            seg.lineTo(x0 + t / 2, yc + t / 2);
            seg.close();
        }

        private void vseg(float xc, float y0, float y1, float t) {
            seg.reset();
            seg.moveTo(xc, y0);
            seg.lineTo(xc + t / 2, y0 + t / 2);
            seg.lineTo(xc + t / 2, y1 - t / 2);
            seg.lineTo(xc, y1);
            seg.lineTo(xc - t / 2, y1 - t / 2);
            seg.lineTo(xc - t / 2, y0 + t / 2);
            seg.close();
        }

        private void drawSeg(Canvas c, boolean lit) {
            if (lit) {
                c.drawPath(seg, glow);
                c.drawPath(seg, on);
            } else {
                c.drawPath(seg, off);
            }
        }

        private void digit(Canvas c, float x, float w, float h, int mask, boolean showOff) {
            float t = h * 0.13f;
            float g = t * 0.18f;
            c.save();
            c.translate(x, 0);
            for (int s = 0; s < 7; s++) {
                boolean lit = (mask & (1 << s)) != 0;
                if (!lit && !showOff) continue;
                switch (s) {
                    case 0: hseg(t / 2 + g, w - t / 2 - g, t / 2, t); break;
                    case 1: vseg(w - t / 2, t / 2 + g, h / 2 - g, t); break;
                    case 2: vseg(w - t / 2, h / 2 + g, h - t / 2 - g, t); break;
                    case 3: hseg(t / 2 + g, w - t / 2 - g, h - t / 2, t); break;
                    case 4: vseg(t / 2, h / 2 + g, h - t / 2 - g, t); break;
                    case 5: vseg(t / 2, t / 2 + g, h / 2 - g, t); break;
                    default: hseg(t / 2 + g, w - t / 2 - g, h / 2, t); break;
                }
                drawSeg(c, lit);
            }
            c.restore();
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            // Unidades: digito = 1.0, ':' y '.' = 0.4. Se reserva el ancho de `cells` digitos para los digitos.
            int digits = 0;
            float units = 0;
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                if (Character.isDigit(ch)) {
                    digits++;
                    units += 1f;
                } else {
                    units += 0.4f;
                }
            }
            int ghost = Math.max(0, cells - digits); // digitos apagados a la izquierda (relleno tipo "88")
            float totalUnits = units + ghost;
            if (totalUnits <= 0) return;
            float cell = Math.min(W / totalUnits, H * 0.62f);
            float dh = Math.min(H, cell / 0.62f);
            float dw = cell * 0.82f;
            glow.setStrokeWidth(Math.max(2f, dh * 0.05f));
            float skew = 0.08f;
            c.save();
            c.translate(W - totalUnits * cell + dh * skew, (H - dh) / 2f);
            c.skew(-skew, 0f);
            float x = 0;
            for (int i = 0; i < ghost; i++) {
                digit(c, x, dw, dh, 0, true);
                x += cell;
            }
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                if (Character.isDigit(ch)) {
                    digit(c, x, dw, dh, MASK[ch - '0'], true);
                    x += cell;
                } else if (ch == ':') {
                    float r = dh * 0.06f;
                    c.drawCircle(x + cell * 0.2f, dh * 0.3f, r, on);
                    c.drawCircle(x + cell * 0.2f, dh * 0.7f, r, on);
                    x += cell * 0.4f;
                } else {
                    if (ch == '.') c.drawCircle(x + cell * 0.2f, dh - dh * 0.06f, dh * 0.06f, on);
                    x += cell * 0.4f;
                }
            }
            c.restore();
        }
    }

    /** Arco de combustible segmentado de E (abajo-izquierda) a F (arriba-derecha). */
    static final class FuelArc extends View {
        private static final int SEGS = 14;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private float fraction;

        FuelArc(Context c) {
            super(c);
            p.setStyle(Paint.Style.STROKE);
        }

        void setFraction(float f) {
            f = Math.max(0f, Math.min(1f, f));
            if (f != fraction) {
                fraction = f;
                invalidate();
            }
        }

        private static int lerp(int c1, int c2, float t) {
            int r = (int) (((c1 >> 16) & 0xFF) * (1 - t) + ((c2 >> 16) & 0xFF) * t);
            int g = (int) (((c1 >> 8) & 0xFF) * (1 - t) + ((c2 >> 8) & 0xFF) * t);
            int b = (int) ((c1 & 0xFF) * (1 - t) + (c2 & 0xFF) * t);
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float R = Math.min(W, H) * 0.97f;
            float stroke = R * 0.20f;
            float cx = W - 2f;
            float cy = H - 2f;
            float r = R - stroke / 2f;
            p.setStrokeWidth(stroke);
            oval.set(cx - r, cy - r, cx + r, cy + r);
            float step = 90f / SEGS;
            int lit = Math.round(fraction * SEGS);
            if (fraction > 0f && lit == 0) lit = 1;
            for (int i = 0; i < SEGS; i++) {
                float t = i / (float) (SEGS - 1);
                int col = t < 0.5f ? lerp(MAGENTA, AMBER, t * 2f) : lerp(AMBER, CYAN, (t - 0.5f) * 2f);
                p.setColor(i < lit ? col : (col & 0x00FFFFFF) | 0x28000000);
                c.drawArc(oval, 180f + i * step + 0.7f, step - 1.4f, false, p);
            }
        }
    }

    /** Barra vertical segmentada (vida util del aceite): se llena desde abajo, rojo -> ambar -> cian. */
    static final class SegBar extends View {
        private static final int SEGS = 16;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float fraction;

        SegBar(Context c) {
            super(c);
        }

        void setFraction(float f) {
            f = Math.max(0f, Math.min(1f, f));
            if (f != fraction) {
                fraction = f;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float gap = H * 0.014f;
            float h = (H - gap * (SEGS - 1)) / SEGS;
            int lit = Math.round(fraction * SEGS);
            if (fraction > 0f && lit == 0) lit = 1;
            for (int i = 0; i < SEGS; i++) {
                float t = i / (float) (SEGS - 1);
                int col = t < 0.5f ? FuelArc.lerp(MAGENTA, AMBER, t * 2f) : FuelArc.lerp(AMBER, CYAN, (t - 0.5f) * 2f);
                p.setColor(i < lit ? col : (col & 0x00FFFFFF) | 0x28000000);
                float y1 = H - i * (h + gap);
                r.set(0, y1 - h, W, y1);
                c.drawRoundRect(r, h * 0.25f, h * 0.25f, p);
            }
        }
    }

    /** Analizador de espectro de 14 barras segmentadas con marcas de frecuencia. */
    static final class Spectrum extends View {
        static final int BANDS = 14;
        private static final int ROWS = 22;
        private static final String[] LABELS = {"60Hz", "150Hz", "400Hz", "1kHz", "2.5kHz", "6.3kHz", "15kHz"};
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float[] level = new float[BANDS];
        private final float[] peak = new float[BANDS];
        private final float[] phase = new float[BANDS];
        private boolean playing;
        private long t0 = System.currentTimeMillis();

        Spectrum(Context c) {
            super(c);
            txt.setColor(0xFFB6BDD0);
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
            for (int i = 0; i < BANDS; i++) phase[i] = (float) (i * 1.7);
        }

        void setPlaying(boolean on) {
            playing = on;
        }

        /** real != null: niveles del Visualizer; si no, animacion ritmica suave (o reposo si esta en pausa). */
        void step(float[] real) {
            double t = (System.currentTimeMillis() - t0) / 1000.0;
            for (int i = 0; i < BANDS; i++) {
                float target;
                if (!playing) {
                    target = 0.03f;
                } else if (real != null) {
                    target = real[i];
                } else {
                    double beat = 0.5 + 0.5 * Math.sin(t * 7.0); // pulso general ~ 67 bpm
                    double wob = 0.5 + 0.5 * Math.sin(t * (1.9 + i * 0.23) + phase[i]);
                    double bias = 1.0 - 0.45 * i / (BANDS - 1.0); // mas energia en graves
                    target = (float) Math.min(1.0, 0.12 + (0.45 * wob + 0.35 * beat) * bias);
                }
                level[i] += (target - level[i]) * (target > level[i] ? 0.55f : 0.22f);
                if (level[i] > peak[i]) peak[i] = level[i];
                else peak[i] = Math.max(level[i], peak[i] - 0.012f);
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float labelH = H * 0.09f;
            float areaH = H - labelH;
            float gapX = W * 0.012f;
            float bw = (W - gapX * (BANDS + 1)) / BANDS;
            float gapY = areaH * 0.012f;
            float rh = (areaH - gapY * (ROWS - 1)) / ROWS;
            for (int b = 0; b < BANDS; b++) {
                float x = gapX + b * (bw + gapX);
                int lit = Math.round(level[b] * ROWS);
                int pk = Math.min(ROWS - 1, Math.round(peak[b] * ROWS));
                for (int row = 0; row < ROWS; row++) {
                    float t = row / (float) (ROWS - 1);
                    int col = t < 0.5f ? FuelArc.lerp(CYAN, MAGENTA, t * 2f) : FuelArc.lerp(MAGENTA, AMBER, (t - 0.5f) * 2f);
                    boolean on = row < lit;
                    if (row == pk && pk >= lit) {
                        p.setColor(AMBER);
                    } else {
                        p.setColor(on ? col : (col & 0x00FFFFFF) | 0x1C000000);
                    }
                    float y1 = areaH - row * (rh + gapY);
                    r.set(x, y1 - rh, x + bw, y1);
                    c.drawRoundRect(r, rh * 0.2f, rh * 0.2f, p);
                }
            }
            txt.setTextSize(labelH * 0.78f);
            for (int i = 0; i < LABELS.length; i++) {
                float x = gapX + (i * 2) * (bw + gapX) + bw;
                c.drawText(LABELS[i], x, H - labelH * 0.18f, txt);
            }
        }
    }

    /** Cassette retro-futurista: carcasa, ventana con carretes giratorios, pista, artista y tiempo. */
    static final class Cassette extends View {
        private final Paint shell = fillPaint(0xFF11131D);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint window = fillPaint(0xFF04050A);
        private final Paint reel = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tape = fillPaint(0xFF2A2230);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private String title = "", artist = "", elapsed = "--:--";
        private boolean playing;
        private float angle;

        Cassette(Context c) {
            super(c);
            edge.setStyle(Paint.Style.STROKE);
            edge.setColor(MAGENTA);
            reel.setStyle(Paint.Style.STROKE);
            reel.setColor(CYAN);
            txt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        }

        void setTrack(String t, String ar) {
            if (!t.equals(title) || !ar.equals(artist)) {
                title = t;
                artist = ar;
                invalidate();
            }
        }

        void setElapsed(String e) {
            if (!e.equals(elapsed)) {
                elapsed = e;
                invalidate();
            }
        }

        void setPlaying(boolean on) {
            playing = on;
        }

        void step() {
            if (playing) {
                angle = (angle + 7f) % 360f;
                invalidate();
            }
        }

        private void drawReel(Canvas c, float cx, float cy, float rad) {
            reel.setStrokeWidth(Math.max(2f, rad * 0.14f));
            c.drawCircle(cx, cy, rad, reel);
            c.save();
            c.rotate(angle, cx, cy);
            for (int i = 0; i < 6; i++) {
                c.drawLine(cx, cy - rad * 0.35f, cx, cy - rad * 0.85f, reel);
                c.rotate(60f, cx, cy);
            }
            c.restore();
            c.drawCircle(cx, cy, rad * 0.25f, window);
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float rad = H * 0.07f;
            edge.setStrokeWidth(Math.max(2f, H * 0.012f));
            r.set(edge.getStrokeWidth(), edge.getStrokeWidth(), W - edge.getStrokeWidth(), H - edge.getStrokeWidth());
            c.drawRoundRect(r, rad, rad, shell);
            c.drawRoundRect(r, rad, rad, edge);

            txt.setColor(0xFFB6BDD0);
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setTextSize(H * 0.07f);
            c.drawText("CASSETTE TAPE · AUTO REVERSE", W / 2f, H * 0.14f, txt);
            txt.setTextSize(H * 0.055f);
            txt.setColor(0xFF7C849A);
            c.drawText("SIDE A · DOLBY B-C NR", W / 2f, H * 0.215f, txt);

            // Ventana con carretes
            float wl = W * 0.14f, wr = W * 0.86f, wt = H * 0.27f, wb = H * 0.64f;
            r.set(wl, wt, wr, wb);
            c.drawRoundRect(r, H * 0.1f, H * 0.1f, window);
            c.drawRoundRect(r, H * 0.1f, H * 0.1f, edge);
            r.set(W * 0.40f, wt + (wb - wt) * 0.22f, W * 0.60f, wb - (wb - wt) * 0.22f);
            c.drawRoundRect(r, H * 0.02f, H * 0.02f, tape);
            float cy = (wt + wb) / 2f;
            float rr = (wb - wt) * 0.34f;
            drawReel(c, W * 0.27f, cy, rr);
            drawReel(c, W * 0.73f, cy, rr);

            // Etiqueta inferior: tiempo ambar + pista y artista
            float by = H * 0.70f;
            r.set(W * 0.06f, by, W * 0.94f, H * 0.95f);
            c.drawRoundRect(r, H * 0.05f, H * 0.05f, window);
            txt.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            txt.setColor(AMBER);
            txt.setTextAlign(Paint.Align.LEFT);
            txt.setTextSize(H * 0.095f);
            c.drawText(elapsed, W * 0.09f, by + H * 0.105f, txt);
            float tx = W * 0.09f + txt.measureText("--:--  ");
            txt.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            txt.setColor(CYAN);
            txt.setTextSize(H * 0.085f);
            float avail = W * 0.92f - tx;
            c.drawText(TextUtils.ellipsize(title, new android.text.TextPaint(txt), avail, TextUtils.TruncateAt.END).toString(),
                    tx, by + H * 0.105f, txt);
            txt.setColor(0xFFB6BDD0);
            txt.setTextSize(H * 0.065f);
            c.drawText(TextUtils.ellipsize(artist, new android.text.TextPaint(txt), avail, TextUtils.TruncateAt.END).toString(),
                    tx, by + H * 0.195f, txt);
        }
    }
}
