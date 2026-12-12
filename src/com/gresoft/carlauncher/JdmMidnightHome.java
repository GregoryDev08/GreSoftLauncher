package com.gresoft.carlauncher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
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
 * Tema "JDM Midnight Street": autopista nocturna japonesa con 3 relojes analogicos estilo Defi.
 * Todos los datos son reales: velocidad GPS, combustible (litros restantes), rendimiento km/L configurado y
 * autonomia estimada, odometro, trip y aceite. No hay turbo ni temperatura de aceite.
 * El mapa es el del launcher (reubicado aqui mientras el estilo esta activo).
 */
final class JdmMidnightHome extends PctLayout implements ThemeOverlay {

    static final int RED = 0xFFEF4444;
    static final int CYAN = 0xFF22D3EE;
    static final int AMBER = 0xFFF59E0B;
    static final int BLUE = 0xFF3B82F6;
    private static final int TEXT = 0xFFF1F5F9;
    private static final int MUTED = 0xFF94A3B8;
    private static final float MAX_KMH = 240f;
    private static final float MAX_KML = 25f;
    private static final String[] CARDINALS = {"N", "NE", "E", "SE", "S", "SO", "O", "NO"};

    private final WebHomeActivity a;
    private final MiniMap miniMap;
    private final FrameLayout mapContainer;
    private final ImageView mapArrow;
    private final float density;
    private final Handler handler = new Handler();

    private final TextView clock, wxLine;
    private final TextView cModel, cOdo, cTrip, cOil;
    private final ImageView carView;
    private final Dial speedDial, fuelDial, effDial;
    private final TextView mapHeading, navName, song, artist;
    private final ImageView navIcon, cover;
    private final LuxuryHome.Bar progress;
    private final ImageButton btnPlay;
    private final NeonBtn[] btns = new NeonBtn[4];
    private final String[] btnSlots = {LauncherPrefs.SHORTCUT_NAV, LauncherPrefs.SHORTCUT_PHONE,
            LauncherPrefs.SHORTCUT_RADIO, LauncherPrefs.SHORTCUT_BT};

    private String carKey, time = "--:--", weather = "";
    private long lastLabelAt;
    private boolean active;

