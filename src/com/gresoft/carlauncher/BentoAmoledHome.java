package com.gresoft.carlauncher;

import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Tema "Bento AMOLED Pure Black": negro puro, tarjetas modulares con borde fino luminoso (esmeralda / azul).
 * Izquierda: multimedia. Centro: velocidad + combustible y clima + proximo evento. Derecha: mapa y accesos.
 * Solo presenta datos que le empuja {@link WebHomeActivity}; el mapa es el del launcher (reubicado aqui).
 */
final class BentoAmoledHome extends PctLayout implements ThemeOverlay {

    static final int GREEN = 0xFF10B981;
    static final int BLUE = 0xFF38BDF8;
    private static final int CARD = 0xD4050807;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int MUTED = 0xFF8B95A5;
    private static final String[] MESES = {"ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC"};

    private final WebHomeActivity a;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final float density;

    private final TextView topLeft, topCenter, topRight;
    private final ImageView cover;
    private final TextView source, song, artist, tElapsed, tRemaining;
    private final WaveformProgressView wave;
    private final ImageButton btnPlay;
    private final TextView speed, odo, rangeLabel, fuelLabel;
    private final LuxuryHome.Bar fuelBar;
    private final TextView badge;
    private final TextView wxTemp, wxDesc, wxMinMax, evTitle, evSub;
    private final ImageView wxIcon, navIcon;
    private final TextView navName;

    private String time = "--:--", temp = "";
    private long lastEventAt;

    BentoAmoledHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        a = activity;
        miniMap = map;
        mapContainer = mapFrame;
        mapArrow = arrow;
        density = activity.getResources().getDisplayMetrics().density;
        setTag("0,0,100,100");
        setClickable(true);
        setBackgroundColor(0xFF000000);
        addView(Backdrop.of(activity, R.drawable.bg_bento));

