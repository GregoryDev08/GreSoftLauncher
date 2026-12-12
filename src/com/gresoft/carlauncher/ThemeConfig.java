package com.gresoft.carlauncher;

/**
 * Configuracion visual modular que separa colores, fondos, radios y tipografia de la logica
 * de negocio (telemetria, combustible, voz, reproductor y OTA).
 */
final class ThemeConfig {

    static final String STYLE_CLASSIC = "gresoft_classic";
    static final String STYLE_LUXURY = "luxury_oem_minimalist";
    static final String STYLE_SPLIT = "split_drive_pro";
    static final String STYLE_RETRO = "retro_80s_synthwave";
    static final String STYLE_CYBER = "cyber_motorsport_hud";
    static final String STYLE_BENTO = "bento_amoled_pure_black";
    static final String STYLE_OVERLAND = "overland_tactical_4x4";
    static final String STYLE_JDM = "jdm_midnight_street";

    // Paleta "Split-Drive Pro 70/30": grafito oscuro, bordes #1E293B y acento cian #38BDF8.
    static final int SPL_BG = 0xFF0B111A;
    static final int SPL_CARD = 0xD9101826;
    static final int SPL_BORDER = 0xFF1E293B;
    static final int SPL_TEXT = 0xFFF1F5F9;
    static final int SPL_MUTED = 0xFF94A3B8;
    static final int SPL_ACCENT = 0xFF38BDF8;
    static final int SPL_WARN = 0xFFF87171;

    // Paleta "Luxury OEM Minimalist" (diurna, perlada): fondo, tarjetas de cristal esmerilado, texto y acento.
    static final int LUX_BG_TOP = 0xFFF5F8FB;
    static final int LUX_BG = 0xFFEEF2F6;
    static final int LUX_BG_BOTTOM = 0xFFE4EBF2;
    static final int LUX_CARD = 0xDCFFFFFF;
    static final int LUX_BORDER = 0xFFD5DEE8;
    static final int LUX_TEXT = 0xFF0F172A;
    static final int LUX_MUTED = 0xFF64748B;
    static final int LUX_ACCENT = 0xFF0284C7;
    static final int LUX_OK = 0xFF16A34A;
    static final int LUX_WARN = 0xFFDC2626;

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
                    "Panel automotriz proporcional con reloj, minimapa, onda musical y diales neon."),
            new StyleInfo(STYLE_LUXURY, "Luxury OEM Minimalist",
                    "Estilo claro perlado tipo Porsche / Mercedes: dock lateral, estado del vehículo y tarjetas Bento."),
            new StyleInfo(STYLE_SPLIT, "Split-Drive Pro 70/30",
                    "Modo oscuro grafito: mapa grande a la izquierda y columna de telemetría, multimedia y accesos a la derecha."),
            new StyleInfo(STYLE_RETRO, "Retro 80s Synthwave",
                    "Tablero digital ochentero: display de 7 segmentos, espectro de audio, cassette y teclas con LED neón."),
            new StyleInfo(STYLE_CYBER, "Cyber-Motorsport HUD",
                    "Cabina de competición: barra LED de velocidad GPS, HUD central, hexágonos de telemetría real e interruptores."),
            new StyleInfo(STYLE_BENTO, "Bento AMOLED Pure Black",
                    "Negro puro para la noche: tarjetas modulares con borde luminoso esmeralda y azul, sin fondos de paisaje."),
            new StyleInfo(STYLE_OVERLAND, "Overland Tactical 4x4",
                    "Estilo todoterreno negro mate y naranja: altitud, brújula y coordenadas GPS, odometría y combustible."),
            new StyleInfo(STYLE_JDM, "JDM Midnight Street",
                    "Autopista nocturna japonesa con 3 relojes analógicos estilo Defi: velocidad, combustible y rendimiento.")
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

    boolean isRetro() {
        return STYLE_RETRO.equals(styleId);
    }

    /** Estilos que toman prestado el mapa de la pantalla clasica. */
    boolean isJdm() {
        return STYLE_JDM.equals(styleId);
    }

    boolean isOverland() {
        return STYLE_OVERLAND.equals(styleId);
    }

    boolean isBento() {
        return STYLE_BENTO.equals(styleId);
    }

    boolean isCyber() {
        return STYLE_CYBER.equals(styleId);
    }

    boolean usesDarkMap() {
        return isSplit() || isRetro() || isCyber() || isBento() || isOverland() || isJdm();
    }

    boolean isSplit() {
        return STYLE_SPLIT.equals(styleId);
    }

    boolean isLuxury() {
        return STYLE_LUXURY.equals(styleId);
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
