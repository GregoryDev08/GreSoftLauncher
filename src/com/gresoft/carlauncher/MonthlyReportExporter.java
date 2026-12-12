package com.gresoft.carlauncher;

import android.Manifest;
import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.Calendar;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.Calendar;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.MediaScannerConnection;
import android.os.Environment;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reporte mensual del vehiculo: junta los datos del mes desde {@link LauncherPrefs}, los dibuja en un
 * Bitmap de 1920 x 1080 (resumen visual) y lo guarda como PNG sin perdida en
 * /sdcard/Pictures/GreSoftReportes/reporte_YYYY_MM.png, avisando a la galeria con MediaScannerConnection.
 */
final class MonthlyReportExporter {

    private static final String TAG = "ReportExporter";
    static final String[] MESES = {"Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio",
            "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"};

    private static final int W = 1920;
    private static final int H = 1080;
    private static final int PINK = 0xFFFF4D8D;
    private static final int AMBER = 0xFFFFB020;
    private static final int BLUE = 0xFF3AA7FF;
    private static final int GREEN = 0xFF2ECC71;
    private static final int MUTED = 0xFFB0B8D8;

    private static volatile boolean autoExportRunning;

    private MonthlyReportExporter() { }

    /** Datos del mes ya listos para dibujar. */
    static final class Data {
        int year, month;                 // month: 0-11
        String vehicleName = LauncherPrefs.DEFAULT_VEHICLE_NAME;
        float km, kmGregory, kmSilvia;
        final List<String> driverNames = new ArrayList<>();
        final List<Float> driverKms = new ArrayList<>();
        int fuelCount;
        float fuelDollars, fuelLiters;
        float avgSpeed, maxSpeed;
        String route = "";
        final List<String> notes = new ArrayList<>();
    }

    static Data collect(LauncherPrefs prefs, int year, int month) {
        String ym = String.format(Locale.US, "%04d-%02d", year, month + 1);
        Data d = new Data();
        d.year = year;
        d.month = month;
        d.vehicleName = prefs.vehicleName();
        float[] s = prefs.monthStats(ym);
        d.km = s[0];
        d.kmGregory = s[1];
        d.kmSilvia = s[2];
        int nDrv = prefs.driverCount();
        for (int i = 0; i < nDrv; i++) {
            d.driverNames.add(prefs.driverName(i));
            d.driverKms.add(prefs.driverMonthKm(ym, i));
        }
        d.avgSpeed = s[4] > 0 ? s[3] / s[4] : 0f;
        d.maxSpeed = s[5];
        float[] f = prefs.fuelMonthTotals(ym);
        d.fuelDollars = f[0];
        d.fuelLiters = f[1];
        d.fuelCount = (int) f[2];
        d.route = prefs.monthRoute(ym);
        d.notes.addAll(prefs.monthNotes(ym));
        return d;
    }

    // ---------- Dibujo ----------

    static Bitmap render(Data d) {
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, W, H, 0xFF1A1038, 0xFF0A0818, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, bg);

        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(6);
        border.setColor(PINK);
        c.drawRoundRect(new RectF(14, 14, W - 14, H - 14), 40, 40, border);

        TextPaint title = text(64, Color.WHITE, true);
        c.drawText("REPORTE MENSUAL · " + MESES[d.month].toUpperCase(Locale.ROOT) + " " + d.year, 80, 120, title);
        TextPaint sub = text(34, PINK, false);
        c.drawText(d.vehicleName, 80, 164, sub);

        // Tarjetas 3 x 2
        String[] labels = {"Km recorridos", "Recargas de combustible", "Gasto en combustible",
                "Litros cargados", "Velocidad promedio", "Velocidad máxima"};
        String[] values = {one(d.km) + " km", String.valueOf(d.fuelCount), "$" + two(d.fuelDollars),
                one(d.fuelLiters) + " L", Math.round(d.avgSpeed) + " km/h", Math.round(d.maxSpeed) + " km/h"};
        int[] colors = {BLUE, AMBER, GREEN, AMBER, BLUE, PINK};
        int tileW = 350, tileH = 190, gap = 30, x0 = 80, y0 = 200;
        for (int i = 0; i < 6; i++) {
            int col = i % 3, row = i / 3;
            float x = x0 + col * (tileW + gap);
            float y = y0 + row * (tileH + gap);
            tile(c, x, y, tileW, tileH, colors[i], labels[i], values[i]);
        }

