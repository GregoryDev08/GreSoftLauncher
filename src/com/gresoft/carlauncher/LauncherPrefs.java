package com.gresoft.carlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Ajustes y estado propios de la pantalla de inicio nativa (WebHomeActivity). */
final class LauncherPrefs {

    static final String THEME_AUTO = "auto";
    static final String THEME_LIGHTS = "lights"; // solo las luces del auto
    static final String THEME_CLOCK = "clock";   // solo la hora (6:00 a 18:00 dia)
    static final String THEME_DAY = "day";
    static final String THEME_NIGHT = "night";

    static final String NAV_WAZE = "waze";
    static final String NAV_MAPS = "maps";
    static final String PKG_WAZE = "com.waze";
    static final String PKG_MAPS = "com.google.android.apps.maps";

    static final float TANK_L = 45f;               // capacidad por defecto del tanque (20..120 L)
    static final float KM_PER_LITER = 11.5f;       // rendimiento por defecto (km/L)
    static final float DEFAULT_RESERVE_L = 7.0f;   // nivel de reserva por defecto (L)
    static final String DEFAULT_VEHICLE_NAME = "Mi vehículo";
    static final float LITERS_PER_GALLON = 3.785f;
    static final float DEFAULT_PRICE = 3.12f;      // USD por galon: Gasolina Extra Ecuador (se edita en el modal)
    static final int DEFAULT_ODOMETER = 184530;    // km iniciales la primera vez
    static final int OIL_WARN_KM = 1000;           // avisar cuando falten 1000 km o menos

    static final String DEFAULT_VOICE_ID = "vits-piper-es_MX-claude-high-int8";
    static final String ALT_VOICE_ID = "vits-piper-es_MX-ald-medium-int8";

    static final String SHORTCUT_PHONE = "phone";
    static final String SHORTCUT_EQ = "eq";
    static final String SHORTCUT_RADIO = "radio";
    static final String SHORTCUT_LOCAL = "local";
    static final String SHORTCUT_BT = "bt";
    static final String SHORTCUT_NAV = "nav";
    /** Destino especial: el reproductor propio del launcher. */
    static final String TARGET_PLAYER = "gresoft:player";
    /** Destino especial: la pantalla de mapa del launcher. */
    static final String TARGET_MAP = "gresoft:map";
    /** Pantallas propias de musica Bluetooth y de radio. */
    static final String TARGET_BT = "gresoft:bt";
    static final String TARGET_RADIO = "gresoft:radio";

    /** Permite bajar el mapa de internet cuando no hay ecuador.map. */
    boolean onlineMap() {
        return p.getBoolean("online_map", true);
    }

    void setOnlineMap(boolean on) {
        p.edit().putBoolean("online_map", on).apply();
    }

    static final int MAX_DRIVERS = 4;

    static final int DEFAULT_SCV_SPEED_1 = 60;
    static final int DEFAULT_SCV_BOOST_1 = 3;
    static final int DEFAULT_SCV_SPEED_2 = 85;
    static final int DEFAULT_SCV_BOOST_2 = 5;
    static final int DEFAULT_SCV_RESTORE = 45;

    /** Ultima fuente de audio activa: Bluetooth o USB/nativa (reproductor de Jancar). */
    static final String SRC_BT = "BT";
    static final String SRC_LOCAL = "LOCAL";

    /** Variantes del auto en assets/ (X_off.png + X_on.png), en el orden del selector. */
    static final String[] CAR_VARIANTS = {
            "corsa", "carnaval", "amor", "halloween", "navidad", "anio_viejo", "anio_nuevo"};

    private final SharedPreferences p;

