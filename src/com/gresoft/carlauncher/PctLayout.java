package com.gresoft.carlauncher;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * FrameLayout que coloca a cada hijo directo con porcentajes de la pantalla, para que el diseño
 * calce sobre las imagenes de fondo (que se estiran a toda la pantalla, igual que el layout).
 *
 * Tag de un hijo directo: "x,y,w,h[,texto[,relleno]]"
 *   x, y, w, h : posicion y tamano en % del ancho/alto de la pantalla
 *   texto      : (solo TextView) tamano de letra en % del alto de la pantalla; 0 = no tocar
 *   relleno    : fraccion (0..1) del lado menor usada como padding (iconos dentro de botones)
 * Tag de una vista anidada dentro de otro grupo (TextView): "t:texto".
 */
public class PctLayout extends FrameLayout {

    private int lastH = -1;

    public PctLayout(Context c) {
        super(c);
    }

    public PctLayout(Context c, AttributeSet a) {
        super(c, a);
    }

    public PctLayout(Context c, AttributeSet a, int style) {
        super(c, a, style);
    }

    /** Devuelve {x, y, w, h, texto, relleno} o null si el hijo no tiene tag de posicion. */
    private static float[] parse(View v) {
        Object t = v.getTag();
        if (!(t instanceof String)) return null;
        String s = (String) t;
        if (s.startsWith("t:")) return null;
        String[] p = s.split(",");
        if (p.length < 4) return null;
        float[] r = new float[6];
        for (int i = 0; i < p.length && i < 6; i++) {
            try {
                r[i] = Float.parseFloat(p[i].trim());
            } catch (NumberFormatException e) {
                r[i] = 0;
            }
        }
        return r;
    }

    private static void scaleText(View v, int h) {
        Object t = v.getTag();
        if (v instanceof TextView && t instanceof String) {
            String s = (String) t;
            float ts = 0;
            try {
                if (s.startsWith("t:")) {
                    ts = Float.parseFloat(s.substring(2));
                } else {
                    String[] p = s.split(",");
                    if (p.length > 4) ts = Float.parseFloat(p[4].trim());
                }
            } catch (NumberFormatException ignored) {
                ts = 0;
            }
            if (ts > 0) ((TextView) v).setTextSize(TypedValue.COMPLEX_UNIT_PX, h * ts / 100f);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) scaleText(g.getChildAt(i), h);
        }
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = MeasureSpec.getSize(hSpec);
        setMeasuredDimension(w, h);
        if (h != lastH) {
            lastH = h;
            scaleText(this, h);
        }
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            float[] r = parse(c);
            if (r == null) {
                measureChild(c, wSpec, hSpec);
                continue;
            }
            int cw = Math.round(w * r[2] / 100f);
            int ch = Math.round(h * r[3] / 100f);
            if (r[5] > 0) {
                int p = Math.round(Math.min(cw, ch) * r[5]);
                c.setPadding(p, p, p, p);
            }
            c.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            float[] p = parse(c);
            if (p == null) {
                c.layout(0, 0, c.getMeasuredWidth(), c.getMeasuredHeight());
                continue;
            }
            int x = Math.round(w * p[0] / 100f);
            int y = Math.round(h * p[1] / 100f);
            c.layout(x, y, x + c.getMeasuredWidth(), y + c.getMeasuredHeight());
        }
    }
}
