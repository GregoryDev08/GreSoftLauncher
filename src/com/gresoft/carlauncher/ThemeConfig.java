package com.gresoft.carlauncher;

/**
 * Configuracion visual modular que separa colores, fondos, radios y tipografia de la logica
 * de negocio (telemetria, combustible, voz, reproductor y OTA).
 */
final class ThemeConfig {

    static final String STYLE_CLASSIC = "gresoft_classic";

    static final class StyleInfo {
        final String id;
        final String name;
        final String description;

        StyleInfo(String id, String name, String description) {
            this.id = id;
            this.name = name;
            this.description = description;
        }
    }

    static final StyleInfo[] AVAILABLE_STYLES = {
            new StyleInfo(STYLE_CLASSIC, "GreSoft Automotive (Clásico)",
                    "Panel automotriz proporcional con reloj, minimapa, onda musical y diales neon.")
    };

    final String styleId;
    final int primaryDay;
    final int primaryNight;
    final int secondaryDay;
    final int secondaryNight;
    final int fuelDay;
    final int fuelNight;
    final int odoDay;
    final int odoNight;
    final int tripDay;
    final int tripNight;
    final int alertDay;
    final int alertNight;
    final int dockPhoneColor;
    final int dockEqColor;
    final int dockRadioColor;
    final int dockLocalColor;
    final int dockBtColor;
    final int accentPink;
    final float cornerRadiusDp;
    final float mapCornerFraction;
    final float coverCornerFraction;
    final float odoValueSp;
    final float odoLabelSp;
    final float tripValueSp;
    final float tripLabelSp;

    private ThemeConfig(String styleId) {
        this.styleId = styleId;
        this.primaryDay = 0xFF1B2340;
        this.primaryNight = 0xFFFFFFFF;
        this.secondaryDay = 0xFF4A5370;
        this.secondaryNight = 0xBFFFFFFF;
        this.fuelDay = 0xFF0B6E8A;
        this.fuelNight = 0xFF7FEFFF;
        this.odoDay = 0xFFC2570A;
        this.odoNight = 0xFFFF8A2A;
        this.tripDay = 0xFF1565C0;
        this.tripNight = 0xFF3AA7FF;
        this.alertDay = 0xFFC62828;
        this.alertNight = 0xFFFF5252;
        this.dockPhoneColor = 0xFF2ECC71;
        this.dockEqColor = 0xFFFFB020;
        this.dockRadioColor = 0xFFFF6B2C;
        this.dockLocalColor = 0xFFFF4D8D;
        this.dockBtColor = 0xFF3AA7FF;
        this.accentPink = SakuraDialog.PINK;
        this.cornerRadiusDp = 14f;
        this.mapCornerFraction = 0.08f;
        this.coverCornerFraction = 0.14f;
        this.odoValueSp = 22f;
        this.odoLabelSp = 14f;
        this.tripValueSp = 20f;
        this.tripLabelSp = 13f;
    }

    static ThemeConfig forPrefs(LauncherPrefs prefs) {
        String id = prefs != null ? prefs.themeStyle() : STYLE_CLASSIC;
        return new ThemeConfig(id);
    }

    static StyleInfo findStyle(String id) {
        for (StyleInfo s : AVAILABLE_STYLES) {
            if (s.id.equals(id)) return s;
        }
        return AVAILABLE_STYLES[0];
    }

    int primaryText(boolean night) {
        return night ? primaryNight : primaryDay;
    }

    int secondaryText(boolean night) {
        return night ? secondaryNight : secondaryDay;
    }

    int fuelText(boolean night) {
        return night ? fuelNight : fuelDay;
    }

    int odoText(boolean night) {
        return night ? odoNight : odoDay;
    }

    int tripText(boolean night) {
        return night ? tripNight : tripDay;
    }

    int alertText(boolean night) {
        return night ? alertNight : alertDay;
    }
}
