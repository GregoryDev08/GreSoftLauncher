package com.gresoft.carlauncher;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/**
 * Datos de la navegacion de Waze o Google Maps, tomados de su notificacion permanente (la misma que muestran
 * mientras guian). Asi el launcher puede enseñar la proxima maniobra y el tiempo restante sin tener un mapa propio.
 */
final class NavFeed {

    /** Lo que dice la notificacion de la app de navegacion. */
    static final class Info {
        final String pkg, title, text, sub;

        Info(String pkg, String title, String text, String sub) {
            this.pkg = pkg;
            this.title = title;
            this.text = text;
            this.sub = sub;
        }
    }

    interface Listener {
        void onNavInfo(Info info);
    }

    private static final NavFeed INSTANCE = new NavFeed();

    static NavFeed get() {
        return INSTANCE;
    }

    private final List<Listener> listeners = new ArrayList<>();
    private Info current;

    static boolean isNavPackage(String pkg) {
        return LauncherPrefs.PKG_WAZE.equals(pkg) || LauncherPrefs.PKG_MAPS.equals(pkg);
    }

    synchronized Info current() {
        return current;
    }

    void addListener(Listener l) {
        synchronized (this) {
            if (!listeners.contains(l)) listeners.add(l);
        }
    }

    void removeListener(Listener l) {
        synchronized (this) {
            listeners.remove(l);
        }
    }

    /** Llamado por el servicio de notificaciones. */
    void posted(StatusBarNotification sbn) {
        if (sbn == null || !isNavPackage(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;
        Bundle e = n.extras;
        String title = str(e.getCharSequence(Notification.EXTRA_TITLE));
        String text = str(e.getCharSequence(Notification.EXTRA_BIG_TEXT));
        if (text.isEmpty()) text = str(e.getCharSequence(Notification.EXTRA_TEXT));
        String sub = str(e.getCharSequence(Notification.EXTRA_SUB_TEXT));
        if (title.isEmpty() && text.isEmpty()) return;
        publish(new Info(sbn.getPackageName(), title, text, sub));
    }

    void removed(StatusBarNotification sbn) {
        if (sbn == null || !isNavPackage(sbn.getPackageName())) return;
        Info c = current();
        if (c != null && c.pkg.equals(sbn.getPackageName())) publish(null);
    }

    private void publish(Info info) {
        List<Listener> copy;
        synchronized (this) {
            current = info;
            copy = new ArrayList<>(listeners);
        }
        for (Listener l : copy) l.onNavInfo(info);
    }

    private static String str(CharSequence c) {
        return c == null ? "" : c.toString().trim();
    }
}
