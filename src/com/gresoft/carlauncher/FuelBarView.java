package com.gresoft.carlauncher;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Indicador curvo de combustible: 6 segmentos LED redondeados sobre la pista curva derecha del fondo,
 * entre las marcas 0 (abajo) y 40 (arriba), a la derecha del icono del surtidor.
 * Se enciende de abajo (0 L) hacia arriba (tanque lleno): los 2 inferiores en rojo/naranja neon y los 4
 * superiores en celeste/cian neon. Los segmentos vacios se ven como pista oscura translucida con borde
 * sutil, asi la escala completa de 6 bloques siempre se distingue.
 *
 * Geometria (coordenadas de la imagen base 1456 x 813; la vista mide 6.2% x 25.2% de la pantalla y esta en
 * (91.35%, 60.9%), es decir 90.2 x 204.9 px de referencia). Cada segmento es un arco con trazo redondeado:
 *   centro del arco  = centro del dial del velocimetro  (CENTER_X, CENTER_Y)
 *   radio            = RADIUS (centro de la pista)       strokeWidth = STROKE
 *   angulos          = grados, 0 = derecha, positivos = sentido horario: 40 arriba, 0 abajo.
 * Para afinar el calce activa DEBUG_GUIDE: dibuja la pista completa en magenta fino.
 */
public class FuelBarView extends View {

    public static final int SEGMENTS = 6;

    /** true = dibuja una guia magenta con la pista exacta (solo para calibrar). */
    private static final boolean DEBUG_GUIDE = false;

    private static final float REF_W = 90.2f;
    private static final float REF_H = 204.9f;

    // Centro del dial respecto a la esquina superior izquierda de la vista (px de referencia)
    private static final float CENTER_X = -90.5f;
    private static final float CENTER_Y = 86.2f;
    // Centro de la pista de LEDs y grosor del trazo (la pista ocupa RADIUS +/- STROKE/2)
    // Calibrado sobre assets/fondo_corsa_noche.jpg (1456 x 813): el arco recorre desde la marca "40" (y ~ 510)
    // hasta la marca "0" (y ~ 683), a la derecha de los numeros 160-200 del velocimetro.
    private static final float RADIUS = 151.0f;
    private static final float STROKE = 9.0f;
    // startAngle = marca "40" (arriba), endAngle = marca "0" (abajo); sweep total = end - start
    private static final float START_ANGLE = -27.35f;
    private static final float END_ANGLE = 40.15f;
    private static final float GAP_DEG = 3.0f;

    private static final int[] COLORS = {
            0xFFFF3B5C,  // 1: rojo neon (cerca de 0)
            0xFFFF7A00,  // 2: naranja neon
            0xFF00E5FF,  // 3..6: celeste/cian neon (hacia 40)
            0xFF00E5FF,
            0xFF00E5FF,
            0xFF00E5FF
    };
    private static final int OFF_FILL = 0x99080C1C;

    private final Paint lit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint offBorder = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint offFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF(CENTER_X - RADIUS, CENTER_Y - RADIUS, CENTER_X + RADIUS, CENTER_Y + RADIUS);

    private float liters;
    private float max = 40f;
    private int offColor = 0x40FFFFFF;

    public FuelBarView(Context c) {
        super(c);
        init();
    }

    public FuelBarView(Context c, AttributeSet a) {
        super(c, a);
        init();
    }

    public FuelBarView(Context c, AttributeSet a, int style) {
        super(c, a, style);
        init();
    }

    private void init() {
        setLayerType(LAYER_TYPE_SOFTWARE, null); // el resplandor LED usa BlurMaskFilter
        for (Paint p : new Paint[]{lit, glow, offBorder, offFill, guide}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        lit.setStrokeWidth(STROKE);
        glow.setStrokeWidth(STROKE + 3f);
        glow.setMaskFilter(new BlurMaskFilter(5f, BlurMaskFilter.Blur.NORMAL));
        offBorder.setStrokeWidth(STROKE + 1.6f);
        offFill.setStrokeWidth(STROKE - 1.4f);
        offFill.setColor(OFF_FILL);
        guide.setStrokeWidth(0.8f);
        guide.setStrokeCap(Paint.Cap.BUTT);
        guide.setColor(0xFFFF00FF);
    }

    /** Fija el nivel actual en litros y la capacidad del tanque. */
    public void setLevel(float liters, float max) {
        this.liters = Math.max(0f, liters);
        this.max = max > 0f ? max : 40f;
        invalidate();
    }

    /** Color del borde de los segmentos apagados (cambia con el tema dia/noche). */
    public void setOffColor(int color) {
        offColor = color;
        invalidate();
    }

    /** Dibuja un segmento que cubre visualmente [from, to] grados (el trazo redondeado se acorta por los extremos). */
    private void arc(Canvas c, float from, float to, Paint p) {
        float cap = (float) Math.toDegrees((p.getStrokeWidth() / 2f) / RADIUS);
        float start = from + cap;
        float sweep = (to - from) - 2f * cap;
        if (sweep < 0.3f) sweep = 0.3f;
        c.drawArc(oval, start, sweep, false, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        int litCount = (int) Math.ceil(Math.min(1f, liters / max) * SEGMENTS - 0.0001f);
        float span = END_ANGLE - START_ANGLE;
        float seg = (span - GAP_DEG * (SEGMENTS - 1)) / SEGMENTS;

        c.save();
        c.scale(w / REF_W, h / REF_H);
        if (DEBUG_GUIDE) {
            c.drawArc(oval, START_ANGLE, span, false, guide);
        }
        offBorder.setColor(offColor);
        for (int i = 0; i < SEGMENTS; i++) {
            // i = 0 es el segmento de abajo (0 L)
            float to = END_ANGLE - i * (seg + GAP_DEG);
            float from = to - seg;
            if (i < litCount) {
                glow.setColor((COLORS[i] & 0x00FFFFFF) | 0x99000000);
                arc(c, from, to, glow);
                lit.setColor(COLORS[i]);
                arc(c, from, to, lit);
            } else {
                arc(c, from, to, offBorder);
                arc(c, from, to, offFill);
            }
        }
        c.restore();
    }
}
