package com.gresoft.carlauncher;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Cuadro de dialogo grande con tematica japonesa: panel oscuro translucido, borde neon rosado y
 * flores de cerezo. Usa SOFT_INPUT_ADJUST_PAN y un ScrollView con altura maxima, de modo que el
 * teclado tactil nunca encoge el cuadro. Todos los textos son de 18 sp o mas.
 */
final class SakuraDialog {

    static final int PINK = 0xFFFF4D8D;
    static final int PANEL = 0xF2100B24;

    final Activity act;
    final Dialog dialog;
    final LinearLayout content;
    private final float density;

    private View closeView;

    /** Para cuadros obligatorios: sin boton (X) ni cierre con Atras. */
    void mandatory() {
        closeView.setVisibility(View.GONE);
        dialog.setCancelable(false);
    }

    SakuraDialog(Activity a, String title, float widthFraction) {
        act = a;
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        density = dm.density;

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(a);
        root.setBackground(UiPalette.dialogBackground(px(26), density));

        // Flor grande detras del contenido (esquina inferior izquierda)
        FrameLayout.LayoutParams lpBottom = new FrameLayout.LayoutParams(px(96), px(96),
                Gravity.BOTTOM | Gravity.START);
        lpBottom.setMargins(px(8), 0, 0, px(6));
        if (UiPalette.sakura) root.addView(flower(0.45f, -15f), lpBottom);

        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(28), px(24), px(28), px(24));
        ScrollView scroll = new MaxHeightScrollView(a, (int) (dm.heightPixels * 0.9f));
        scroll.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // Flor delante, a la izquierda del boton (X)
        FrameLayout.LayoutParams lpTop = new FrameLayout.LayoutParams(px(60), px(60),
                Gravity.TOP | Gravity.END);
        lpTop.setMargins(0, px(10), px(72), 0);
        if (UiPalette.sakura) root.addView(flower(0.95f, 20f), lpTop);

        // Boton (X) de cierre, siempre visible en la esquina superior derecha
        FrameLayout.LayoutParams lpClose = new FrameLayout.LayoutParams(px(48), px(48),
                Gravity.TOP | Gravity.END);
        lpClose.setMargins(0, px(12), px(14), 0);
        closeView = closeButton(a, dialog);
        root.addView(closeView, lpClose);

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
            w.setLayout((int) (dm.widthPixels * widthFraction), WindowManager.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.65f);
        }

        TextView t = text(title, 26, true);
        t.setPadding(0, 0, px(136), px(12));
        content.addView(t);
        if (!UiPalette.sakura) {
            View bar = new View(a);
            bar.setBackground(pill(UiPalette.accent, 0x00000000, px(3), 0));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(px(72), px(4));
            bl.setMargins(0, 0, 0, px(10));
            content.addView(bar, bl);
        }
    }

    // ---------- Construccion ----------

    /** Boton circular (X) con borde neon que cierra el dialogo; lo usan todos los cuadros. */
    static TextView closeButton(Activity a, final Dialog d) {
        float density = a.getResources().getDisplayMetrics().density;
        TextView x = new TextView(a);
        x.setText("X");
        x.setGravity(Gravity.CENTER);
        x.setTextColor(Color.WHITE);
        x.setTypeface(Typeface.DEFAULT_BOLD);
        x.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xAA000000);
        g.setStroke(Math.round(2.5f * density), UiPalette.accent);
        x.setBackground(g);
        x.setClickable(true);
        x.setOnClickListener(v -> d.dismiss());
        return x;
    }

    int px(float dp) {
        return Math.round(dp * density);
    }

    private ImageView flower(float alpha, float rotation) {
        ImageView iv = new ImageView(act);
        iv.setImageResource(R.drawable.sakura_flower);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setAlpha(alpha);
        iv.setRotation(rotation);
        return iv;
    }

    TextView text(String s, float sp, boolean bold) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(Color.WHITE);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** Texto de 18 sp ya agregado al cuadro. */
    TextView label(String s) {
        TextView t = text(s, 18, false);
        t.setPadding(0, px(6), 0, px(4));
        content.addView(t);
        return t;
    }

    EditText input(String hint, String value, int inputType) {
        EditText e = new EditText(act);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(0x99FFFFFF);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI); // sin teclado a pantalla completa
        e.setPadding(px(14), px(10), px(14), px(10));
        e.setBackground(pill(0x44000000, UiPalette.accent, px(14), px(2)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(4), 0, px(8));
        content.addView(e, lp);
        return e;
    }

    /** Boton de 20 sp (no se agrega solo: ponlo en una fila con {@link #add(LinearLayout, View)}). */
    Button button(String text, int color, View.OnClickListener l) {
        Button b = new Button(act);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(px(12), px(12), px(12), px(12));
        b.setMinHeight(px(52));
        b.setMinimumHeight(px(52));
        select(b, false, color);
        b.setOnClickListener(l);
        return b;
    }

    /** Resalta (o no) un boton de opcion con su color. */
    void select(Button b, boolean selected, int color) {
        int fill = selected ? ((color & 0x00FFFFFF) | 0xCC000000) : 0x22FFFFFF;
        b.setBackground(pill(fill, color, px(14), px(2)));
    }

    /** Fila horizontal agregada al cuadro; sus botones se reparten el ancho por igual. */
    LinearLayout row() {
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(6), 0, px(6));
        content.addView(r, lp);
        return r;
    }

    void add(LinearLayout row, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(px(4), 0, px(4), 0);
        row.addView(v, lp);
    }

    /** Boton de ancho completo agregado directamente al cuadro. */
    Button fullButton(String text, int color, View.OnClickListener l) {
        Button b = button(text, color, l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(6), 0, px(6));
        content.addView(b, lp);
        return b;
    }

    void show() {
        if (!act.isFinishing()) dialog.show();
    }

    void dismiss() {
        if (dialog.isShowing()) dialog.dismiss();
    }

    static GradientDrawable pill(int fill, int stroke, int radiusPx, int strokePx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        g.setStroke(strokePx, stroke);
        return g;
    }

    /** ScrollView que no crece mas de una altura maxima (el cuadro se ajusta al contenido). */
    private static final class MaxHeightScrollView extends ScrollView {
        private final int maxH;

        MaxHeightScrollView(Context c, int maxH) {
            super(c);
            this.maxH = maxH;
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
        }
    }
}
