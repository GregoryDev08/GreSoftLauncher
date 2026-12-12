package com.gresoft.carlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Tarjeta de navegacion de la pantalla de inicio cuando se usa Waze o Google Maps: en lugar de dibujar un mapa
 * propio, muestra la proxima maniobra y el tiempo restante que la app de navegacion publica en su notificacion,
 * y abre la app con un toque. Accesos directos a Casa y Trabajo.
 */
final class WazeCard implements NavFeed.Listener {

    /** Waze o Maps estan elegidos como navegador y la app esta instalada. */
    static boolean enabled(Context c) {
        LauncherPrefs p = new LauncherPrefs(c);
        String t = p.shortcutTarget(LauncherPrefs.SHORTCUT_NAV);
        if (t == null || LauncherPrefs.TARGET_MAP.equals(t)) return false;
        return installed(c, t.startsWith(LauncherPrefs.PKG_MAPS) ? LauncherPrefs.PKG_MAPS : LauncherPrefs.PKG_WAZE);
    }

    private static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private final Context ctx;
    private final String pkg;
    private final boolean waze;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView headline, detail, hint;

    static WazeCard attach(Context c, FrameLayout container) {
        return attach(c, container, 56);
    }

    /** topDp: espacio superior libre para la franja que dibuja el tema encima. */
    static WazeCard attach(Context c, FrameLayout container, int topDp) {
        WazeCard w = new WazeCard(c, container, topDp);
        NavFeed.get().addListener(w);
        w.onNavInfo(NavFeed.get().current());
        return w;
    }

    private int px(float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private WazeCard(Context c, FrameLayout container, int topDp) {
        ctx = c;
        String t = new LauncherPrefs(c).shortcutTarget(LauncherPrefs.SHORTCUT_NAV);
        waze = t == null || !t.startsWith(LauncherPrefs.PKG_MAPS);
        pkg = waze ? LauncherPrefs.PKG_WAZE : LauncherPrefs.PKG_MAPS;

        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        // la franja superior (rumbo y boton Waze) la dibuja cada tema encima: se deja libre
        box.setPadding(px(12), px(topDp), px(12), px(10));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                waze ? new int[]{0xF2062B4A, 0xF20B1230} : new int[]{0xF2102A1E, 0xF20B1230});
        box.setBackground(bg);
        box.setOnClickListener(v -> open(null));

        headline = text(20, true, Color.WHITE);
        headline.setMaxLines(2);
        headline.setSingleLine(false);
        headline.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, 0, 1f);
                box.addView(headline, hl);
        detail = text(13, false, 0xCCFFFFFF);
        detail.setMaxLines(2);
        detail.setSingleLine(false);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        hint = text(11, false, 0x99FFFFFF);
        box.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(34));
        rl.topMargin = px(6);
        row.addView(chip("Casa", "Home"), chipLp());
        row.addView(chip("Trabajo", "Work"), chipLp());
        row.addView(chip("Abrir", null), chipLp());
        box.addView(row, rl);

        container.addView(box, new FrameLayout.LayoutParams(-1, -1));
    }

    private LinearLayout.LayoutParams chipLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.setMargins(px(2), 0, px(2), 0);
        return lp;
    }

    private TextView chip(String label, final String favorite) {
        TextView t = text(12, true, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(17));
        g.setColor(0x55FFFFFF);
        t.setBackground(g);
        t.setText(label);
        t.setOnClickListener(v -> open(favorite));
        return t;
    }

    private TextView text(float sp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setShadowLayer(6, 0, 0, 0xFF000000);
        return t;
    }

    /** Abre la app de navegacion, opcionalmente yendo a un favorito (Casa / Trabajo). */
    private void open(String favorite) {
        Intent i = null;
        if (favorite != null && waze) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("waze://?favorite=" + favorite + "&navigate=yes"));
            i.setPackage(pkg);
        } else if (favorite != null) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + favorite));
            i.setPackage(pkg);
        }
        try {
            if (i == null) i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) throw new IllegalStateException();
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (RuntimeException e) {
            Toast.makeText(ctx, (waze ? "Waze" : "Google Maps") + " no se pudo abrir", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onNavInfo(final NavFeed.Info info) {
        main.post(() -> {
            if (headline == null) return;
            if (info != null && pkg.equals(info.pkg)) {
                headline.setText(info.title.isEmpty() ? info.text : info.title);
                detail.setText(info.title.isEmpty() ? info.sub : (info.sub.isEmpty() ? info.text : info.text + " · " + info.sub));
                hint.setText("Navegando · toca para volver");
            } else {
                headline.setText("¿A dónde vamos?");
                detail.setText("");
                hint.setText("Toca para abrir " + (waze ? "Waze" : "Google Maps"));
            }
        });
    }
}
