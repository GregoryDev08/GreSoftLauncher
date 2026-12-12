package com.gresoft.carlauncher;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Panel panoramico de configuracion con barra lateral de 5 categorias, descripciones detalladas,
 * ficha de informacion/licencia, boton OTA luminoso condicional y tarjeta de soporte GreSoft con QR.
 */
final class SettingsDialog {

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
    private final int[] tabColors = {UiPalette.accent, BLUE, AMBER, 0xFFB5179E, GREEN};
    private TextView otaSidebarBadge;

    private SettingsDialog(WebHomeActivity activity, int initialTab) {
        this.a = activity;
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        this.density = dm.density;

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(a);
        root.setBackground(UiPalette.dialogBackground(px(24), density));

        ImageView flBottom = new ImageView(a);
        flBottom.setImageResource(R.drawable.sakura_flower);
        flBottom.setVisibility(UiPalette.sakura ? android.view.View.VISIBLE : android.view.View.GONE);
        flBottom.setAlpha(0.35f);
        flBottom.setRotation(-15f);
        FrameLayout.LayoutParams lpBottom = new FrameLayout.LayoutParams(px(88), px(88),
                Gravity.BOTTOM | Gravity.START);
        lpBottom.setMargins(px(8), 0, 0, px(8));
        root.addView(flBottom, lpBottom);

        ImageView flTop = new ImageView(a);
        flTop.setImageResource(R.drawable.sakura_flower);
        flTop.setVisibility(UiPalette.sakura ? android.view.View.VISIBLE : android.view.View.GONE);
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
            "Accesos y Red",
            "Sistema y OTA"
        };
        String[] descs = {
            "Tema, voz y diseño visual",
            "SCV, conductores, voz y GPS",
            "Auto, tanque y reportes",
            "Botones, permisos y sistema",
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
        LinearLayout c1 = card("Iluminación de pantalla", null);
        LinearLayout row = row(c1);

        final LinearLayout tAuto = themeTile(R.drawable.wx_partly_cloudy, "Automático", "Luces o noche (hora)", BLUE);
        final LinearLayout tDay = themeTile(R.drawable.wx_sunny, "Modo Día", "Brillo claro", AMBER);
        final LinearLayout tNight = themeTile(R.drawable.wx_clear_night, "Modo Noche", "Alto contraste", UiPalette.accent);
        addWeighted(row, tAuto);
        addWeighted(row, tDay);
        addWeighted(row, tNight);
        LinearLayout row2 = row(c1);
        final LinearLayout tLights = themeTile(R.drawable.wx_cloudy, "Solo luces", "Sigue las luces del auto", BLUE);
        final LinearLayout tClock = themeTile(R.drawable.wx_clear_night, "Solo hora", "Noche de 18:00 a 6:00", BLUE);
        addWeighted(row2, tLights);
        addWeighted(row2, tClock);

        final Runnable paint = () -> {
            String m = a.prefs.themeMode();
            paintThemeTile(tAuto, LauncherPrefs.THEME_AUTO.equals(m), BLUE);
            paintThemeTile(tLights, LauncherPrefs.THEME_LIGHTS.equals(m), BLUE);
            paintThemeTile(tClock, LauncherPrefs.THEME_CLOCK.equals(m), BLUE);
            paintThemeTile(tDay, LauncherPrefs.THEME_DAY.equals(m), AMBER);
            paintThemeTile(tNight, LauncherPrefs.THEME_NIGHT.equals(m), UiPalette.accent);
        };
        tAuto.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_AUTO); paint.run(); a.applyTheme(); });
        tLights.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_LIGHTS); paint.run(); a.applyTheme(); });
        tClock.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_CLOCK); paint.run(); a.applyTheme(); });
        tDay.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_DAY); paint.run(); a.applyTheme(); });
        tNight.setOnClickListener(v -> { a.prefs.setThemeMode(LauncherPrefs.THEME_NIGHT); paint.run(); a.applyTheme(); });
        paint.run();

        // Tarjeta visual de diseño del vehículo con miniatura en vivo
        String curVar = a.prefs.effectiveCarVariant();
        boolean extPack = RemoteManager.hasExternalPack();
        boolean customPhoto = a.prefs.useCustomCarPhoto() && LauncherPrefs.customCarPhotoFile(a).isFile();
        LinearLayout c2 = card("Diseño del vehículo", null);

        LinearLayout carBanner = new LinearLayout(a);
        carBanner.setOrientation(LinearLayout.HORIZONTAL);
        carBanner.setGravity(Gravity.CENTER_VERTICAL);
        carBanner.setPadding(px(10), px(8), px(10), px(8));
        carBanner.setBackground(SakuraDialog.pill(0x28000000, 0x38FFFFFF, px(14), px(1)));

        ImageView carThumb = new ImageView(a);
        Bitmap preview = a.loadCarPreviewBitmap(customPhoto ? "custom" : curVar, true);
        if (preview != null) carThumb.setImageBitmap(preview);
        carThumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lpThumb = new LinearLayout.LayoutParams(px(140), px(76));
        lpThumb.setMargins(0, 0, px(12), 0);
        carBanner.addView(carThumb, lpThumb);

        LinearLayout carMeta = new LinearLayout(a);
        carMeta.setOrientation(LinearLayout.VERTICAL);
        TextView carTitle = txt(customPhoto ? (a.prefs.vehicleName() + " · Foto propia")
                : (extPack ? "Pack Externo v" + a.prefs.packVersion()
                : HomeDialogs.variantLabel(curVar)), 17, true, Color.WHITE);
        TextView carSub = txt(customPhoto
                ? "Imagen personalizada guardada internamente"
                : (extPack
                ? "Cargado desde almacenamiento local"
                : (a.prefs.carAuto()
                        ? "Automático · " + HomeDialogs.variantDates(curVar)
                        : "Manual · " + HomeDialogs.variantDates(curVar))),
                12.5f, false, MUTED);
        carSub.setPadding(0, px(2), 0, 0);
        carMeta.addView(carTitle);
        carMeta.addView(carSub);
        carBanner.addView(carMeta, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lpBanner = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpBanner.setMargins(0, px(4), 0, px(8));
        c2.addView(carBanner, lpBanner);

        LinearLayout r2 = row(c2);
        addWeighted(r2, pillBtn("Elegir variante", AMBER, v -> {
            dialog.dismiss();
            HomeDialogs.showCarPicker(a);
        }));
        addWeighted(r2, pillBtn("Cargar foto propia", BLUE, v ->
                a.pickCustomCarPhoto(() -> { a.refreshCar(); selectTab(0); })));
        addWeighted(r2, pillBtn("Importar pack", GREEN, v -> {
            dialog.dismiss();
            HomeDialogs.showZipImporter(a);
        }));

        if (extPack || customPhoto) {
            Button restore = fullBtn(c2, "Restaurar diseño original", RED, v -> {
                a.prefs.setUseCustomCarPhoto(false);
                if (extPack) RemoteManager.clearExternalPack(a.prefs);
                a.reloadPackAndTheme();
                Toast.makeText(a, "Diseño original restaurado", Toast.LENGTH_SHORT).show();
                selectTab(0);
            });
            restore.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        }

        // Tarjeta modular de Estilo de Interfaz / Tema
        LinearLayout c3 = card("Estilo de Interfaz / Tema",
                "Arquitectura modular de estilos y paletas visuales.");
        final ThemeConfig.StyleInfo[] styles = ThemeConfig.AVAILABLE_STYLES;
        final Button[] styleBtns = new Button[styles.length];
        final TextView styleDesc = txt("", 12.5f, false, MUTED);
        styleDesc.setPadding(0, px(4), 0, 0);
        LinearLayout r3 = null;
        for (int i = 0; i < styles.length; i++) {
            if (i % 2 == 0) r3 = row(c3);
            Button sb = pillBtn(styles[i].name, UiPalette.accent, null);
            styleBtns[i] = sb;
            addWeighted(r3, sb);
        }
        c3.addView(styleDesc);
        final Runnable paintStyle = () -> {
            String curStyle = a.prefs.themeStyle();
            ThemeConfig.StyleInfo active = ThemeConfig.findStyle(curStyle);
            for (int i = 0; i < styles.length; i++) {
                setBtnSelected(styleBtns[i], styles[i].id.equals(active.id), UiPalette.accent);
            }
            styleDesc.setText(active.description);
        };
        for (int i = 0; i < styles.length; i++) {
            final ThemeConfig.StyleInfo st = styles[i];
            styleBtns[i].setOnClickListener(v -> {
                a.prefs.setThemeStyle(st.id);
                a.reloadPackAndTheme();
                paintStyle.run();
            });
        }
        paintStyle.run();
    }

    private LinearLayout themeTile(int iconRes, String title, String sub, int color) {
        LinearLayout tile = new LinearLayout(a);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(px(10), px(12), px(10), px(12));
        tile.setClickable(true);

        ImageView iv = new ImageView(a);
        iv.setImageResource(iconRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lpIv = new LinearLayout.LayoutParams(px(34), px(34));
        lpIv.setMargins(0, 0, 0, px(6));
        tile.addView(iv, lpIv);

        TextView tvT = txt(title, 15, true, Color.WHITE);
        tvT.setGravity(Gravity.CENTER);
        tile.addView(tvT);

        TextView tvS = txt(sub, 11.5f, false, MUTED);
        tvS.setGravity(Gravity.CENTER);
        tvS.setPadding(0, px(2), 0, 0);
        tile.addView(tvS);
        return tile;
    }

    private void paintThemeTile(LinearLayout tile, boolean selected, int color) {
        int fill = selected ? ((color & 0x00FFFFFF) | 0x55000000) : 0x1AFFFFFF;
        tile.setBackground(SakuraDialog.pill(fill, selected ? color : 0x33FFFFFF, px(14), px(selected ? 2.5f : 1f)));
    }

    // ---------- Pestaña 2: Conduccion, SCV personalizable y Conductores ----------

    private void buildDrivingTab() {
        // 1. SCV 100% personalizable
        LinearLayout c1 = card("Volumen automático por velocidad (SCV)", null);
        LinearLayout r1 = row(c1);
        final Button scvOn = pillBtn("Activado", GREEN, null);
        final Button scvOff = pillBtn("Desactivado", GREEN, null);
        addWeighted(r1, scvOn);
        addWeighted(r1, scvOff);

        final TextView scvSummary = badge("", BLUE);
        c1.addView(scvSummary);

        final LinearLayout scvPanel = new LinearLayout(a);
        scvPanel.setOrientation(LinearLayout.VERTICAL);
        c1.addView(scvPanel);

        final TextView vSpd1 = txt("", 15, true, Color.WHITE);
        final TextView vBst1 = txt("", 15, true, GREEN);
        final TextView vSpd2 = txt("", 15, true, Color.WHITE);
        final TextView vBst2 = txt("", 15, true, GREEN);
        final TextView vRest = txt("", 15, true, AMBER);

        final Runnable[] refreshScvUi = new Runnable[1];
        refreshScvUi[0] = () -> {
            boolean on = a.prefs.scvEnabled();
            setBtnSelected(scvOn, on, GREEN);
            setBtnSelected(scvOff, !on, GREEN);
            scvPanel.setVisibility(on ? View.VISIBLE : View.GONE);
            int s1 = a.prefs.scvSpeed1();
            int b1 = a.prefs.scvBoost1();
            int s2 = a.prefs.scvSpeed2();
            int b2 = a.prefs.scvBoost2();
            int sr = a.prefs.scvRestoreSpeed();
            scvSummary.setText(on
                    ? "+" + b1 + " a " + s1 + " km/h  ·  +" + b2 + " a " + s2 + " km/h  ·  Restaura ≤ " + sr + " km/h"
                    : "SCV apagado (volumen manual)");
            vSpd1.setText(s1 + " km/h");
            vBst1.setText("+" + b1 + " niv.");
            vSpd2.setText(s2 + " km/h");
            vBst2.setText("+" + b2 + " niv.");
            vRest.setText(sr + " km/h");
        };

        LinearLayout rowN1 = row(scvPanel);
        addWeighted(rowN1, stepperBox("Nivel 1 · Desde", vSpd1, BLUE,
                () -> { a.prefs.setScvSpeed1(a.prefs.scvSpeed1() - 5); refreshScvUi[0].run(); },
                () -> { a.prefs.setScvSpeed1(a.prefs.scvSpeed1() + 5); refreshScvUi[0].run(); }));
        addWeighted(rowN1, stepperBox("Nivel 1 · Subir", vBst1, GREEN,
                () -> { a.prefs.setScvBoost1(a.prefs.scvBoost1() - 1); refreshScvUi[0].run(); },
                () -> { a.prefs.setScvBoost1(a.prefs.scvBoost1() + 1); refreshScvUi[0].run(); }));

        LinearLayout rowN2 = row(scvPanel);
        addWeighted(rowN2, stepperBox("Nivel 2 · Desde", vSpd2, BLUE,
                () -> { a.prefs.setScvSpeed2(a.prefs.scvSpeed2() - 5); refreshScvUi[0].run(); },
                () -> { a.prefs.setScvSpeed2(a.prefs.scvSpeed2() + 5); refreshScvUi[0].run(); }));
        addWeighted(rowN2, stepperBox("Nivel 2 · Subir", vBst2, GREEN,
                () -> { a.prefs.setScvBoost2(a.prefs.scvBoost2() - 1); refreshScvUi[0].run(); },
                () -> { a.prefs.setScvBoost2(a.prefs.scvBoost2() + 1); refreshScvUi[0].run(); }));

        LinearLayout rowR = row(scvPanel);
        addWeighted(rowR, stepperBox("Restaurar volumen base al bajar de", vRest, AMBER,
                () -> { a.prefs.setScvRestoreSpeed(a.prefs.scvRestoreSpeed() - 5); refreshScvUi[0].run(); },
                () -> { a.prefs.setScvRestoreSpeed(a.prefs.scvRestoreSpeed() + 5); refreshScvUi[0].run(); }));

        scvOn.setOnClickListener(v -> { a.prefs.setScvEnabled(true); refreshScvUi[0].run(); });
        scvOff.setOnClickListener(v -> { a.prefs.setScvEnabled(false); a.onScvChanged(); refreshScvUi[0].run(); });
        refreshScvUi[0].run();

        // 2. Conductores (con boton pequeno y discreto para editar cantidad y nombres)
        LinearLayout c2 = new LinearLayout(a);
        c2.setOrientation(LinearLayout.VERTICAL);
        c2.setPadding(px(16), px(12), px(16), px(12));
        c2.setBackground(SakuraDialog.pill(CARD, 0x33FFFFFF, px(16), px(1)));
        LinearLayout.LayoutParams lpC2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpC2.setMargins(0, 0, 0, px(10));
        rightHost.addView(c2, lpC2);

        LinearLayout drvHeader = new LinearLayout(a);
        drvHeader.setOrientation(LinearLayout.HORIZONTAL);
        drvHeader.setGravity(Gravity.CENTER_VERTICAL);
        drvHeader.addView(txt("Conductor activo", 17, true, Color.WHITE),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnEditDrivers = txt("✎", 13.5f, true, MUTED);
        btnEditDrivers.setGravity(Gravity.CENTER);
        btnEditDrivers.setBackground(SakuraDialog.pill(0x1EFFFFFF, 0x33FFFFFF, px(10), px(1)));
        btnEditDrivers.setPadding(px(9), px(4), px(9), px(4));
        btnEditDrivers.setClickable(true);
        btnEditDrivers.setOnClickListener(v -> showDriversEditorDialog());
        drvHeader.addView(btnEditDrivers);
        c2.addView(drvHeader);

        TextView drvSub = txt("Asigna kilómetros al reporte mensual y fuente de música.", 12.5f, false, MUTED);
        drvSub.setPadding(0, px(2), 0, px(8));
        c2.addView(drvSub);

        final int drvCount = a.prefs.driverCount();
        final Button[] drvButtons = new Button[drvCount];
        LinearLayout drvRow = null;
        for (int i = 0; i < drvCount; i++) {
            if (i % 2 == 0) drvRow = row(c2);
            final int idx = i;
            String dName = a.prefs.driverName(i);
            String dSrc = LauncherPrefs.SRC_BT.equals(a.prefs.driverSource(i)) ? "BT" : "Local";
            Button b = pillBtn(dName + " (" + dSrc + ")", AMBER, null);
            drvButtons[i] = b;
            addWeighted(drvRow, b);
        }
        if (drvCount % 2 == 1 && drvCount > 1 && drvRow != null) {
            addWeighted(drvRow, new View(a));
        }

        final Runnable paintDrv = () -> {
            int activeIdx = a.prefs.activeDriverIndex();
            for (int i = 0; i < drvCount; i++) {
                setBtnSelected(drvButtons[i], i == activeIdx, AMBER);
            }
        };
        for (int i = 0; i < drvCount; i++) {
            final int idx = i;
            drvButtons[i].setOnClickListener(v -> {
                a.prefs.setDriver(a.prefs.driverName(idx));
                paintDrv.run();
            });
        }
        paintDrv.run();

        // 3. Pico y Placa (Quito)
        LinearLayout c3 = card("Pico y Placa (Quito)", null);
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
                    : "Insignia de restricción desactivada en el calendario.");
        };
        pOn.setOnClickListener(v -> { a.prefs.setPicoEnabled(true); paintPico.run(); });
        pOff.setOnClickListener(v -> { a.prefs.setPicoEnabled(false); paintPico.run(); });
        for (int i = 0; i < 10; i++) {
            final int dg = i;
            digits[i].setOnClickListener(v -> { a.prefs.setPicoDigit(dg); paintPico.run(); });
        }
        paintPico.run();

        // 4. Navegador GPS
        LinearLayout c4 = card("Navegador GPS predeterminado", null);
        LinearLayout r4 = row(c4);
        final Button nOwn = pillBtn("Mapa GreSoft", GREEN, null);
        final Button nWaze = pillBtn("Waze", GREEN, null);
        final Button nMaps = pillBtn("Google Maps", GREEN, null);
        addWeighted(r4, nOwn);
        addWeighted(r4, nWaze);
        addWeighted(r4, nMaps);
        final String[] targets = {LauncherPrefs.TARGET_MAP, LauncherPrefs.PKG_WAZE, LauncherPrefs.PKG_MAPS};
        final Button[] navButtons = {nOwn, nWaze, nMaps};
        final Runnable paintNav = () -> {
            String current = a.prefs.shortcutTarget(LauncherPrefs.SHORTCUT_NAV);
            for (int i = 0; i < targets.length; i++) setBtnSelected(navButtons[i], current.startsWith(targets[i]), GREEN);
        };
        for (int i = 0; i < targets.length; i++) {
            final String target = targets[i];
            navButtons[i].setOnClickListener(v -> {
                a.prefs.setShortcutTarget(LauncherPrefs.SHORTCUT_NAV, target);
                a.prefs.setShortcutCustom(LauncherPrefs.SHORTCUT_NAV, true);
                if (!LauncherPrefs.TARGET_MAP.equals(target)) {
                    a.prefs.setNavApp(LauncherPrefs.PKG_MAPS.equals(target) ? LauncherPrefs.NAV_MAPS : LauncherPrefs.NAV_WAZE);
                }
                paintNav.run();
                a.refreshHome();
                a.updateNavBadge();
                a.recreate(); // el inicio cambia entre el mapa propio y la tarjeta de Waze / Maps
            });
        }
        paintNav.run();

        // Mapa vectorial sin internet (se ve mucho mejor y no gasta datos)
        LinearLayout cm = card("Mapa sin internet",
                "Descarga el mapa de Ecuador (130 MB, OpenStreetMap) y úsalo sin conexión, con calles y nombres nítidos.");
        LinearLayout rm = row(cm);
        final Button mapBtn = pillBtn(MapDownloader.get(a).installed() ? "Mapa instalado ✓" : "Descargar mapa de Ecuador", GREEN, null);
        addWeighted(rm, mapBtn);
        final TextView mapMsg = txt("", 13, false, 0xCCFFFFFF);
        cm.addView(mapMsg);
        final MapDownloader dl = MapDownloader.get(a);
        dl.setListener((done, total, msg, finished) -> {
            if (dl.running()) {
                mapMsg.setText(total > 0 ? "Descargando… " + (done * 100 / total) + " % (" + (done >> 20) + " de " + (total >> 20) + " MB)"
                        : "Descargando… " + (done >> 20) + " MB");
            } else {
                mapMsg.setText(msg);
                if (dl.installed()) {
                    mapBtn.setText("Mapa instalado ✓");
                    if (finished) a.refreshHome();
                }
            }
        });
        mapBtn.setOnClickListener(v -> {
            if (dl.running()) {
                dl.cancel();
            } else if (!dl.installed()) {
                dl.start();
            }
        });

        // Reproductor flotante sobre otras apps (Waze, Maps...)
        LinearLayout cf = card("Reproductor flotante",
                "Burbuja con la música encima de Waze, Maps u otras apps. Arrástrala; tócala para abrir los controles.");
        LinearLayout rf = row(cf);
        final Button fOn = pillBtn("Activado", GREEN, null);
        final Button fOff = pillBtn("Desactivado", GREEN, null);
        addWeighted(rf, fOn);
        addWeighted(rf, fOff);
        final Runnable paintFloating = () -> {
            boolean on = FloatingPlayer.isActive(a);
            setBtnSelected(fOn, on, GREEN);
            setBtnSelected(fOff, !on, GREEN);
        };
        fOn.setOnClickListener(v -> {
            FloatingPlayer.enable(a);
            paintFloating.run();
        });
        fOff.setOnClickListener(v -> {
            FloatingPlayer.disable(a);
            paintFloating.run();
        });
        paintFloating.run();

        // Abrir GreSoft al encender (radios que salen del reposo sin mostrar el inicio)
        LinearLayout cb = card("Abrir GreSoft al encender",
                "Algunas radios, al encender, regresan a la última app. Actívalo para que siempre aparezca el inicio.");
        LinearLayout rb = row(cb);
        final Button bOn = pillBtn("Activado", GREEN, null);
        final Button bOff = pillBtn("Desactivado", GREEN, null);
        addWeighted(rb, bOn);
        addWeighted(rb, bOff);
        final android.content.SharedPreferences bootPrefs =
                a.getSharedPreferences("launcher_prefs_boot", android.content.Context.MODE_PRIVATE);
        final Runnable paintBoot = () -> {
            boolean on = bootPrefs.getBoolean(BootReceiver.PREF, false);
            setBtnSelected(bOn, on, GREEN);
            setBtnSelected(bOff, !on, GREEN);
        };
        bOn.setOnClickListener(v -> { bootPrefs.edit().putBoolean(BootReceiver.PREF, true).apply(); paintBoot.run(); });
        bOff.setOnClickListener(v -> { bootPrefs.edit().putBoolean(BootReceiver.PREF, false).apply(); paintBoot.run(); });
        paintBoot.run();

        // 5. Voz del Asistente (Sherpa-ONNX 100% Offline)
        addVoiceSection();
    }

    private void addVoiceSection() {
        LinearLayout cv = card("Voz del Asistente (Offline Neural)",
                "Motor 100% sin internet con voces integradas y catálogo descargable.");
        final List<VoiceManager.VoiceInfo> installed = VoiceManager.installedVoices(a);
        final Button[] vBtns = new Button[installed.size()];
        LinearLayout vRow = null;
        for (int i = 0; i < installed.size(); i++) {
            if (i % 2 == 0) vRow = row(cv);
            VoiceManager.VoiceInfo vi = installed.get(i);
            Button vb = pillBtn(vi.title, UiPalette.accent, null);
            vBtns[i] = vb;
            addWeighted(vRow, vb);
        }
        if (installed.size() % 2 == 1 && installed.size() > 1 && vRow != null) {
            addWeighted(vRow, new View(a));
        }

        final Runnable paintVoices = () -> {
            String curId = a.prefs.selectedVoiceId();
            for (int i = 0; i < installed.size(); i++) {
                setBtnSelected(vBtns[i], installed.get(i).id.equals(curId), UiPalette.accent);
            }
        };
        for (int i = 0; i < installed.size(); i++) {
            final VoiceManager.VoiceInfo vi = installed.get(i);
            vBtns[i].setOnClickListener(v -> {
                a.prefs.setSelectedVoiceId(vi.id);
                VoiceAnnouncer.resetCache(a);
                paintVoices.run();
            });
        }
        paintVoices.run();

        final TextView spdVal = txt("", 15.5f, true, Color.WHITE);
        final Runnable paintSpd = () ->
                spdVal.setText(String.format(Locale.US, "%.2fx", a.prefs.voiceSpeed()));
        LinearLayout spdRow = row(cv);
        addWeighted(spdRow, stepperBox("Velocidad de habla (0.85x – 1.25x)", spdVal, BLUE,
                () -> {
                    a.prefs.setVoiceSpeed(a.prefs.voiceSpeed() - 0.05f);
                    VoiceAnnouncer.resetCache(a);
                    paintSpd.run();
                },
                () -> {
                    a.prefs.setVoiceSpeed(a.prefs.voiceSpeed() + 0.05f);
                    VoiceAnnouncer.resetCache(a);
                    paintSpd.run();
                }));
        paintSpd.run();

        LinearLayout actRow = row(cv);
        final Button btnTest = pillBtn("Probar voz", GREEN, null);
        btnTest.setOnClickListener(v -> {
            btnTest.setEnabled(false);
            btnTest.setText("Generando...");
            new VoiceAnnouncer(a).speakTest(a.prefs.selectedVoiceId(), a.prefs.voiceSpeed(),
                    () -> a.runOnUiThread(() -> {
                        btnTest.setEnabled(true);
                        btnTest.setText("Probar voz");
                    }));
        });
        addWeighted(actRow, btnTest);
        addWeighted(actRow, pillBtn("Descargar más voces offline", AMBER, v -> showVoiceCatalogDialog()));
    }

    private void showVoiceCatalogDialog() {
        final SakuraDialog sd = new SakuraDialog(a, "Voces offline (k2-fsa / Piper)", 0.72f);
        sd.label("Descarga paquetes neuronales gratuitos o elimina voces adicionales:");

        for (final VoiceManager.VoiceInfo vi : VoiceManager.CATALOG) {
            final boolean isInst = VoiceManager.isInstalled(a, vi.id);
            final boolean isActive = vi.id.equals(a.prefs.selectedVoiceId());

            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(px(12), px(10), px(12), px(10));
            box.setBackground(SakuraDialog.pill(
                    isActive ? ((UiPalette.accent & 0x00FFFFFF) | 0x33000000) : 0x1EFFFFFF,
                    isActive ? UiPalette.accent : 0x33FFFFFF,
                    px(12), px(1.5f)));
            LinearLayout.LayoutParams lpB = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpB.setMargins(0, 0, 0, px(8));
            sd.content.addView(box, lpB);

            LinearLayout top = new LinearLayout(a);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout meta = new LinearLayout(a);
            meta.setOrientation(LinearLayout.VERTICAL);
            meta.addView(txt(vi.title, 15.5f, true, Color.WHITE));
            String tag = vi.bundled ? "Integrada en APK" : ("~" + vi.sizeMb + " MB · " + (isInst ? "Instalada" : "Disponible"));
            meta.addView(txt(vi.subtitle + " · " + tag, 12, false, MUTED));
            top.addView(meta, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            box.addView(top);

            final TextView dlStatus = txt("", 12, true, BLUE);
            dlStatus.setVisibility(View.GONE);
            dlStatus.setPadding(0, px(4), 0, px(2));
            box.addView(dlStatus);

            final ProgressBar dlProg = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            dlProg.setMax(100);
            dlProg.setVisibility(View.GONE);
            box.addView(dlProg, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, px(8)));

            // La fila va dentro de la tarjeta de la voz (box), no directamente en el cuadro
            LinearLayout btns = new LinearLayout(a);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.setPadding(0, px(6), 0, 0);
            if (isInst) {
                Button useBtn = sd.button(isActive ? "Voz activa" : "Usar esta voz", isActive ? UiPalette.accent : GREEN, v -> {
                    a.prefs.setSelectedVoiceId(vi.id);
                    VoiceAnnouncer.resetCache(a);
                    sd.dismiss();
                    selectTab(1);
                });
                sd.add(btns, useBtn);

                if (!vi.bundled) {
                    sd.add(btns, sd.button("Eliminar", RED, v -> {
                        if (VoiceManager.deleteVoice(a, vi.id)) {
                            if (vi.id.equals(a.prefs.selectedVoiceId())) {
                                a.prefs.setSelectedVoiceId(LauncherPrefs.DEFAULT_VOICE_ID);
                            }
                            VoiceAnnouncer.resetCache(a);
                            Toast.makeText(a, "Voz eliminada", Toast.LENGTH_SHORT).show();
                            sd.dismiss();
                            showVoiceCatalogDialog();
                            selectTab(1);
                        }
                    }));
                }
            } else {
                final Button dlBtn = sd.button("Descargar offline (" + vi.sizeMb + " MB)", BLUE, null);
                dlBtn.setOnClickListener(v -> {
                    dlBtn.setEnabled(false);
                    dlBtn.setText("Descargando...");
                    dlStatus.setVisibility(View.VISIBLE);
                    dlProg.setVisibility(View.VISIBLE);
                    dlProg.setProgress(0);
                    dlStatus.setText("Conectando con GitHub...");
                    VoiceManager.downloadVoice(a, vi, new VoiceManager.DownloadListener() {
                        @Override
                        public void onProgress(final int percent, final String status) {
                            a.runOnUiThread(() -> {
                                dlProg.setIndeterminate(percent < 0);
                                if (percent >= 0) dlProg.setProgress(percent);
                                dlStatus.setText(status);
                            });
                        }

                        @Override
                        public void onFinished(final boolean ok, final String message) {
                            a.runOnUiThread(() -> {
                                Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                                if (ok) {
                                    sd.dismiss();
                                    showVoiceCatalogDialog();
                                    selectTab(1);
                                } else {
                                    dlBtn.setEnabled(true);
                                    dlBtn.setText("Reintentar descarga");
                                    dlStatus.setText(message);
                                }
                            });
                        }
                    });
                });
                sd.add(btns, dlBtn);
            }
            box.addView(btns);
        }

        LinearLayout foot = sd.row();
        sd.add(foot, sd.button("Cerrar", UiPalette.accent, v -> sd.dismiss()));
        sd.show();
    }

    private LinearLayout stepperBox(String label, TextView valueView, int accent,
                                    final Runnable onMinus, final Runnable onPlus) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(10), px(8), px(10), px(8));
        box.setBackground(SakuraDialog.pill(0x1C000000, 0x33FFFFFF, px(12), px(1)));

        TextView lbl = txt(label, 11.5f, false, MUTED);
        lbl.setPadding(0, 0, 0, px(5));
        box.addView(lbl);

        LinearLayout ctrl = new LinearLayout(a);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER_VERTICAL);

        TextView btnM = stepBtn("−", accent, onMinus);
        TextView btnP = stepBtn("+", accent, onPlus);
        valueView.setGravity(Gravity.CENTER);
        ctrl.addView(btnM);
        ctrl.addView(valueView, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ctrl.addView(btnP);
        box.addView(ctrl);
        return box;
    }

    private TextView stepBtn(String sym, int accent, final Runnable action) {
        TextView b = txt(sym, 18, true, Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(SakuraDialog.pill((accent & 0x00FFFFFF) | 0x44000000, accent, px(10), px(1.5f)));
        b.setLayoutParams(new LinearLayout.LayoutParams(px(38), px(34)));
        b.setClickable(true);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void showDriversEditorDialog() {
        final SakuraDialog sd = new SakuraDialog(a, "Configurar conductores", 0.64f);
        sd.label("Cantidad de conductores (1 a 4):");
        final int[] count = {a.prefs.driverCount()};
        final Button[] cntBtns = new Button[4];
        LinearLayout cntRow = sd.row();

        final LinearLayout listHost = new LinearLayout(a);
        listHost.setOrientation(LinearLayout.VERTICAL);

        final EditText[] inputs = new EditText[LauncherPrefs.MAX_DRIVERS];
        final String[] sources = new String[LauncherPrefs.MAX_DRIVERS];
        for (int i = 0; i < LauncherPrefs.MAX_DRIVERS; i++) {
            sources[i] = a.prefs.driverSource(i);
        }

        final Runnable rebuildRows = () -> {
            for (int i = 0; i < LauncherPrefs.MAX_DRIVERS; i++) {
                if (inputs[i] != null) {
                    String curTxt = inputs[i].getText().toString().trim();
                    if (!curTxt.isEmpty()) a.prefs.setDriverName(i, curTxt);
                }
            }
            listHost.removeAllViews();
            for (int i = 0; i < 4; i++) sd.select(cntBtns[i], (i + 1) == count[0], BLUE);

            for (int i = 0; i < count[0]; i++) {
                final int idx = i;
                LinearLayout r = new LinearLayout(a);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(0, px(4), 0, px(4));

                EditText ed = new EditText(a);
                ed.setText(a.prefs.driverName(i));
                ed.setHint("Conductor " + (i + 1));
                ed.setTextColor(Color.WHITE);
                ed.setHintTextColor(0x88FFFFFF);
                ed.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                ed.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
                ed.setBackground(SakuraDialog.pill(0x28FFFFFF, UiPalette.accent, px(12), px(1.5f)));
                ed.setPadding(px(12), px(8), px(12), px(8));
                inputs[i] = ed;
                LinearLayout.LayoutParams lpEd = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                lpEd.setMargins(0, 0, px(8), 0);
                r.addView(ed, lpEd);

                final Button srcBtn = sd.button("", AMBER, null);
                final Runnable paintSrc = () -> {
                    boolean bt = LauncherPrefs.SRC_BT.equals(sources[idx]);
                    srcBtn.setText(bt ? "Bluetooth" : "Música Local");
                    sd.select(srcBtn, bt, BLUE);
                };
                srcBtn.setOnClickListener(v -> {
                    sources[idx] = LauncherPrefs.SRC_BT.equals(sources[idx])
                            ? LauncherPrefs.SRC_LOCAL : LauncherPrefs.SRC_BT;
                    paintSrc.run();
                });
                paintSrc.run();
                r.addView(srcBtn, new LinearLayout.LayoutParams(px(155), LinearLayout.LayoutParams.WRAP_CONTENT));
                listHost.addView(r);
            }
        };

        for (int i = 0; i < 4; i++) {
            final int n = i + 1;
            Button b = sd.button(String.valueOf(n), BLUE, v -> {
                count[0] = n;
                rebuildRows.run();
            });
            cntBtns[i] = b;
            sd.add(cntRow, b);
        }
        sd.content.addView(listHost);
        rebuildRows.run();

        LinearLayout actions = sd.row();
        sd.add(actions, sd.button("Cancelar", RED, v -> sd.dismiss()));
        sd.add(actions, sd.button("Guardar", GREEN, v -> {
            a.prefs.setDriverCount(count[0]);
            for (int i = 0; i < count[0]; i++) {
                String nm = inputs[i].getText().toString().trim();
                if (!nm.isEmpty()) a.prefs.setDriverName(i, nm);
                a.prefs.setDriverSource(i, sources[i]);
            }
            if (count[0] <= 1) {
                LauncherPrefs.setActiveDriver(a, 0);
            } else if (a.prefs.driverIndexForName(a.prefs.driver()) < 0) {
                a.prefs.setDriver(a.prefs.driverName(0));
            }
            sd.dismiss();
            selectTab(1);
        }));
        sd.show();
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

    // ---------- Pestaña 3: Mantenimiento y Vehiculo (visual) ----------

    private void buildVehicleTab() {
        // 1. Perfil universal del vehículo (marca/modelo e imagen)
        boolean customPhoto = a.prefs.useCustomCarPhoto() && LauncherPrefs.customCarPhotoFile(a).isFile();
        LinearLayout cp = card("Perfil del vehículo",
                "Adapta el nombre, foto y parámetros reales a cualquier automóvil.");
        LinearLayout vRow = new LinearLayout(a);
        vRow.setOrientation(LinearLayout.HORIZONTAL);
        vRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView thumb = new ImageView(a);
        Bitmap bmp = a.loadCarPreviewBitmap(customPhoto ? "custom" : a.prefs.effectiveCarVariant(), true);
        if (bmp != null) thumb.setImageBitmap(bmp);
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lpT = new LinearLayout.LayoutParams(px(96), px(54));
        lpT.setMargins(0, 0, px(12), 0);
        vRow.addView(thumb, lpT);

        LinearLayout nameCol = new LinearLayout(a);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.addView(txt(a.prefs.vehicleName(), 19, true, Color.WHITE));
        nameCol.addView(txt(customPhoto ? "Foto personalizada activa"
                : HomeDialogs.variantLabel(a.prefs.effectiveCarVariant()), 12.5f, false, MUTED));
        vRow.addView(nameCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cp.addView(vRow);

        LinearLayout vActs = row(cp);
        addWeighted(vActs, pillBtn("Editar marca / modelo", UiPalette.accent, v -> showVehicleNameDialog()));
        addWeighted(vActs, pillBtn("Cargar foto propia", BLUE, v ->
                a.pickCustomCarPhoto(() -> { a.refreshCar(); selectTab(2); })));

        // 2. Odómetro y aceite
        int curKm = Odometer.currentKm(a);
        int interval = Math.max(500, Odometer.intervalKm(a));
        int lastOil = Odometer.lastChangeKm(a);
        int usedKm = Math.max(0, curKm - lastOil);
        int remKm = lastOil + interval - curKm;
        float oilPct = Math.max(0f, Math.min(1f, usedKm / (float) interval));
        int oilColor = remKm <= 0 ? RED : (remKm <= LauncherPrefs.OIL_WARN_KM ? AMBER : GREEN);

        LinearLayout c1 = card("Odómetro y aceite", null);
        LinearLayout odoRow = new LinearLayout(a);
        odoRow.setOrientation(LinearLayout.HORIZONTAL);
        odoRow.setGravity(Gravity.CENTER_VERTICAL);
        odoRow.addView(txt(String.format(Locale.US, "%,d km", curKm).replace(',', ' '), 24, true, Color.WHITE),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView oilPill = txt(remKm >= 0 ? "Faltan " + remKm + " km" : "Vencido +" + (-remKm) + " km",
                13, true, Color.WHITE);
        oilPill.setBackground(SakuraDialog.pill((oilColor & 0x00FFFFFF) | 0x55000000, oilColor, px(10), px(1.5f)));
        oilPill.setPadding(px(10), px(5), px(10), px(5));
        odoRow.addView(oilPill);
        c1.addView(odoRow);
        c1.addView(progressBar(oilPct, oilColor, "Vida del aceite: " + usedKm + " / " + interval + " km"));
        fullBtn(c1, "Calibrar odómetro y aceite", AMBER, v -> {
            dialog.dismiss();
            HomeDialogs.showOdometer(a);
        });

        // 3. Parámetros reales de combustible y autonomía
        final LinearLayout c2 = card("Tanque, consumo y autonomía", null);
        final TextView fuelMain = txt("", 21, true, Color.WHITE);
        final TextView rangePill = txt("", 13, true, Color.WHITE);
        LinearLayout fuelRow = new LinearLayout(a);
        fuelRow.setOrientation(LinearLayout.HORIZONTAL);
        fuelRow.setGravity(Gravity.CENTER_VERTICAL);
        fuelRow.addView(fuelMain, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        rangePill.setPadding(px(10), px(5), px(10), px(5));
        fuelRow.addView(rangePill);
        c2.addView(fuelRow);

        final FrameLayout barHolder = new FrameLayout(a);
        c2.addView(barHolder);

        final TextView tankVal = txt("", 15.5f, true, Color.WHITE);
        final TextView kmlVal = txt("", 15.5f, true, Color.WHITE);
        final TextView resVal = txt("", 15.5f, true, Color.WHITE);

        final Runnable refreshFuelCard = () -> {
            float l = a.prefs.liters();
            float cap = Math.max(1f, a.prefs.tankCapacity());
            float pct = Math.max(0f, Math.min(1f, l / cap));
            int col = l <= a.prefs.fuelReserveLiters() ? RED : (pct < 0.40f ? AMBER : BLUE);
            fuelMain.setText(String.format(Locale.US, "%.1f L / %.0f L (%d%%)", l, cap, Math.round(pct * 100f)));
            rangePill.setText("Autonomía ~" + a.prefs.estimatedRangeKm() + " km");
            rangePill.setBackground(SakuraDialog.pill((col & 0x00FFFFFF) | 0x55000000, col, px(10), px(1.5f)));
            barHolder.removeAllViews();
            barHolder.addView(progressBar(pct, col,
                    String.format(Locale.US, "Reserva: %.1f L · Precio ref.: $%.2f/gal",
                            a.prefs.fuelReserveLiters(), a.prefs.price())));
            tankVal.setText(String.format(Locale.US, "%.0f L", cap));
            kmlVal.setText(String.format(Locale.US, "%.1f km/L", a.prefs.kmPerLiter()));
            resVal.setText(String.format(Locale.US, "%.1f L", a.prefs.fuelReserveLiters()));
            a.updateFuel();
        };

        LinearLayout rowCap = row(c2);
        addWeighted(rowCap, stepperBox("Capacidad del tanque (20–120 L)", tankVal, BLUE,
                () -> { a.prefs.setTankCapacity(a.prefs.tankCapacity() - 1f); refreshFuelCard.run(); },
                () -> { a.prefs.setTankCapacity(a.prefs.tankCapacity() + 1f); refreshFuelCard.run(); }));
        addWeighted(rowCap, stepperBox("Rendimiento real (km/L)", kmlVal, GREEN,
                () -> { a.prefs.setKmPerLiter(a.prefs.kmPerLiter() - 0.5f); refreshFuelCard.run(); },
                () -> { a.prefs.setKmPerLiter(a.prefs.kmPerLiter() + 0.5f); refreshFuelCard.run(); }));

        LinearLayout rowRes = row(c2);
        addWeighted(rowRes, stepperBox("Alerta de reserva (L)", resVal, AMBER,
                () -> { a.prefs.setFuelReserveLiters(a.prefs.fuelReserveLiters() - 0.5f); refreshFuelCard.run(); },
                () -> { a.prefs.setFuelReserveLiters(a.prefs.fuelReserveLiters() + 0.5f); refreshFuelCard.run(); }));
        refreshFuelCard.run();

        fullBtn(c2, "Registrar recarga / calibrar nivel", BLUE, v -> {
            dialog.dismiss();
            HomeDialogs.showFuel(a);
        });

        LinearLayout c3 = card("Calendario y reportes mensuales",
                "Notas diarias, Pico y Placa y exportación PNG.");
        fullBtn(c3, "Abrir Calendario y Reportes", GREEN, v -> {
            dialog.dismiss();
            CalendarDialog.show(a);
        });
    }

    private void showVehicleNameDialog() {
        final SakuraDialog sd = new SakuraDialog(a, "Marca y modelo del vehículo", 0.56f);
        sd.label("Visible en la pantalla principal, saludo y reportes PDF/PNG:");
        final EditText ed = sd.input("Nombre, o marca y modelo",
                a.prefs.vehicleName(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        LinearLayout btns = sd.row();
        sd.add(btns, sd.button("Cancelar", RED, v -> sd.dismiss()));
        sd.add(btns, sd.button("Guardar", GREEN, v -> {
            a.prefs.setVehicleName(ed.getText().toString().trim());
            a.refreshCar();
            a.refreshHome();
            sd.dismiss();
            selectTab(2);
        }));
        sd.show();
    }

    private LinearLayout progressBar(float fraction, int color, String caption) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lpWrap = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpWrap.setMargins(0, px(8), 0, px(8));
        wrap.setLayoutParams(lpWrap);

        FrameLayout track = new FrameLayout(a);
        track.setBackground(SakuraDialog.pill(0x33FFFFFF, 0x33FFFFFF, px(6), px(1)));
        track.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(12)));

        final View fill = new View(a);
        fill.setBackground(SakuraDialog.pill(color, color, px(6), 0));
        track.addView(fill, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        track.post(() -> {
            int w = Math.max(px(10), Math.round(track.getWidth() * fraction));
            fill.getLayoutParams().width = fraction <= 0.01f ? 0 : w;
            fill.requestLayout();
        });
        wrap.addView(track);

        TextView capTv = txt(caption, 11.5f, false, MUTED);
        capTv.setPadding(0, px(4), 0, 0);
        wrap.addView(capTv);
        return wrap;
    }

    // ---------- Pestaña 4: Accesos Directos, Multimedia y Red ----------

    private void buildAudioNetTab() {
        LinearLayout cs = card("Accesos directos de Inicio y Dock",
                "Configura qué aplicación abre cada botón para adaptarlo a cualquier radio Android.");
        String[][] slots = {
            {LauncherPrefs.SHORTCUT_PHONE, "Teléfono (Inicio)"},
            {LauncherPrefs.SHORTCUT_EQ, "Ecualizador / Audio (Inicio)"},
            {LauncherPrefs.SHORTCUT_RADIO, "Radio FM (Dock)"},
            {LauncherPrefs.SHORTCUT_LOCAL, "Música Local (Dock)"},
            {LauncherPrefs.SHORTCUT_BT, "Música Bluetooth (Dock)"},
            {LauncherPrefs.SHORTCUT_NAV, "Navegación (Dock)"}
        };
        PackageManager pm = a.getPackageManager();
        for (final String[] slotInfo : slots) {
            final String slot = slotInfo[0];
            final String label = slotInfo[1];
            String target = a.prefs.shortcutTarget(slot);
            String pkg = target.contains("/") ? target.substring(0, target.indexOf('/')) : target;
            String appLabel = "Sin asignar (toca para elegir)";
            Drawable appIcon = null;
            if (LauncherPrefs.TARGET_PLAYER.equals(target)) {
                appLabel = "Reproductor GreSoft";
                appIcon = a.getDrawable(R.drawable.nv_music).mutate();
            } else if (LauncherPrefs.TARGET_BT.equals(target)) {
                appLabel = "Bluetooth GreSoft";
                appIcon = a.getDrawable(R.drawable.nv_music_bt).mutate();
            } else if (LauncherPrefs.TARGET_RADIO.equals(target)) {
                appLabel = "Radio GreSoft";
                appIcon = a.getDrawable(R.drawable.nv_radio).mutate();
            } else if (LauncherPrefs.TARGET_MAP.equals(target)) {
                appLabel = "Mapa GreSoft";
                appIcon = a.getDrawable(R.drawable.ic_nav).mutate();
            } else if (!pkg.isEmpty()) {
                appLabel = pkg;
                try {
                    appLabel = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
                    appIcon = pm.getApplicationIcon(pkg);
                } catch (Exception ignored) { }
            }

            LinearLayout item = new LinearLayout(a);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(px(10), px(8), px(10), px(8));
            item.setBackground(SakuraDialog.pill(0x1EFFFFFF, 0x33FFFFFF, px(12), px(1)));
            item.setClickable(true);
            item.setOnClickListener(v ->
                    HomeDialogs.showShortcutPicker(a, slot, label, () -> selectTab(3)));

            if (appIcon != null) {
                ImageView iv = new ImageView(a);
                iv.setImageDrawable(appIcon);
                LinearLayout.LayoutParams lpI = new LinearLayout.LayoutParams(px(32), px(32));
                lpI.setMargins(0, 0, px(10), 0);
                item.addView(iv, lpI);
            }

            LinearLayout meta = new LinearLayout(a);
            meta.setOrientation(LinearLayout.VERTICAL);
            meta.addView(txt(label, 14.5f, true, Color.WHITE));
            meta.addView(txt(appLabel, 12, false, MUTED));
            item.addView(meta, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView badge = txt("Cambiar", 12, true, BLUE);
            badge.setPadding(px(8), px(4), px(8), px(4));
            badge.setBackground(SakuraDialog.pill(0x224CC9F0, BLUE, px(8), px(1)));
            item.addView(badge);

            LinearLayout.LayoutParams lpIt = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lpIt.setMargins(0, 0, 0, px(6));
            cs.addView(item, lpIt);
        }

        boolean notifOk = isNotificationListenerEnabled();
        LinearLayout c2 = card("Permiso de reproductor multimedia",
                "Muestra carátulas y controla Spotify u otras apps desde el inicio.");
        c2.addView(badge(notifOk ? "Estado: CONCEDIDO" : "Estado: PENDIENTE DE ACTIVAR",
                notifOk ? GREEN : RED));
        fullBtn(c2, "Configurar acceso a notificaciones", notifOk ? GREEN : AMBER, v -> {
            dialog.dismiss();
            a.openNotificationListenerSettings();
        });

        LinearLayout c3 = card("Ajustes del sistema Android",
                "Wi-Fi, fecha y hora, almacenamiento y aplicaciones del radio.");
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
                    : "Original (ejemplo)";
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

        fullBtn(infoCard, "Ver tutorial de inicio", UiPalette.accent, v -> {
            dialog.dismiss();
            TutorialDialog.show(a, null);
        });
        fullBtn(infoCard, "Diagnóstico de radio y Bluetooth", UiPalette.accent, v -> {
            try {
                java.io.File f = Diagnostics.write(a);
                Toast.makeText(a, "Informe guardado en " + f.getAbsolutePath(), Toast.LENGTH_LONG).show();
            } catch (java.io.IOException | RuntimeException e) {
                Toast.makeText(a, "No se pudo guardar el informe: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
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

        TextView devBrand = txt("Desarrollado por GreSoft Automotive", 16, true, 0xFFFF85B3);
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
        qrFrame.setBackground(SakuraDialog.pill(Color.WHITE, UiPalette.accent, px(14), px(2)));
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
        box.setBackground(SakuraDialog.pill(Color.WHITE, UiPalette.accent, px(18), px(3)));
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
