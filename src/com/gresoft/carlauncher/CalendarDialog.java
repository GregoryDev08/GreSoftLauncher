package com.gresoft.carlauncher;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.text.InputType;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Calendario nativo (estilo SakuraDialog con boton X): navegacion mensual, hoy resaltado, feriados de
 * Ecuador, dias con notas y, si esta activo en Ajustes, los dias de pico y placa de Quito para el ultimo
 * digito de la placa. Tocar un dia abre sus notas (etiquetas rapidas + texto libre). El boton
 * "Reporte Mensual" muestra el resumen del mes y lo exporta como PNG.
 */
final class CalendarDialog {

    private static final int AMBER = 0xFFFFB020;
    private static final int BLUE = 0xFF3AA7FF;
    private static final int GREEN = 0xFF2ECC71;
    private static final int RED = 0xFFFF5A5F;
    private static final int HOLIDAY = 0xFFFF6B6B;
    static final int REQ_WRITE_STORAGE = 72;

    static final String[] TAGS = {"Lavado", "Mantenimiento", "Combustible", "Viaje"};
    private static final String[] DOW = {"L", "M", "M", "J", "V", "S", "D"};

    private final WebHomeActivity a;
    private final LauncherPrefs prefs;
    private final SakuraDialog sd;
    private final LinearLayout gridBox;
    private final TextView monthLabel;
    private final TextView info;
    private int year, month; // month: 0-11

    static void show(WebHomeActivity a) {
        new CalendarDialog(a).sd.show();
    }

