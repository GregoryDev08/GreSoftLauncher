package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.Locale;

/**
 * Tema "Luxury OEM Minimalist": pantalla de inicio clara y perlada (estetica Porsche Taycan / Mercedes MBUX diurno).
 *
 * Es una capa de presentacion pura (PctLayout, 16:9) que se superpone a la pantalla clasica dentro de
 * {@link WebHomeActivity}. No toca la logica de negocio: la actividad le empuja los datos (velocidad, reloj,
 * clima, musica) y la capa lee LauncherPrefs/Odometer solo para mostrarlos, de modo que cambiar de estilo en
 * Ajustes no reinicia nada ni afecta la voz offline ni las actualizaciones OTA.
 */
final class LuxuryHome extends PctLayout implements ThemeOverlay {

    private static final float MAX_SPEED_KMH = 200f;

    private final WebHomeActivity a;
    private final float density;

    private final TextView clock, date, driver;
    private final TextView vehicleName, vehicleSub, badge;
    private final ImageView carView;
    private final TextView odoVal, tripVal, oilVal, fuelVal;
    private final SpeedArc speedArc;
    private final TextView rangeLabel;
    private final Bar rangeBar;
    private final ImageView navIcon;
    private final TextView navName;
    private final TextView wxTemp, wxDesc, wxCity;
    private final ImageView wxIcon;
    private final ImageView cover;
    private final TextView song, artist, tElapsed, tRemaining;
    private final Bar progress;
    private final ImageButton btnPlay;

    private String carKey;