        // Comparativa Gregory vs Silvia
        float px = 1240, py = 200, pw = 600, ph = tileH * 2 + gap;
        Paint panel = new Paint(Paint.ANTI_ALIAS_FLAG);
        panel.setColor(0x33FFFFFF);
        c.drawRoundRect(new RectF(px, py, px + pw, py + ph), 28, 28, panel);
        Paint panelStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        panelStroke.setStyle(Paint.Style.STROKE);
        panelStroke.setStrokeWidth(4);
        panelStroke.setColor(PINK);
        c.drawRoundRect(new RectF(px, py, px + pw, py + ph), 28, 28, panelStroke);
        c.drawText("Km por conductor", px + 30, py + 60, text(40, Color.WHITE, true));
        int nDrv = Math.max(1, d.driverNames.size());
        float max = 1f;
        for (int i = 0; i < nDrv; i++) max = Math.max(max, d.driverKms.get(i));
        int[] drvColors = {AMBER, PINK, BLUE, GREEN};
        float spacing = nDrv <= 2 ? 150f : Math.min(110f, (ph - 100f) / nDrv);
        for (int i = 0; i < nDrv; i++) {
            bar(c, px + 30, py + 95 + i * spacing, pw - 60, d.driverNames.get(i), d.driverKms.get(i),
                    max, drvColors[i % drvColors.length]);
        }

        // Ciudades / rutas
        c.drawText("Ciudades y rutas", 80, 700, text(38, PINK, true));
        String route = d.route.isEmpty() ? "Sin datos de ruta este mes" : d.route;
        TextPaint rp = text(36, Color.WHITE, false);
        StaticLayout sl = StaticLayout.Builder.obtain(route, 0, route.length(), rp, W - 160)
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build();
        c.save();
        c.translate(80, 716);
        sl.draw(c);
        c.restore();

