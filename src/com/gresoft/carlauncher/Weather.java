package com.gresoft.carlauncher;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Clima y ubicacion 100% resilientes sin internet:
 * - Nunca usa geolocalizacion por IP (evita mostrar "Quito" por la IP del operador).
 * - Usa GPS + base offline de cantones del Ecuador (Latacunga por defecto).
 * - Descarga 7 dias completos de pronostico horario/diario para funcionar offline toda la semana.
 */
public class Weather {

    public interface Listener {
        void onWeather(Weather w);
    }

    private static final String TAG = "Weather";
    private static final double DEFAULT_LAT = -0.9346;   // Latacunga
    private static final double DEFAULT_LON = -78.6156;
    private static final String DEFAULT_CITY = "Latacunga";
    private static final long SYNC_INTERVAL_MS = 12L * 60 * 60 * 1000; // refresca cada 12 h si hay Wi-Fi

    private static final class Place {
        final String name;
        final double lat, lon;
        Place(String name, double lat, double lon) {
            this.name = name;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private static final Place[] ECUADOR_PLACES = {
            new Place("Latacunga", -0.9346, -78.6156),
            new Place("Salcedo", -1.0455, -78.5906),
            new Place("Pujilí", -0.9575, -78.6964),
            new Place("Saquisilí", -0.8399, -78.6670),
            new Place("Sigchos", -0.7019, -78.8886),
            new Place("La Maná", -0.9408, -79.2250),
            new Place("Ambato", -1.2491, -78.6167),
            new Place("Baños", -1.3964, -78.4247),
            new Place("Pelileo", -1.3306, -78.5434),
            new Place("Píllaro", -1.1744, -78.5467),
            new Place("Quero", -1.3792, -78.6075),
            new Place("Riobamba", -1.6635, -78.6546),
            new Place("Guano", -1.6083, -78.6311),
            new Place("Machachi", -0.5101, -78.5671),
            new Place("Sangolquí", -0.3341, -78.4522),
            new Place("Quito", -0.1807, -78.4678),
            new Place("Cayambe", 0.0408, -78.1452),
            new Place("Otavalo", 0.2346, -78.2625),
            new Place("Ibarra", 0.3517, -78.1223),
            new Place("Tulcán", 0.8119, -77.7173),
            new Place("Santo Domingo", -0.2530, -79.1754),
            new Place("Quevedo", -1.0286, -79.4635),
            new Place("Babahoyo", -1.8022, -79.5344),
            new Place("Guayaquil", -2.1894, -79.8891),
            new Place("Durán", -2.1709, -79.8310),
            new Place("Milagro", -2.1340, -79.5942),
            new Place("Cuenca", -2.9001, -79.0059),
            new Place("Azogues", -2.7397, -78.8486),
            new Place("Loja", -3.9931, -79.2042),
            new Place("Machala", -3.2581, -79.9554),
            new Place("Portoviejo", -1.0546, -80.4544),
            new Place("Manta", -0.9677, -80.7089),
            new Place("Esmeraldas", 0.9682, -79.6517),
            new Place("Tena", -0.9938, -77.8129),
            new Place("Puyo", -1.4837, -78.0026),
            new Place("Macas", -2.3087, -78.1114)
    };

    public final int temp, feelsLike, max, min, humidity, wind, code;
    public final boolean isDay;
    public final String city;

    /** Pronostico de las proximas horas (hasta 5): hora "HH:00", temperatura, codigo y si es de dia. */
    public final String[] fcHour = new String[5];
    public final int[] fcTemp = new int[5];
    public final int[] fcCode = new int[5];
    public final boolean[] fcDay = new boolean[5];
    public final int fcCount;

    private Weather(JSONObject j) {
        temp = j.optInt("temp");
        feelsLike = j.optInt("feels");
        max = j.optInt("max");
        min = j.optInt("min");
        humidity = j.optInt("hum");
        wind = j.optInt("wind");
        code = j.optInt("code");
        isDay = j.optBoolean("day", true);
        city = j.optString("city", DEFAULT_CITY);
        JSONArray fc = j.optJSONArray("fc");
        int n = 0;
        if (fc != null) {
            for (int i = 0; i < fc.length() && n < 5; i++) {
                JSONObject o = fc.optJSONObject(i);
                if (o == null) continue;
                fcHour[n] = o.optString("h", "");
                fcTemp[n] = o.optInt("t");
                fcCode[n] = o.optInt("c");
                fcDay[n] = o.optBoolean("d", true);
                n++;
            }
        }
        fcCount = n;
    }

    public String description() {
        if (code == 0) return isDay ? "Despejado" : "Noche despejada";
        if (code == 1) return "Mayormente despejado";
        if (code == 2) return "Parcialmente nublado";
        if (code == 3) return "Nublado";
        if (code == 45 || code == 48) return "Niebla";
        if (code >= 51 && code <= 57) return "Llovizna";
        if (code >= 61 && code <= 67) return "Lluvia";
        if (code >= 71 && code <= 77) return "Nieve";
        if (code >= 80 && code <= 82) return "Chubascos";
        if (code == 85 || code == 86) return "Nevadas";
        if (code >= 95) return "Tormenta";
        return "—";
    }

    public int iconVector() {
        return iconVectorFor(code, isDay);
    }

    public int forecastIcon(int i) {
        return iconVectorFor(fcCode[i], fcDay[i]);
    }

    public static int iconVectorFor(int code, boolean isDay) {
        if (code <= 1) return isDay ? R.drawable.wx_sunny : R.drawable.wx_clear_night;
        if (code == 2) return isDay ? R.drawable.wx_partly_cloudy : R.drawable.wx_cloudy;
        if (code == 3 || code == 45 || code == 48) return R.drawable.wx_cloudy;
        if (code >= 95) return R.drawable.wx_storm;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return R.drawable.wx_rain;
        return R.drawable.wx_cloudy;
    }

    /** Guarda la ultima coordenada GPS real para no depender nunca de la IP. */
    public static void saveLocation(Context ctx, double lat, double lon) {
        if (lat == 0.0 && lon == 0.0) return;
        Context c = ctx.getApplicationContext();
        String city = offlineEcuadorCity(lat, lon);
        SharedPreferences.Editor ed = prefs(c).edit()
                .putFloat("last_lat", (float) lat)
                .putFloat("last_lon", (float) lon);
        if (!city.isEmpty()) ed.putString("last_city", city);
        ed.apply();
    }

    /** Indica si hace falta sincronizar el pronostico semanal (sin cache, mas de 12h, o cambio de ciudad > 15 km). */
    public static boolean needsSync(Context ctx) {
        Context c = ctx.getApplicationContext();
        SharedPreferences p = prefs(c);
        if (!p.contains("weekly_json") && !p.contains("json")) return true;
        long fetchedAt = p.getLong("fetched_at", 0L);
        if (System.currentTimeMillis() - fetchedAt > SYNC_INTERVAL_MS) return true;
        double[] ll = bestCoords(c);
        double fLat = p.getFloat("fetched_lat", (float) ll[0]);
        double fLon = p.getFloat("fetched_lon", (float) ll[1]);
        return distanceKm(ll[0], ll[1], fLat, fLon) > 15.0;
    }

    /**
     * Reconstruye el clima actual y las proximas 5 horas desde el paquete semanal de 7 dias
     * guardado en memoria local, avanzando con el reloj del sistema sin necesitar internet.
     */
    public static Weather cached(Context ctx) {
        Context c = ctx.getApplicationContext();
        SharedPreferences p = prefs(c);
        double[] ll = bestCoords(c);
        String resolvedCity = resolveCity(c, ll[0], ll[1]);

        String weeklyStr = p.getString("weekly_json", null);
        if (weeklyStr != null) {
            try {
                Weather w = buildFromWeekly(new JSONObject(weeklyStr), resolvedCity);
                if (w != null) return w;
            } catch (Exception ignored) { }
        }
        try {
            String s = p.getString("json", null);
            if (s == null) return null;
            JSONObject j = new JSONObject(s);
            if (!resolvedCity.isEmpty()) j.put("city", resolvedCity);
            return new Weather(j);
        } catch (Exception e) {
            return null;
        }
    }

    public static void fetch(Context ctx, Listener l) {
        Context c = ctx.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                double[] ll = bestCoords(c);
                double lat = ll[0];
                double lon = ll[1];
                String city = resolveCity(c, lat, lon);

                String raw = get(String.format(Locale.US,
                        "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,"
                        + "weather_code,wind_speed_10m,is_day"
                        + "&daily=temperature_2m_max,temperature_2m_min,weather_code"
                        + "&hourly=temperature_2m,apparent_temperature,relative_humidity_2m,"
                        + "weather_code,wind_speed_10m,is_day&forecast_days=7&timezone=auto",
                        lat, lon));
                JSONObject r = new JSONObject(raw);
                r.put("resolved_city", city);

                Weather w = buildFromWeekly(r, city);
                if (w == null) return;

                prefs(c).edit()
                        .putString("weekly_json", r.toString())
                        .putLong("fetched_at", System.currentTimeMillis())
                        .putFloat("fetched_lat", (float) lat)
                        .putFloat("fetched_lon", (float) lon)
                        .putString("last_city", city)
                        .apply();
                Log.i(TAG, "Pronostico semanal (7 dias) descargado para " + city);
                main.post(() -> l.onWeather(w));
            } catch (Exception e) {
                // Sin internet: seguimos usando el paquete semanal offline.
                Weather off = cached(c);
                if (off != null) main.post(() -> l.onWeather(off));
            }
        }).start();
    }

    private static Weather buildFromWeekly(JSONObject r, String city) throws Exception {
        JSONObject hourly = r.getJSONObject("hourly");
        JSONArray times = hourly.getJSONArray("time");
        JSONArray temps = hourly.getJSONArray("temperature_2m");
        JSONArray feels = hourly.optJSONArray("apparent_temperature");
        JSONArray hums = hourly.optJSONArray("relative_humidity_2m");
        JSONArray codes = hourly.getJSONArray("weather_code");
        JSONArray winds = hourly.optJSONArray("wind_speed_10m");
        JSONArray isDays = hourly.optJSONArray("is_day");

        Calendar nowCal = Calendar.getInstance();
        String nowHourKey = new SimpleDateFormat("yyyy-MM-dd'T'HH':00'", Locale.US).format(nowCal.getTime());
        String todayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(nowCal.getTime());
        int nowHour = nowCal.get(Calendar.HOUR_OF_DAY);

        int idx = -1;
        for (int i = 0; i < times.length(); i++) {
            String t = times.getString(i);
            if (t.compareTo(nowHourKey) >= 0) {
                idx = i;
                break;
            }
        }
        // Si el paquete de 7 dias ya expiro por completo, usar la ultima hora disponible
        if (idx < 0 && times.length() > 0) idx = times.length() - 1;
        if (idx < 0) return null;

        JSONObject j = new JSONObject();
        j.put("city", city.isEmpty() ? r.optString("resolved_city", DEFAULT_CITY) : city);

        // Si el JSON fue descargado hace menos de 90 min, usar el dato "current" exacto; si no, el horario de la semana
        JSONObject cur = r.optJSONObject("current");
        boolean useCurrent = cur != null && nowHourKey.equals(cur.optString("time", "").substring(0, Math.min(13, cur.optString("time", "").length())) + ":00");
        if (useCurrent) {
            j.put("temp", Math.round(cur.getDouble("temperature_2m")));
            j.put("feels", Math.round(cur.getDouble("apparent_temperature")));
            j.put("hum", cur.getInt("relative_humidity_2m"));
            j.put("wind", Math.round(cur.getDouble("wind_speed_10m")));
            j.put("code", cur.getInt("weather_code"));
            j.put("day", cur.getInt("is_day") == 1);
        } else {
            j.put("temp", Math.round(temps.getDouble(idx)));
            j.put("feels", feels != null ? Math.round(feels.getDouble(idx)) : Math.round(temps.getDouble(idx)));
            j.put("hum", hums != null ? hums.getInt(idx) : 70);
            j.put("wind", winds != null ? Math.round(winds.getDouble(idx)) : 10);
            j.put("code", codes.getInt(idx));
            boolean dayFlag = isDays != null ? isDays.getInt(idx) == 1 : (nowHour >= 6 && nowHour < 18);
            j.put("day", dayFlag);
        }

        // Max y min del dia actual dentro de daily
        JSONObject daily = r.optJSONObject("daily");
        int dIdx = 0;
        if (daily != null) {
            JSONArray dTimes = daily.optJSONArray("time");
            if (dTimes != null) {
                for (int i = 0; i < dTimes.length(); i++) {
                    if (todayKey.equals(dTimes.getString(i))) {
                        dIdx = i;
                        break;
                    }
                }
            }
            JSONArray dMax = daily.optJSONArray("temperature_2m_max");
            JSONArray dMin = daily.optJSONArray("temperature_2m_min");
            if (dMax != null && dIdx < dMax.length()) j.put("max", Math.round(dMax.getDouble(dIdx)));
            if (dMin != null && dIdx < dMin.length()) j.put("min", Math.round(dMin.getDouble(dIdx)));
        }

        // Proximas 5 horas desde la hora actual + 1
        JSONArray fc = new JSONArray();
        for (int i = idx + 1; i < times.length() && fc.length() < 5; i++) {
            String t = times.getString(i);
            int hour = Integer.parseInt(t.substring(11, 13));
            boolean dFlag = isDays != null ? isDays.getInt(i) == 1 : (hour >= 6 && hour < 18);
            JSONObject o = new JSONObject();
            o.put("h", t.substring(11, 16));
            o.put("t", Math.round(temps.getDouble(i)));
            o.put("c", codes.getInt(i));
            o.put("d", dFlag);
            fc.put(o);
        }
        j.put("fc", fc);
        return new Weather(j);
    }

    private static double[] bestCoords(Context c) {
        Location loc = lastLocation(c);
        if (loc != null) {
            saveLocation(c, loc.getLatitude(), loc.getLongitude());
            return new double[]{loc.getLatitude(), loc.getLongitude()};
        }
        SharedPreferences p = prefs(c);
        if (p.contains("last_lat") && p.contains("last_lon")) {
            return new double[]{p.getFloat("last_lat", (float) DEFAULT_LAT), p.getFloat("last_lon", (float) DEFAULT_LON)};
        }
        return new double[]{DEFAULT_LAT, DEFAULT_LON};
    }

    private static Location lastLocation(Context c) {
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        for (String p : lm.getAllProviders()) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException ignored) { }
        }
        return best;
    }

    private static String resolveCity(Context c, double lat, double lon) {
        String offline = offlineEcuadorCity(lat, lon);
        if (!offline.isEmpty()) return offline;
        try {
            if (Geocoder.isPresent()) {
                List<Address> a = new Geocoder(c, Locale.getDefault()).getFromLocation(lat, lon, 1);
                if (a != null && !a.isEmpty()) {
                    Address ad = a.get(0);
                    if (ad.getLocality() != null) return ad.getLocality();
                    if (ad.getSubAdminArea() != null) return ad.getSubAdminArea();
                    if (ad.getAdminArea() != null) return ad.getAdminArea();
                }
            }
        } catch (Exception ignored) { }
        return prefs(c).getString("last_city", DEFAULT_CITY);
    }

    private static String offlineEcuadorCity(double lat, double lon) {
        Place nearest = null;
        double bestKm = 25.0;
        for (Place pl : ECUADOR_PLACES) {
            double d = distanceKm(lat, lon, pl.lat, pl.lon);
            if (d < bestKm) {
                bestKm = d;
                nearest = pl;
            }
        }
        return nearest != null ? nearest.name : "";
    }

    private static double distanceKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static String get(String url) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(10000);
        con.setReadTimeout(10000);
        con.setRequestProperty("User-Agent", "CarLauncher");
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            con.disconnect();
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }
}