    private CalendarDialog(WebHomeActivity activity) {
        a = activity;
        prefs = a.prefs;
        sd = new SakuraDialog(a, "Calendario", 0.62f);
        Calendar now = Calendar.getInstance();
        year = now.get(Calendar.YEAR);
        month = now.get(Calendar.MONTH);

        // Navegacion mensual
        LinearLayout nav = new LinearLayout(a);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        Button prev = sd.button("\u25C0", SakuraDialog.PINK, v -> move(-1));
        Button next = sd.button("\u25B6", SakuraDialog.PINK, v -> move(1));
        monthLabel = sd.text("", 26, true);
        monthLabel.setGravity(Gravity.CENTER);
        nav.addView(prev, new LinearLayout.LayoutParams(sd.px(84), LinearLayout.LayoutParams.WRAP_CONTENT));
        nav.addView(monthLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        nav.addView(next, new LinearLayout.LayoutParams(sd.px(84), LinearLayout.LayoutParams.WRAP_CONTENT));
        sd.content.addView(nav);

        gridBox = new LinearLayout(a);
        gridBox.setOrientation(LinearLayout.VERTICAL);
        sd.content.addView(gridBox);

        info = sd.label("");

        LinearLayout actions = sd.row();
        sd.add(actions, sd.button("Hoy", BLUE, v -> {
            Calendar n = Calendar.getInstance();
            year = n.get(Calendar.YEAR);
            month = n.get(Calendar.MONTH);
            render();
        }));
        sd.add(actions, sd.button("Reporte Mensual", GREEN, v -> showReport()));
        render();
    }

    private void move(int delta) {
        month += delta;
        if (month < 0) {
            month = 11;
            year--;
        } else if (month > 11) {
            month = 0;
            year++;
        }
        render();
    }

    // ---------- Cuadricula del mes ----------

    private static String ymd(int y, int m, int d) {
        return String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
    }

    private void render() {
        gridBox.removeAllViews();
        monthLabel.setText(MonthlyReportExporter.MESES[month] + " " + year);

        Map<String, String> holidays = holidays(year);
        boolean pico = prefs.picoEnabled();
        int digit = prefs.picoDigit();

        Calendar first = Calendar.getInstance();
        first.clear();
        first.set(year, month, 1);
        int offset = (first.get(Calendar.DAY_OF_WEEK) + 5) % 7; // lunes = 0
        int days = first.getActualMaximum(Calendar.DAY_OF_MONTH);
        Calendar today = Calendar.getInstance();

        LinearLayout head = newRow();
        for (String d : DOW) {
            TextView t = sd.text(d, 18, true);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(0xFFB0B8D8);
            head.addView(t, cellParams());
        }

        int total = ((offset + days + 6) / 7) * 7;
        LinearLayout row = null;
        StringBuilder hol = new StringBuilder();
        for (int i = 0; i < total; i++) {
            if (i % 7 == 0) row = newRow();
            int day = i - offset + 1;
            if (day < 1 || day > days) {
                row.addView(new View(a), cellParams());
                continue;
            }
            String key = String.format(Locale.US, "%02d-%02d", month + 1, day);
            String holName = holidays.get(key);
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(year, month, day);
            boolean restricted = pico && holName == null && picoRestricted(digit, c.get(Calendar.DAY_OF_WEEK));
            boolean isToday = year == today.get(Calendar.YEAR) && month == today.get(Calendar.MONTH)
                    && day == today.get(Calendar.DAY_OF_MONTH);
            final String date = ymd(year, month, day);
            boolean notes = prefs.hasNotes(date);
            row.addView(dayCell(day, isToday, holName != null, notes, restricted, date), cellParams());
            if (holName != null) {
                if (hol.length() > 0) hol.append(" \u00b7 ");
                hol.append(day).append(" ").append(holName);
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(hol.length() > 0 ? "Feriados: " + hol : "Sin feriados este mes");
        if (pico) {
            sb.append("\nPico y placa (Quito), placa terminada en ").append(digit)
                    .append(": d\u00edas marcados con P \u00b7 06:00-09:30 y 16:00-20:00");
        }
        sb.append("\nHoy resaltado \u00b7 \u2022 d\u00eda con notas \u00b7 rojo feriado");
        info.setText(sb.toString());
    }

    private LinearLayout newRow() {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        gridBox.addView(r, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return r;
    }

    private LinearLayout.LayoutParams cellParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, sd.px(48), 1f);
        lp.setMargins(sd.px(2), sd.px(2), sd.px(2), sd.px(2));
        return lp;
    }

    private TextView dayCell(int day, boolean today, boolean holiday, boolean notes, boolean pico, final String date) {
        TextView t = new TextView(a);
        SpannableStringBuilder s = new SpannableStringBuilder(String.valueOf(day));
        if (notes) append(s, " \u2022", SakuraDialog.PINK, 1f);
        if (pico) append(s, " P", BLUE, 0.7f);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(20);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(holiday ? HOLIDAY : Color.WHITE);
        int fill = today ? 0xCCFF4D8D : 0x22FFFFFF;
        int stroke = holiday ? HOLIDAY : pico ? BLUE : notes ? SakuraDialog.PINK : 0x33FFFFFF;
        t.setBackground(SakuraDialog.pill(fill, stroke, sd.px(10), sd.px(holiday || pico || today ? 2 : 1)));
        t.setClickable(true);
        t.setOnClickListener(v -> showDay(date));
        return t;
    }

    private static void append(SpannableStringBuilder s, String txt, int color, float size) {
        int start = s.length();
        s.append(txt);
        s.setSpan(new ForegroundColorSpan(color), start, s.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new RelativeSizeSpan(size), start, s.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // ---------- Notas de un dia ----------

    private void showDay(final String date) {
        final SakuraDialog d = new SakuraDialog(a, prettyDate(date), 0.58f);
        String[] p = date.split("-");
        String holName = holidays(Integer.parseInt(p[0])).get(p[1] + "-" + p[2]);
        if (holName != null) d.label("Feriado: " + holName).setTextColor(HOLIDAY);

        final LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        d.content.addView(list);
        final Runnable renderNotes = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                List<String[]> notes = prefs.notesFor(date);
                if (notes.isEmpty()) {
                    TextView t = d.text("Sin notas este d\u00eda", 18, false);
                    t.setTextColor(0xFFB0B8D8);
                    list.addView(t);
                    return;
                }
                for (int i = 0; i < notes.size(); i++) {
                    final int idx = i;
                    String[] n = notes.get(i);
                    LinearLayout r = new LinearLayout(a);
                    r.setOrientation(LinearLayout.HORIZONTAL);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    String line = (n[0].isEmpty() ? "" : "[" + n[0] + "] ") + n[1];
                    TextView t = d.text(line.trim(), 20, false);
                    r.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    r.addView(d.button("Borrar", RED, v -> {
                        prefs.deleteNote(date, idx);
                        run();
                    }), new LinearLayout.LayoutParams(sd.px(120), LinearLayout.LayoutParams.WRAP_CONTENT));
                    list.addView(r);
                }
            }
        };
        renderNotes.run();

        d.label("Etiqueta r\u00e1pida");
        final int[] selected = {-1};
        final Button[] tagButtons = new Button[TAGS.length];
        LinearLayout tagRow = d.row();
        for (int i = 0; i < TAGS.length; i++) {
            final int idx = i;
            tagButtons[i] = d.button(TAGS[i], AMBER, null);
            tagButtons[i].setOnClickListener(v -> {
                selected[0] = selected[0] == idx ? -1 : idx;
                for (int k = 0; k < tagButtons.length; k++) d.select(tagButtons[k], k == selected[0], AMBER);
            });
            d.add(tagRow, tagButtons[i]);
        }
        final EditText input = d.input("Nota (texto libre)", "", InputType.TYPE_CLASS_TEXT);

        LinearLayout actions = d.row();
        d.add(actions, d.button("Guardar nota", GREEN, v -> {
            String text = input.getText().toString().trim();
            if (selected[0] < 0 && text.isEmpty()) {
                Toast.makeText(a, "Elige una etiqueta o escribe una nota", Toast.LENGTH_SHORT).show();
                return;
            }
            prefs.addNote(date, selected[0] < 0 ? "" : TAGS[selected[0]], text);
            input.setText("");
            selected[0] = -1;
            for (Button b : tagButtons) d.select(b, false, AMBER);
            renderNotes.run();
        }));
        d.add(actions, d.button("Cerrar", RED, v -> d.dismiss()));
        d.dialog.setOnDismissListener(x -> render()); // refresca los puntos de notas
        d.show();
    }

    private static String prettyDate(String ymd) {
        String[] p = ymd.split("-");
        return Integer.parseInt(p[2]) + " de " + MonthlyReportExporter.MESES[Integer.parseInt(p[1]) - 1]
                + " " + p[0];
    }

    // ---------- Reporte mensual ----------

    private void showReport() {
        Calendar now = Calendar.getInstance();
        final int curYear = now.get(Calendar.YEAR);
        final int curMonth = now.get(Calendar.MONTH);
        Calendar prev = (Calendar) now.clone();
        prev.add(Calendar.MONTH, -1);
        final int prevYear = prev.get(Calendar.YEAR);
        final int prevMonth = prev.get(Calendar.MONTH);

        final int[] selYear = {year};
        final int[] selMonth = {month};
        final MonthlyReportExporter.Data[] curData = {MonthlyReportExporter.collect(prefs, selYear[0], selMonth[0])};
        final Bitmap[] curBmp = {MonthlyReportExporter.render(curData[0])};

        final SakuraDialog r = new SakuraDialog(a, "Reporte mensual", 0.66f);
        final ImageView iv = new ImageView(a);
        iv.setImageBitmap(curBmp[0]);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        r.content.addView(iv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final Button btnPrevMonth = r.button(
                "Mes anterior (" + MonthlyReportExporter.MESES[prevMonth] + ")", BLUE, null);
        final Button btnCurMonth = r.button(
                "Mes actual (" + MonthlyReportExporter.MESES[curMonth] + ")", SakuraDialog.PINK, null);

        final Runnable updateSelection = () -> {
            boolean isPrev = selYear[0] == prevYear && selMonth[0] == prevMonth;
            boolean isCur = selYear[0] == curYear && selMonth[0] == curMonth;
            r.select(btnPrevMonth, isPrev, BLUE);
            r.select(btnCurMonth, isCur, SakuraDialog.PINK);
        };

        final java.util.function.BiConsumer<Integer, Integer> loadMonth = (y, m) -> {
            selYear[0] = y;
            selMonth[0] = m;
            MonthlyReportExporter.Data nextData = MonthlyReportExporter.collect(prefs, y, m);
            Bitmap nextBmp = MonthlyReportExporter.render(nextData);
            Bitmap old = curBmp[0];
            curData[0] = nextData;
            curBmp[0] = nextBmp;
            iv.setImageBitmap(nextBmp);
            if (old != null && !old.isRecycled()) old.recycle();
            updateSelection.run();
        };

        btnPrevMonth.setOnClickListener(v -> loadMonth.accept(prevYear, prevMonth));
        btnCurMonth.setOnClickListener(v -> loadMonth.accept(curYear, curMonth));
        updateSelection.run();

        LinearLayout switchRow = r.row();
        r.add(switchRow, btnPrevMonth);
        r.add(switchRow, btnCurMonth);

        LinearLayout actions = r.row();
        r.add(actions, r.button("Guardar este reporte", GREEN, v -> saveReport(curBmp[0], curData[0])));
        r.add(actions, r.button("Descargar ambos (Ant + Act)", AMBER,
                v -> saveBothReports(prevYear, prevMonth, curYear, curMonth)));
        r.add(actions, r.button("Cerrar", RED, v -> r.dismiss()));

        r.dialog.setOnDismissListener(x -> {
            iv.setImageDrawable(null);
            if (curBmp[0] != null && !curBmp[0].isRecycled()) curBmp[0].recycle();
        });
        r.show();
    }

    private boolean ensureStoragePermission() {
        if (a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_WRITE_STORAGE);
            Toast.makeText(a, "Concede el permiso de almacenamiento y vuelve a tocar Guardar", Toast.LENGTH_LONG).show();
            return false;
        }
        return true;
    }

    private void saveReport(Bitmap bmp, MonthlyReportExporter.Data data) {
        if (!ensureStoragePermission()) return;
        File f = MonthlyReportExporter.save(a, bmp, data.year, data.month);
        Toast.makeText(a, f != null ? "Guardado en " + f.getPath() : "No se pudo guardar la imagen",
                Toast.LENGTH_LONG).show();
    }

    private void saveBothReports(int prevYear, int prevMonth, int curYear, int curMonth) {
        if (!ensureStoragePermission()) return;
        MonthlyReportExporter.Data dPrev = MonthlyReportExporter.collect(prefs, prevYear, prevMonth);
        Bitmap bPrev = MonthlyReportExporter.render(dPrev);
        File fPrev = MonthlyReportExporter.save(a, bPrev, prevYear, prevMonth);
        bPrev.recycle();

        MonthlyReportExporter.Data dCur = MonthlyReportExporter.collect(prefs, curYear, curMonth);
        Bitmap bCur = MonthlyReportExporter.render(dCur);
        File fCur = MonthlyReportExporter.save(a, bCur, curYear, curMonth);
        bCur.recycle();

        if (fPrev != null && fCur != null) {
            Toast.makeText(a, "Guardados: " + fPrev.getName() + " y " + fCur.getName()
                    + " en Pictures/CorsaReportes", Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(a, "No se pudieron guardar ambos reportes", Toast.LENGTH_LONG).show();
        }
    }

    // ---------- Feriados de Ecuador y pico y placa de Quito ----------

    /** Feriados del anio (clave "MM-dd"): fijos mas Carnaval y Viernes Santo (segun la Pascua). */
    static Map<String, String> holidays(int y) {
        Map<String, String> m = new HashMap<>();
        m.put("01-01", "A\u00f1o Nuevo");
        m.put("05-01", "D\u00eda del Trabajo");
        m.put("05-24", "Batalla de Pichincha");
        m.put("08-10", "Primer Grito de Independencia");
        m.put("10-09", "Independencia de Guayaquil");
        m.put("11-02", "D\u00eda de Difuntos");
        m.put("11-03", "Independencia de Cuenca");
        m.put("12-25", "Navidad");
        Calendar easter = easter(y);
        addRelative(m, easter, -48, "Carnaval");
        addRelative(m, easter, -47, "Carnaval");
        addRelative(m, easter, -2, "Viernes Santo");
        return m;
    }

    private static void addRelative(Map<String, String> m, Calendar easter, int days, String name) {
        Calendar c = (Calendar) easter.clone();
        c.add(Calendar.DAY_OF_YEAR, days);
        m.put(String.format(Locale.US, "%02d-%02d", c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH)), name);
    }

    /** Domingo de Pascua (calendario gregoriano, algoritmo de Meeus/Jones/Butcher). */
    private static Calendar easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25;
        int g = (b - f + 1) / 3, h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7, m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = ((h + l - 7 * m + 114) % 31) + 1;
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(y, month - 1, day);
        return cal;
    }

    /** Quito: lun 1-2, mar 3-4, mie 5-6, jue 7-8, vie 9-0 (fines de semana y feriados sin restriccion). */
    static boolean picoRestricted(int digit, int dayOfWeek) {
        switch (dayOfWeek) {
            case Calendar.MONDAY: return digit == 1 || digit == 2;
            case Calendar.TUESDAY: return digit == 3 || digit == 4;
            case Calendar.WEDNESDAY: return digit == 5 || digit == 6;
            case Calendar.THURSDAY: return digit == 7 || digit == 8;
            case Calendar.FRIDAY: return digit == 9 || digit == 0;
            default: return false;
        }
    }
}
