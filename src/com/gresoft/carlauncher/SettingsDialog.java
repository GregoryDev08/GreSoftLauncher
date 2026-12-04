package com.gresoft.carlauncher;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Panel panoramico de configuracion con barra lateral de 5 categorias, descripciones detalladas,
 * ficha de informacion/licencia, boton OTA luminoso condicional y tarjeta de soporte GreSoft con QR.
 */
final class SettingsDialog {

    private static final int PINK   = SakuraDialog.PINK;
    private static final int PANEL  = SakuraDialog.PANEL;
    private static final int BLUE   = 0xFF4CC9F0;
    private static final int GREEN  = 0xFF06D6A0;
    private static final int AMBER  = 0xFFFFB703;
    private static final int RED    = 0xFFEF476F;
    private static final int CARD   = 0x20FFFFFF;
    private static final int MUTED  = 0xFFC2CCE6;

    private final WebHomeActivity a;
    private final Dialog dialog;
    private final float density;
    private final LinearLayout rightHost;
    private final ScrollView rightScroll;
    private final LinearLayout[] navTabs = new LinearLayout[5];
    private final TextView[] navTitles = new TextView[5];
    private final TextView[] navSubs = new TextView[5];
    private final int[] tabColors = {PINK, BLUE, AMBER, 0xFFB5179E, GREEN};
    private TextView otaSidebarBadge;

    private SettingsDialog(WebHomeActivity activity, int initialTab) {
        this.a = activity;
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        this.density = dm.density;

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(a);
        root.setBackground(SakuraDialog.pill(PANEL, PINK, px(24), px(3)));

        ImageView flBottom = new ImageView(a);
        flBottom.setImageResource(R.drawable.sakura_flower);
        flBottom.setAlpha(0.35f);
        flBottom.setRotation(-15f);
        FrameLayout.LayoutParams lpBottom = new FrameLayout.LayoutParams(px(88), px(88),
                Gravity.BOTTOM | Gravity.START);
        lpBottom.setMargins(px(8), 0, 0, px(8));
        root.addView(flBottom, lpBottom);

        ImageView flTop = new ImageView(a);
        flTop.setImageResource(R.drawable.sakura_flower);
        flTop.setAlpha(0.90f);
        flTop.setRotation(18f);
        FrameLayout.LayoutParams lpTop = new FrameLayout.LayoutParams(px(52), px(52),
                Gravity.TOP | Gravity.END);
        lpTop.setMargins(0, px(10), px(68), 0);
        root.addView(flTop, lpTop);

        FrameLayout.LayoutParams lpClose = new FrameLayout.LayoutParams(px(44), px(44),
                Gravity.TOP | Gravity.END);
        lpClose.setMargins(0, px(12), px(14), 0);
        root.addView(SakuraDialog.closeButton(a, dialog), lpClose);

        LinearLayout mainCol = new LinearLayout(a);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.setPadding(px(22), px(16), px(22), px(16));

        TextView title = txt("Configuración · GreSoft Automotive", 22, true, Color.WHITE);
        title.setPadding(0, 0, px(120), 0);
        mainCol.addView(title);

        TextView subtitle = txt("Ajustes del vehículo, telemetría, nube y soporte técnico", 13, false, MUTED);
        subtitle.setPadding(0, px(2), px(120), px(10));
        mainCol.addView(subtitle);

        LinearLayout bodyRow = new LinearLayout(a);
        bodyRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lpBody = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        mainCol.addView(bodyRow, lpBody);

        LinearLayout sidebar = new LinearLayout(a);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setPadding(0, 0, px(12), 0);
        LinearLayout.LayoutParams lpSide = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 0.28f);
        bodyRow.addView(sidebar, lpSide);

        String[] names = {
            "Apariencia",
            "Conducción",
            "Vehículo",
            "Audio y Red",
            "Sistema y OTA"
        };
        String[] descs = {
            "Tema y diseño del auto",
            "SCV, placa, GPS y piloto",
            "Aceite, tanque y reportes",
            "DSP, Bluetooth y permisos",
            "Licencia, nube y GreSoft"
        };

        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(a);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPadding(px(14), px(9), px(12), px(9));
            tab.setClickable(true);
            tab.setOnClickListener(v -> selectTab(idx));

