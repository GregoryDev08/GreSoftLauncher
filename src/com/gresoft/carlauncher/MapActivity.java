package com.gresoft.carlauncher;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;

/** Mapa interactivo: buscar destinos, guardar lugares, ver la ruta y seguirla con el GPS. */
public class MapActivity extends Activity implements NavState.Listener, LocationListener {

    private static final int RESULTS = 0, SAVED = 1, RECENT = 2;

    private NavState nav;
    private LauncherPrefs prefs;
    private MiniMap map;
    private RouteOverlay overlay;
    private Location last;
    private LinearLayout panel, list, card;
    private int panelWidth;
    private EditText search;
    private TextView banner, destName, destInfo;
    private Button followBtn, onlineBtn;
    private final Button[] tabs = new Button[3];
    private int tab = SAVED;
    private final List<NavState.Place> results = new ArrayList<>();
    private String resultsNote = "Escribe un lugar y pulsa Buscar.";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = new LauncherPrefs(this);
        UiPalette.apply(prefs.themeStyle());
        nav = NavState.get(this);
        setContentView(build());
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        nav.addListener(this);
        map.onResume();
        startGps();
        showTab(tab);
        onNavChanged();
    }

    @Override
    protected void onPause() {
        nav.removeListener(this);
        map.onPause();
        ((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        map.onDestroy();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        startGps();
    }

    private void startGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && last == null) onLocationChanged(l);
                lm.requestLocationUpdates(provider, 1000, 3, this);
            } catch (IllegalArgumentException | SecurityException ignored) {
                // proveedor no disponible en este equipo
            }
        }
    }

    @Override
    public void onLocationChanged(Location l) {
        // Si se eligio destino sin GPS, al llegar la primera posicion se vuelve a seguir al auto
        if (last == null && nav.destination() != null) setFollow(true);
        last = l;
        overlay.setMyLocation(l);
        map.onLocation(l);
        nav.onLocation(l);
        if (map.view() != null) map.view().invalidate();
    }

    @Override public void onStatusChanged(String p, int s, Bundle e) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }

    // ---------- Construccion ----------

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private TextView text(float sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button chip(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(px(12), 0, px(12), 0);
        light(b, false);
        b.setOnClickListener(l);
        return b;
    }

    private void light(Button b, boolean on) {
        b.setBackground(SakuraDialog.pill(on ? (UiPalette.accent & 0x00FFFFFF) | 0xDD000000 : 0xE6101626,
                on ? UiPalette.accent : 0x66FFFFFF, px(22), px(2)));
    }

    private LinearLayout.LayoutParams spaced(int w, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(px(3), px(3), px(3), px(3));
        return lp;
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B1022);

        FrameLayout mapHost = new FrameLayout(this);
        root.addView(mapHost, new FrameLayout.LayoutParams(-1, -1));
        map = new MiniMap(this, mapHost, false);
        map.setNight(true);
        overlay = new RouteOverlay(nav, getResources().getDisplayMetrics().density, true);
        overlay.setLongPress(this::showPointMenu);
        if (map.view() != null) {
            map.view().getOverlays().add(overlay);
            map.view().setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE && map.following()) setFollow(false);
                return false;
            });
        }

        // ----- Panel izquierdo: buscar, guardados, recientes -----
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(10), px(10), px(10), px(10));
        panel.setBackground(SakuraDialog.pill(0xF00B1020, UiPalette.accent, px(20), px(1)));
        LinearLayout top = new LinearLayout(this);
        top.addView(chip("‹ Inicio", v -> finish()), spaced(-2, px(46)));
        search = new EditText(this);
        search.setHint("¿A dónde vamos?");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0x88FFFFFF);
        search.setPadding(px(14), 0, px(14), 0);
        search.setBackground(SakuraDialog.pill(0x33000000, 0x66FFFFFF, px(22), px(2)));
        search.setOnEditorActionListener((v, id, e) -> {
            doSearch();
            return true;
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, px(46), 1f);
        sl.setMargins(px(3), px(3), px(3), px(3));
        top.addView(search, sl);
        top.addView(chip("Buscar", v -> doSearch()), spaced(-2, px(46)));
        panel.addView(top);
        LinearLayout bar = new LinearLayout(this);
        String[] names = {"Resultados", "Guardados", "Recientes"};
        for (int i = 0; i < 3; i++) {
            final int t = i;
            tabs[i] = chip(names[i], v -> showTab(t));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(40), 1f);
            lp.setMargins(px(3), px(3), px(3), px(3));
            bar.addView(tabs[i], lp);
        }
        panel.addView(bar);
        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        // En pantallas angostas el panel no ocupa mas del 40 % del ancho
        panelWidth = Math.min(px(380), Math.round(getResources().getDisplayMetrics().widthPixels * 0.40f));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(panelWidth, -1, Gravity.START);
        pl.setMargins(px(10), px(10), 0, px(10));
        root.addView(panel, pl);

        // ----- Indicacion de la siguiente maniobra -----
        banner = text(20, true, Color.WHITE);
        banner.setGravity(Gravity.CENTER);
        banner.setPadding(px(20), px(12), px(20), px(12));
        banner.setBackground(SakuraDialog.pill(0xF01D4ED8, 0xFFFFFFFF, px(18), px(2)));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        bl.setMargins(panelWidth + px(16), px(12), px(100), 0);
        root.addView(banner, bl);

        // ----- Botones flotantes -----
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setGravity(Gravity.END);
        tools.addView(chip("Inicio", v -> finish()), spaced(px(76), px(46)));
        tools.addView(chip("+", v -> map.zoomStep(2)), spaced(px(64), px(46)));
        tools.addView(chip("−", v -> map.zoomStep(-2)), spaced(px(64), px(46)));
        followBtn = chip("Seguir", v -> setFollow(!map.following()));
        tools.addView(followBtn, spaced(px(76), px(46)));
        tools.addView(chip("Norte", v -> map.northUp()), spaced(px(76), px(46)));
        tools.addView(chip("Lista", v -> showPanel(panel.getVisibility() != View.VISIBLE)), spaced(px(76), px(46)));
        onlineBtn = chip("En línea", v -> {
            prefs.setOnlineMap(!prefs.onlineMap());
            light(onlineBtn, prefs.onlineMap());
            map.reloadSource();
        });
        light(onlineBtn, prefs.onlineMap());
        tools.addView(onlineBtn, spaced(px(76), px(46)));
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.TOP);
        tl.setMargins(0, px(6), px(8), 0);
        root.addView(tools, tl);
        setFollow(true);

        // ----- Tarjeta del destino -----
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(16), px(10), px(16), px(10));
        card.setBackground(SakuraDialog.pill(0xF00B1020, UiPalette.accent, px(20), px(2)));
        destName = text(18, true, Color.WHITE);
        destName.setSingleLine(true);
        destName.setEllipsize(TextUtils.TruncateAt.END);
        destInfo = text(24, true, 0xFF38BDF8);
        card.addView(destName);
        card.addView(destInfo);
        LinearLayout actions = new LinearLayout(this);
        actions.addView(chip("Guardar", v -> {
            NavState.Place d = nav.destination();
            if (d != null) askName(d.point(), shortName(d.name));
        }), spaced(-2, px(44)));
        actions.addView(chip("Waze", v -> external(true)), spaced(-2, px(44)));
        actions.addView(chip("Maps", v -> external(false)), spaced(-2, px(44)));
        actions.addView(chip("Terminar", v -> nav.stop()), spaced(-2, px(44)));
        card.addView(actions);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        cl.setMargins(panelWidth + px(16), 0, px(90), px(12));
        root.addView(card, cl);

        TextView credit = text(11, false, 0xCCFFFFFF);
        credit.setText("© OpenStreetMap");
        credit.setBackgroundColor(0x88000000);
        credit.setPadding(px(6), px(2), px(6), px(2));
        root.addView(credit, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END));
        return root;
    }

    /** Muestra u oculta la lista y recoloca la indicacion y la tarjeta en el espacio libre. */
    private void showPanel(boolean show) {
        panel.setVisibility(show ? View.VISIBLE : View.GONE);
        int left = show ? panelWidth + px(16) : px(10);
        for (View v : new View[]{banner, card}) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            lp.leftMargin = left;
            v.setLayoutParams(lp);
        }
    }

    private void setFollow(boolean on) {
        map.setFollow(on);
        light(followBtn, on);
        if (on && last != null) map.onLocation(last);
    }

    // ---------- Listas ----------

    private void doSearch() {
        String q = search.getText().toString().trim();
        if (q.isEmpty()) return;
        hideKeyboard(search);
        results.clear();
        resultsNote = "Buscando…";
        showTab(RESULTS);
        nav.search(q, last, (places, error) -> {
            if (isDestroyed()) return;
            results.clear();
            results.addAll(places);
            resultsNote = error != null ? error : places.isEmpty() ? "No se encontró \"" + q + "\"." : "";
            showTab(RESULTS);
        });
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private void showTab(int t) {
        tab = t;
        for (int i = 0; i < 3; i++) light(tabs[i], i == t);
        list.removeAllViews();
        List<NavState.Place> places = t == RESULTS ? results : t == SAVED ? nav.saved() : nav.recent();
        String note = t == RESULTS ? resultsNote
                : !places.isEmpty() ? ""
                : t == SAVED ? "Mantén pulsado un punto del mapa para guardarlo (casa, trabajo…)."
                : "Aquí aparecerán tus últimos destinos.";
        if (!note.isEmpty()) {
            TextView n = text(15, false, 0xCCFFFFFF);
            n.setText(note);
            n.setPadding(px(10), px(14), px(10), px(14));
            list.addView(n);
        }
        for (final NavState.Place place : places) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(10), px(8), px(6), px(8));
            row.setBackground(SakuraDialog.pill(0x1EFFFFFF, 0x22FFFFFF, px(12), px(1)));
            TextView name = text(15, true, Color.WHITE);
            name.setText(place.name);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            if (t == SAVED) row.addView(chip("Quitar", v -> {
                nav.removeSaved(place.name);
                showTab(SAVED);
            }), spaced(-2, px(40)));
            row.setOnClickListener(v -> go(place));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, px(3), 0, px(3));
            list.addView(row, lp);
        }
    }

    private static String shortName(String name) {
        int comma = name.indexOf(',');
        return comma > 0 ? name.substring(0, comma) : name;
    }

    private void go(NavState.Place place) {
        showPanel(false);
        nav.navigateTo(place);
        if (last != null) nav.onLocation(last);
        if (map.view() != null) {
            if (last == null) {
                setFollow(false);
                map.view().getController().animateTo(place.point());
            } else {
                setFollow(true);
            }
            map.view().invalidate();
        }
    }

    private void showPointMenu(final GeoPoint point) {
        final SakuraDialog sd = new SakuraDialog(this, "Este punto", 0.45f);
        sd.fullButton("Ir aquí", 0xFF22C55E, v -> {
            sd.dismiss();
            go(new NavState.Place("Punto en el mapa", point.getLatitude(), point.getLongitude()));
        });
        sd.fullButton("Guardar como lugar", 0xFFF59E0B, v -> {
            sd.dismiss();
            askName(point, "");
        });
        sd.show();
    }

    private void askName(final GeoPoint point, String suggestion) {
        final SakuraDialog sd = new SakuraDialog(this, "Guardar lugar", 0.50f);
        final EditText name = sd.input("Casa, trabajo, taller…", suggestion,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        sd.fullButton("Guardar", 0xFF22C55E, v -> {
            String n = name.getText().toString().trim();
            if (n.isEmpty()) {
                name.setError("Ponle un nombre");
                return;
            }
            nav.addSaved(new NavState.Place(n, point.getLatitude(), point.getLongitude()));
            hideKeyboard(name);
            sd.dismiss();
            showTab(SAVED);
            if (map.view() != null) map.view().invalidate();
        });
        sd.show();
    }

    private void external(boolean waze) {
        NavState.Place d = nav.destination();
        if (d == null) return;
        String ll = d.lat + "," + d.lon;
        Intent i = new Intent(Intent.ACTION_VIEW,
                Uri.parse(waze ? "waze://?ll=" + ll + "&navigate=yes" : "google.navigation:q=" + ll));
        i.setPackage(waze ? LauncherPrefs.PKG_WAZE : LauncherPrefs.PKG_MAPS);
        try {
            startActivity(i);
        } catch (android.content.ActivityNotFoundException e) {
            Toast.makeText(this, (waze ? "Waze" : "Google Maps") + " no está instalado", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Estado de la ruta ----------

    @Override
    public void onNavChanged() {
        NavState.Place d = nav.destination();
        card.setVisibility(d == null ? View.GONE : View.VISIBLE);
        if (d != null) {
            destName.setText(d.name);
            destInfo.setText(nav.summary());
        }
        banner.setVisibility(nav.instruction().isEmpty() ? View.GONE : View.VISIBLE);
        banner.setText(nav.instruction());
        if (map.view() != null) map.view().invalidate();
    }
}