        // ----- Barra superior -----
        topLeft = text("--:--", "2.6,2.2,24,6,3.2", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        topCenter = text("", "28,2.4,44,5.6,2.6", MUTED, false, Gravity.CENTER);
        topRight = text("", "70,2.4,27.4,5.6,2.8", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.END);
        View divider = new View(a);
        divider.setTag("2,9.4,96,0.15");
        divider.setBackgroundColor(0xFF1A1F27);
        addView(divider);

        // ----- Columna izquierda: multimedia -----
        card("2,11,31,86", GREEN);
        cover = new ImageView(a);
        cover.setTag("8,13.4,19,33.8");
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(solid(0xFF111418, 18));
        clip(cover, 18);
        cover.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        addView(cover);
        source = text("", "3,49,29,3.6,2.2", MUTED, false, Gravity.CENTER);
        song = text("Nada sonando", "3.4,52.6,28.2,6,4.3", TEXT, true, Gravity.CENTER);
        artist = text("", "3.4,58.8,28.2,4,2.8", BLUE, false, Gravity.CENTER);
        song.setEllipsize(TextUtils.TruncateAt.END);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        wave = new WaveformProgressView(a);
        wave.setTag("4,66,27,9");
        wave.setCanSeek(false);
        addView(wave);
        tElapsed = text("--:--", "4,75.6,8,3.4,2.1", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        tRemaining = text("--:--", "23,75.6,8,3.4,2.1", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);
        ImageButton prev = mediaButton(R.drawable.ic_prev, "7.4,82,5.4,9.6,0,0.27", false);
        btnPlay = mediaButton(R.drawable.ic_play, "13.9,80.6,6.6,11.7,0,0.25", true);
        ImageButton next = mediaButton(R.drawable.ic_next, "21.6,82,5.4,9.6,0,0.27", false);
        prev.setOnClickListener(v -> a.nowPlayingControl(0));
        btnPlay.setOnClickListener(v -> a.nowPlayingControl(1));
        next.setOnClickListener(v -> a.nowPlayingControl(2));

        // ----- Centro arriba: velocidad y combustible -----
        card("34.5,11,31,43", GREEN);
        speed = text("0", "36,14.6,19.6,20,17.5", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.END);
        text("km/h", "56,24.6,8.4,5.6,4", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        badge = text("", "56.2,16.8,8,3.6,1.9", GREEN, true, Gravity.CENTER);
        badge.setBackground(outline(0x2210B981, GREEN, 1.2f, 8));
        odo = text("", "36,36.6,28,5,3.6", MUTED, false, Gravity.CENTER);
        rangeLabel = text("EST. RANGE · -- km", "36.4,44.4,16,3.4,2.1", TEXT, false, Gravity.CENTER_VERTICAL | Gravity.START);
        fuelLabel = text("FUEL --", "50,44.4,14.2,3.4,2.1", GREEN, true, Gravity.CENTER_VERTICAL | Gravity.END);
        fuelBar = new LuxuryHome.Bar(a, GREEN);
        fuelBar.setTrackColor(0xFF1B2128);
        fuelBar.setTag("36.4,48.6,27.8,1.6");
        addView(fuelBar);
        View fuelTouch = new View(a);
        fuelTouch.setTag("36,43.6,28.6,7");
        fuelTouch.setOnClickListener(v -> HomeDialogs.showFuel(a));
        addView(fuelTouch);
        View odoTouch = new View(a);
        odoTouch.setTag("36,36.2,28.6,6");
        odoTouch.setOnClickListener(v -> HomeDialogs.showOdometer(a));
        addView(odoTouch);

        // ----- Centro abajo: clima + proximo evento -----
        card("34.5,56,31,41", BLUE);
        wxTemp = text("--°C", "36.4,60,11.4,9.6,7", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        wxIcon = new ImageView(a);
        wxIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        wxIcon.setTag("47.8,60.4,4.4,7.8");
        addView(wxIcon);
        wxDesc = text("", "36.4,72.2,15.4,3.6,2.2", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        wxMinMax = text("", "36.4,76.4,15.4,3.6,2.3", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        View sep = new View(a);
        sep.setTag("52.8,60,0.12,34");
        sep.setBackgroundColor(0xFF1F2A36);
        addView(sep);
        text("PRÓXIMO EVENTO", "54.2,60,10.6,3.4,2.0", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        evTitle = text("", "54.2,64.4,10.6,13,3.0", TEXT, true, Gravity.TOP | Gravity.START);
        evTitle.setMaxLines(3);
        evTitle.setEllipsize(TextUtils.TruncateAt.END);
        evSub = text("", "54.2,80,10.6,6.6,2.2", MUTED, false, Gravity.TOP | Gravity.START);
        evSub.setMaxLines(2);
        evSub.setEllipsize(TextUtils.TruncateAt.END);
        View calTouch = new View(a);
        calTouch.setTag("53,59,12,36");
        calTouch.setOnClickListener(v -> CalendarDialog.show(a));
        addView(calTouch);

        // ----- Derecha arriba: mapa -----
        card("67,11,31,43", BLUE);
        mapContainer.setTag("67.8,12.4,29.4,41");
        mapContainer.setBackground(solid(0xFF0B1118, 16));
        clip(mapContainer, 16);
        addView(mapContainer);
        mapArrow.setTag("81,28.6,3,5.4");
        mapArrow.setColorFilter(GREEN);
        addView(mapArrow);
        View mapTouch = new View(a);
        mapTouch.setTag("67.8,12.4,29.4,41");
        mapTouch.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(mapTouch);
        View pill = new View(a);
        pill.setTag("68.8,42.4,27.4,7");
        pill.setBackground(outline(0xE6101418, 0xFF2A323D, 1.2f, 14));
        addView(pill);
        navIcon = new ImageView(a);
        navIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        navIcon.setTag("69.8,43,3.4,6");
        addView(navIcon);
        navName = text("Navegación", "73.6,42.8,22,3.6,2.5", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        text("Toca para abrir el mapa", "73.6,46.2,22,3,1.9", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);

        // ----- Derecha abajo: 2 capsulas con 6 botones -----
        card("67,56,31,41", GREEN);
        capsule("68.4,59.2,28.2,17.6");
        capsule("68.4,78.2,28.2,17.6");
        circle(R.drawable.nv_phone, 73.1f, 62.4f, GREEN, LauncherPrefs.SHORTCUT_PHONE, "Teléfono");
        circle(R.drawable.ic_nav, 82.5f, 62.4f, BLUE, LauncherPrefs.SHORTCUT_NAV, "Navegación");
        circle(R.drawable.nv_radio, 91.9f, 62.4f, GREEN, LauncherPrefs.SHORTCUT_RADIO, "Radio");
        circle(R.drawable.nv_music, 73.1f, 81.4f, BLUE, LauncherPrefs.SHORTCUT_LOCAL, "Música local");
        circle(R.drawable.nv_grid, 82.5f, 81.4f, GREEN, null, "Apps");
        circle(R.drawable.nv_gear, 91.9f, 81.4f, BLUE, "", "Ajustes");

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
        GradientDrawable g = solid(fill, radiusDp);
        g.setStroke(Math.max(1, px(widthDp)), stroke);
        return g;
    }

    private void card(String tag, int color) {
        View v = new View(a);
        v.setTag(tag);
        GradientDrawable halo = outline(0x00000000, (color & 0x00FFFFFF) | 0x26000000, 4, 22);
        GradientDrawable core = outline(CARD, color, 1.4f, 20);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{halo, core});
        ld.setLayerInset(1, px(2), px(2), px(2), px(2));
        v.setBackground(ld);
        addView(v);
    }

    private void capsule(String tag) {
        View v = new View(a);
        v.setTag(tag);
        v.setBackground(outline(0xFF0A1210, 0xAA10B981, 1.4f, 60));
        addView(v);
    }

    /** Boton circular de acceso; slot == null: cajon de apps, "": ajustes, otro: slot de LauncherPrefs (pulsacion larga reasigna). */
    private void circle(int icon, float cx, float y, final int color, final String slot, final String label) {
        ImageButton b = new ImageButton(a);
        b.setTag((cx - 3f) + "," + y + ",6,10.7,0,0.28");
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(color);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, outline((color & 0x00FFFFFF) | 0x55000000, color, 1.6f, 60));
        s.addState(new int[]{}, outline(0xFF11171C, (color & 0x00FFFFFF) | 0x55000000, 1.2f, 60));
        b.setBackground(s);
        if (slot == null) {
            b.setOnClickListener(v -> HomeDialogs.showAppDrawer(a));
        } else if (slot.isEmpty()) {
            b.setOnClickListener(v -> HomeDialogs.showSettings(a));
        } else {
            b.setOnClickListener(v -> a.openSlot(slot, label));
            b.setOnLongClickListener(v -> {
                HomeDialogs.showShortcutPicker(a, slot, label, LauncherPrefs.SHORTCUT_NAV.equals(slot) ? a::updateNavBadge : null);
                return true;
            });
        }
        addView(b);
        Shortcuts.bind(a, b, slot);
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
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        addView(t);
        return t;
    }

    private ImageButton mediaButton(int icon, String tag, boolean primary) {
        ImageButton b = new ImageButton(a);
        b.setTag(tag);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(primary ? GREEN : TEXT);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, outline(0x5510B981, GREEN, 2, 60));
        s.addState(new int[]{}, primary ? outline(0x1A10B981, GREEN, 2, 60) : solid(0x00000000, 60));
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

    private void updateTop() {
        topLeft.setText(temp.isEmpty() ? time : time + "  ·  " + temp);
    }

    @Override
    public void refresh() {
        LauncherPrefs p = a.prefs;
        String lic = p.licenseStatus();
        if (lic == null || lic.isEmpty()) lic = "ACTIVO";
        lic = lic.toUpperCase(Locale.ROOT);
        String head = p.vehicleName() + "  ·  ";
        SpannableString ss = new SpannableString(head + lic);
        ss.setSpan(new ForegroundColorSpan("ACTIVO".equals(lic) ? GREEN : 0xFFF87171), head.length(),
                ss.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        topCenter.setText(ss);
        String drv = p.driver();
        topRight.setText(drv == null || drv.isEmpty() ? "" : "Conductor · " + drv);
        badge.setVisibility(drv == null || drv.isEmpty() ? View.GONE : View.VISIBLE);
        badge.setText(drv == null ? "" : drv.toUpperCase(Locale.ROOT));

        odo.setText(String.format(Locale.US, "%d km", Odometer.currentKm(a)));
        float l = p.liters();
        float cap = Math.max(1f, p.tankCapacity());
        float frac = Math.min(1f, Math.max(0f, l / cap));
        boolean low = l <= p.fuelReserveLiters();
        fuelBar.setFraction(frac);
        fuelBar.setColor(low ? 0xFFF87171 : GREEN);
        fuelLabel.setText(String.format(Locale.US, "FUEL %d%% · %.1f L", Math.round(frac * 100f), l));
        fuelLabel.setTextColor(low ? 0xFFF87171 : GREEN);
        rangeLabel.setText("EST. RANGE · " + p.estimatedRangeKm() + " km");
        source.setText(a.musicSourceLabel());
        updateEvent(false);
    }

    /** Proximo evento de las notas del calendario (hoy + 30 dias); si no hay, fecha y trip. Se recalcula cada 30 s. */
    private void updateEvent(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastEventAt < 30_000L) return;
        lastEventAt = now;
        Calendar c = Calendar.getInstance();
        for (int d = 0; d <= 30; d++) {
            String ymd = String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR),
                    c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
            List<String[]> notes = a.prefs.notesFor(ymd);
            if (!notes.isEmpty()) {
                String[] n = notes.get(0);
                String when = d == 0 ? "HOY" : d == 1 ? "MAÑANA"
                        : c.get(Calendar.DAY_OF_MONTH) + " " + MESES[c.get(Calendar.MONTH)];
                evTitle.setText(n[1].isEmpty() ? n[0] : n[1]);
                evSub.setText(n[1].isEmpty() || n[0].isEmpty() ? when : n[0] + " · " + when);
                return;
            }
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        Calendar t = Calendar.getInstance();
        evTitle.setText(t.get(Calendar.DAY_OF_MONTH) + " " + MESES[t.get(Calendar.MONTH)] + " " + t.get(Calendar.YEAR));
        evSub.setText(String.format(Locale.US, "Sin eventos · Trip %.1f km", a.prefs.trip()));
    }

    @Override
    public void invalidateCar() { }

    @Override
    public void setSpeed(int kmh) {
        speed.setText(String.valueOf(kmh));
    }

    @Override
    public void setClock(CharSequence t, CharSequence day) {
        time = t.toString();
        updateTop();
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) {
        navIcon.setImageDrawable(icon);
        navName.setText(name);
    }

    @Override
    public void setWeather(Weather w) {
        if (w == null) return;
        temp = w.temp + "°C";
        updateTop();
        wxTemp.setText(temp);
        wxIcon.setImageResource(w.iconVector());
        wxDesc.setText((w.description() + (w.city.isEmpty() ? "" : " · " + w.city)).toUpperCase(Locale.getDefault()));
        wxMinMax.setText("L: " + w.min + "°  H: " + w.max + "°");
    }

    @Override
    public void setMusic(CharSequence title, CharSequence subtitle, Bitmap art, boolean playing) {
        song.setText(title);
        artist.setText(subtitle);
        source.setText(a.musicSourceLabel());
        if (art != null) {
            cover.clearColorFilter();
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(art);
        } else {
            cover.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            cover.setImageResource(R.drawable.ic_music);
            cover.setColorFilter(0xFF3A4452);
        }
        wave.setPlaying(playing);
        btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        wave.setProgress(fraction);
        tElapsed.setText(elapsed);
        tRemaining.setText(remaining);
    }

    @Override
    public void onLocation(Location l) { }
}