    LauncherPrefs(Context c) {
        p = c.getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    String themeMode() {
        return p.getString("theme_mode", THEME_AUTO);
    }

    void setThemeMode(String m) {
        p.edit().putString("theme_mode", m).apply();
    }

    String navApp() {
        return p.getString("nav_app", NAV_WAZE);
    }

    void setNavApp(String n) {
        p.edit().putString("nav_app", n).apply();
    }

    String navPackage() {
        return NAV_MAPS.equals(navApp()) ? PKG_MAPS : PKG_WAZE;
    }

    // ---------- Variante del auto (por fecha o manual) ----------

    /** true (por defecto) = la variante cambia sola segun la fecha; false = se usa la elegida a mano. */
    boolean carAuto() {
        return p.getBoolean("car_auto", true);
    }

    void setCarAuto(boolean auto) {
        p.edit().putBoolean("car_auto", auto).apply();
    }

    /** Variante elegida a mano en el modal del auto (solo cuenta cuando carAuto() es false). */
    String carVariant() {
        String v = p.getString("car_variant", "corsa");
        for (String s : CAR_VARIANTS) {
            if (s.equals(v)) return v;
        }
        return "corsa"; // valores antiguos (p. ej. "custom") ya no existen
    }

    void setCarVariant(String v) {
        p.edit().putString("car_variant", v).apply();
    }

    /** Variante que se muestra ahora: la de la fecha en modo automatico, o la manual. */
    String effectiveCarVariant() {
        return carAuto() ? variantForDate(Calendar.getInstance()) : carVariant();
    }

    /**
     * carnaval 5-9 feb, amor 10-16 feb, halloween 1 oct-1 nov, navidad 1-25 dic,
     * anio_viejo 26-31 dic, anio_nuevo 1-6 ene; el resto del anio, corsa (clasico).
     */
    static String variantForDate(Calendar c) {
        int m = c.get(Calendar.MONTH);        // 0 = enero
        int d = c.get(Calendar.DAY_OF_MONTH);
        if (m == Calendar.JANUARY && d <= 6) return "anio_nuevo";
        if (m == Calendar.FEBRUARY && d >= 5 && d <= 9) return "carnaval";
        if (m == Calendar.FEBRUARY && d >= 10 && d <= 16) return "amor";
        if (m == Calendar.OCTOBER || (m == Calendar.NOVEMBER && d == 1)) return "halloween";
        if (m == Calendar.DECEMBER) return d <= 25 ? "navidad" : "anio_viejo";
        return "corsa";
    }

    // ---------- Viaje y combustible ----------

    float trip() {
        return p.getFloat("trip_km", 0f);
    }

    void setTrip(float km) {
        p.edit().putFloat("trip_km", km).apply();
    }

    float liters() {
        return p.getFloat("liters", 0f);
    }

    void setLiters(float l) {
        p.edit().putFloat("liters", l).apply();
    }

    float price() {
        float v = p.getFloat("price_gal", DEFAULT_PRICE);
        return v > 0 ? v : DEFAULT_PRICE;
    }

    void setPrice(float v) {
        if (v > 0) p.edit().putFloat("price_gal", v).apply();
    }

    /** Guarda una recarga en el registro mensual: fecha (yyyy-MM-dd), mes (yyyy-MM), dolares, litros y km. */
    void addFuelLog(float dollars, float liters, int km) {
        try {
            Calendar c = Calendar.getInstance();
            String ym = String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1);
            JSONObject o = new JSONObject();
            o.put("fecha", ym + String.format(Locale.US, "-%02d", c.get(Calendar.DAY_OF_MONTH)));
            o.put("mes", ym);
            o.put("dolares", Math.round(dollars * 100.0) / 100.0);
            o.put("litros", Math.round(liters * 100.0) / 100.0);
            o.put("km", km);
            JSONArray a = new JSONArray(p.getString("fuel_log", "[]"));
            a.put(o);
            p.edit().putString("fuel_log", a.toString()).apply();
        } catch (Exception ignored) {
            // el registro es informativo: nunca debe impedir cargar combustible
        }
    }

    /** Total del mes actual: {dolares, litros, numero de recargas}. */
    float[] fuelMonthTotals() {
        return fuelMonthTotals(currentMonthKey());
    }