        // Notas
        c.drawText("Notas del mes", 80, 850, text(38, PINK, true));
        TextPaint np = text(34, Color.WHITE, false);
        if (d.notes.isEmpty()) {
            c.drawText("Sin notas este mes", 80, 898, text(34, MUTED, false));
        } else {
            int shown = Math.min(4, d.notes.size());
            for (int i = 0; i < shown; i++) {
                String line = d.notes.get(i);
                if (i == shown - 1 && d.notes.size() > shown) line += "   (+" + (d.notes.size() - shown) + " más)";
                c.drawText(TextUtils.ellipsize(line, np, W - 160, TextUtils.TruncateAt.END).toString(),
                        80, 898 + i * 44, np);
            }
        }
        return bmp;
    }

    private static void tile(Canvas c, float x, float y, float w, float h, int color, String label, String value) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x33FFFFFF);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), 28, 28, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4);
        p.setColor(color);
        c.drawRoundRect(new RectF(x, y, x + w, y + h), 28, 28, p);
        TextPaint lp = text(30, MUTED, false);
        c.drawText(TextUtils.ellipsize(label, lp, w - 40, TextUtils.TruncateAt.END).toString(), x + 24, y + 56, lp);
        TextPaint vp = text(62, color, true);
        c.drawText(TextUtils.ellipsize(value, vp, w - 40, TextUtils.TruncateAt.END).toString(), x + 24, y + 140, vp);
    }

    private static void bar(Canvas c, float x, float y, float w, String name, float km, float max, int color) {
        c.drawText(name + "  ·  " + one(km) + " km", x, y + 34, text(36, Color.WHITE, false));
        Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        track.setColor(0x33FFFFFF);
        c.drawRoundRect(new RectF(x, y + 52, x + w, y + 102), 25, 25, track);
        float fill = Math.max(km > 0 ? 24f : 0f, w * km / max);
        if (fill > 0) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);
            c.drawRoundRect(new RectF(x, y + 52, x + fill, y + 102), 25, 25, p);
        }
    }

    private static TextPaint text(float size, int color, boolean bold) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return p;
    }

    private static String one(float v) {
        return String.format(Locale.US, "%.1f", v);
    }

    private static String two(float v) {
        return String.format(Locale.US, "%.2f", v);
    }

    // ---------- Guardado ----------

    /**
     * Guarda el PNG (calidad maxima) en /sdcard/Pictures/GreSoftReportes/reporte_YYYY_MM.png y llama a
     * MediaScannerConnection para que aparezca en la galeria. Devuelve el archivo, o null si fallo.
     */
    static File save(Context ctx, Bitmap bmp, int year, int month) {
        try {
            File dir = new File(Environment.getExternalStorageDirectory(), "Pictures/GreSoftReportes");
            if (!dir.isDirectory() && !dir.mkdirs()) return null;
            File f = new File(dir, String.format(Locale.US, "reporte_%04d_%02d.png", year, month + 1));
            try (FileOutputStream out = new FileOutputStream(f)) {
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) return null;
            }
            MediaScannerConnection.scanFile(ctx.getApplicationContext(), new String[]{f.getAbsolutePath()},
                    new String[]{"image/png"}, null);
            return f;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "no se pudo guardar el reporte", e);
            return null;
        }
    }

    /**
     * Exporta automaticamente el reporte del mes anterior a /sdcard/Pictures/GreSoftReportes/
     * apenas cambia el mes (o al iniciar si el mes anterior tiene datos sin exportar).
     */
    static void autoExportPreviousMonth(Context ctx, LauncherPrefs prefs) {
        final Context app = ctx.getApplicationContext();
        if (app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        Calendar now = Calendar.getInstance();
        String curYm = String.format(Locale.US, "%04d-%02d",
                now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1);

        Calendar prev = (Calendar) now.clone();
        prev.add(Calendar.MONTH, -1);
        final int prevYear = prev.get(Calendar.YEAR);
        final int prevMonth = prev.get(Calendar.MONTH);
        final String prevYm = String.format(Locale.US, "%04d-%02d", prevYear, prevMonth + 1);

        final String lastSeen = prefs.lastSeenMonth();
        prefs.setLastSeenMonth(curYm);

        File dir = new File(Environment.getExternalStorageDirectory(), "Pictures/GreSoftReportes");
        File target = new File(dir, String.format(Locale.US, "reporte_%04d_%02d.png", prevYear, prevMonth + 1));
        if (prefs.isMonthAutoExported(prevYm) && target.exists()) return;

        if (autoExportRunning) return;
        autoExportRunning = true;

        new Thread(() -> {
            try {
                Data data = collect(prefs, prevYear, prevMonth);
                boolean hasData = data.km > 0f || data.fuelCount > 0
                        || !data.route.isEmpty() || !data.notes.isEmpty();
                boolean monthRolledOver = !lastSeen.isEmpty() && !lastSeen.equals(curYm);
                if (!hasData && !monthRolledOver) return;

                Bitmap bmp = render(data);
                File saved = save(app, bmp, prevYear, prevMonth);
                bmp.recycle();
                if (saved != null) {
                    prefs.setMonthAutoExported(prevYm, true);
                    Log.i(TAG, "Reporte mensual automatico exportado: " + saved.getAbsolutePath());
                    final String msg = "Reporte automático guardado: "
                            + MESES[prevMonth] + " " + prevYear;
                    new Handler(Looper.getMainLooper()).post(() ->
                            Toast.makeText(app, msg, Toast.LENGTH_LONG).show());
                }
            } finally {
                autoExportRunning = false;
            }
        }).start();
    }
}
