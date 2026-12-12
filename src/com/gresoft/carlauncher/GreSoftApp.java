package com.gresoft.carlauncher;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/** Sabe si alguna pantalla del launcher esta a la vista para mostrar u ocultar el reproductor flotante. */
public class GreSoftApp extends Application implements Application.ActivityLifecycleCallbacks {

    private static int visible;

    static boolean launcherVisible() {
        return visible > 0;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = () -> FloatingPlayer.update(this);

    @Override
    public void onCreate() {
        super.onCreate();
        if (!isMainProcess()) return; // el proceso de voz (:tts) no dibuja nada
        installCrashLog();
        registerActivityLifecycleCallbacks(this);
        handler.postDelayed(update, 4000);
    }

    /**
     * Guarda los cierres inesperados en fallos.txt (carpeta de la app en el almacenamiento, hasta 64 KB) para poder
     * diagnosticar radios que no tenemos. Despues deja que Android siga con su manejo normal.
     */
    private void installCrashLog() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                java.io.File dir = getExternalFilesDir(null);
                if (dir == null) dir = getFilesDir();
                java.io.File f = new java.io.File(dir, "fallos.txt");
                if (f.length() > 64 * 1024) //noinspection ResultOfMethodCallIgnored
                    f.delete();
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                try (java.io.FileWriter w = new java.io.FileWriter(f, true)) {
                    w.write("== " + new java.util.Date() + " · " + android.os.Build.MANUFACTURER + " "
                            + android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE
                            + " · hilo " + t.getName() + "\n" + sw + "\n");
                }
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    private boolean isMainProcess() {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/self/cmdline"))) {
            String name = r.readLine();
            if (name == null) return true;
            name = name.trim();
            int z = name.indexOf('\0');
            if (z >= 0) name = name.substring(0, z);
            return name.equals(getPackageName());
        } catch (java.io.IOException e) {
            return true;
        }
    }

    /** Se espera un instante para no parpadear al pasar de una pantalla propia a otra. */
    private void schedule() {
        handler.removeCallbacks(update);
        handler.postDelayed(update, 400);
    }

    @Override
    public void onActivityStarted(Activity a) {
        visible++;
        schedule();
    }

    @Override
    public void onActivityStopped(Activity a) {
        visible = Math.max(0, visible - 1);
        schedule();
    }

    @Override public void onActivityCreated(Activity a, Bundle b) { }
    @Override public void onActivityResumed(Activity a) { }
    @Override public void onActivityPaused(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) { }
}