    /** Clave del mes actual, "yyyy-MM". */
    static String currentMonthKey() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1);
    }

    /** Total de un mes ("yyyy-MM"): {dolares, litros, numero de recargas}. */
    float[] fuelMonthTotals(String ym) {
        float dollars = 0f, liters = 0f, n = 0f;
        try {
            JSONArray a = new JSONArray(p.getString("fuel_log", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null || !ym.equals(o.optString("mes"))) continue;
                dollars += (float) o.optDouble("dolares", 0);
                liters += (float) o.optDouble("litros", 0);
                n++;
            }
        } catch (Exception ignored) {
            // registro ilegible: se muestra 0
        }
        return new float[]{dollars, liters, n};
    }

    /** Ultimo valor de gps_km (Odometer) ya aplicado al trip y al combustible; -1 = aun no hay. */
    float seenGps() {
        return p.getFloat("seen_gps", -1f);
    }

    void setSeenGps(float v) {
        p.edit().putFloat("seen_gps", v).apply();
    }

    // ---------- Conductor y ultima fuente de audio ----------

    /** Conductor activo (nombre de uno de los conductores configurados); vacio si aun no se ha elegido. */
    String driver() {
        return p.getString("driver", "");
    }

    void setDriver(String name) {
        p.edit().putString("driver", name).apply();
    }

    /** SRC_BT o SRC_LOCAL; vacio si aun no sono nada. */
    String lastSource() {
        return p.getString("last_source", "");
    }

    void setLastSource(String s) {
        if (!s.equals(lastSource())) p.edit().putString("last_source", s).apply();
    }

    // ---------- Cajon de aplicaciones: carpetas y orden ----------

    /** Orden guardado de las apps (claves ComponentName.flattenToShortString), de primera a ultima. */
    List<String> appOrder() {
        List<String> out = new ArrayList<>();
        for (String s : p.getString("app_order", "").split("\n")) {
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    void setAppOrder(List<String> keys) {
        StringBuilder sb = new StringBuilder();
        for (String k : keys) sb.append(k).append('\n');
        p.edit().putString("app_order", sb.toString()).apply();
    }

    /** "M" = Principales, "S" = Sistema y Ajustes, o nombre de carpeta personalizado. */
    String appFolder(String key) {
        try {
            JSONObject o = new JSONObject(p.getString("app_folders", "{}"));
            return o.has(key) ? o.getString(key) : null;
        } catch (Exception e) {
            return null;
        }
    }

    void setAppFolder(String key, boolean main) {
        setAppCategory(key, main ? "M" : "S");
    }

    void setAppCategory(String key, String category) {
        try {
            JSONObject o = new JSONObject(p.getString("app_folders", "{}"));
            if (category == null || category.trim().isEmpty()) o.remove(key);
            else o.put(key, category.trim());
            p.edit().putString("app_folders", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** Tamano de iconos en el cajon de apps: 0 = Mediano, 1 = Grande (defecto), 2 = Extra Grande. */
    int appIconSize() {
        return Math.max(0, Math.min(2, p.getInt("app_icon_size", 1)));
    }

    void setAppIconSize(int size) {
        p.edit().putInt("app_icon_size", Math.max(0, Math.min(2, size))).apply();
    }

    /** Carpetas personalizadas creadas por el usuario en el cajon de apps. */
    List<String> customFolders() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString("app_custom_folders", "[]"));
            for (int i = 0; i < a.length(); i++) {
                String name = a.optString(i, "").trim();
                if (!name.isEmpty() && !out.contains(name)) out.add(name);
            }
        } catch (Exception ignored) { }
        return out;
    }

    void addCustomFolder(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) return;
        List<String> list = customFolders();
        for (String existing : list) {
            if (existing.equalsIgnoreCase(clean)) return;
        }
        list.add(clean);
        saveCustomFolders(list);
    }

    void renameCustomFolder(String oldName, String newName) {
        String clean = newName == null ? "" : newName.trim();
        if (clean.isEmpty() || oldName == null) return;
        List<String> list = customFolders();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equals(oldName)) {
                list.set(i, clean);
                break;
            }
        }
        saveCustomFolders(list);
        try {
            JSONObject o = new JSONObject(p.getString("app_folders", "{}"));
            java.util.Iterator<String> it = o.keys();
            List<String> toUpdate = new ArrayList<>();
            while (it.hasNext()) {
                String k = it.next();
                if (oldName.equals(o.optString(k))) toUpdate.add(k);
            }
            for (String k : toUpdate) o.put(k, clean);
            p.edit().putString("app_folders", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    void deleteCustomFolder(String name) {
        if (name == null) return;
        List<String> list = customFolders();
        list.remove(name);
        saveCustomFolders(list);
        try {
            JSONObject o = new JSONObject(p.getString("app_folders", "{}"));
            java.util.Iterator<String> it = o.keys();
            List<String> toRemove = new ArrayList<>();
            while (it.hasNext()) {
                String k = it.next();
                if (name.equals(o.optString(k))) toRemove.add(k);
            }
            for (String k : toRemove) o.remove(k);
            p.edit().putString("app_folders", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    private void saveCustomFolders(List<String> list) {
        JSONArray a = new JSONArray();
        for (String s : list) a.put(s);
        p.edit().putString("app_custom_folders", a.toString()).apply();
    }

    // ---------- Calendario: notas por dia ----------

    /** Notas de un dia ("yyyy-MM-dd"): cada una es {etiqueta, texto}. */
    List<String[]> notesFor(String ymd) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(p.getString("notes", "{}")).optJSONArray(ymd);
            if (a != null) {
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    out.add(new String[]{o.optString("t"), o.optString("x")});
                }
            }
        } catch (Exception ignored) {
            // notas ilegibles: lista vacia
        }
        return out;
    }

    boolean hasNotes(String ymd) {
        return !notesFor(ymd).isEmpty();
    }

    void addNote(String ymd, String tag, String text) {
        try {
            JSONObject all = new JSONObject(p.getString("notes", "{}"));
            JSONArray a = all.optJSONArray(ymd);
            if (a == null) a = new JSONArray();
            a.put(new JSONObject().put("t", tag).put("x", text));
            all.put(ymd, a);
            p.edit().putString("notes", all.toString()).apply();
        } catch (Exception ignored) {
            // no se guarda
        }
    }

    void deleteNote(String ymd, int index) {
        try {
            JSONObject all = new JSONObject(p.getString("notes", "{}"));
            JSONArray a = all.optJSONArray(ymd);
            if (a == null) return;
            JSONArray left = new JSONArray();
            for (int i = 0; i < a.length(); i++) {
                if (i != index) left.put(a.get(i));
            }
            if (left.length() == 0) all.remove(ymd);
            else all.put(ymd, left);
            p.edit().putString("notes", all.toString()).apply();
        } catch (Exception ignored) {
            // sin cambio
        }
    }

    /** Notas de un mes ("yyyy-MM") como lineas "dd · Etiqueta: texto", en orden de fecha. */
    List<String> monthNotes(String ym) {
        List<String> out = new ArrayList<>();
        try {
            JSONObject all = new JSONObject(p.getString("notes", "{}"));
            List<String> days = new ArrayList<>();
            java.util.Iterator<String> it = all.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (k.startsWith(ym)) days.add(k);
            }
            Collections.sort(days);
            for (String k : days) {
                for (String[] n : notesFor(k)) {
                    String line = k.substring(8) + " · " + n[0];
                    if (!n[1].isEmpty()) line += (n[0].isEmpty() ? "" : ": ") + n[1];
                    out.add(line);
                }
            }
        } catch (Exception ignored) {
            // sin notas
        }
        return out;
    }

    // ---------- Estadisticas mensuales (reporte) ----------

    /** Suma km recorridos del mes: total y por conductor. */
    void addDistance(float km, String driver) {
        String ym = currentMonthKey();
        SharedPreferences.Editor e = p.edit();
        e.putFloat("ms_" + ym + "_km", p.getFloat("ms_" + ym + "_km", 0f) + km);
        int idx = driverIndexForName(driver);
        if (idx >= 0) {
            e.putFloat("ms_" + ym + "_km_d" + idx, p.getFloat("ms_" + ym + "_km_d" + idx, 0f) + km);
        }
        e.apply();
    }

    float driverMonthKm(String ym, int idx) {
        float v = p.getFloat("ms_" + ym + "_km_d" + idx, -1f);
        if (v >= 0f) return v;
        if (idx == 0) return p.getFloat("ms_" + ym + "_km_g", 0f);
        if (idx == 1) return p.getFloat("ms_" + ym + "_km_s", 0f);
        return 0f;
    }

    String lastSeenMonth() {
        return p.getString("last_seen_ym", "");
    }

    void setLastSeenMonth(String ym) {
        p.edit().putString("last_seen_ym", ym).apply();
    }

    boolean isMonthAutoExported(String ym) {
        return p.getBoolean("auto_exp_" + ym, false);
    }

    void setMonthAutoExported(String ym, boolean done) {
        p.edit().putBoolean("auto_exp_" + ym, done).apply();
    }

    private static float sanitizeMax(float v) {
        return v > 145f ? 0f : v;
    }

    /** Suma muestras de velocidad en movimiento (km/h): suma, cantidad y maximo del mes. */
    void addSpeedStats(float sum, int n, float max) {
        if (n <= 0) return;
        String ym = currentMonthKey();
        p.edit().putFloat("ms_" + ym + "_spd_sum", p.getFloat("ms_" + ym + "_spd_sum", 0f) + sum)
                .putFloat("ms_" + ym + "_spd_n", p.getFloat("ms_" + ym + "_spd_n", 0f) + n)
                .putFloat("ms_" + ym + "_spd_max", Math.min(145f, Math.max(max, sanitizeMax(p.getFloat("ms_" + ym + "_spd_max", 0f)))))
                .apply();
    }

    /** {km, kmGregory, kmSilvia, sumaVelocidad, muestras, velocidadMaxima} de un mes ("yyyy-MM"). */
    float[] monthStats(String ym) {
        return new float[]{
                p.getFloat("ms_" + ym + "_km", 0f), p.getFloat("ms_" + ym + "_km_g", 0f),
                p.getFloat("ms_" + ym + "_km_s", 0f), p.getFloat("ms_" + ym + "_spd_sum", 0f),
                p.getFloat("ms_" + ym + "_spd_n", 0f), sanitizeMax(p.getFloat("ms_" + ym + "_spd_max", 0f))};
    }

    /** Registra la ciudad actual en la ruta del mes (se ignora si es igual a la ultima). */
    void addRouteCity(String city) {
        if (city == null || city.trim().isEmpty() || city.contains("|")) return;
        String key = "route_" + currentMonthKey();
        String cur = p.getString(key, "");
        String[] parts = cur.isEmpty() ? new String[0] : cur.split("\\|");
        if (parts.length > 0 && parts[parts.length - 1].equals(city.trim())) return;
        if (parts.length >= 30) {
            cur = cur.substring(cur.indexOf('|') + 1);
        }
        p.edit().putString(key, cur.isEmpty() ? city.trim() : cur + "|" + city.trim()).apply();
    }

    /** Ciudades del mes en orden de visita, como "A → B → A"; vacio si no hay. */
    String monthRoute(String ym) {
        String cur = p.getString("route_" + ym, "");
        return cur.replace("|", " → ");
    }

    // ---------- Ajustes: SCV y pico y placa ----------

    /** Volumen automatico por velocidad (activo por defecto). */
    boolean scvEnabled() {
        return p.getBoolean("scv", true);
    }

    void setScvEnabled(boolean on) {
        p.edit().putBoolean("scv", on).apply();
    }

    int scvSpeed1() {
        return Math.max(20, Math.min(130, p.getInt("scv_spd1", DEFAULT_SCV_SPEED_1)));
    }

    void setScvSpeed1(int kmh) {
        int v = Math.max(20, Math.min(130, kmh));
        SharedPreferences.Editor e = p.edit().putInt("scv_spd1", v);
        if (scvRestoreSpeed() >= v) e.putInt("scv_rest", Math.max(10, v - 10));
        if (scvSpeed2() <= v) e.putInt("scv_spd2", Math.min(160, v + 15));
        e.apply();
    }

    int scvBoost1() {
        return Math.max(1, Math.min(12, p.getInt("scv_bst1", DEFAULT_SCV_BOOST_1)));
    }

    void setScvBoost1(int steps) {
        int v = Math.max(1, Math.min(12, steps));
        SharedPreferences.Editor e = p.edit().putInt("scv_bst1", v);
        if (scvBoost2() < v) e.putInt("scv_bst2", v);
        e.apply();
    }

    int scvSpeed2() {
        return Math.max(scvSpeed1() + 5, Math.min(160, p.getInt("scv_spd2", DEFAULT_SCV_SPEED_2)));
    }

    void setScvSpeed2(int kmh) {
        int min = scvSpeed1() + 5;
        p.edit().putInt("scv_spd2", Math.max(min, Math.min(160, kmh))).apply();
    }

    int scvBoost2() {
        return Math.max(scvBoost1(), Math.min(15, p.getInt("scv_bst2", DEFAULT_SCV_BOOST_2)));
    }

    void setScvBoost2(int steps) {
        p.edit().putInt("scv_bst2", Math.max(scvBoost1(), Math.min(15, steps))).apply();
    }

    int scvRestoreSpeed() {
        int max = Math.max(10, scvSpeed1() - 5);
        return Math.max(10, Math.min(max, p.getInt("scv_rest", DEFAULT_SCV_RESTORE)));
    }

    void setScvRestoreSpeed(int kmh) {
        int max = Math.max(10, scvSpeed1() - 5);
        p.edit().putInt("scv_rest", Math.max(10, Math.min(max, kmh))).apply();
    }

    /** Pico y placa de Quito en el calendario (desactivado por defecto). */
    boolean picoEnabled() {
        return p.getBoolean("pico", false);
    }

    void setPicoEnabled(boolean on) {
        p.edit().putBoolean("pico", on).apply();
    }

    /** Ultimo digito de la placa (0-9). */
    int picoDigit() {
        return Math.max(0, Math.min(9, p.getInt("pico_digit", 0)));
    }

    void setPicoDigit(int d) {
        p.edit().putInt("pico_digit", Math.max(0, Math.min(9, d))).apply();
    }

    // ---------- Produccion remota, licencia y OTA ----------

    String deviceId(Context c) {
        String saved = p.getString("hw_device_id", "");
        if (!saved.isEmpty()) return saved;
        String raw = "";
        try {
            raw = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Exception ignored) { }
        if (raw == null || raw.length() < 8) {
            raw = Long.toHexString(System.currentTimeMillis()) + "CORSA001";
        }
        String clean = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        while (clean.length() < 8) clean += "0";
        String code = clean.substring(0, 4) + "-" + clean.substring(4, 8);
        p.edit().putString("hw_device_id", code).apply();
        return code;
    }

    String remoteUrl() {
        return p.getString("remote_url", RemoteManager.DEFAULT_ENDPOINT);
    }

    void setRemoteUrl(String url) {
        p.edit().putString("remote_url", url).apply();
    }

    String licenseStatus() {
        return p.getString("license_status", "ACTIVO");
    }

    void setLicenseStatus(String status) {
        p.edit().putString("license_status", status).apply();
    }

    String clientName() {
        return p.getString("client_name", "");
    }

    void setClientName(String name) {
        p.edit().putString("client_name", name).apply();
    }

    String remoteMessage() {
        return p.getString("remote_message", "");
    }

    void setRemoteMessage(String msg) {
        p.edit().putString("remote_message", msg).apply();
    }

    int packVersion() {
        return p.getInt("pack_version", 0);
    }

    void setPackVersion(int ver) {
        p.edit().putInt("pack_version", ver).apply();
    }

    float tankCapacity() {
        float v = p.getFloat("tank_capacity_l", TANK_L);
        return Math.max(20f, Math.min(120f, v));
    }

    void setTankCapacity(float liters) {
        float clamped = Math.max(20f, Math.min(120f, liters));
        p.edit().putFloat("tank_capacity_l", clamped).apply();
        if (liters() > clamped) setLiters(clamped);
    }

    float kmPerLiter() {
        float v = p.getFloat("km_per_liter", KM_PER_LITER);
        return Math.max(3f, Math.min(40f, v));
    }

    void setKmPerLiter(float kml) {
        p.edit().putFloat("km_per_liter", Math.max(3f, Math.min(40f, kml))).apply();
    }

    float fuelReserveLiters() {
        float cap = tankCapacity();
        float v = p.getFloat("fuel_reserve_l", DEFAULT_RESERVE_L);
        return Math.max(2f, Math.min(cap * 0.5f, v));
    }

    void setFuelReserveLiters(float liters) {
        float cap = tankCapacity();
        p.edit().putFloat("fuel_reserve_l", Math.max(2f, Math.min(cap * 0.5f, liters))).apply();
    }

    int estimatedRangeKm() {
        return Math.max(0, Math.round(liters() * kmPerLiter()));
    }

    String vehicleName() {
        String s = p.getString("vehicle_name", DEFAULT_VEHICLE_NAME).trim();
        return s.isEmpty() ? DEFAULT_VEHICLE_NAME : s;
    }

    void setVehicleName(String name) {
        String clean = name == null ? "" : name.trim();
        p.edit().putString("vehicle_name", clean.isEmpty() ? DEFAULT_VEHICLE_NAME : clean).apply();
    }

    static File customCarPhotoFile(Context c) {
        return new File(c.getFilesDir(), "custom_car.png");
    }

    boolean useCustomCarPhoto() {
        return p.getBoolean("use_custom_car", false);
    }

    boolean tutorialDone() {
        return p.getBoolean("tutorial_done", false);
    }

    void setTutorialDone() {
        p.edit().putBoolean("tutorial_done", true).apply();
    }

    void setUseCustomCarPhoto(boolean on) {
        p.edit().putBoolean("use_custom_car", on).apply();
    }

    // ---------- Voz neural Sherpa-ONNX ----------

    String selectedVoiceId() {
        String id = p.getString("voice_id", DEFAULT_VOICE_ID).trim();
        return id.isEmpty() ? DEFAULT_VOICE_ID : id;
    }

    void setSelectedVoiceId(String id) {
        if (id != null && !id.trim().isEmpty()) {
            p.edit().putString("voice_id", id.trim()).apply();
        }
    }

    float voiceSpeed() {
        float s = p.getFloat("voice_speed", 1.0f);
        return Math.max(0.85f, Math.min(1.25f, s));
    }

    void setVoiceSpeed(float speed) {
        p.edit().putFloat("voice_speed", Math.max(0.85f, Math.min(1.25f, speed))).apply();
    }

    // ---------- Tema modular ----------

    String themeStyle() {
        return p.getString("theme_style", ThemeConfig.STYLE_CLASSIC);
    }

    void setThemeStyle(String style) {
        p.edit().putString("theme_style", style == null || style.trim().isEmpty()
                ? ThemeConfig.STYLE_CLASSIC : style.trim()).apply();
    }

    // ---------- Accesos directos personalizables ----------

    String shortcutTarget(String slot) {
        return p.getString("sc_" + slot, "");
    }

    void setShortcutTarget(String slot, String target) {
        p.edit().putString("sc_" + slot, target == null ? "" : target.trim()).apply();
    }

    boolean shortcutCustom(String slot) {
        return p.getBoolean("sc_custom_" + slot, false);
    }

    void setShortcutCustom(String slot, boolean custom) {
        p.edit().putBoolean("sc_custom_" + slot, custom).apply();
    }

    /** Vuelve un acceso a su app predeterminada. */
    void resetShortcut(Context c, String slot) {
        p.edit().remove("sc_" + slot).remove("sc_custom_" + slot).putBoolean("sc_init_v1", false).apply();
        ensureDefaultShortcuts(c);
    }

    void ensureDefaultShortcuts(Context c) {
        // La musica local pasa a abrirse con el reproductor propio salvo que el usuario haya elegido otra app.
        if (!shortcutCustom(SHORTCUT_LOCAL)) setShortcutTarget(SHORTCUT_LOCAL, TARGET_PLAYER);
        // La navegacion usa el mapa propio salvo que el usuario elija Waze, Maps u otra app.
        if (!shortcutCustom(SHORTCUT_NAV)) setShortcutTarget(SHORTCUT_NAV, TARGET_MAP);
        // Bluetooth y radio usan las pantallas propias; ambas ofrecen volver a la app de fabrica.
        if (!shortcutCustom(SHORTCUT_BT)) setShortcutTarget(SHORTCUT_BT, TARGET_BT);
        if (p.getBoolean("sc_init_v1", false)) {
            useOwnRadio();
            return;
        }
        PackageManager pm = c.getPackageManager();
        String selfPkg = c.getPackageName();
        assignIfEmpty(selfPkg, pm, SHORTCUT_PHONE,
                new String[]{"com.jancar.bluetooth", "com.syu.bt", "com.xyauto.bt", "com.android.dialer", "com.google.android.dialer"},
                new String[]{"bluetooth", "phone", "teléfono", "dialer", "llamar"});
        assignIfEmpty(selfPkg, pm, SHORTCUT_EQ,
                new String[]{"com.jancar.audiosettings", "com.jancar.eq", "com.syu.eq", "com.xyauto.eq", "com.android.musicfx"},
                new String[]{"eq", "dsp", "audio", "sound", "ecualizador"});
        assignIfEmpty(selfPkg, pm, SHORTCUT_RADIO,
                new String[]{"com.jancar.radio", "com.syu.radio", "com.xyauto.radio", "com.ts.radio", "com.nwd.radio"},
                new String[]{"radio", "fm"});
        p.edit().putBoolean("sc_init_v1", true).apply();
        useOwnRadio();
    }

    /** El boton Radio abre la pantalla propia y recuerda cual era la radio de fabrica detectada. */
    private void useOwnRadio() {
        if (shortcutCustom(SHORTCUT_RADIO)) return;
        String current = shortcutTarget(SHORTCUT_RADIO);
        if (TARGET_RADIO.equals(current)) return;
        p.edit().putString("radio_stock", current).apply();
        setShortcutTarget(SHORTCUT_RADIO, TARGET_RADIO);
    }

    /** Buscar en internet la caratula que el telefono no envia (artista y titulo van a iTunes). */
    boolean coversOnline() {
        return p.getBoolean("cover_online", true);
    }

    void setCoversOnline(boolean on) {
        p.edit().putBoolean("cover_online", on).apply();
    }

    String stockRadio() {
        return p.getString("radio_stock", "");
    }

    private void assignIfEmpty(String selfPkg, PackageManager pm, String slot, String[] candidates, String[] keywords) {
        if (!shortcutTarget(slot).isEmpty()) return;
        for (String cand : candidates) {
            String pkg = cand.contains("/") ? cand.substring(0, cand.indexOf('/')) : cand;
            try {
                pm.getPackageInfo(pkg, 0);
                setShortcutTarget(slot, cand);
                return;
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        for (String kw : keywords) {
            for (ResolveInfo ri : apps) {
                String label = (ri.loadLabel(pm) + " " + ri.activityInfo.packageName).toLowerCase(Locale.ROOT);
                if (label.contains(kw) && !ri.activityInfo.packageName.equals(selfPkg)) {
                    setShortcutTarget(slot, ri.activityInfo.packageName);
                    return;
                }
            }
        }
        // Fallback al candidato principal si no se encontro coincidencia
        setShortcutTarget(slot, candidates[0]);
    }

    // ---------- Conductores ----------

    static int getDriverCount(Context ctx) {
        return new LauncherPrefs(ctx).driverCount();
    }

    static void setActiveDriver(Context ctx, int index) {
        new LauncherPrefs(ctx).setActiveDriver(index);
    }

    void setActiveDriver(int index) {
        int clamped = Math.max(0, Math.min(driverCount() - 1, index));
        setDriver(driverName(clamped));
    }

    int driverCount() {
        return Math.max(1, Math.min(MAX_DRIVERS, p.getInt("driver_count", p.contains("driver_2") ? 2 : 1)));
    }

    void setDriverCount(int count) {
        p.edit().putInt("driver_count", Math.max(1, Math.min(MAX_DRIVERS, count))).apply();
    }

    String driverName(int idx) {
        return p.getString("driver_" + (idx + 1), "Conductor " + (idx + 1));
    }

    void setDriverName(int idx, String name) {
        String clean = (name == null || name.trim().isEmpty()) ? "Conductor " + (idx + 1) : name.trim();
        p.edit().putString("driver_" + (idx + 1), clean).apply();
    }

    /** SRC_BT o SRC_LOCAL para cada conductor. */
    String driverSource(int idx) {
        String def = (idx == 1) ? SRC_LOCAL : SRC_BT;
        String v = p.getString("driver_src_" + idx, def);
        return SRC_LOCAL.equals(v) ? SRC_LOCAL : SRC_BT;
    }

    void setDriverSource(int idx, String src) {
        p.edit().putString("driver_src_" + idx, SRC_LOCAL.equals(src) ? SRC_LOCAL : SRC_BT).apply();
    }

    int driverIndexForName(String name) {
        if (name == null || name.trim().isEmpty()) return -1;
        String q = name.trim();
        int n = driverCount();
        for (int i = 0; i < n; i++) {
            if (driverName(i).equalsIgnoreCase(q)) return i;
        }
        return -1;
    }

    int activeDriverIndex() {
        int idx = driverIndexForName(driver());
        return idx >= 0 ? idx : 0;
    }

    /** true cuando el usuario ya escribio su nombre y el de su auto (se pregunta tras el tutorial). */
    boolean setupDone() {
        return p.getBoolean("setup_done", false);
    }

    void setSetupDone() {
        p.edit().putBoolean("setup_done", true).apply();
    }

    /** Nombre guardado por el usuario; vacio si nunca lo escribio. */
    String storedDriverName(int idx) {
        return p.getString("driver_" + (idx + 1), "");
    }

    String storedVehicleName() {
        return p.getString("vehicle_name", "");
    }

    long lastSyncTime() {
        return p.getLong("last_sync_ms", 0L);
    }

    void setLastSyncTime(long ms) {
        p.edit().putLong("last_sync_ms", ms).apply();
    }

    void setOtaInfo(int code, String name, String url, String notes) {
        p.edit()
                .putInt("ota_code", code)
                .putString("ota_name", name)
                .putString("ota_url", url)
                .putString("ota_notes", notes)
                .apply();
    }

    int otaAvailableCode() { return p.getInt("ota_code", 0); }
    String otaAvailableName() { return p.getString("ota_name", ""); }
    String otaApkUrl() { return p.getString("ota_url", ""); }
    String otaNotes() { return p.getString("ota_notes", ""); }
}
