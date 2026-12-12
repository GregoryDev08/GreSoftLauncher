package com.gresoft.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Environment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.List;
import java.util.Locale;

/**
 * Informe del equipo para saber que puede controlar el launcher de la radio y del audio Bluetooth del fabricante.
 * Solo lee informacion publica de apps y sesiones multimedia y la guarda en un archivo de texto local.
 */
final class Diagnostics {

    private static final String[] KEYS = {"radio", "fm", "music", "media", "bluetooth", ".bt", "jancar", "syu",
            "audio", "avrcp"};

    private Diagnostics() { }

    /** Devuelve la ruta del archivo generado. */
    static File write(Context c) throws IOException {
        StringBuilder out = new StringBuilder();
        out.append("GreSoft diagnostico\n")
                .append("Equipo: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT)
                .append(")\nPantalla: ").append(c.getResources().getDisplayMetrics().widthPixels).append('x')
                .append(c.getResources().getDisplayMetrics().heightPixels).append(" densidad ")
                .append(c.getResources().getDisplayMetrics().density).append('\n');

        out.append("\n== Almacenamiento ==\n");
        File[] volumes = new File("/storage").listFiles();
        if (volumes != null) {
            for (File f : volumes) out.append(f.getAbsolutePath()).append('\n');
        }

        for (File dir : c.getExternalFilesDirs(null)) {
            if (dir != null) out.append("volumen ").append(dir.getAbsolutePath()).append('\n');
        }

        out.append("\n== Sesiones multimedia ==\n");
        sessions(c, out);

        out.append("\n== Apps de radio, musica y Bluetooth ==\n");
        PackageManager pm = c.getPackageManager();
        for (PackageInfo pi : pm.getInstalledPackages(0)) {
            String name = pi.packageName.toLowerCase(Locale.ROOT);
            boolean match = false;
            for (String k : KEYS) match |= name.contains(k);
            if (!match) continue;
            out.append('\n').append(pi.packageName).append(" v").append(pi.versionName).append('\n');
            try {
                PackageInfo full = pm.getPackageInfo(pi.packageName,
                        PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS);
                if (full.activities != null) {
                    for (ActivityInfo a : full.activities) if (a.exported) out.append("  actividad ").append(a.name).append('\n');
                }
                if (full.services != null) {
                    for (ServiceInfo s : full.services) if (s.exported) out.append("  servicio ").append(s.name)
                            .append(s.permission == null ? "" : " [permiso " + s.permission + "]").append('\n');
                }
                if (full.receivers != null) {
                    for (ActivityInfo r : full.receivers) if (r.exported) out.append("  receptor ").append(r.name).append('\n');
                }
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                out.append("  (sin detalle: ").append(e.getClass().getSimpleName()).append(")\n");
            }
        }

        File file = new File(Environment.getExternalStorageDirectory(), "GreSoftDiagnostico.txt");
        try {
            save(file, out);
        } catch (IOException e) {
            file = new File(c.getExternalFilesDir(null), "GreSoftDiagnostico.txt");
            save(file, out);
        }
        return file;
    }

    private static void save(File f, CharSequence text) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(f), "UTF-8")) {
            w.append(text);
        }
    }

    private static void sessions(Context c, StringBuilder out) {
        MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
        List<MediaController> list;
        try {
            list = m.getActiveSessions(new ComponentName(c, MediaListener.class));
        } catch (SecurityException e) {
            out.append("Falta el acceso a notificaciones: concédelo en Ajustes y repite el diagnóstico.\n");
            return;
        }
        if (list.isEmpty()) out.append("Ninguna. Reproduce música (por Bluetooth o radio) y repite.\n");
        for (MediaController mc : list) {
            out.append(mc.getPackageName()).append('\n');
            PlaybackState s = mc.getPlaybackState();
            if (s != null) {
                long a = s.getActions();
                out.append("  estado ").append(s.getState()).append(" posicion ").append(s.getPosition())
                        .append(" acciones ").append(a)
                        .append((a & PlaybackState.ACTION_SEEK_TO) != 0 ? " [adelantar]" : "")
                        .append((a & PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM) != 0 ? " [elegir de la cola]" : "")
                        .append((a & PlaybackState.ACTION_PLAY_FROM_MEDIA_ID) != 0 ? " [reproducir por id]" : "")
                        .append('\n');
            }
            MediaMetadata md = mc.getMetadata();
            if (md != null) out.append("  datos ").append(md.keySet()).append('\n');
            List<MediaSession.QueueItem> queue = mc.getQueue();
            out.append("  cola ").append(queue == null ? "no disponible" : queue.size() + " elementos").append('\n');
        }
    }
}
