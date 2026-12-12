package com.gresoft.carlauncher;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.ColorFilter;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Hace que cada acceso de inicio muestre el icono y nombre de la app que el usuario eligio. Mientras use la
 * predeterminada, el boton conserva el diseno original del tema.
 */
final class Shortcuts {

    /** Vistas dibujadas a mano: reciben nombre e icono propios, o (null, null) para volver al original. */
    interface Face {
        void setFace(String label, Drawable icon);
    }

    private static final class Original {
        Drawable image;
        ColorFilter filter;
        CharSequence text;
    }

    private static final Map<View, String> views = new WeakHashMap<>();
    private static final Map<View, Original> originals = new WeakHashMap<>();

    private Shortcuts() { }

    static void bind(WebHomeActivity a, View v, String slot) {
        if (v == null || slot == null || slot.isEmpty()) return;
        views.put(v, slot);
        paint(a, v, slot);
    }

    static void refresh(WebHomeActivity a) {
        for (Map.Entry<View, String> e : new ArrayList<>(views.entrySet())) paint(a, e.getKey(), e.getValue());
    }

    private static String customTarget(WebHomeActivity a, String slot) {
        if (!a.prefs.shortcutCustom(slot)) return "";
        return a.prefs.shortcutTarget(slot);
    }

    static Drawable appIcon(WebHomeActivity a, String slot) {
        String target = customTarget(a, slot);
        if (target.isEmpty()) return null;
        if (LauncherPrefs.TARGET_PLAYER.equals(target)) return a.getDrawable(R.drawable.nv_music).mutate();
        if (LauncherPrefs.TARGET_MAP.equals(target)) return a.getDrawable(R.drawable.ic_nav).mutate();
        if (LauncherPrefs.TARGET_BT.equals(target)) return a.getDrawable(R.drawable.nv_music_bt).mutate();
        if (LauncherPrefs.TARGET_RADIO.equals(target)) return a.getDrawable(R.drawable.nv_radio).mutate();
        try {
            return a.getPackageManager().getApplicationIcon(packageOf(target));
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static String appName(WebHomeActivity a, String slot) {
        String target = customTarget(a, slot);
        if (target.isEmpty()) return null;
        if (LauncherPrefs.TARGET_PLAYER.equals(target)) return "Reproductor";
        if (LauncherPrefs.TARGET_MAP.equals(target)) return "Mapa";
        if (LauncherPrefs.TARGET_BT.equals(target)) return "Bluetooth";
        if (LauncherPrefs.TARGET_RADIO.equals(target)) return "Radio";
        try {
            PackageManager pm = a.getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(packageOf(target), 0);
            return String.valueOf(pm.getApplicationLabel(info));
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private static String packageOf(String target) {
        int slash = target.indexOf('/');
        return slash > 0 ? target.substring(0, slash) : target;
    }

    private static void paint(WebHomeActivity a, View v, String slot) {
        String name = appName(a, slot);
        Drawable icon = appIcon(a, slot);
        if (v instanceof Face) {
            ((Face) v).setFace(name, icon);
            return;
        }
        if (v instanceof ImageView) {
            ImageView iv = (ImageView) v;
            Original o = originals.get(iv);
            if (o == null) {
                o = new Original();
                o.image = iv.getDrawable();
                o.filter = iv.getColorFilter();
                originals.put(iv, o);
            }
            iv.setImageDrawable(icon != null ? icon : o.image);
            iv.setColorFilter(icon != null ? null : o.filter);
        } else if (v instanceof TextView) {
            TextView t = (TextView) v;
            Original o = originals.get(t);
            if (o == null) {
                o = new Original();
                o.text = t.getText();
                originals.put(t, o);
            }
            t.setText(name != null ? name : o.text);
            t.setSingleLine(name != null || !String.valueOf(o.text).contains("\n"));
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) paint(a, g.getChildAt(i), slot);
        }
    }
}
