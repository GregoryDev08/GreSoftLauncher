package com.gresoft.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.osmdroid.util.GeoPoint;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Destino y ruta activos, compartidos por la pantalla de mapa y los minimapas, y lugares guardados.
 * La busqueda usa Nominatim (OpenStreetMap) y las rutas el servidor publico de OSRM; ambos necesitan internet.
 * Sin conexion se conserva la ultima ruta calculada y, si no la hay, se indica distancia y rumbo en linea recta.
 */
final class NavState {

    static final class Place {
        final String name;
        final double lat, lon;

        Place(String name, double lat, double lon) {
            this.name = name;
            this.lat = lat;
            this.lon = lon;
        }

        GeoPoint point() {
            return new GeoPoint(lat, lon);
        }
    }

    private static final class Step {
        final String text;
        final int index; // punto de la ruta donde ocurre la maniobra

        Step(String text, int index) {
            this.text = text;
            this.index = index;
        }
    }

    interface Listener {
        void onNavChanged();
    }

    interface Results {
        void onResults(List<Place> places, String error);
    }

    private static final String SEARCH_URL = "https://nominatim.openstreetmap.org/search";
    private static final String ROUTE_URL = "https://router.project-osrm.org/route/v1/driving/";
    private static final String TAG = "NavState";

    private static NavState instance;

    static NavState get(Context c) {
        if (instance == null) instance = new NavState(c.getApplicationContext());
        return instance;
    }

    private final SharedPreferences p;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private final List<GeoPoint> route = new ArrayList<>();
    private final List<Step> steps = new ArrayList<>();
    private Place destination;
    private double routeSeconds, routeMeters;
    private double remainingMeters = -1;
    private String instruction = "";
    private String status = "";
    private Location last;
    private long lastRouteRequest;
    private int requestId;
    private boolean routing;

    private NavState(Context c) {
        p = c.getSharedPreferences("nav", Context.MODE_PRIVATE);
        restore();
    }

