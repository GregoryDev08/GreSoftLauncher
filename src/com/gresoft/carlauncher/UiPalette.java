package com.gresoft.carlauncher;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

/**
 * Piel unica de los menus (Apps, Ajustes, calendario y dialogos del launcher). Se adapta al estilo de interfaz
 * activo: el estilo clasico conserva el diseño original de cerezos; los demas usan un panel oscuro de cristal con
 * doble borde luminoso en el color de acento del tema.
 */
final class UiPalette {

    /** Acento y panel vigentes (se leen al construir cada dialogo y al pintar sus elementos). */
    static int accent = SakuraDialog.PINK;
    static int panel = 0xF2100B24;
    static boolean sakura = true;

    private UiPalette() { }

    static void apply(String styleId) {
        sakura = false;
        switch (styleId == null ? "" : styleId) {
            case ThemeConfig.STYLE_LUXURY:   accent = 0xFF38BDF8; panel = 0xF2101822; break;
            case ThemeConfig.STYLE_SPLIT:    accent = 0xFF38BDF8; panel = 0xF20B111A; break;
            case ThemeConfig.STYLE_RETRO:    accent = 0xFFFF2A85; panel = 0xF206070D; break;
            case ThemeConfig.STYLE_CYBER:    accent = 0xFFFF2E4C; panel = 0xF205070C; break;
            case ThemeConfig.STYLE_BENTO:    accent = 0xFF10B981; panel = 0xF4020403; break;
            case ThemeConfig.STYLE_OVERLAND: accent = 0xFFF97316; panel = 0xF2111312; break;
            case ThemeConfig.STYLE_JDM:      accent = 0xFFEF4444; panel = 0xF20A0D14; break;
            default:
                accent = SakuraDialog.PINK;
                panel = 0xF2100B24;
                sakura = true;
        }
    }

    /** Fondo del cuadro: borde simple rosado (clasico) o panel de cristal con halo de acento. */
    static Drawable dialogBackground(int radiusPx, float density) {
        int stroke = Math.max(1, Math.round(3 * density));
        if (sakura) return SakuraDialog.pill(panel, accent, radiusPx, stroke);
        GradientDrawable halo = SakuraDialog.pill(0x00000000, (accent & 0x00FFFFFF) | 0x33000000,
                radiusPx + Math.round(3 * density), Math.round(6 * density));
        GradientDrawable core = SakuraDialog.pill(panel, accent, radiusPx, Math.max(1, Math.round(2 * density)));
        LayerDrawable ld = new LayerDrawable(new Drawable[]{halo, core});
        int in = Math.round(3 * density);
        ld.setLayerInset(1, in, in, in, in);
        return ld;
    }
}
