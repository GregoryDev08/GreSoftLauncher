package com.gresoft.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Ajustes y estado propios de la pantalla de inicio nativa (WebHomeActivity). */
final class LauncherPrefs {

    static final String THEME_AUTO = "auto";
    static final String THEME_DAY = "day";
    static final String THEME_NIGHT = "night";

    static final String NAV_WAZE = "waze";
    static final String NAV_MAPS = "maps";
    static final String PKG_WAZE = "com.waze";
    static final String PKG_MAPS = "com.google.android.apps.maps";

    static final float TANK_L = 40f;               // capacidad / tope del tanque
    static final float KM_PER_LITER = 8.5f;        // rendimiento calibrado: 1 litro cada 8.5 km
    static final float LITERS_PER_GALLON = 3.785f;
    static final float DEFAULT_PRICE = 3.12f;      // USD por galon: Gasolina Extra Ecuador (se edita en el modal)
    static final int DEFAULT_ODOMETER = 184530;    // km iniciales la primera vez
    static final int OIL_WARN_KM = 1000;           // avisar cuando falten 1000 km o menos

    static final String DRIVER_GREGORY = "Gregory";
    static final String DRIVER_SILVIA = "Silvia";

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

    /** Conductor activo ("Gregory" o "Silvia"); vacio si aun no se ha elegido. */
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

    /** "M" = Principales, "S" = Sistema y Ajustes; null si el usuario no ha movido esa app. */
    String appFolder(String key) {
        try {
            JSONObject o = new JSONObject(p.getString("app_folders", "{}"));
            return o.has(key) ? o.getString(key) : null;
        } catch (Exception e) {
            return null;
        }
    }

    void setAppFolder(String key, boolean main) {
        try {
            JSONObject o = new JSONObject(p.getString("app_folders", "{}"));
            o.put(key, main ? "M" : "S");
            p.edit().putString("app_folders", o.toString()).apply();
        } catch (Exception ignored) {
            // sin cambio
        }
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

    /** Suma km recorridos del mes: total y por conductor (Gregory / Silvia). */
    void addDistance(float km, String driver) {
        String ym = currentMonthKey();
        SharedPreferences.Editor e = p.edit();
        e.putFloat("ms_" + ym + "_km", p.getFloat("ms_" + ym + "_km", 0f) + km);
        String who = DRIVER_GREGORY.equals(driver) ? "g" : DRIVER_SILVIA.equals(driver) ? "s" : null;
        if (who != null) {
            e.putFloat("ms_" + ym + "_km_" + who, p.getFloat("ms_" + ym + "_km_" + who, 0f) + km);
        }
        e.apply();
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
        return p.getFloat("tank_capacity_l", TANK_L);
    }

    void setTankCapacity(float liters) {
        p.edit().putFloat("tank_capacity_l", liters).apply();
    }

    String driver1() {
        return p.getString("driver_1", DRIVER_GREGORY);
    }

    void setDriver1(String name) {
        p.edit().putString("driver_1", name).apply();
    }

    String driver2() {
        return p.getString("driver_2", DRIVER_SILVIA);
    }

    void setDriver2(String name) {
        p.edit().putString("driver_2", name).apply();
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