            LinearLayout titleRow = new LinearLayout(a);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView tvTitle = txt(names[i], 16, true, Color.WHITE);
            LinearLayout.LayoutParams lpTt = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            titleRow.addView(tvTitle, lpTt);

            if (i == 4) {
                otaSidebarBadge = txt("NUEVO", 10, true, 0xFF072B1E);
                otaSidebarBadge.setBackground(SakuraDialog.pill(0xFF00FFA3, 0xFF00FFA3, px(8), 0));
                otaSidebarBadge.setPadding(px(6), px(2), px(6), px(2));
                otaSidebarBadge.setVisibility(hasPendingOta() ? View.VISIBLE : View.GONE);
                titleRow.addView(otaSidebarBadge);
            }

            TextView tvSub = txt(descs[i], 11.5f, false, MUTED);
            tvSub.setPadding(0, px(2), 0, 0);

            tab.addView(titleRow);
            tab.addView(tvSub);

            LinearLayout.LayoutParams lpTab = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
            lpTab.setMargins(0, i == 0 ? 0 : px(5), 0, i == 4 ? 0 : px(5));
            sidebar.addView(tab, lpTab);

            navTabs[i] = tab;
            navTitles[i] = tvTitle;
            navSubs[i] = tvSub;
        }

        FrameLayout rightWrap = new FrameLayout(a);
        rightWrap.setBackground(SakuraDialog.pill(0x14000000, 0x33FFFFFF, px(18), px(1)));
        rightWrap.setPadding(px(14), px(12), px(14), px(12));
        LinearLayout.LayoutParams lpRight = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 0.72f);
        bodyRow.addView(rightWrap, lpRight);

        rightScroll = new ScrollView(a);
        rightScroll.setVerticalScrollBarEnabled(true);
        rightHost = new LinearLayout(a);
        rightHost.setOrientation(LinearLayout.VERTICAL);
        rightScroll.addView(rightHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        rightWrap.addView(rightScroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        root.addView(mainCol, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
            w.setLayout((int) (dm.widthPixels * 0.90f), (int) (dm.heightPixels * 0.88f));
            w.setDimAmount(0.68f);
        }

        selectTab(initialTab);
    }

    static void show(WebHomeActivity a) {
        if (a == null || a.isFinishing()) return;
        int cur = RemoteManager.currentVersionCode(a);
        boolean otaReady = a.prefs.otaAvailableCode() > cur && !a.prefs.otaApkUrl().isEmpty();
        new SettingsDialog(a, otaReady ? 4 : 0).dialog.show();
    }

    static void showRemoteTab(WebHomeActivity a) {
        if (a == null || a.isFinishing()) return;
        new SettingsDialog(a, 4).dialog.show();
    }

    private boolean hasPendingOta() {
        int cur = RemoteManager.currentVersionCode(a);
        return a.prefs.otaAvailableCode() > cur && !a.prefs.otaApkUrl().isEmpty();
    }

    private void selectTab(int idx) {
        for (int i = 0; i < 5; i++) {
            boolean sel = (i == idx);
            int c = tabColors[i];
            int fill = sel ? ((c & 0x00FFFFFF) | 0x44000000) : 0x16FFFFFF;
            int stroke = sel ? c : 0x26FFFFFF;
            navTabs[i].setBackground(SakuraDialog.pill(fill, stroke, px(14), px(sel ? 2.5f : 1f)));
            navTitles[i].setTextColor(sel ? Color.WHITE : 0xFFD8E0F5);
            navSubs[i].setTextColor(sel ? 0xFFFFFFFF : 0x99B8C2E0);
        }

        rightHost.removeAllViews();
        rightScroll.scrollTo(0, 0);

        switch (idx) {
            case 0: buildAppearanceTab(); break;
            case 1: buildDrivingTab(); break;
            case 2: buildVehicleTab(); break;
            case 3: buildAudioNetTab(); break;
            case 4: buildSystemOtaTab(); break;
        }
    }

    // ---------- Pestaña 1: Apariencia y Vehiculo ----------

    private void buildAppearanceTab() {
        LinearLayout c1 = card("Iluminación y tema de pantalla",
                "En modo Automático el launcher cambia entre día y noche según el encendido de luces del vehículo; también puedes fijarlo manualmente.");
        LinearLayout row = row(c1);
        final Button bAuto = pillBtn("Automático (Luces)", BLUE, null);
        final Button bDay  = pillBtn("Manual Día", BLUE, null);
        final Button bNight = pillBtn("Manual Noche", BLUE, null);
        addWeighted(row, bAuto);
        addWeighted(row, bDay);
        addWeighted(row, bNight);

        final Runnable paint = () -> {
            String m = a.prefs.themeMode();
            setBtnSelected(bAuto, LauncherPrefs.THEME_AUTO.equals(m), BLUE);
            setBtnSelected(bDay, LauncherPrefs.THEME_DAY.equals(m), BLUE);
            setBtnSelected(bNight, LauncherPrefs.THEME_NIGHT.equals(m), BLUE);
        };
        bAuto.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_AUTO); paint.run(); a.applyTheme(); });
        bDay.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_DAY); paint.run(); a.applyTheme(); });
        bNight.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_NIGHT); paint.run(); a.applyTheme(); });
        paint.run();

        String activeDesc = RemoteManager.hasExternalPack()
                ? "Pack externo instalado: v" + a.prefs.packVersion() + " (cargado desde almacenamiento local)."
                : "Diseño original del Corsa · Variante actual: " + HomeDialogs.variantLabel(a.prefs.effectiveCarVariant())
                  + (a.prefs.carAuto() ? " (automático por fecha)." : " (fijada manualmente).");
        LinearLayout c2 = card("Diseño y variantes del vehículo", activeDesc);

        LinearLayout r2 = row(c2);
        addWeighted(r2, pillBtn("Variantes por fecha / manual", AMBER, v -> {
            dialog.dismiss();
            HomeDialogs.showCarPicker(a);
        }));
        addWeighted(r2, pillBtn("Importar pack (.zip)", GREEN, v -> {
            dialog.dismiss();
            HomeDialogs.showZipImporter(a);
        }));

        if (RemoteManager.hasExternalPack()) {
            Button restore = fullBtn(c2, "Restaurar gráficos originales del Corsa", RED, v -> {
                RemoteManager.clearExternalPack(a.prefs);
                a.reloadPackAndTheme();
                Toast.makeText(a, "Gráficos originales restaurados", Toast.LENGTH_SHORT).show();
                selectTab(0);
            });
            restore.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        }
    }

    // ---------- Pestaña 2: Conduccion y Alertas ----------

    private void buildDrivingTab() {
        LinearLayout c1 = card("Volumen automático por velocidad (SCV)",
                "Compensa el ruido del motor y viento en carretera: sube +3 niveles al superar 60 km/h (2.5 s), +5 niveles sobre 85 km/h y restaura el nivel original al bajar de 45 km/h.");
        LinearLayout r1 = row(c1);
        final Button scvOn = pillBtn("Activado", GREEN, null);
        final Button scvOff = pillBtn("Desactivado", GREEN, null);
        addWeighted(r1, scvOn);
        addWeighted(r1, scvOff);
        final Runnable paintScv = () -> {
            boolean on = a.prefs.scvEnabled();
            setBtnSelected(scvOn, on, GREEN);
            setBtnSelected(scvOff, !on, GREEN);
        };
        scvOn.setOnClickListener(v -> { a.prefs.setScvEnabled(true); paintScv.run(); });
        scvOff.setOnClickListener(v -> { a.prefs.setScvEnabled(false); a.onScvChanged(); paintScv.run(); });
        paintScv.run();

        LinearLayout c2 = card("Conductor activo",
                "Asigna los kilómetros recorridos en los reportes mensuales de estadística al conductor seleccionado.");
        LinearLayout r2 = row(c2);
        final String d1Name = a.prefs.driver1();
        final String d2Name = a.prefs.driver2();
        final Button bD1 = pillBtn(d1Name, AMBER, null);
        final Button bD2 = pillBtn(d2Name, AMBER, null);
        addWeighted(r2, bD1);
        addWeighted(r2, bD2);
        final Runnable paintDrv = () -> {
            String cur = a.prefs.driver();
            boolean isSecond = LauncherPrefs.DRIVER_SILVIA.equals(cur) || d2Name.equals(cur);
            setBtnSelected(bD1, !isSecond, AMBER);
            setBtnSelected(bD2, isSecond, AMBER);
        };
        bD1.setOnClickListener(v -> { a.prefs.setDriver(LauncherPrefs.DRIVER_GREGORY); paintDrv.run(); });
        bD2.setOnClickListener(v -> { a.prefs.setDriver(LauncherPrefs.DRIVER_SILVIA); paintDrv.run(); });
        paintDrv.run();

        LinearLayout c3 = card("Pico y Placa (Quito)",
                "Marca automáticamente con una insignia P en el calendario los días de restricción vehicular según el último dígito de tu placa.");
        LinearLayout r3 = row(c3);
        final Button pOn = pillBtn("Activado", BLUE, null);
        final Button pOff = pillBtn("Desactivado", BLUE, null);
        addWeighted(r3, pOn);
        addWeighted(r3, pOff);

        final TextView picoDetail = txt("", 13, true, 0xFF9FE8FF);
        picoDetail.setPadding(0, px(4), 0, px(4));
        c3.addView(picoDetail);

        final Button[] digits = new Button[10];
        LinearLayout dRow = null;
        for (int i = 0; i < 10; i++) {
            if (i % 5 == 0) dRow = row(c3);
            Button db = pillBtn(String.valueOf(i), AMBER, null);
            db.setMinHeight(px(40));
            db.setMinimumHeight(px(40));
            db.setPadding(px(4), px(6), px(4), px(6));
            digits[i] = db;
            addWeighted(dRow, db);
        }

        final Runnable paintPico = () -> {
            boolean on = a.prefs.picoEnabled();
            int sel = a.prefs.picoDigit();
            setBtnSelected(pOn, on, BLUE);
            setBtnSelected(pOff, !on, BLUE);
            for (int i = 0; i < 10; i++) {
                digits[i].setEnabled(on);
                digits[i].setAlpha(on ? 1f : 0.35f);
                setBtnSelected(digits[i], on && i == sel, AMBER);
            }
            picoDetail.setText(on
                    ? "Placa terminada en " + sel + ": restricción los " + picoDayName(sel) + " (06:00–09:30 y 16:00–20:00)."
                    : "Alerta desactivada en el calendario.");
        };
        pOn.setOnClickListener(v -> { a.prefs.setPicoEnabled(true); paintPico.run(); });
        pOff.setOnClickListener(v -> { a.prefs.setPicoEnabled(false); paintPico.run(); });
        for (int i = 0; i < 10; i++) {
            final int dg = i;
            digits[i].setOnClickListener(v -> { a.prefs.setPicoDigit(dg); paintPico.run(); });
        }
        paintPico.run();

        LinearLayout c4 = card("Navegador GPS predeterminado",
                "Elige la aplicación de mapas que se abrirá al pulsar el acceso directo de navegación o el minimapa principal.");
        LinearLayout r4 = row(c4);
        final Button nWaze = pillBtn("Waze", GREEN, null);
        final Button nMaps = pillBtn("Google Maps", GREEN, null);
        addWeighted(r4, nWaze);
        addWeighted(r4, nMaps);
        final Runnable paintNav = () -> {
            boolean maps = LauncherPrefs.NAV_MAPS.equals(a.prefs.navApp());
            setBtnSelected(nWaze, !maps, GREEN);
            setBtnSelected(nMaps, maps, GREEN);
        };
        nWaze.setOnClickListener(v -> { a.prefs.setNavApp(LauncherPrefs.NAV_WAZE); paintNav.run(); a.updateNavBadge(); });
        nMaps.setOnClickListener(v -> { a.prefs.setNavApp(LauncherPrefs.NAV_MAPS); paintNav.run(); a.updateNavBadge(); });
        paintNav.run();
    }

    private static String picoDayName(int digit) {
        switch (digit) {
            case 1: case 2: return "Lunes";
            case 3: case 4: return "Martes";
            case 5: case 6: return "Miércoles";
            case 7: case 8: return "Jueves";
            default: return "Viernes";
        }
    }

    // ---------- Pestaña 3: Mantenimiento y Vehiculo ----------

    private void buildVehicleTab() {
        int curKm = Odometer.currentKm(a);
        int remKm = Odometer.lastChangeKm(a) + Odometer.intervalKm(a) - curKm;
        String odoBadge = remKm >= 0
                ? "Odómetro: " + curKm + " km · Faltan " + remKm + " km para cambio"
                : "Odómetro: " + curKm + " km · ¡Aceite vencido hace " + (-remKm) + " km!";

        LinearLayout c1 = card("Odómetro y mantenimiento de aceite",
                "Calibra el kilometraje acumulado del tablero y define cada cuántos kilómetros corresponde el cambio de aceite.");
        c1.addView(badge(odoBadge, remKm >= 0 ? GREEN : RED));
        fullBtn(c1, "Calibrar odómetro y aceite", AMBER, v -> {
            dialog.dismiss();
            HomeDialogs.showOdometer(a);
        });

        String fuelBadge = String.format(Locale.US, "Tanque estimado: %.1f L / %.0f L · Tarifa: $%.2f / gal",
                a.prefs.liters(), a.prefs.tankCapacity(), a.prefs.price());
        LinearLayout c2 = card("Nivel y consumo de combustible",
                "Registra recargas en dólares o galones, actualiza el precio del combustible o ajusta los litros reales en tanque.");
        c2.addView(badge(fuelBadge, BLUE));
        fullBtn(c2, "Registrar recarga / calibrar tanque", BLUE, v -> {
            dialog.dismiss();
            HomeDialogs.showFuel(a);
        });

        LinearLayout c3 = card("Calendario y reportes mensuales (PNG)",
                "Revisa feriados de Ecuador, notas diarias y exporta el resumen estadístico del mes anterior o actual.");
        fullBtn(c3, "Abrir Calendario y Reportes", GREEN, v -> {
            dialog.dismiss();
            CalendarDialog.show(a);
        });
    }

    // ---------- Pestaña 4: Audio y Red ----------

    private void buildAudioNetTab() {
        boolean notifOk = isNotificationListenerEnabled();
        LinearLayout c2 = card("Permiso de reproductor multimedia",
                "Necesario para mostrar carátulas, nombre de canción y controlar Spotify o reproductores externos desde el inicio.");
        c2.addView(badge(notifOk ? "Estado: PERMISO CONCEDIDO" : "Estado: PERMISO PENDIENTE DE ACTIVAR",
                notifOk ? GREEN : RED));
        fullBtn(c2, "Configurar acceso a notificaciones", notifOk ? GREEN : AMBER, v -> {
            dialog.dismiss();
            a.openNotificationListenerSettings();
        });

        LinearLayout c3 = card("Ajustes nativos del radio Android",
                "Accede a la configuración general del sistema para conectar Wi-Fi, cambiar hora o revisar almacenamiento.");
        fullBtn(c3, "Abrir Ajustes de Android", 0xFF9B5DE5, v -> {
            dialog.dismiss();
            a.startActivity(new Intent(Settings.ACTION_SETTINGS));
        });
    }

    private boolean isNotificationListenerEnabled() {
        try {
            String flat = Settings.Secure.getString(a.getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(a.getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- Pestaña 5: Sistema, Nube (OTA) e Informacion GreSoft ----------

    private void buildSystemOtaTab() {
        final String devId = a.prefs.deviceId(a);
        final int curCode = RemoteManager.currentVersionCode(a);
        final String curName = RemoteManager.currentVersionName(a);

        // 1. Tarjeta OTA condicional con relleno e iluminacion pulsante (solo visible si hay nueva version)
        final LinearLayout otaCard = new LinearLayout(a);
        otaCard.setOrientation(LinearLayout.VERTICAL);
        otaCard.setPadding(px(16), px(14), px(16), px(14));
        otaCard.setBackground(SakuraDialog.pill(0xCC094D38, 0xFF00FFA3, px(16), px(3)));
        LinearLayout.LayoutParams lpOta = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpOta.setMargins(0, 0, 0, px(12));
        rightHost.addView(otaCard, lpOta);

        TextView otaHeader = txt("ACTUALIZACIÓN DISPONIBLE EN LA NUBE", 12, true, 0xFF00FFA3);
        otaCard.addView(otaHeader);

        final TextView otaTitle = txt("", 18, true, Color.WHITE);
        otaTitle.setPadding(0, px(2), 0, px(2));
        otaCard.addView(otaTitle);

        final TextView otaNotesTv = txt("", 13.5f, false, 0xFFE6FFF6);
        otaNotesTv.setPadding(0, 0, 0, px(8));
        otaCard.addView(otaNotesTv);

        final Button btnInstallOta = new Button(a);
        btnInstallOta.setAllCaps(false);
        btnInstallOta.setTextColor(0xFF04261B);
        btnInstallOta.setTypeface(Typeface.DEFAULT_BOLD);
        btnInstallOta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        btnInstallOta.setPadding(px(14), px(12), px(14), px(12));
        btnInstallOta.setBackground(SakuraDialog.pill(0xFF00FFA3, Color.WHITE, px(14), px(2)));
        otaCard.addView(btnInstallOta, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final ObjectAnimator glowAnim = ObjectAnimator.ofFloat(otaCard, "alpha", 0.78f, 1.0f);
        glowAnim.setDuration(850);
        glowAnim.setRepeatMode(ValueAnimator.REVERSE);
        glowAnim.setRepeatCount(ValueAnimator.INFINITE);

        // 2. Tarjeta de Informacion del Radio y Licencia
        LinearLayout infoCard = card("Información de la unidad y licencia",
                "Datos registrados en tiempo real para sincronización remota y soporte técnico.");

        final TextView statusChip = badge("", GREEN);
        infoCard.addView(statusChip);

        final TextView infoColLeft = txt("", 13.5f, false, Color.WHITE);
        final TextView infoColRight = txt("", 13.5f, false, Color.WHITE);
        LinearLayout infoGrid = new LinearLayout(a);
        infoGrid.setOrientation(LinearLayout.HORIZONTAL);
        infoGrid.setPadding(0, px(4), 0, px(6));
        LinearLayout.LayoutParams lpCol = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        infoGrid.addView(infoColLeft, lpCol);
        infoGrid.addView(infoColRight, lpCol);
        infoCard.addView(infoGrid);

        final Runnable refreshSystemUi = () -> {
            int otaCode = a.prefs.otaAvailableCode();
            String otaName = a.prefs.otaAvailableName();
            boolean updateAvailable = otaCode > curCode && !a.prefs.otaApkUrl().isEmpty();

            if (otaSidebarBadge != null) {
                otaSidebarBadge.setVisibility(updateAvailable ? View.VISIBLE : View.GONE);
            }

            if (updateAvailable) {
                otaCard.setVisibility(View.VISIBLE);
                otaTitle.setText("Nueva versión v" + otaName + " (Build " + otaCode + ") lista");
                String notes = a.prefs.otaNotes();
                otaNotesTv.setText(notes.isEmpty()
                        ? "Mejoras de rendimiento, estabilidad y nuevas funciones listas para instalar."
                        : "Novedades: " + notes);
                btnInstallOta.setText("Descargar e instalar v" + otaName);
                if (!glowAnim.isStarted()) glowAnim.start();
            } else {
                if (glowAnim.isStarted()) glowAnim.cancel();
                otaCard.setAlpha(1f);
                otaCard.setVisibility(View.GONE);
            }

            String lic = a.prefs.licenseStatus();
            boolean activeLic = "ACTIVO".equalsIgnoreCase(lic);
            statusChip.setText(updateAvailable
                    ? "Actualización v" + otaName + " disponible · Licencia " + lic
                    : "Sistema al día (v" + curName + ") · Licencia " + lic);
            statusChip.setTextColor(activeLic ? 0xFF00FFA3 : 0xFFFF8FA3);

            String client = a.prefs.clientName().isEmpty() ? "Sin asignar" : a.prefs.clientName();
            String packTxt = RemoteManager.hasExternalPack()
                    ? "Pack externo v" + a.prefs.packVersion()
                    : "Original Corsa";
            long lastMs = a.prefs.lastSyncTime();
            String syncTxt = lastMs == 0 ? "Nunca"
                    : new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(new Date(lastMs));

            infoColLeft.setText("ID del Radio: " + devId
                    + "\nCliente: " + client
                    + "\nLicencia: " + lic);
            infoColRight.setText("Versión app: v" + curName + " (code " + curCode + ")"
                    + "\nVehículo: " + packTxt
                    + "\nÚltima sinc.: " + syncTxt);
        };
        refreshSystemUi.run();

        btnInstallOta.setOnClickListener(v -> {
            btnInstallOta.setEnabled(false);
            btnInstallOta.setText("Descargando paquete APK...");
            RemoteManager.downloadAndInstallOta(a, a.prefs, (ok, msg) -> {
                btnInstallOta.setEnabled(true);
                refreshSystemUi.run();
                Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
            });
        });

        final Button btnSync = fullBtn(infoCard, "Sincronizar ahora con la nube", BLUE, null);
        btnSync.setOnClickListener(v -> {
            btnSync.setEnabled(false);
            btnSync.setText("Conectando con el servidor...");
            RemoteManager.syncNow(a, a.prefs, true, (ok, summary) -> {
                btnSync.setEnabled(true);
                btnSync.setText("Sincronizar ahora con la nube");
                refreshSystemUi.run();
                Toast.makeText(a, summary, Toast.LENGTH_LONG).show();
            });
        });

        // 3. Tarjeta de Contacto del Desarrollador (GreSoft Automotive) + QR escaneable
        LinearLayout devCard = card("GreSoft Automotive · Soporte y Desarrollo",
                "Escanea el código QR con tu celular para abrir WhatsApp con el ID de tu radio y cliente ya incluidos.");

        LinearLayout devRow = new LinearLayout(a);
        devRow.setOrientation(LinearLayout.HORIZONTAL);
        devRow.setGravity(Gravity.CENTER_VERTICAL);
        devRow.setPadding(0, px(4), 0, px(2));

        LinearLayout devInfo = new LinearLayout(a);
        devInfo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpDevInfo = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lpDevInfo.setMargins(0, 0, px(12), 0);

        TextView devBrand = txt("Desarrollado por Gregory", 16, true, 0xFFFF85B3);
        TextView devLines = txt("WhatsApp: 0999773926 (+593 99 977 3926)"
                + "\nCorreo: gtipan393@gmail.com"
                + "\nGitHub: github.com/GregoryDev08"
                + "\n\nToca el código QR para ampliarlo en pantalla.", 13.5f, false, Color.WHITE);
        devLines.setPadding(0, px(4), 0, 0);
        devInfo.addView(devBrand);
        devInfo.addView(devLines);
        devRow.addView(devInfo, lpDevInfo);

        final String qrUrl = buildSupportQrUrl(devId, a.prefs.clientName());
        final Bitmap qrBmp = QrCode.encodeToBitmap(qrUrl, px(136));

        FrameLayout qrFrame = new FrameLayout(a);
        qrFrame.setBackground(SakuraDialog.pill(Color.WHITE, PINK, px(14), px(2)));
        qrFrame.setPadding(px(8), px(8), px(8), px(8));
        ImageView qrView = new ImageView(a);
        BitmapDrawable qrDrawable = new BitmapDrawable(a.getResources(), qrBmp);
        qrDrawable.setFilterBitmap(false);
        qrView.setImageDrawable(qrDrawable);
        qrView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrFrame.addView(qrView, new FrameLayout.LayoutParams(px(124), px(124)));
        qrFrame.setClickable(true);
        qrFrame.setOnClickListener(v -> showEnlargedQr(qrUrl, devId));
        devRow.addView(qrFrame);

        devCard.addView(devRow);
    }

    private String buildSupportQrUrl(String devId, String clientName) {
        String client = (clientName == null || clientName.trim().isEmpty()) ? "Sin asignar" : clientName.trim();
        if (client.length() > 26) client = client.substring(0, 26);
        String msg = "Hola GreSoft, soporte CarLauncher - ID: " + devId + " - Cliente: " + client;
        try {
            String encoded = URLEncoder.encode(msg, "UTF-8").replace("+", "%20");
            return "https://wa.me/593999773926?text=" + encoded;
        } catch (Exception e) {
            return "https://wa.me/593999773926";
        }
    }

    private void showEnlargedQr(String qrUrl, String devId) {
        final SakuraDialog sd = new SakuraDialog(a, "Soporte GreSoft · ID " + devId, 0.52f);
        sd.label("Apunta la cámara de tu teléfono para abrir el chat directo en WhatsApp (0999773926):");
        FrameLayout box = new FrameLayout(a);
        box.setBackground(SakuraDialog.pill(Color.WHITE, PINK, px(18), px(3)));
        box.setPadding(px(14), px(14), px(14), px(14));
        Bitmap largeBmp = QrCode.encodeToBitmap(qrUrl, px(240));
        BitmapDrawable largeDrawable = new BitmapDrawable(a.getResources(), largeBmp);
        largeDrawable.setFilterBitmap(false);
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(largeDrawable);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        box.addView(iv, new FrameLayout.LayoutParams(px(230), px(230), Gravity.CENTER));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, px(8), 0, px(8));
        sd.content.addView(box, lp);
        sd.fullButton("Cerrar", RED, v -> sd.dismiss());
        sd.show();
    }

    // ---------- Helpers de construccion visual ----------

    private LinearLayout card(String title, String description) {
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(px(16), px(12), px(16), px(12));
        c.setBackground(SakuraDialog.pill(CARD, 0x33FFFFFF, px(16), px(1)));

        TextView tvT = txt(title, 17, true, Color.WHITE);
        c.addView(tvT);

        if (description != null && !description.isEmpty()) {
            TextView tvD = txt(description, 13, false, MUTED);
            tvD.setPadding(0, px(3), 0, px(8));
            c.addView(tvD);
        }

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, px(10));
        rightHost.addView(c, lp);
        return c;
    }

    private TextView badge(String text, int color) {
        TextView tv = txt(text, 13, true, Color.WHITE);
        int fill = (color & 0x00FFFFFF) | 0x38000000;
        tv.setBackground(SakuraDialog.pill(fill, color, px(10), px(1.5f)));
        tv.setPadding(px(10), px(6), px(10), px(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(2), 0, px(8));
        return tv;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(3), 0, px(3));
        parent.addView(r, lp);
        return r;
    }

    private void addWeighted(LinearLayout row, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(px(3), 0, px(3), 0);
        row.addView(v, lp);
    }

    private Button pillBtn(String text, int color, View.OnClickListener l) {
        Button b = new Button(a);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(px(10), px(10), px(10), px(10));
        b.setMinHeight(px(44));
        b.setMinimumHeight(px(44));
        setBtnSelected(b, false, color);
        if (l != null) b.setOnClickListener(l);
        return b;
    }

    private Button fullBtn(LinearLayout parent, String text, int color, View.OnClickListener l) {
        Button b = pillBtn(text, color, l);
        setBtnSelected(b, true, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, px(4), 0, px(2));
        parent.addView(b, lp);
        return b;
    }

    private void setBtnSelected(Button b, boolean selected, int color) {
        int fill = selected ? ((color & 0x00FFFFFF) | 0xCC000000) : 0x22FFFFFF;
        b.setBackground(SakuraDialog.pill(fill, color, px(12), px(2)));
    }

    private TextView txt(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }
}
