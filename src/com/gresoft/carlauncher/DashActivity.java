package com.gresoft.carlauncher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Base de las pantallas propias (Bluetooth y radio): arte de fondo, barra superior y botones. */
public abstract class DashActivity extends Activity {

    protected static final int PINK = 0xFFEC4899, VIOLET = 0xFF7C3AED, CYAN = 0xFF22D3EE, BLUE = 0xFF2563EB;

    protected LauncherPrefs prefs;
    protected FrameLayout root;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = new LauncherPrefs(this);
        UiPalette.apply(prefs.themeStyle());
    }

    /** Pagina vertical sobre el arte de fondo. {@code overArt} permite meter una capa entre fondo y contenido. */
    protected LinearLayout page(int backdrop, View overArt) {
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0A0620);
        root.addView(Backdrop.of(this, backdrop), new FrameLayout.LayoutParams(-1, -1));
        if (overArt != null) root.addView(overArt, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(px(14), px(8), px(14), px(10));
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        return page;
    }

    /** Barra superior: volver y titulo; cada pantalla agrega sus acciones a la derecha. */
    protected LinearLayout topBar(LinearLayout page, String title) {
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(chip("‹ Inicio", v -> finish()), size(-2, 44));
        TextView t = text(20, true, Color.WHITE);
        t.setText(title);
        t.setSingleLine(true);
        t.setShadowLayer(10, 0, 0, 0xAA000000);
        t.setPadding(px(12), 0, px(8), 0);
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        page.addView(top);
        return top;
    }

    protected int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    protected TextView text(float sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Fondo degradado diagonal con borde claro. */
    protected GradientDrawable gradient(int from, int to, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        g.setCornerRadius(px(radiusDp));
        g.setStroke(px(1), 0x66FFFFFF);
        return g;
    }

    protected Button chip(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(px(13), 0, px(13), 0);
        light(b, false);
        b.setOnClickListener(l);
        return b;
    }

    protected void light(Button b, boolean on) {
        b.setBackground(on ? gradient(PINK, VIOLET, 22) : gradient(0x66312E81, 0x66101028, 22));
    }

    /** Boton redondo con icono. */
    protected ImageButton round(int icon, int from, int to, int paddingDp, View.OnClickListener l) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setColorFilter(Color.WHITE);
        b.setPadding(px(paddingDp), px(paddingDp), px(paddingDp), px(paddingDp));
        b.setBackground(gradient(from, to, 60));
        b.setOnClickListener(l);
        return b;
    }

    /** Medidas en dp (-1 = ocupar, -2 = ajustar) con margen de 3 dp. */
    protected LinearLayout.LayoutParams size(int w, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w < 0 ? w : px(w), h < 0 ? h : px(h));
        lp.setMargins(px(3), px(3), px(3), px(3));
        return lp;
    }

    /** Tarjeta de cristal oscuro. */
    protected LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(px(12), px(8), px(12), px(8));
        c.setBackground(gradient(0x88111033, 0x55070716, 22));
        return c;
    }

    /** Abre la primera app instalada de la lista (paquete o paquete/clase); avisa si no hay ninguna. */
    protected void openStock(String... candidates) {
        for (String target : candidates) {
            Intent i = null;
            if (target.contains("/")) {
                ComponentName cn = ComponentName.unflattenFromString(target);
                if (cn != null) i = new Intent(Intent.ACTION_MAIN).setComponent(cn);
            } else {
                i = getPackageManager().getLaunchIntentForPackage(target);
            }
            if (i == null) continue;
            try {
                startActivity(i);
                return;
            } catch (RuntimeException e) {
                android.util.Log.w("DashActivity", "no se pudo abrir " + target, e);
            }
        }
        Toast.makeText(this, "La app no está instalada en este equipo", Toast.LENGTH_LONG).show();
    }
}
