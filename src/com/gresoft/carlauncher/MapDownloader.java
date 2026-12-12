package com.gresoft.carlauncher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Descarga el mapa vectorial de Ecuador (Mapsforge, OpenStreetMap) para usarlo sin internet. MiniMap lo detecta
 * solo en {@code <carpeta de la app>/ecuador.map}. La descarga se puede reanudar si se corta (Range).
 */
final class MapDownloader {

    static final String URL_ECUADOR = "https://download.mapsforge.org/maps/v5/south-america/ecuador.map";

    interface Listener {
        /** done/total en bytes (total puede ser -1); msg no vacio = estado o error. */
        void onProgress(long done, long total, String msg, boolean finished);
    }

    private static MapDownloader instance;

    static synchronized MapDownloader get(Context c) {
        if (instance == null) instance = new MapDownloader(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running, cancel;
    private volatile Listener listener;
    private long done, total = -1;
    private String msg = "";

    private MapDownloader(Context c) {
        ctx = c;
    }

    File target() {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        return new File(dir, "ecuador.map");
    }

    boolean installed() {
        File f = target();
        return f.isFile() && f.length() > 50_000_000L;
    }

    boolean running() {
        return running;
    }

    void setListener(Listener l) {
        listener = l;
        if (l != null) l.onProgress(done, total, msg, false);
    }

    void cancel() {
        cancel = true;
    }

    void start() {
        if (running) return;
        running = true;
        cancel = false;
        new Thread(this::run, "MapDownload").start();
    }

    private void post(boolean finished) {
        final Listener l = listener;
        final long d = done, t = total;
        final String m = msg;
        if (l != null) main.post(() -> l.onProgress(d, t, m, finished));
    }

    private static long parseLen(String h) {
        try {
            return h == null ? -1 : Long.parseLong(h.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void run() {
        File part = new File(target().getPath() + ".part");
        try {
            long have = part.isFile() ? part.length() : 0;
            HttpURLConnection c = (HttpURLConnection) new URL(URL_ECUADOR).openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            boolean resumed = code == 206;
            if (code != 200 && !resumed) throw new IOException("el servidor respondio " + code);
            long len = c.getContentLength() > 0 ? c.getContentLength() : parseLen(c.getHeaderField("Content-Length"));
            total = len > 0 ? len + (resumed ? have : 0) : -1;
            done = resumed ? have : 0;
            msg = "";
            byte[] buf = new byte[64 * 1024];
            long lastPost = 0;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(part, resumed)) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (cancel) throw new IOException("cancelada");
                    out.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - lastPost > 500) {
                        lastPost = now;
                        post(false);
                    }
                }
            }
            if (total > 0 && done < total) throw new IOException("descarga incompleta");
            File dest = target();
            //noinspection ResultOfMethodCallIgnored
            dest.delete();
            if (!part.renameTo(dest)) throw new IOException("no se pudo guardar el mapa");
            msg = "Mapa listo";
            running = false;
            post(true);
        } catch (IOException e) {
            Log.w("MapDownloader", "descarga", e);
            msg = "Se cortó (" + e.getMessage() + "). Toca de nuevo para continuar";
            running = false;
            post(true);
        }
    }
}
