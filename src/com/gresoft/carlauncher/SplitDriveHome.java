package com.gresoft.carlauncher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Tema "Split-Drive Pro 70/30": pantalla dividida en modo oscuro grafito.
 * Izquierda (~65 %): el mismo mapa del launcher ({@link MiniMap}, reubicado aqui mientras el estilo esta activo)
 * con barra de rumbo/coordenadas, acceso a la app de navegacion y controles + / - y centrado.
 * Derecha (~35 %): telemetria, reproductor y cuadricula 2x3 de accesos configurables.
 * Solo presenta datos que le empuja {@link WebHomeActivity}; la logica de GPS, combustible, voz y OTA no cambia.
 */
final class SplitDriveHome extends PctLayout implements ThemeOverlay {

    private static final String[] CARDINALS = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};

    private final WebHomeActivity a;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final float density;

    private final TextView heading, coords, navBtnText;
    private final ImageView navBtnIcon;
    private final TextView speed, clock, temp, driver, fuelLine, odoLine;
    private final LuxuryHome.Bar fuelBar;
    private final ImageView cover;
    private final TextView song, artist, timeLine;
    private final LuxuryHome.Bar progress;
    private final ImageButton btnPlay;

    SplitDriveHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        a = activity;
        miniMap = map;
        mapContainer = mapFrame;
        mapArrow = arrow;
        density = activity.getResources().getDisplayMetrics().density;
        setTag("0,0,100,100");
        setClickable(true);
        setBackgroundColor(ThemeConfig.SPL_BG);
        addView(Backdrop.of(activity, R.drawable.bg_split));

        // ----- Zona izquierda: mapa -----
        mapContainer.setTag("1.2,3,62.6,94");
        mapContainer.setBackground(round(0xFF0F172A, ThemeConfig.SPL_BORDER, 22));
        clip(mapContainer, 22);
        addView(mapContainer);
        mapArrow.setTag("30.8,47.2,3.2,5.7");
        mapArrow.setColorFilter(ThemeConfig.SPL_ACCENT);
        addView(mapArrow);
        // Tocar el mapa abre la navegacion; los botones del mapa quedan por encima
        View mapTouch = new View(a);
        mapTouch.setTag("1.2,3,62.6,94");
        mapTouch.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(mapTouch);

        // Barra superior: rumbo, calle/coordenadas y acceso a la navegacion
        view("2.4,5,60.2,9.4", round(0xE6101826, ThemeConfig.SPL_BORDER, 18));
        heading = text("RUMBO --", "4.2,5.8,22,4.6,3.2", ThemeConfig.SPL_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        coords = text("Sin señal GPS", "4.2,10.0,32,3.4,2.1", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout navBtn = new LinearLayout(a);
        navBtn.setOrientation(LinearLayout.HORIZONTAL);
        navBtn.setGravity(Gravity.CENTER);
        navBtn.setTag("47.6,6.2,14.2,6.8");
        navBtn.setBackground(pressable(0x3338BDF8, 0x6638BDF8, ThemeConfig.SPL_ACCENT, 16));
        navBtnIcon = new ImageView(a);
        navBtnIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        navBtn.addView(navBtnIcon, new LinearLayout.LayoutParams(px(28), px(28)));
        navBtnText = new TextView(a);
        navBtnText.setTag("t:2.4");
        navBtnText.setTextColor(ThemeConfig.SPL_ACCENT);
        navBtnText.setSingleLine(true);
        navBtnText.setIncludeFontPadding(false);
        navBtnText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        navBtnText.setPadding(px(8), 0, 0, 0);
        navBtnText.setText("Navegación");
        navBtn.addView(navBtnText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        navBtn.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        navBtn.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(navBtn);

        // Controles del mapa
        roundButton("2.8,48,3.4,6.0", "N", 3.6, v -> miniMap.recenter());
        roundButton("2.8,60,3.4,6.0", "+", 4.4, v -> miniMap.zoomStep(1));
        roundButton("2.8,68,3.4,6.0", "−", 4.4, v -> miniMap.zoomStep(-1));

        // ----- Tarjeta superior: telemetria -----
        view("66.2,3,32.6,26", round(ThemeConfig.SPL_CARD, ThemeConfig.SPL_BORDER, 22));
        speed = text("0", "67.8,3.6,14.6,14,11.5", ThemeConfig.SPL_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        text("km/h", "82,11,6,4.2,2.7", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        clock = text("--:--", "86.4,4.4,11.2,5.2,3.8", ThemeConfig.SPL_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.END);
        temp = text("", "84.4,10.2,13.2,3.8,2.6", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);
        driver = text("", "80.4,14.2,17.2,3.6,2.3", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);
        fuelBar = new LuxuryHome.Bar(a, ThemeConfig.SPL_ACCENT);
        fuelBar.setTrackColor(0xFF1E293B);
        fuelBar.setTag("67.8,19.4,29.4,1.5");
        addView(fuelBar);
        fuelLine = text("", "67.8,21.4,29.6,3.4,2.3", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        odoLine = text("", "67.8,24.8,29.6,3.4,2.3", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        View fuelTouch = new View(a);
        fuelTouch.setTag("67.8,19,29.6,6");
        fuelTouch.setOnClickListener(v -> HomeDialogs.showFuel(a));
        addView(fuelTouch);
        View odoTouch = new View(a);
        odoTouch.setTag("67.8,24.8,29.6,3.6");
        odoTouch.setOnClickListener(v -> HomeDialogs.showOdometer(a));
        odoTouch.setOnLongClickListener(v -> {
            HomeDialogs.confirmTripReset(a);
            return true;
        });
        addView(odoTouch);

        // ----- Tarjeta central: reproductor -----
        view("66.2,31,32.6,33", round(ThemeConfig.SPL_CARD, ThemeConfig.SPL_BORDER, 22));
        cover = new ImageView(a);
        cover.setTag("67.8,33.2,8,14.2");
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(round(0xFF1E293B, ThemeConfig.SPL_BORDER, 12));
        clip(cover, 12);
        cover.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        addView(cover);
        song = text("Nada sonando", "77.6,33.4,20.4,4.6,3.0", ThemeConfig.SPL_TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        artist = text("", "77.6,38.2,20.4,3.8,2.3", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        timeLine = text("--:-- / --:--", "77.6,42.0,20.4,3.4,2.0", ThemeConfig.SPL_MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        for (TextView t : new TextView[]{song, artist}) {
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        progress = new LuxuryHome.Bar(a, ThemeConfig.SPL_ACCENT);
        progress.setTrackColor(0xFF1E293B);
        progress.setTag("67.8,49.4,29.6,1.3");
        addView(progress);
        ImageButton prev = mediaButton(R.drawable.ic_prev, "73.0,53.4,4.4,7.8,0,0.27", false);
        btnPlay = mediaButton(R.drawable.ic_play, "79.6,52.2,5.6,10.0,0,0.26", true);
        ImageButton next = mediaButton(R.drawable.ic_next, "87.6,53.4,4.4,7.8,0,0.27", false);
        prev.setOnClickListener(v -> a.nowPlayingControl(0));
        btnPlay.setOnClickListener(v -> a.nowPlayingControl(1));
        next.setOnClickListener(v -> a.nowPlayingControl(2));

        // ----- Tarjeta inferior: accesos 2x3 -----
        view("66.2,66,32.6,31", round(ThemeConfig.SPL_CARD, ThemeConfig.SPL_BORDER, 22));
        float[] xs = {67.6f, 77.7f, 87.8f};
        float[] ys = {68.4f, 82.4f};
        quick(xs[0], ys[0], R.drawable.nv_phone, "Teléfono", LauncherPrefs.SHORTCUT_PHONE);
        quick(xs[1], ys[0], R.drawable.nv_radio, "Radio", LauncherPrefs.SHORTCUT_RADIO);
        quick(xs[2], ys[0], R.drawable.nv_music_bt, "Bluetooth", LauncherPrefs.SHORTCUT_BT);
        quick(xs[0], ys[1], R.drawable.nv_music, "Música", LauncherPrefs.SHORTCUT_LOCAL);
        quick(xs[1], ys[1], R.drawable.nv_grid, "Apps", null);
        quick(xs[2], ys[1], R.drawable.nv_gear, "Ajustes", "");

        refresh();
    }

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

    private StateListDrawable pressable(int fill, int pressedFill, int stroke, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(pressedFill, stroke, radiusDp));
        s.addState(new int[]{}, round(fill, stroke == 0 ? ThemeConfig.SPL_BORDER : stroke, radiusDp));
        return s;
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

    private void view(String tag, Drawable bg) {
        View v = new View(a);
        v.setTag(tag);
        v.setBackground(bg);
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

    private interface OnClick {
        void run(View v);
    }

    private void roundButton(String tag, String label, double sizePct, OnClick click) {
        TextView t = new TextView(a);
        t.setTag(tag + "," + sizePct);
        t.setText(label);
        t.setTextColor(ThemeConfig.SPL_TEXT);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setBackground(pressable(0xE6101826, 0xFF1E3A52, ThemeConfig.SPL_BORDER, 40));
        t.setOnClickListener(click::run);
        addView(t);
    }

    private ImageButton mediaButton(int icon, String tag, boolean primary) {
        ImageButton b = new ImageButton(a);
        b.setTag(tag);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(primary ? ThemeConfig.SPL_ACCENT : ThemeConfig.SPL_TEXT);
        StateListDrawable s = new StateListDrawable();
        int accent = ThemeConfig.SPL_ACCENT;
        if (primary) {
            s.addState(new int[]{android.R.attr.state_pressed}, round(0x6638BDF8, accent, 40));
            GradientDrawable glow = round(0x2238BDF8, accent, 40);
            glow.setStroke(px(2), accent);
            s.addState(new int[]{}, glow);
        } else {
            s.addState(new int[]{android.R.attr.state_pressed}, round(0xFF1E3A52, accent, 40));
            s.addState(new int[]{}, round(0xFF162133, ThemeConfig.SPL_BORDER, 40));
        }
        b.setBackground(s);
        addView(b);
        return b;
    }

    /** Boton de la cuadricula 2x3. slot == null: cajon de apps; "": ajustes; otro: slot configurable de LauncherPrefs. */
    private void quick(float x, float y, int icon, String label, final String slot) {
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setTag(x + "," + y + ",9.6,12.8");
        b.setBackground(pressable(0xFF162133, 0xFF1E3A52, ThemeConfig.SPL_BORDER, 18));
        ImageView iv = new ImageView(a);
        iv.setImageResource(icon);
        iv.setColorFilter(ThemeConfig.SPL_TEXT);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.addView(iv, new LinearLayout.LayoutParams(px(34), px(34)));
        TextView t = new TextView(a);
        t.setTag("t:2.3");
        t.setText(label);
        t.setTextColor(ThemeConfig.SPL_MUTED);
        t.setSingleLine(true);
        t.setIncludeFontPadding(false);
        t.setPadding(0, px(4), 0, 0);
        b.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (slot == null) {
            b.setOnClickListener(v -> HomeDialogs.showAppDrawer(a));
        } else if (slot.isEmpty()) {
            b.setOnClickListener(v -> HomeDialogs.showSettings(a));
        } else {
            b.setOnClickListener(v -> a.openSlot(slot, label));
            b.setOnLongClickListener(v -> {
                HomeDialogs.showShortcutPicker(a, slot, label, null);
                return true;
            });
        }
        addView(b);
        Shortcuts.bind(a, b, slot);
    }

    // ---------- ThemeOverlay ----------

    @Override
    public View asView() {
        return this;
    }

    /** Saca el mapa y la flecha de esta capa para que la actividad los devuelva a la pantalla clasica. */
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
        String drv = p.driver();
        driver.setText(drv == null || drv.isEmpty() ? "" : "Conductor: " + drv);
        float l = p.liters();
        float cap = Math.max(1f, p.tankCapacity());
        float frac = Math.min(1f, Math.max(0f, l / cap));
        boolean low = l <= p.fuelReserveLiters();
        fuelBar.setFraction(frac);
        fuelBar.setColor(low ? ThemeConfig.SPL_WARN : ThemeConfig.SPL_ACCENT);
        fuelLine.setText(String.format(Locale.US, "Combustible %d%% · Range: %d km",
                Math.round(frac * 100f), p.estimatedRangeKm()));
        fuelLine.setTextColor(low ? ThemeConfig.SPL_WARN : ThemeConfig.SPL_MUTED);
        odoLine.setText(String.format(Locale.US, "Odómetro %d km · Trip %.1f km", Odometer.currentKm(a), p.trip()));
    }

    @Override
    public void invalidateCar() { }

    @Override
    public void setSpeed(int kmh) {
        speed.setText(String.valueOf(kmh));
    }

    @Override
    public void setClock(CharSequence time, CharSequence day) {
        clock.setText(time);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) {
        navBtnIcon.setImageDrawable(icon);
        navBtnText.setText(name);
    }

    @Override
    public void setWeather(Weather w) {
        if (w != null) temp.setText(w.temp + "°C");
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
            cover.setColorFilter(ThemeConfig.SPL_MUTED);
        }
        btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        progress.setFraction(fraction);
        timeLine.setText(elapsed + " / " + remaining);
    }

    @Override
    public void onLocation(Location l) {
        if (l == null) return;
        if (l.hasBearing()) {
            float b = (l.getBearing() % 360f + 360f) % 360f;
            heading.setText(String.format(Locale.US, "RUMBO %d° %s", Math.round(b), CARDINALS[Math.round(b / 45f) % 8]));
        }
        coords.setText(String.format(Locale.US, "%.5f, %.5f", l.getLatitude(), l.getLongitude()));
    }
}