    JdmMidnightHome(WebHomeActivity activity, MiniMap map, FrameLayout mapFrame, ImageView arrow) {
        super(activity);
        a = activity;
        miniMap = map;
        mapContainer = mapFrame;
        mapArrow = arrow;
        density = activity.getResources().getDisplayMetrics().density;
        setTag("0,0,100,100");
        setClickable(true);
        setBackgroundColor(0xFF05070B);

        addView(Backdrop.of(activity, R.drawable.bg_jdm));

        // ----- Pestañas tipo consola -----
        String[] tabs = {"HOME", "MAP", "APPS", "SETUP"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            Tab t = new Tab(a, tabs[i], i == 0);
            t.setTag((2f + i * 11.2f) + ",3,10.8,8.4");
            t.setOnClickListener(v -> {
                if (idx == 1) a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación");
                else if (idx == 2) HomeDialogs.showAppDrawer(a);
                else if (idx == 3) HomeDialogs.showSettings(a);
            });
            addView(t);
        }
        clock = text("--:--", "66,2.6,27.4,6.2,5.2", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.END);
        clock.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        wxLine = text("", "57,9.2,36.4,3.8,2.3", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.END);

        // Boton de Ajustes siempre visible (esquina superior derecha)
        ImageButton gear = mediaButton(R.drawable.nv_gear, "94.4,3.4,3.8,6.8,0,0.24", true);
        gear.setOnClickListener(v -> HomeDialogs.showSettings(a));

        // ----- Tarjeta del vehiculo -----
        View carCard = new View(a);
        carCard.setTag("2,16,20.6,67");
        carCard.setBackground(carCardBg());
        addView(carCard);
        carView = new ImageView(a);
        carView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        carView.setTag("2.6,34,19.4,30");
        carView.setOnClickListener(v -> HomeDialogs.showCarPicker(a));
        addView(carView);
        text("MODELO", "3.4,19.8,9,2.8,1.7", MUTED, true, Gravity.CENTER_VERTICAL | Gravity.START);
        cModel = text("", "3.4,22.4,9.4,3.8,2.3", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        text("ODÓMETRO", "13,19.8,8.4,2.8,1.7", MUTED, true, Gravity.CENTER_VERTICAL | Gravity.END);
        cOdo = text("", "12.4,22.4,9,3.8,2.5", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.END);
        text("TRIP", "3.4,70.4,9,2.8,1.7", MUTED, true, Gravity.CENTER_VERTICAL | Gravity.START);
        cTrip = text("", "3.4,73,9.4,3.8,2.5", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        text("ACEITE", "13,70.4,8.4,2.8,1.7", MUTED, true, Gravity.CENTER_VERTICAL | Gravity.END);
        cOil = text("", "12.4,73,9,3.8,2.5", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.END);
        View odoTouch = new View(a);
        odoTouch.setTag("12,19.4,10,8");
        odoTouch.setOnClickListener(v -> HomeDialogs.showOdometer(a));
        addView(odoTouch);
        View tripTouch = new View(a);
        tripTouch.setTag("3,70,10,8");
        tripTouch.setOnClickListener(v -> HomeDialogs.confirmTripReset(a));
        addView(tripTouch);
        View oilTouch = new View(a);
        oilTouch.setTag("12,70,10,8");
        oilTouch.setOnClickListener(v -> HomeDialogs.showOdometer(a));
        addView(oilTouch);

        // ----- Relojes Defi (cuadrados en pixeles: alto % = ancho % * 16/9) -----
        speedDial = new Dial(a, 0f, MAX_KMH, 20, "SPEED");
        speedDial.setTag("23.2,33,18.4,32.7");
        addView(speedDial);
        fuelDial = new Dial(a, 0f, 1f, 0, "FUEL");
        fuelDial.setLabels(new String[]{"E", "1/2", "F"});
        fuelDial.setTag("42.8,37.25,13.6,24.2");
        addView(fuelDial);
        effDial = new Dial(a, 0f, MAX_KML, 5, "RENDIMIENTO");
        effDial.setTag("57.6,37.25,13.6,24.2");
        addView(effDial);
        View fuelTouch = new View(a);
        fuelTouch.setTag("42.8,37.25,13.6,24.2");
        fuelTouch.setOnClickListener(v -> HomeDialogs.showFuel(a));
        addView(fuelTouch);

        // ----- Columna derecha: mapa -----
        View mapCard = new View(a);
        mapCard.setTag("73,15.6,25.5,25");
        mapCard.setBackground(outline(0xD90A0F16, 0xFF263042, 1.4f, 14));
        addView(mapCard);
        mapContainer.setTag("73.6,16.4,24.3,17.8");
        mapContainer.setBackground(solid(0xFF0F172A, 10));
        clip(mapContainer, 10);
        addView(mapContainer);
        mapArrow.setTag("84.4,23.2,2.8,5");
        mapArrow.setColorFilter(CYAN);
        addView(mapArrow);
        View mapTouch = new View(a);
        mapTouch.setTag("73.6,16.4,24.3,24");
        mapTouch.setOnClickListener(v -> a.openSlot(LauncherPrefs.SHORTCUT_NAV, "Navegación"));
        mapTouch.setOnLongClickListener(v -> {
            HomeDialogs.showShortcutPicker(a, LauncherPrefs.SHORTCUT_NAV, "Navegación", a::updateNavBadge);
            return true;
        });
        addView(mapTouch);
        mapHeading = text("RUMBO --", "74.4,35.2,12,4.4,2.5", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        navIcon = new ImageView(a);
        navIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        navIcon.setTag("86.8,35.4,2.4,4.2");
        addView(navIcon);
        navName = text("Navegación", "89.6,35.2,8.4,4.4,2.2", CYAN, true, Gravity.CENTER_VERTICAL | Gravity.START);

        // ----- Reproductor compacto -----
        View media = new View(a);
        media.setTag("73,42.4,25.5,16");
        media.setBackground(outline(0xD90A0F16, 0xFF263042, 1.4f, 14));
        addView(media);
        cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setTag("74,44.2,4.8,8.5");
        cover.setBackground(solid(0xFF1E293B, 8));
        clip(cover, 8);
        cover.setOnClickListener(v -> a.openPlayerSourceFromTheme());
        addView(cover);
        song = text("Nada sonando", "79.6,44,18.4,4.2,2.7", TEXT, true, Gravity.CENTER_VERTICAL | Gravity.START);
        artist = text("", "79.6,48,18.4,3.4,2.1", MUTED, false, Gravity.CENTER_VERTICAL | Gravity.START);
        song.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ImageButton prev = mediaButton(R.drawable.ic_prev, "81.4,51.6,3.4,6,0,0.27", false);
        btnPlay = mediaButton(R.drawable.ic_play, "85.8,51.2,3.8,6.8,0,0.25", true);
        ImageButton next = mediaButton(R.drawable.ic_next, "90.6,51.6,3.4,6,0,0.27", false);
        prev.setOnClickListener(v -> a.nowPlayingControl(0));
        btnPlay.setOnClickListener(v -> a.nowPlayingControl(1));
        next.setOnClickListener(v -> a.nowPlayingControl(2));
        progress = new LuxuryHome.Bar(a, RED);
        progress.setTrackColor(0xFF263042);
        progress.setTag("74,54.2,5.6,0.8");
        addView(progress);

        // ----- Cuadricula 2x2 neon -----
        String[] titles = {"MAP", "PHONE", "RADIO", "BT"};
        int[] colors = {CYAN, RED, AMBER, BLUE};
        int[] icons = {R.drawable.ic_nav, R.drawable.nv_phone, R.drawable.nv_radio, R.drawable.nv_music_bt};
        float[][] pos = {{73, 61}, {86.2f, 61}, {73, 73}, {86.2f, 73}};
        for (int i = 0; i < 4; i++) {
            final String slot = btnSlots[i];
            final String title = titles[i];
            NeonBtn b = new NeonBtn(a, icons[i], title, colors[i]);
            b.setTag(pos[i][0] + "," + pos[i][1] + ",12.3,10.6");
            b.setOnClickListener(v -> a.openSlot(slot, title));
            b.setOnLongClickListener(v -> {
                HomeDialogs.showShortcutPicker(a, slot, title, LauncherPrefs.SHORTCUT_NAV.equals(slot) ? a::updateNavBadge : null);
                return true;
            });
            btns[i] = b;
            addView(b);
            Shortcuts.bind(a, b, slot);
        }

        speedDial.setWindow("0", "km/h");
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

    /** Tarjeta del auto: cristal oscuro con borde fino y brillo ambiental rojo (#EF4444) bajo el vehiculo. */
    private Drawable carCardBg() {
        GradientDrawable base = outline(0xCC0A0D14, 0xFF2A3140, 1.4f, 16);
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(px(190));
        glow.setGradientCenter(0.5f, 0.62f);
        glow.setColors(new int[]{0x66EF4444, 0x00EF4444});
        glow.setCornerRadius(px(16));
        GradientDrawable topBar = solid(RED, 3);
        GradientDrawable botBar = solid(RED, 3);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{base, glow, topBar, botBar});
        ld.setLayerInset(1, px(1), px(1), px(1), px(1));
        ld.setLayerInset(2, px(48), 0, px(48), 0);
        ld.setLayerHeight(2, px(4));
        ld.setLayerGravity(2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        ld.setLayerInset(3, px(48), 0, px(48), 0);
        ld.setLayerHeight(3, px(4));
        ld.setLayerGravity(3, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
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

    private ImageButton mediaButton(int icon, String tag, boolean primary) {
        ImageButton b = new ImageButton(a);
        b.setTag(tag);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setImageResource(icon);
        b.setColorFilter(primary ? RED : TEXT);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, outline(0x55EF4444, RED, 2, 40));
        s.addState(new int[]{}, primary ? outline(0x22EF4444, RED, 1.6f, 40) : solid(0x00000000, 40));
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
        LauncherPrefs p = a.prefs;
        cModel.setText(p.vehicleName());
        cOdo.setText(Odometer.currentKm(a) + " km");
        cTrip.setText(String.format(Locale.US, "%.1f km", p.trip()));
        int oil = Odometer.remainingKm(a);
        cOil.setText(oil + " km");
        cOil.setTextColor(oil <= LauncherPrefs.OIL_WARN_KM ? 0xFFF87171 : TEXT);

        float l = p.liters();
        float cap = Math.max(1f, p.tankCapacity());
        float reserve = p.fuelReserveLiters();
        fuelDial.setTarget(l / cap);
        fuelDial.setRedZone(0f, Math.min(1f, reserve / cap));
        fuelDial.setWindow(String.format(Locale.US, "%.1f L", l), "FUEL " + Math.round(Math.min(1f, l / cap) * 100f) + "%");
        float kml = p.kmPerLiter();
        effDial.setTarget(kml / MAX_KML);
        effDial.setWindow("~" + p.estimatedRangeKm() + " km", String.format(Locale.US, "%.1f km/L", kml));
        refreshCar();
        long now = System.currentTimeMillis();
        if (now - lastLabelAt > 30_000L) {
            lastLabelAt = now;
            for (int i = 0; i < 4; i++) btns[i].setSub(appLabel(p.shortcutTarget(btnSlots[i])));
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
        speedDial.setTarget(kmh / MAX_KMH);
        speedDial.setWindow(String.valueOf(kmh), "km/h");
    }

    @Override
    public void setClock(CharSequence t, CharSequence day) {
        time = t.toString();
        clock.setText(time);
    }

    @Override
    public void setNav(Drawable icon, CharSequence name) {
        navIcon.setImageDrawable(icon);
        navName.setText(name);
    }

    @Override
    public void setWeather(Weather w) {
        if (w == null) return;
        weather = w.temp + "°C · " + w.description() + (w.city.isEmpty() ? "" : " · " + w.city);
        wxLine.setText(weather);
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
            cover.setColorFilter(MUTED);
        }
        btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    @Override
    public void setProgress(float fraction, CharSequence elapsed, CharSequence remaining) {
        progress.setFraction(fraction);
    }

    @Override
    public void onLocation(Location l) {
        if (l != null && l.hasBearing()) {
            float b = (l.getBearing() % 360f + 360f) % 360f;
            mapHeading.setText("RUMBO " + CARDINALS[Math.round(b / 45f) % 8] + " " + Math.round(b) + "°");
        }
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

    /** Suaviza el movimiento de las agujas (aguja roja con inercia). */
    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            if (!active) return;
            speedDial.step();
            fuelDial.step();
            effDial.step();
            handler.postDelayed(this, 33);
        }
    };

    // ---------- Vistas dibujadas ----------

    /** Pestaña de consola en paralelogramo: la activa (HOME) brilla en rojo. */
    static final class Tab extends View {
        private final String label;
        private boolean selected;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Tab(Context c, String label, boolean selected) {
            super(c);
            this.label = label;
            this.selected = selected;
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
            float sk = H * 0.28f;
            path.reset();
            path.moveTo(sk, 2);
            path.lineTo(W - 2, 2);
            path.lineTo(W - sk, H - 2);
            path.lineTo(2, H - 2);
            path.close();
            boolean hot = selected || isPressed();
            p.setStyle(Paint.Style.FILL);
            p.setColor(hot ? 0x55EF4444 : 0xCC10151E);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(hot ? 3f : 2f);
            p.setColor(hot ? RED : 0xFF2A3140);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(hot ? 0xFFFFFFFF : 0xFFCBD5E1);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(H * 0.34f);
            c.drawText(label, W / 2f, H * 0.62f, p);
            if (hot) {
                p.setColor(RED);
                c.drawRect(W * 0.3f, H * 0.82f, W * 0.7f, H * 0.87f, p);
            }
        }
    }

    /** Boton neon de la cuadricula 2x2: icono, titulo y app asignada. */
    static final class NeonBtn extends View implements Shortcuts.Face {
        private final Drawable originalIcon;
        private final String originalTitle;
        private Drawable icon;
        private String title;
        private final int color;
        private String sub = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        NeonBtn(Context c, int iconRes, String title, int color) {
            super(c);
            this.title = title;
            this.originalTitle = title;
            this.color = color;
            Drawable d = c.getDrawable(iconRes);
            icon = d == null ? null : d.mutate();
            if (icon != null) icon.setTint(color);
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
            r.set(3, 3, W - 3, H - 3);
            p.setStyle(Paint.Style.FILL);
            p.setColor(isPressed() ? (color & 0x00FFFFFF) | 0x55000000 : (color & 0x00FFFFFF) | 0x18000000);
            c.drawRoundRect(r, H * 0.2f, H * 0.2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(H * 0.07f);
            p.setColor((color & 0x00FFFFFF) | 0x44000000);
            c.drawRoundRect(r, H * 0.2f, H * 0.2f, p);
            p.setStrokeWidth(H * 0.028f);
            p.setColor(color);
            c.drawRoundRect(r, H * 0.2f, H * 0.2f, p);
            p.setStyle(Paint.Style.FILL);
            float is = H * 0.42f;
            if (icon != null) {
                int ix = (int) (W * 0.09f);
                int iy = (int) ((H - is) / 2f);
                icon.setBounds(ix, iy, ix + (int) is, iy + (int) is);
                icon.draw(c);
            }
            float tx = W * 0.09f + is + W * 0.07f;
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.setColor(0xFFFFFFFF);
            p.setTextSize(H * 0.26f);
            c.drawText(android.text.TextUtils.ellipsize(title, new android.text.TextPaint(p), W * 0.95f - tx,
                    android.text.TextUtils.TruncateAt.END).toString(), tx, H * 0.48f, p);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
            p.setColor(color);
            float ts = H * 0.17f;
            p.setTextSize(ts);
            float avail = W * 0.95f - tx;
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

    /** Reloj analogico estilo Defi: bisel metalico, esfera blanca, aguja roja con inercia y ventana digital. */
    static final class Dial extends View {
        private final float min, max;
        private final int majorStep;
        private final String title;
        private String[] labels;
        private float redFrom = -1f, redTo = -1f;
        private float target, current;
        private String window = "", unit = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path needle = new Path();

        Dial(Context c, float min, float max, int majorStep, String title) {
            super(c);
            this.min = min;
            this.max = max;
            this.majorStep = majorStep;
            this.title = title;
            if (title.equals("SPEED")) redFrom = 0.82f;
            if (title.equals("RENDIMIENTO")) redFrom = 0.82f;
            if (title.equals("RENDIMIENTO")) redTo = 1f;
            if (title.equals("SPEED")) redTo = 1f;
        }

        void setLabels(String[] l) {
            labels = l;
        }

        void setRedZone(float from, float to) {
            redFrom = from;
            redTo = to;
            invalidate();
        }

        void setTarget(float f) {
            target = Math.max(0f, Math.min(1f, f));
        }

        void setWindow(String w, String u) {
            if (!w.equals(window) || !u.equals(unit)) {
                window = w;
                unit = u;
                invalidate();
            }
        }

        void step() {
            float d = target - current;
            if (Math.abs(d) > 0.0008f) {
                current += d * 0.22f;
                invalidate();
            }
        }

        private static float ang(float f) {
            return (float) Math.toRadians(135f + 270f * f);
        }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth();
            float H = getHeight();
            float S = Math.min(W, H);
            float cx = W / 2f;
            float cy = H / 2f;
            float R = S / 2f - 2f;

            // Bisel metalico y esfera
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx - R * 0.3f, cy - R * 0.3f, R * 1.4f, 0xFFF2F4F7, 0xFF4B5058, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R, p);
            p.setShader(null);
            p.setColor(0xFF15181D);
            c.drawCircle(cx, cy, R * 0.93f, p);
            p.setShader(new RadialGradient(cx, cy - R * 0.2f, R, 0xFFFFFFFF, 0xFFDCE0E5, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 0.90f, p);
            p.setShader(null);

            // Zona roja
            if (redFrom >= 0f && redTo > redFrom) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(R * 0.055f);
                p.setColor(0xFFDC2626);
                r.set(cx - R * 0.80f, cy - R * 0.80f, cx + R * 0.80f, cy + R * 0.80f);
                c.drawArc(r, 135f + 270f * redFrom, 270f * (redTo - redFrom), false, p);
            }

            // Marcas
            int majors;
            int per;
            if (labels != null) {
                majors = 4;
                per = 2;
            } else {
                majors = Math.max(1, Math.round((max - min) / majorStep));
                per = 5;
            }
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xFF1A1D22);
            for (int i = 0; i <= majors * per; i++) {
                boolean major = i % per == 0;
                float f = i / (float) (majors * per);
                float a0 = ang(f);
                float r1 = R * 0.86f;
                float r2 = major ? R * 0.72f : R * 0.79f;
                p.setStrokeWidth(major ? R * 0.025f : R * 0.012f);
                c.drawLine(cx + (float) Math.cos(a0) * r1, cy + (float) Math.sin(a0) * r1,
                        cx + (float) Math.cos(a0) * r2, cy + (float) Math.sin(a0) * r2, p);
            }
            // Numeros
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(0xFF1A1D22);
            p.setTextSize(R * (labels != null ? 0.17f : 0.135f));
            if (labels != null) {
                for (int i = 0; i < labels.length; i++) {
                    float f = i / (float) (labels.length - 1);
                    float a0 = ang(f);
                    c.drawText(labels[i], cx + (float) Math.cos(a0) * R * 0.56f,
                            cy + (float) Math.sin(a0) * R * 0.56f + R * 0.05f, p);
                }
            } else {
                for (int i = 0; i <= majors; i++) {
                    float f = i / (float) majors;
                    float a0 = ang(f);
                    int v = Math.round(min + (max - min) * f);
                    c.drawText(String.valueOf(v), cx + (float) Math.cos(a0) * R * 0.57f,
                            cy + (float) Math.sin(a0) * R * 0.57f + R * 0.05f, p);
                }
            }

            // Titulo
            p.setTextSize(R * 0.13f);
            p.setColor(0xFF1A1D22);
            c.drawText(title, cx, cy - R * 0.22f, p);

            // Ventana digital
            float ww = R * 0.50f;
            float wh = R * 0.23f;
            r.set(cx - ww / 2f, cy + R * 0.42f, cx + ww / 2f, cy + R * 0.42f + wh);
            p.setColor(0xFF0B0D10);
            c.drawRoundRect(r, wh * 0.25f, wh * 0.25f, p);
            p.setColor(0xFFFFFFFF);
            float ts = wh * 0.7f;
            p.setTextSize(ts);
            while (p.measureText(window) > ww * 0.9f && ts > wh * 0.3f) {
                ts -= 0.5f;
                p.setTextSize(ts);
            }
            c.drawText(window, cx, r.bottom - wh * 0.22f, p);
            p.setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
            p.setColor(0xFF3A3F47);
            p.setTextSize(R * 0.10f);
            c.drawText(unit, cx, r.bottom + R * 0.11f, p);

            // Aguja roja con brillo
            float na = ang(current);
            c.save();
            c.rotate((float) Math.toDegrees(na), cx, cy);
            needle.reset();
            needle.moveTo(cx - R * 0.14f, cy - R * 0.022f);
            needle.lineTo(cx + R * 0.78f, cy - R * 0.008f);
            needle.lineTo(cx + R * 0.78f, cy + R * 0.008f);
            needle.lineTo(cx - R * 0.14f, cy + R * 0.022f);
            needle.close();
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(R * 0.05f);
            p.setColor(0x44EF4444);
            c.drawPath(needle, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFF2020);
            c.drawPath(needle, p);
            c.restore();
            p.setColor(0xFF0B0D10);
            c.drawCircle(cx, cy, R * 0.095f, p);
            p.setColor(0xFF3A3F47);
            c.drawCircle(cx, cy, R * 0.035f, p);
        }
    }
}