    LuxuryHome(WebHomeActivity activity) {
        super(activity);
        a = activity;
        density = activity.getResources().getDisplayMetrics().density;
        setTag("0,0,100,100");
        setClickable(true); // absorbe toques: nada de la pantalla clasica queda accesible debajo
        GradientDrawable bgDrawable = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ThemeConfig.LUX_BG_TOP, ThemeConfig.LUX_BG, ThemeConfig.LUX_BG_BOTTOM});
        setBackground(bgDrawable);
        addView(Backdrop.of(activity, R.drawable.bg_luxury));

        // ----- Barra superior: reloj, fecha y conductor -----
        clock = text("--:--", "9,2.0,14,8,6.2", ThemeConfig.LUX_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        date = text("", "23,3.2,30,5.2,2.5", ThemeConfig.LUX_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        driver = text("", "66,3.2,32.5,5.2,2.5", ThemeConfig.LUX_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);

        // ----- Dock lateral izquierdo -----
        card("1.4,3,5.4,94", 22);
        dockButton(R.drawable.ic_nav, 9, v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"),
                () -> HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge));
        ImageButton music = dockButton(R.drawable.ic_music, 27, v -> a.openSlot(LauncherPrefs.SHORTCUT_LOCAL, "Multimedia"),
                () -> HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_LOCAL, "Multimedia", null));
        ImageButton phone = dockButton(R.drawable.nv_phone, 45, v -> a.openSlot(LauncherPrefs.SHORTCUT_PHONE, "Teléfono"),
                () -> HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_PHONE, "Teléfono", null));
        Shortcuts.bind(a, music, LauncherPrefs.SHORTCUT_LOCAL);
        Shortcuts.bind(a, phone, LauncherPrefs.SHORTCUT_PHONE);
        dockButton(R.drawable.nv_grid, 63, v -> HomeDialogs.showAppDrawer(a), null);
        dockButton(R.drawable.nv_gear, 81, v -> HomeDialogs.showSettings(a), null);

        // ----- Tarjeta Estado del Vehiculo -----
        card("8.2,11.5,51,85.5", 24);
        vehicleName = text("", "10.2,12.4,32,6.4,4.2", ThemeConfig.LUX_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        vehicleSub = text("", "10.2,18.2,24,4,2.4", ThemeConfig.LUX_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        badge = text("ACTIVO", "46.2,14.2,11.4,5,2.2", Color.WHITE, true, Gravity.CENTER);
        carView = new ImageView(a);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setTag("19.5,34.5,31.6,43");
        carView.setOnClickListener(v -> HomeDialogs.showCarPicker(a));
        addView(carView);

        odoVal = capsule("ODÓMETRO", "10.4,22.2", v -> HomeDialogs.showOdometer(a));
        tripVal = capsule("VIAJE · TRIP", "38.4,22.2", v -> HomeDialogs.confirmTripReset(a));
        oilVal = capsule("ACEITE RESTANTE", "10.4,79", v -> HomeDialogs.showOdometer(a));
        fuelVal = capsule("COMBUSTIBLE", "38.4,79", v -> HomeDialogs.showFuel(a));

        // ----- Columna derecha: velocimetro + autonomia -----
        card("60.8,11.5,37.8,28.5", 24);
        speedArc = new SpeedArc(a);
        speedArc.setTag("62.4,12.6,34.6,18.4");
        addView(speedArc);
        rangeLabel = text("EST. RANGE · -- km", "63,31.6,33.6,3.4,2.2", ThemeConfig.LUX_MUTED, true,
                Gravity.CENTER_VERTICAL | Gravity.START);
        rangeBar = new Bar(a, ThemeConfig.LUX_ACCENT);
        rangeBar.setTag("63,35.8,33.6,1.6");
        addView(rangeBar);

        // ----- Navegacion -----
        card("60.8,41.8,18.5,22.2", 24);
        View navTouch = new View(a);
        navTouch.setTag("60.8,41.8,18.5,22.2");
        navTouch.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        navTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(navTouch);
        text("MAPA · NAVEGACIÓN", "62.4,43.6,15.4,3.2,1.9", ThemeConfig.LUX_MUTED, true, Gravity.CENTER_VERTICAL | Gravity.START);
        navIcon = new ImageView(a);
        navIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        navIcon.setTag("62.6,48,4.6,8.2");
        addView(navIcon);
        navName = text("Navegación", "62.4,57,15.4,3.6,2.6", ThemeConfig.LUX_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        text("Toca para abrir", "62.4,60.4,15.4,3,1.9", ThemeConfig.LUX_ACCENT, false, Gravity.CENTER_VERTICAL | Gravity.START);

        // ----- Clima -----
        card("80.1,41.8,18.5,22.2", 24);
        text("CLIMA", "81.7,43.6,15,3.2,1.9", ThemeConfig.LUX_MUTED, true, Gravity.CENTER_VERTICAL | Gravity.START);
        wxTemp = text("--°C", "81.7,47,9.6,8.4,5.4", ThemeConfig.LUX_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        wxIcon = new ImageView(a);
        wxIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        wxIcon.setTag("91.6,46.6,4.6,8.2");
        addView(wxIcon);
        wxDesc = text("", "81.7,55.8,16,3.4,2.4", ThemeConfig.LUX_TEXT, false, Gravity.CENTER_VERTICAL | Gravity.START);
        wxCity = text("", "81.7,59.4,16,3.2,2.0", ThemeConfig.LUX_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);

        // ----- Reproductor -----
        card("60.8,65.8,37.8,31.2", 24);
        View playerTouch = new View(a);
        playerTouch.setTag("62,67,9.6,17");
        playerTouch.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setTag("62.4,67.6,8.6,15.3");
        cover.setBackground(round(0xFFE2E8F0, 0xFFD5DEE8, 14));
        final float r = 14 * density;
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });
        cover.setClipToOutline(true);
        cover.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        addView(cover);
        song = text("Nada sonando", "72.6,67.6,25,4.8,3.0", ThemeConfig.LUX_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        artist = text("", "72.6,72.8,25,4,2.4", ThemeConfig.LUX_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        song.setSingleLine(true);
        song.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist.setSingleLine(true);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);

        ImageButton prev = mediaButton(R.drawable.ic_prev, "72.6,77.6,3.6,6.4,0,0.26", false);
        btnPlay = mediaButton(R.drawable.ic_play, "77.4,76.8,4.2,7.5,0,0.24", true);
        ImageButton next = mediaButton(R.drawable.ic_next, "82.8,77.6,3.6,6.4,0,0.26", false);
        prev.setOnClickListener(v -> a.nowPlayingControl(0));
        btnPlay.setOnClickListener(v -> a.nowPlayingControl(1));
        next.setOnClickListener(v -> a.nowPlayingControl(2));

        progress = new Bar(a, ThemeConfig.LUX_ACCENT);
        progress.setTag("62.4,87,34.8,1.3");
        addView(progress);
        tElapsed = text("--:--", "62.4,89,10,3.4,2.0", ThemeConfig.LUX_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        tRemaining = text("--:--", "87.2,89,10,3.4,2.0", ThemeConfig.LUX_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);
        addView(playerTouch); // zona tactil de la caratula, por encima del resto sin tapar los controles

        refresh();
    }

    @Override
    public View asView() {
        return this;
    }

    @Override
    public void onLocation(android.location.Location l) { }

    @Override
    public void release() { }

    // ---------- Construccion ----------

    private int px(float dp) {
        return Math.round(dp * density);
    }

    private GradientDrawable round(int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(px(radiusDp));
        g.setStroke(Math.max(1, px(1)), stroke);
        return g;
    }

    /** Tarjeta de cristal esmerilado: blanco translucido, borde #D5DEE8 y sombra suave por capas. */
    private void card(String tag, float radiusDp) {
        View v = new View(a);
        v.setTag(tag);
        GradientDrawable shadow1 = new GradientDrawable();
        shadow1.setColor(0x10102A43);
        shadow1.setCornerRadius(px(radiusDp));
        GradientDrawable shadow2 = new GradientDrawable();
        shadow2.setColor(0x0C102A43);
        shadow2.setCornerRadius(px(radiusDp));
        LayerDrawable ld = new LayerDrawable(new Drawable[]{shadow1, shadow2,
                round(ThemeConfig.LUX_CARD, ThemeConfig.LUX_BORDER, radiusDp)});
        ld.setLayerInset(0, px(1), px(5), px(1), 0);
        ld.setLayerInset(1, px(3), px(3), px(3), px(1));
        ld.setLayerInset(2, 0, 0, 0, px(4));
        v.setBackground(ld);
        addView(v);
    }

    private TextView text(String s, String tag, int color, boolean bold, int gravity) {
        TextView t = new TextView(a);
        t.setTag(tag);
        t.setText(s);
        t.setTextColor(color);
        t.setGravity(gravity);
        t.setIncludeFontPadding(false);
        t.setMaxLines(1);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        addView(t);
        return t;
    }

    /** Capsula flotante de telemetria; devuelve el TextView del valor. */
    private TextView capsule(String label, String xy, OnClick click) {
        String[] p = xy.split(",");
        float x = Float.parseFloat(p[0]);
        float y = Float.parseFloat(p[1]);
        View bg = new View(a);
        bg.setTag(x + "," + y + ",19.2,11");
        GradientDrawable g = round(0xFAFFFFFF, ThemeConfig.LUX_BORDER, 18);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(0xFFE0F2FE, ThemeConfig.LUX_ACCENT, 18));
        s.addState(new int[]{}, g);
        bg.setBackground(s);
        bg.setOnClickListener(click::run);
        addView(bg);
        text(label, (x + 1.6) + "," + (y + 1.4) + ",16.4,2.8,1.8", ThemeConfig.LUX_MUTED, true,
                Gravity.CENTER_VERTICAL | Gravity.START);
        return text("--", (x + 1.6) + "," + (y + 4.4) + ",16.6,5,3.5", ThemeConfig.LUX_TEXT, true,
                Gravity.CENTER_VERTICAL | Gravity.START);
    }

    private interface OnClick {
        void run(View v);
    }

    private ImageButton dockButton(int icon, float y, OnClick click, Runnable longClick) {
        ImageButton b = new ImageButton(a);
        b.setTag("2.1," + y + ",4,7.1,0,0.26");
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(ThemeConfig.LUX_TEXT);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(0xFFE0F2FE, ThemeConfig.LUX_ACCENT, 40));
        s.addState(new int[]{}, round(0xFFF1F5F9, ThemeConfig.LUX_BORDER, 40));
        b.setBackground(s);
        b.setOnClickListener(click::run);
        if (longClick != null) {
            b.setOnLongClickListener(v -> {
                longClick.run();
                return true;
            });
        }
        addView(b);
        return b;
    }

    private ImageButton mediaButton(int icon, String tag, boolean primary) {
        ImageButton b = new ImageButton(a);
        b.setTag(tag);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(primary ? Color.WHITE : ThemeConfig.LUX_TEXT);
        StateListDrawable s = new StateListDrawable();
        int accent = ThemeConfig.LUX_ACCENT;
        s.addState(new int[]{android.R.attr.state_pressed},
                round(primary ? 0xFF0369A1 : 0xFFE0F2FE, accent, 40));
        s.addState(new int[]{}, primary ? round(accent, accent, 40) : round(0xFFF1F5F9, ThemeConfig.LUX_BORDER, 40));
        b.setBackground(s);
        addView(b);
        return b;
    }

    // ---------- Datos (los empuja WebHomeActivity) ----------

    /** Vuelve a leer los datos de LauncherPrefs/Odometer (odometro, trip, aceite, combustible, rango, cabecera). */
    @Override
    public void refresh() {
        LauncherPrefs p = a.prefs;
        vehicleName.setText(p.vehicleName());
        vehicleSub.setText(String.format(Locale.US, "%.1f km/L", p.kmPerLiter()));
        String lic = p.licenseStatus();
        badge.setText(lic == null || lic.isEmpty() ? "ACTIVO" : lic.toUpperCase(Locale.ROOT));
        boolean ok = lic == null || lic.isEmpty() || "ACTIVO".equalsIgnoreCase(lic);
        badge.setBackground(round(ok ? ThemeConfig.LUX_OK : ThemeConfig.LUX_WARN, Color.TRANSPARENT, 20));
        String drv = p.driver();
        driver.setText(drv == null || drv.isEmpty() ? "" : "Conductor · " + drv);

        odoVal.setText(Odometer.currentKm(a) + " km");
        tripVal.setText(String.format(Locale.US, "%.1f km", p.trip()));
        int oil = Odometer.remainingKm(a);
        oilVal.setText(oil + " km");
        oilVal.setTextColor(oil <= LauncherPrefs.OIL_WARN_KM ? ThemeConfig.LUX_WARN : ThemeConfig.LUX_TEXT);
        float l = p.liters();
        float cap = Math.max(1f, p.tankCapacity());
        int pct = Math.round(Math.min(1f, Math.max(0f, l / cap)) * 100f);
        fuelVal.setText(String.format(Locale.US, "%.1f L · %d%%", l, pct));
        fuelVal.setTextColor(l <= p.fuelReserveLiters() ? ThemeConfig.LUX_WARN : ThemeConfig.LUX_TEXT);

        int range = p.estimatedRangeKm();
        rangeLabel.setText("EST. RANGE · " + range + " km");
        float maxRange = cap * Math.max(0.1f, p.kmPerLiter());
        rangeBar.setFraction(range / maxRange);
        rangeBar.setColor(l <= p.fuelReserveLiters() ? ThemeConfig.LUX_WARN : ThemeConfig.LUX_ACCENT);
        refreshCar();
    }

    @Override
    public void invalidateCar() {
        carKey = null;
        refreshCar();
    }

    /** Recarga la imagen del vehiculo (variante, pack o foto propia) solo si cambio. */
    void refreshCar() {
        String key;
        if (a.prefs.useCustomCarPhoto()) {
            File f = LauncherPrefs.customCarPhotoFile(a);
            key = "custom#" + f.lastModified();
        } else {
            key = a.prefs.effectiveCarVariant();
        }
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
    public void setSpeed(int kmh) {
        speedArc.setSpeed(kmh);
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        clock.setText(time);
        date.setText(day);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) {
        navIcon.setImageDrawable(icon);
        navName.setText(name);
    }

    @Override
    public void setWeather(Weather w) {
        if (w == null) return;
        wxTemp.setText(w.temp + "°C");
        wxDesc.setText(w.description());
        wxCity.setText(w.city);
        wxIcon.setImageResource(w.iconVector());
    }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        song.setText(title);
        artist.setText(subtitle);
        if (art != null) {
            cover.clearColorFilter();
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(art);
        } else {
            cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            cover.setImageResource(R.drawable.ic_music);
            cover.setColorFilter(ThemeConfig.LUX_MUTED);
        }
        btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        progress.setFraction(fraction);
        tElapsed.setText(elapsed);
        tRemaining.setText(remaining);
    }

    // ---------- Vistas dibujadas ----------

    /** Barra horizontal redondeada. */
    static final class Bar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float fraction;

        Bar(Context c, int color) {
            super(c);
            track.setColor(0xFFE2E8F0);
            fill.setColor(color);
        }

        void setTrackColor(int color) {
            track.setColor(color);
            invalidate();
        }

        void setColor(int color) {
            if (fill.getColor() != color) {
                fill.setColor(color);
                invalidate();
            }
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
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            rect.set(0, 0, w, h);
            c.drawRoundRect(rect, r, r, track);
            if (fraction > 0f) {
                rect.set(0, 0, Math.max(h, w * fraction), h);
                c.drawRoundRect(rect, r, r, fill);
            }
        }
    }

    /** Arco semicircular cian con la velocidad GPS en grande y "km/h". */
    static final class SpeedArc extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint unit = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private int speed;

        SpeedArc(Context c) {
            super(c);
            track.setStyle(Paint.Style.STROKE);
            track.setStrokeCap(Paint.Cap.ROUND);
            track.setColor(0xFFE2E8F0);
            arc.setStyle(Paint.Style.STROKE);
            arc.setStrokeCap(Paint.Cap.ROUND);
            arc.setColor(ThemeConfig.LUX_ACCENT);
            num.setColor(ThemeConfig.LUX_TEXT);
            num.setTextAlign(Paint.Align.CENTER);
            num.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            unit.setColor(ThemeConfig.LUX_MUTED);
            unit.setTextAlign(Paint.Align.CENTER);
            unit.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        }

        void setSpeed(int kmh) {
            if (kmh != speed) {
                speed = kmh;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float stroke = Math.max(6f, h * 0.075f);
            float cy = h * 0.80f;
            float r = Math.min(w / 2f - stroke, cy - stroke);
            float cx = w / 2f;
            track.setStrokeWidth(stroke);
            arc.setStrokeWidth(stroke);
            oval.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(oval, 180f, 180f, false, track);
            float f = Math.min(Math.max(speed, 0f), MAX_SPEED_KMH) / MAX_SPEED_KMH;
            if (f > 0f) c.drawArc(oval, 180f, 180f * f, false, arc);
            num.setTextSize(r * 0.78f);
            c.drawText(String.valueOf(speed), cx, cy - r * 0.10f, num);
            unit.setTextSize(r * 0.22f);
            c.drawText("km/h", cx, cy + r * 0.26f, unit);
        }
    }
}