    void addListener(Listener l) {
        listeners.add(l);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void changed() {
        for (Listener l : new ArrayList<>(listeners)) l.onNavChanged();
    }

    Place destination() {
        return destination;
    }

    List<GeoPoint> route() {
        return route;
    }

    String instruction() {
        return instruction;
    }

    /** "3,2 km · 7 min" hasta el destino; vacio sin destino. */
    String summary() {
        if (destination == null) return "";
        if (routing) return "Calculando ruta…";
        if (route.isEmpty()) {
            if (last == null) return status;
            float[] d = new float[2];
            Location.distanceBetween(last.getLatitude(), last.getLongitude(), destination.lat, destination.lon, d);
            return distance(d[0]) + " en línea recta" + (status.isEmpty() ? "" : " · " + status);
        }
        double meters = remainingMeters >= 0 ? remainingMeters : routeMeters;
        double seconds = routeMeters > 0 ? routeSeconds * meters / routeMeters : 0;
        long min = Math.max(1, Math.round(seconds / 60));
        return distance(meters) + " · " + (min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min");
    }

    static String distance(double meters) {
        if (meters < 950) return (Math.round(meters / 10) * 10) + " m";
        return String.format(new Locale("es"), "%.1f km", meters / 1000);
    }

    // ---------- Destino y ruta ----------

    void navigateTo(Place place) {
        destination = place;
        route.clear();
        steps.clear();
        instruction = "";
        status = "";
        remainingMeters = -1;
        addRecent(place);
        save();
        requestRoute();
        changed();
    }

    void stop() {
        destination = null;
        requestId++;
        routing = false;
        route.clear();
        steps.clear();
        instruction = "";
        status = "";
        remainingMeters = -1;
        save();
        changed();
    }

    /** Posicion nueva del GPS: avanza las indicaciones y recalcula si el auto se sale de la ruta. */
    void onLocation(Location l) {
        if (l == null) return;
        boolean first = last == null;
        last = new Location(l);
        if (destination == null) return;
        float[] d = new float[2];
        Location.distanceBetween(l.getLatitude(), l.getLongitude(), destination.lat, destination.lon, d);
        if (d[0] < 35) {
            String name = destination.name;
            stop();
            int comma = name.indexOf(',');
            final String arrived = "Llegaste a " + (comma > 0 ? name.substring(0, comma) : name);
            instruction = arrived;
            changed();
            main.postDelayed(() -> {
                if (instruction.equals(arrived)) {
                    instruction = "";
                    changed();
                }
            }, 15_000L);
            return;
        }
        if (route.size() < 2) {
            if (first || SystemClock.elapsedRealtime() - lastRouteRequest > 30_000L) requestRoute();
            changed();
            return;
        }
        int nearest = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < route.size() - 1; i++) {
            double m = segmentMeters(l.getLatitude(), l.getLongitude(), route.get(i), route.get(i + 1));
            if (m < best) {
                best = m;
                nearest = i;
            }
        }
        if (best > 70 && SystemClock.elapsedRealtime() - lastRouteRequest > 20_000L) requestRoute();
        double meters = meters(l.getLatitude(), l.getLongitude(), route.get(nearest + 1));
        for (int i = nearest + 1; i < route.size() - 1; i++) {
            meters += meters(route.get(i).getLatitude(), route.get(i).getLongitude(), route.get(i + 1));
        }
        remainingMeters = meters;
        instruction = "";
        for (Step s : steps) {
            if (s.index > nearest) {
                double to = meters(l.getLatitude(), l.getLongitude(), route.get(nearest + 1));
                for (int i = nearest + 1; i < Math.min(s.index, route.size() - 1); i++) {
                    to += meters(route.get(i).getLatitude(), route.get(i).getLongitude(), route.get(i + 1));
                }
                instruction = "En " + distance(to) + ": " + s.text;
                break;
            }
        }
        changed();
    }

    private static double meters(double lat, double lon, GeoPoint b) {
        float[] d = new float[1];
        Location.distanceBetween(lat, lon, b.getLatitude(), b.getLongitude(), d);
        return d[0];
    }

    /** Distancia (m) de un punto al tramo a-b, con aproximacion plana valida a escala de calles. */
    private static double segmentMeters(double lat, double lon, GeoPoint a, GeoPoint b) {
        double kx = 111320 * Math.cos(Math.toRadians(lat));
        double ax = (a.getLongitude() - lon) * kx, ay = (a.getLatitude() - lat) * 110540;
        double bx = (b.getLongitude() - lon) * kx, by = (b.getLatitude() - lat) * 110540;
        double dx = bx - ax, dy = by - ay;
        double len = dx * dx + dy * dy;
        double t = len == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len));
        return Math.hypot(ax + t * dx, ay + t * dy);
    }

    private void requestRoute() {
        final Place to = destination;
        if (to == null || routing) return;
        if (last == null) {
            status = "esperando señal GPS";
            return;
        }
        lastRouteRequest = SystemClock.elapsedRealtime();
        routing = true;
        final int id = ++requestId;
        final String url = ROUTE_URL + last.getLongitude() + "," + last.getLatitude() + ";" + to.lon + "," + to.lat
                + "?overview=full&geometries=geojson&steps=true";
        new Thread(() -> {
            final List<GeoPoint> points = new ArrayList<>();
            final List<Step> found = new ArrayList<>();
            double seconds = 0, meters = 0;
            String error = "";
            try {
                JSONObject r = new JSONObject(download(url)).getJSONArray("routes").getJSONObject(0);
                seconds = r.getDouble("duration");
                meters = r.getDouble("distance");
                JSONArray legs = r.getJSONArray("legs");
                for (int i = 0; i < legs.length(); i++) {
                    JSONArray st = legs.getJSONObject(i).getJSONArray("steps");
                    for (int k = 0; k < st.length(); k++) {
                        JSONObject step = st.getJSONObject(k);
                        if (k > 0) found.add(new Step(describe(step), Math.max(0, points.size() - 1)));
                        JSONArray c = step.getJSONObject("geometry").getJSONArray("coordinates");
                        for (int n = points.isEmpty() ? 0 : 1; n < c.length(); n++) {
                            JSONArray xy = c.getJSONArray(n);
                            points.add(new GeoPoint(xy.getDouble(1), xy.getDouble(0)));
                        }
                    }
                }
            } catch (IOException e) {
                error = "sin internet";
            } catch (JSONException e) {
                Log.w(TAG, "respuesta de ruta no valida", e);
                error = "no se encontró ruta";
            }
            final double s = seconds, m = meters;
            final String err = error;
            main.post(() -> {
                if (id != requestId) return;
                routing = false;
                status = err;
                if (err.isEmpty() && points.size() > 1) {
                    route.clear();
                    route.addAll(points);
                    steps.clear();
                    steps.addAll(found);
                    routeSeconds = s;
                    routeMeters = m;
                    remainingMeters = -1;
                    save();
                }
                changed();
            });
        }, "route").start();
        changed();
    }

    private static String describe(JSONObject step) throws JSONException {
        JSONObject m = step.getJSONObject("maneuver");
        String type = m.optString("type");
        String mod = m.optString("modifier");
        String street = step.optString("name");
        String side = mod.contains("left") ? "a la izquierda" : mod.contains("right") ? "a la derecha" : "";
        String text;
        if (type.equals("arrive")) return "llegas a tu destino";
        if (type.startsWith("roundabout") || type.equals("rotary")) {
            int exit = m.optInt("exit", 0);
            text = exit > 0 ? "en la rotonda toma la salida " + exit : "entra a la rotonda";
        } else if (mod.equals("uturn")) {
            text = "da la vuelta en U";
        } else if (side.isEmpty()) {
            text = "sigue recto";
        } else if (mod.startsWith("slight") || type.equals("fork") || type.equals("merge")) {
            text = "mantente " + side;
        } else {
            text = (mod.startsWith("sharp") ? "gira cerrado " : "gira ") + side;
        }
        return street.isEmpty() ? text : text + " en " + street;
    }

    // ---------- Busqueda ----------

    void search(final String query, final Location near, final Results out) {
        new Thread(() -> {
            final List<Place> places = new ArrayList<>();
            String error = null;
            try {
                String url = SEARCH_URL + "?format=json&limit=12&accept-language=es&q="
                        + URLEncoder.encode(query, "UTF-8");
                if (near != null) { // prioriza resultados cercanos (area aproximada de ~50 km)
                    double lat = Math.round(near.getLatitude() * 10) / 10.0;
                    double lon = Math.round(near.getLongitude() * 10) / 10.0;
                    url += "&viewbox=" + (lon - 0.5) + "," + (lat + 0.5) + "," + (lon + 0.5) + "," + (lat - 0.5);
                }
                JSONArray a = new JSONArray(download(url));
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    String name = o.getString("display_name");
                    // OpenStreetMap puede repetir el nombre (ciudad y canton): vale el primero, el mas relevante
                    boolean repeated = false;
                    for (Place pl : places) repeated |= pl.name.equalsIgnoreCase(name);
                    if (!repeated) places.add(new Place(name, o.getDouble("lat"), o.getDouble("lon")));
                }
            } catch (IOException e) {
                error = "Sin internet: usa un lugar guardado o mantén pulsado el mapa.";
            } catch (JSONException e) {
                error = "No se pudo leer la respuesta de la búsqueda.";
            }
            final String err = error;
            main.post(() -> out.onResults(places, err));
        }, "search").start();
    }

    private static String download(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", "com.gresoft.carlauncher");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    // ---------- Lugares guardados y recientes ----------

    List<Place> saved() {
        return read("saved");
    }

    List<Place> recent() {
        return read("recent");
    }

    void addSaved(Place place) {
        List<Place> l = saved();
        remove(l, place.name);
        l.add(0, place);
        write("saved", l);
        changed();
    }

    void removeSaved(String name) {
        List<Place> l = saved();
        remove(l, name);
        write("saved", l);
        changed();
    }

    private void addRecent(Place place) {
        List<Place> l = recent();
        remove(l, place.name);
        l.add(0, place);
        while (l.size() > 15) l.remove(l.size() - 1);
        write("recent", l);
    }

    private static void remove(List<Place> l, String name) {
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).name.equalsIgnoreCase(name)) l.remove(i);
        }
    }

    private List<Place> read(String key) {
        List<Place> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p.getString(key, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(place(a.getJSONObject(i)));
        } catch (JSONException e) {
            Log.w(TAG, "lista de lugares dañada: " + key, e);
        }
        return out;
    }

    private void write(String key, List<Place> places) {
        JSONArray a = new JSONArray();
        for (Place pl : places) a.put(json(pl));
        p.edit().putString(key, a.toString()).apply();
    }

    private static Place place(JSONObject o) throws JSONException {
        return new Place(o.getString("n"), o.getDouble("a"), o.getDouble("o"));
    }

    private static JSONObject json(Place pl) {
        JSONObject o = new JSONObject();
        try {
            o.put("n", pl.name).put("a", pl.lat).put("o", pl.lon);
        } catch (JSONException e) {
            Log.w(TAG, "lugar no valido", e);
        }
        return o;
    }

    private void save() {
        if (destination == null) {
            p.edit().remove("dest").remove("route").apply();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (GeoPoint g : route) sb.append(g.getLatitude()).append(',').append(g.getLongitude()).append(';');
        p.edit().putString("dest", json(destination).toString()).putString("route", sb.toString())
                .putFloat("route_m", (float) routeMeters).putFloat("route_s", (float) routeSeconds).apply();
    }

    private void restore() {
        try {
            String d = p.getString("dest", "");
            if (d.isEmpty()) return;
            destination = place(new JSONObject(d));
            for (String pair : p.getString("route", "").split(";")) {
                int comma = pair.indexOf(',');
                if (comma > 0) {
                    route.add(new GeoPoint(Double.parseDouble(pair.substring(0, comma)),
                            Double.parseDouble(pair.substring(comma + 1))));
                }
            }
            routeMeters = p.getFloat("route_m", 0);
            routeSeconds = p.getFloat("route_s", 0);
        } catch (JSONException | NumberFormatException e) {
            Log.w(TAG, "ruta guardada no valida", e);
            destination = null;
        }
    }
}
