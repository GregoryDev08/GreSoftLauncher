package com.gresoft.carlauncher;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Los dialogos grandes de la pantalla de inicio (tematica de cerezos): combustible, odometro/aceite,
 *  selector de auto, ajustes del launcher, cajon de apps y confirmaciones. */
final class HomeDialogs {

    private static final int GREEN = 0xFF2ECC71;
    private static final int AMBER = 0xFFFFB020;
    private static final int BLUE = 0xFF3AA7FF;
    private static final int RED = 0xFFFF4D4D;

    private HomeDialogs() { }

    // ---------- Utilidades ----------

    private static float num(EditText e) {
        try {
            return Float.parseFloat(e.getText().toString().trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return 0f;
        }
    }

    private static int intOf(EditText e, int fallback) {
        try {
            return Integer.parseInt(e.getText().toString().trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static String one(float v) {
        return String.format(Locale.US, "%.1f", v);
    }

    private static String two(float v) {
        return String.format(Locale.US, "%.2f", v);
    }

    private static final class Watcher implements TextWatcher {
        private final Runnable r;

        Watcher(Runnable r) {
            this.r = r;
        }

        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void afterTextChanged(Editable s) { r.run(); }
    }

    // ---------- Combustible ----------

    static void showFuel(final WebHomeActivity a) {
        final SakuraDialog sd = new SakuraDialog(a, "Combustible", 0.66f);
        // 0 = recargar en dolares, 1 = recargar en galones, 2 = fijar nivel real en litros (sin registrar gasto)
        final int[] mode = {0};
        final Runnable[] update = new Runnable[1];
        final TextView[] preview = new TextView[1];

        float curL = a.liters();
        int curPct = Math.round(curL / LauncherPrefs.TANK_L * 100f);
        TextView currentLine = sd.label("Tanque actual: " + one(curL) + " L  ("
                + one(curL / LauncherPrefs.LITERS_PER_GALLON) + " gal · " + curPct + "%)");
        currentLine.setTextColor(0xFF9FE8FF);

        sd.label("Acción");
        LinearLayout modeRow = sd.row();
        final Button bDol = sd.button("Dólares", GREEN, null);
        final Button bGal = sd.button("Galones", GREEN, null);
        final Button bSet = sd.button("Nivel real (L)", BLUE, null);
        sd.add(modeRow, bDol);
        sd.add(modeRow, bGal);
        sd.add(modeRow, bSet);
        sd.select(bDol, true, GREEN);

        sd.label("Cantidad rápida");
        final LinearLayout quickRow = sd.row();

        final TextView amountLabel = sd.label("Cantidad a cargar (USD)");
        final EditText amount = sd.input("Cantidad", "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final TextView priceLabel = sd.label("Precio por galón (USD)");
        final EditText price = sd.input("Precio por galón", two(a.prefs.price()),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        preview[0] = sd.label("");
        preview[0].setTextColor(0xFF9FE8FF);
        float[] month = a.prefs.fuelMonthTotals();
        final TextView monthLine = sd.label(month[2] > 0
                ? "Este mes: $" + two(month[0]) + " · " + one(month[1]) + " L · " + (int) month[2]
                + (month[2] == 1f ? " recarga" : " recargas")
                : "Este mes: sin recargas");
        monthLine.setTextColor(0xFFB0B8D8);

        update[0] = () -> {
            float q = num(amount);
            if (mode[0] == 2) {
                float target = Math.max(0f, Math.min(LauncherPrefs.TANK_L, q));
                int pct = Math.round(target / LauncherPrefs.TANK_L * 100f);
                String s = "Nivel real: " + one(target) + " L  ("
                        + one(target / LauncherPrefs.LITERS_PER_GALLON) + " gal · " + pct + "%)";
                if (q > LauncherPrefs.TANK_L) s += "  [tope " + (int) LauncherPrefs.TANK_L + " L]";
                preview[0].setText(s);
                return;
            }
            float pr = num(price);
            float liters = mode[0] == 0
                    ? (pr > 0 ? q / pr * LauncherPrefs.LITERS_PER_GALLON : 0f)
                    : q * LauncherPrefs.LITERS_PER_GALLON;
            if (liters <= 0f) {
                preview[0].setText(mode[0] == 0 && pr <= 0 ? "Ingresa el precio por galón" : "Elige o escribe una cantidad");
                return;
            }
            float total = a.liters() + liters;
            String s = "≈ " + one(liters) + " L  →  quedarán " + one(Math.min(total, LauncherPrefs.TANK_L)) + " L";
            if (total > LauncherPrefs.TANK_L) s += "  (tanque lleno, tope " + (int) LauncherPrefs.TANK_L + " L)";
            preview[0].setText(s);
        };
        amount.addTextChangedListener(new Watcher(update[0]));
        price.addTextChangedListener(new Watcher(update[0]));

        final Runnable[] buildQuick = new Runnable[1];
        buildQuick[0] = () -> {
            quickRow.removeAllViews();
            String[] names = mode[0] == 0 ? new String[]{"$5", "$10", "$20"}
                    : mode[0] == 1 ? new String[]{"1 Gal", "3 Gal", "5 Gal"}
                    : new String[]{"10 L (¼)", "20 L (½)", "30 L (¾)"};
            final String[] values = mode[0] == 0 ? new String[]{"5", "10", "20"}
                    : mode[0] == 1 ? new String[]{"1", "3", "5"}
                    : new String[]{"10", "20", "30"};
            int btnColor = mode[0] == 2 ? BLUE : AMBER;
            for (int i = 0; i < 3; i++) {
                final String v = values[i];
                Button b = sd.button(names[i], btnColor, v1 -> {
                    amount.setText(v);
                    amount.setSelection(amount.getText().length());
                });
                sd.add(quickRow, b);
            }
            String fourthLabel = mode[0] == 2 ? "40 L" : "Otro";
            Button fourth = sd.button(fourthLabel, AMBER, v1 -> {
                if (mode[0] == 2) {
                    amount.setText("40");
                    amount.setSelection(amount.getText().length());
                } else {
                    amount.setText("");
                    amount.requestFocus();
                    InputMethodManager imm = (InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(amount, 0);
                }
            });
            sd.add(quickRow, fourth);
        };
        buildQuick[0].run();

        final Runnable applyModeUi = () -> {
            sd.select(bDol, mode[0] == 0, GREEN);
            sd.select(bGal, mode[0] == 1, GREEN);
            sd.select(bSet, mode[0] == 2, BLUE);
            boolean isManual = mode[0] == 2;
            amountLabel.setText(mode[0] == 0 ? "Cantidad a cargar (USD)"
                    : mode[0] == 1 ? "Cantidad a cargar (Galones)"
                    : "Cantidad actual en el depósito (0 - 40 L)");
            priceLabel.setVisibility(isManual ? View.GONE : View.VISIBLE);
            price.setVisibility(isManual ? View.GONE : View.VISIBLE);
            if (isManual) {
                amount.setText(one(a.liters()));
                amount.setSelection(amount.getText().length());
            } else {
                amount.setText("");
            }
            buildQuick[0].run();
            update[0].run();
        };

        bDol.setOnClickListener(v -> { mode[0] = 0; applyModeUi.run(); });
        bGal.setOnClickListener(v -> { mode[0] = 1; applyModeUi.run(); });
        bSet.setOnClickListener(v -> { mode[0] = 2; applyModeUi.run(); });

        LinearLayout actions = sd.row();
        sd.add(actions, sd.button("Cancelar", RED, v -> sd.dismiss()));
        sd.add(actions, sd.button("Reiniciar a 0 L", AMBER, v -> {
            final SakuraDialog cf = new SakuraDialog(a, "Reiniciar combustible", 0.48f);
            cf.label("¿Poner el nivel del depósito en 0.0 L? No borra el historial mensual.");
            LinearLayout r = cf.row();
            cf.add(r, cf.button("Cancelar", BLUE, v1 -> cf.dismiss()));
            cf.add(r, cf.button("Sí, poner en 0 L", RED, v1 -> {
                a.setFuelLevel(0f);
                cf.dismiss();
                sd.dismiss();
            }));
            cf.show();
        }));
        sd.add(actions, sd.button("Guardar", GREEN, v -> {
            float q = num(amount);
            if (mode[0] == 2) {
                if (amount.getText().toString().trim().isEmpty()) {
                    update[0].run();
                    return;
                }
                a.setFuelLevel(q);
                sd.dismiss();
                return;
            }
            float pr = num(price);
            float liters = mode[0] == 0
                    ? (pr > 0 ? q / pr * LauncherPrefs.LITERS_PER_GALLON : 0f)
                    : q * LauncherPrefs.LITERS_PER_GALLON;
            if (liters <= 0f) {
                update[0].run();
                return;
            }
            a.addFuel(liters, pr, mode[0] == 0 ? q : q * pr);
            sd.dismiss();
        }));

        update[0].run();
        sd.show();
    }

    // ---------- Odometro y aceite ----------

    static void showOdometer(final WebHomeActivity a) {
        final SakuraDialog sd = new SakuraDialog(a, "Odómetro y aceite", 0.58f);
        final int flags = InputType.TYPE_CLASS_NUMBER;

        sd.label("Kilometraje actual (km)");
        final EditText cur = sd.input("km actual", String.valueOf(Odometer.currentKm(a)), flags);
        sd.label("Km del último cambio de aceite");
        final EditText last = sd.input("km del último cambio", String.valueOf(Odometer.lastChangeKm(a)), flags);
        sd.label("Intervalo entre cambios (km)");
        final EditText interval = sd.input("intervalo", String.valueOf(Odometer.intervalKm(a)), flags);
        final TextView info = sd.label("");
        info.setTextColor(0xFF9FE8FF);

        final Runnable update = () -> {
            int c = intOf(cur, Odometer.currentKm(a));
            int l = intOf(last, c);
            int i = intOf(interval, Odometer.DEFAULT_INTERVAL_KM);
            int remaining = l + i - c;
            info.setText(remaining >= 0
                    ? "Faltan " + remaining + " km para el próximo cambio"
                    : "Aceite vencido hace " + (-remaining) + " km");
        };
        Watcher w = new Watcher(update);
        cur.addTextChangedListener(w);
        last.addTextChangedListener(w);
        interval.addTextChangedListener(w);
        update.run();

        LinearLayout actions = sd.row();
        sd.add(actions, sd.button("Cancelar", RED, v -> sd.dismiss()));
        sd.add(actions, sd.button("Guardar", GREEN, v -> {
            int c = Math.max(0, intOf(cur, Odometer.currentKm(a)));
            int l = Math.max(0, intOf(last, c));
            int i = Math.max(1, intOf(interval, Odometer.DEFAULT_INTERVAL_KM));
            Odometer.setCurrentKm(a, c);
            Odometer.setLastChangeKm(a, l);
            Odometer.setIntervalKm(a, i);
            a.onOdometerEdited();
            sd.dismiss();
        }));
        sd.show();
    }

    // ---------- Selector de auto ----------

    static String variantLabel(String v) {
        if (v == null) return "Clásico";
        switch (v) {
            case "carnaval": return "Carnaval";
            case "amor": return "San Valentín";
            case "halloween": return "Halloween";
            case "navidad": return "Navidad";
            case "anio_viejo": return "Año Viejo";
            case "anio_nuevo": return "Año Nuevo";
            default: return "Clásico";
        }
    }

    static String variantDates(String v) {
        if (v == null) return "Resto del año";
        switch (v) {
            case "carnaval": return "5 – 9 Febrero";
            case "amor": return "10 – 16 Febrero";
            case "halloween": return "1 Oct – 1 Nov";
            case "navidad": return "1 – 25 Diciembre";
            case "anio_viejo": return "26 – 31 Diciembre";
            case "anio_nuevo": return "1 – 6 Enero";
            default: return "Resto del año";
        }
    }

    /** Las 7 variantes del auto con vista previa real y rango de fechas automaticas. */
    static void showCarPicker(final WebHomeActivity a) {
        final SakuraDialog sd = new SakuraDialog(a, "Variante del auto", 0.78f);
        final String today = LauncherPrefs.variantForDate(java.util.Calendar.getInstance());
        sd.label("Actual: " + variantLabel(a.prefs.effectiveCarVariant())
                + (a.prefs.carAuto() ? "  ·  Automático (hoy: " + variantLabel(today) + ")" : "  ·  Fijado manualmente"));

        final Button auto = sd.fullButton("Automático por fecha  (hoy: " + variantLabel(today) + ")", GREEN, null);
        final String[] names = LauncherPrefs.CAR_VARIANTS;
        final List<LinearLayout> cards = new ArrayList<>();
        final boolean isAuto = a.prefs.carAuto();
        sd.select(auto, isAuto, GREEN);

        auto.setOnClickListener(x -> {
            a.prefs.setCarAuto(true);
            a.refreshCar();
            sd.dismiss();
        });

        sd.label("Elige un diseño manual (se muestran sus fechas automáticas):");
        LinearLayout row = null;
        for (int i = 0; i < names.length; i++) {
            if (i % 2 == 0) row = sd.row();
            final String v = names[i];
            boolean selected = !isAuto && v.equals(a.prefs.carVariant());
            boolean isToday = v.equals(today);

            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(sd.px(10), sd.px(8), sd.px(10), sd.px(8));
            card.setClickable(true);
            card.setBackground(SakuraDialog.pill(
                    selected ? 0xCCFFB020 : (isToday ? 0x2806D6A0 : 0x1EFFFFFF),
                    selected ? Color.WHITE : (isToday ? GREEN : AMBER),
                    sd.px(14), sd.px(selected ? 2.5f : 1.5f)));

            ImageView thumb = new ImageView(a);
            android.graphics.Bitmap preview = a.loadCarPreviewBitmap(v, true);
            if (preview != null) thumb.setImageBitmap(preview);
            thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            thumb.setBackground(SakuraDialog.pill(0x55000000, 0x33FFFFFF, sd.px(10), sd.px(1)));
            thumb.setPadding(sd.px(4), sd.px(4), sd.px(4), sd.px(4));
            LinearLayout.LayoutParams lpThumb = new LinearLayout.LayoutParams(sd.px(116), sd.px(66));
            lpThumb.setMargins(0, 0, sd.px(10), 0);
            card.addView(thumb, lpThumb);

            LinearLayout info = new LinearLayout(a);
            info.setOrientation(LinearLayout.VERTICAL);

            TextView tvName = new TextView(a);
            tvName.setText(variantLabel(v));
            tvName.setTextColor(Color.WHITE);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            info.addView(tvName);

            TextView tvDates = new TextView(a);
            tvDates.setText(variantDates(v) + (isToday ? "  ·  Hoy" : ""));
            tvDates.setTextColor(selected ? 0xFF1A1038 : (isToday ? 0xFF7FFFD4 : 0xFFC8D4EE));
            tvDates.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            if (isToday) tvDates.setTypeface(Typeface.DEFAULT_BOLD);
            tvDates.setPadding(0, sd.px(2), 0, 0);
            info.addView(tvDates);

            card.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            card.setOnClickListener(x -> {
                a.prefs.setCarAuto(false);
                a.prefs.setCarVariant(v);
                a.refreshCar();
                sd.dismiss();
            });
            cards.add(card);
            sd.add(row, card);
        }
        if (names.length % 2 == 1 && row != null) {
            sd.add(row, new View(a));
        }
        sd.fullButton("Cerrar", RED, v -> sd.dismiss());
        sd.show();
    }

    // ---------- Ajustes del launcher ----------

    static void showSettings(final WebHomeActivity a) {
        SettingsDialog.show(a);
    }

    static void showRemotePanel(final WebHomeActivity a) {
        SettingsDialog.showRemoteTab(a);
    }

    static void showZipImporter(final WebHomeActivity a) {
        final SakuraDialog sd = new SakuraDialog(a, "Importar pack (.zip)", 0.58f);
        java.util.List<java.io.File> zips = RemoteManager.findAvailableZipPacks();
        if (zips.isEmpty()) {
            sd.label("No se encontraron archivos .zip en Descargas ni en memorias USB.\n\n"
                    + "Copia el archivo (ej. aveo_pack.zip) a Descargas o a un pendrive USB y vuelve a intentarlo.");
        } else {
            sd.label("Selecciona el paquete de vehículo a instalar:");
            for (final java.io.File f : zips) {
                long kb = Math.max(1L, f.length() / 1024L);
                sd.fullButton(f.getName() + " (" + kb + " KB)", GREEN, v -> {
                    boolean ok = RemoteManager.importLocalZip(f, a.prefs);
                    if (ok) {
                        a.reloadPackAndTheme();
                        android.widget.Toast.makeText(a, "Pack aplicado: " + f.getName(),
                                android.widget.Toast.LENGTH_LONG).show();
                        sd.dismiss();
                    } else {
                        android.widget.Toast.makeText(a, "El ZIP no contiene imágenes válidas",
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                });
            }
        }
        sd.fullButton("Cerrar", RED, v -> sd.dismiss());
        sd.show();
    }

    static void showAppDrawer(final WebHomeActivity a) {
        AppDrawerDialog.show(a);
    }

    static void showNavChooser(final WebHomeActivity a) {
        final SakuraDialog sd = new SakuraDialog(a, "Navegador GPS", 0.56f);
        sd.label("Elige la aplicación de navegación predeterminada:");
        LinearLayout row = sd.row();
        Button bWaze = sd.button("Waze", GREEN, v -> {
            a.prefs.setNavApp(LauncherPrefs.NAV_WAZE);
            a.updateNavBadge();
            sd.dismiss();
            android.content.Intent i = a.getPackageManager().getLaunchIntentForPackage("com.waze");
            if (i != null) a.startActivity(i);
        });
        Button bMaps = sd.button("Google Maps", GREEN, v -> {
            a.prefs.setNavApp(LauncherPrefs.NAV_MAPS);
            a.updateNavBadge();
            sd.dismiss();
            android.content.Intent i = a.getPackageManager().getLaunchIntentForPackage("com.google.android.apps.maps");
            if (i != null) a.startActivity(i);
        });
        boolean isMaps = LauncherPrefs.NAV_MAPS.equals(a.prefs.navApp());
        sd.select(bWaze, !isMaps, GREEN);
        sd.select(bMaps, isMaps, GREEN);
        sd.add(row, bWaze);
        sd.add(row, bMaps);
        sd.fullButton("Cerrar", RED, v -> sd.dismiss());
        sd.show();
    }

    static void confirmTripReset(final WebHomeActivity a) {
        final SakuraDialog sd = new SakuraDialog(a, "Reiniciar viaje (Trip)", 0.54f);
        sd.label("¿Deseas poner en 0.0 km el contador del viaje actual?");
        LinearLayout row = sd.row();
        sd.add(row, sd.button("Cancelar", RED, v -> sd.dismiss()));
        sd.add(row, sd.button("Reiniciar", GREEN, v -> {
            a.resetTrip();
            sd.dismiss();
        }));
        sd.show();
    }

    static void showNotificationAccess(final WebHomeActivity a, final Runnable onContinue) {
        final SakuraDialog sd = new SakuraDialog(a, "Permiso multimedia", 0.62f);
        sd.label("Para mostrar la carátula, título y controlar Spotify o música externa, activa el acceso a notificaciones para Inicio.");
        LinearLayout row = sd.row();
        sd.add(row, sd.button("Más tarde", AMBER, v -> {
            sd.dismiss();
            if (onContinue != null) onContinue.run();
        }));
        sd.add(row, sd.button("Configurar permiso", GREEN, v -> {
            sd.dismiss();
            a.openNotificationListenerSettings();
        }));
        sd.show();
    }

    static SakuraDialog showDriverPrompt(final WebHomeActivity a) {
        final SakuraDialog sd = new SakuraDialog(a, "¿Quién conduce hoy?", 0.60f);
        sd.label("Elige el conductor para iniciar el saludo y su música:");
        int count = a.prefs.driverCount();
        int activeIdx = a.prefs.activeDriverIndex();
        LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            if (i % 2 == 0) row = sd.row();
            final int idx = i;
            String name = a.prefs.driverName(i);
            String srcTag = LauncherPrefs.SRC_BT.equals(a.prefs.driverSource(i)) ? "BT" : "Local";
            Button b = sd.button(name + "  ·  " + srcTag, AMBER, v -> {
                sd.dismiss();
                a.onDriverChosen(idx);
            });
            sd.select(b, i == activeIdx, AMBER);
            sd.add(row, b);
        }
        if (count % 2 == 1 && count > 1 && row != null) {
            sd.add(row, new View(a));
        }
        sd.fullButton("Cerrar", RED, v -> sd.dismiss());
        sd.show();
        return sd;
    }

}
