package com.gresoft.carlauncher;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Recorrido de bienvenida muy visual (iconos y pocas palabras); se repite desde Ajustes. */
final class TutorialDialog {

    private static final class Tile {
        final int icon, color;
        final String title, hint;

        Tile(int icon, int color, String title, String hint) {
            this.icon = icon;
            this.color = color;
            this.title = title;
            this.hint = hint;
        }
    }

    private static final class Page {
        final String title;
        final Tile[] tiles;

        Page(String title, Tile... tiles) {
            this.title = title;
            this.tiles = tiles;
        }
    }

    private static final int BLUE = 0xFF38BDF8, GREEN = 0xFF22C55E, AMBER = 0xFFF59E0B, PINK = 0xFFF472B6;

    private static Page[] pages() {
        return new Page[]{
                new Page("Tu tablero",
                        new Tile(R.drawable.ic_nav, BLUE, "Mapa", "Toca para navegar"),
                        new Tile(R.drawable.wx_partly_cloudy, AMBER, "Clima y hora", "Fecha: calendario"),
                        new Tile(R.drawable.ic_music, PINK, "Música", "Carátula: abrir"),
                        new Tile(R.drawable.nv_gear, GREEN, "Ajustes", "Todo se cambia aquí")),
                new Page("Gestos",
                        new Tile(R.drawable.ic_play, GREEN, "Toca", "Abre la app"),
                        new Tile(R.drawable.nv_grid, AMBER, "Mantén pulsado", "Cambia la app"),
                        new Tile(R.drawable.nv_gear, BLUE, "Mantén el fondo", "Abre Ajustes")),
                new Page("Tu auto",
                        new Tile(R.drawable.ic_apps, BLUE, "Combustible", "Toca para recargar"),
                        new Tile(R.drawable.ic_nav, AMBER, "Odómetro", "Toca para ajustar"),
                        new Tile(R.drawable.nv_equalizer, PINK, "Aceite", "Avisa el cambio")),
                new Page("Voz y estilo",
                        new Tile(R.drawable.nv_phone, GREEN, "Te saluda", "Sin internet"),
                        new Tile(R.drawable.nv_music_bt, BLUE, "Tu música", "Arranca sola"),
                        new Tile(R.drawable.sakura_flower, PINK, "8 temas", "Ajustes → Apariencia"))
        };
    }

    private final WebHomeActivity a;
    private final SakuraDialog sd;
    private final Page[] pages = pages();
    private final LinearLayout tiles;
    private final TextView title, dots;
    private final Button prev, next;
    private int page;

    static TutorialDialog show(WebHomeActivity a, Runnable onClosed) {
        TutorialDialog t = new TutorialDialog(a, onClosed);
        t.sd.show();
        return t;
    }

    private TutorialDialog(WebHomeActivity a, final Runnable onClosed) {
        this.a = a;
        sd = new SakuraDialog(a, "Bienvenido", 0.78f);
        sd.dialog.setCancelable(false);
        sd.dialog.setOnDismissListener(d -> {
            a.prefs.setTutorialDone();
            if (onClosed != null) onClosed.run();
        });

        title = sd.text("", 22, true);
        title.setTextColor(UiPalette.accent);
        title.setGravity(Gravity.CENTER);
        sd.content.addView(title);
        tiles = new LinearLayout(a);
        tiles.setPadding(0, sd.px(18), 0, sd.px(6));
        sd.content.addView(tiles, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        dots = sd.text("", 18, true);
        dots.setGravity(Gravity.CENTER);
        dots.setTextColor(0xB3FFFFFF);
        dots.setPadding(0, sd.px(8), 0, sd.px(4));
        sd.content.addView(dots);

        LinearLayout row = sd.row();
        Button skip = sd.button("Omitir", 0xFF6B7280, v -> sd.dismiss());
        prev = sd.button("Anterior", UiPalette.accent, v -> go(page - 1));
        next = sd.button("Siguiente", GREEN, v -> {
            if (page >= pages.length - 1) sd.dismiss();
            else go(page + 1);
        });
        sd.add(row, skip);
        sd.add(row, prev);
        sd.add(row, next);
        go(0);
    }

    private LinearLayout tile(Tile t) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView icon = new ImageView(a);
        Drawable d = a.getDrawable(t.icon).mutate();
        if (t.icon != R.drawable.sakura_flower && t.icon != R.drawable.wx_partly_cloudy) d.setTint(Color.WHITE);
        icon.setImageDrawable(d);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor((t.color & 0x00FFFFFF) | 0x55000000);
        circle.setStroke(sd.px(3), t.color);
        icon.setBackground(circle);
        int pad = sd.px(24);
        icon.setPadding(pad, pad, pad, pad);
        box.addView(icon, new LinearLayout.LayoutParams(sd.px(104), sd.px(104)));

        TextView name = sd.text(t.title, 18, true);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, sd.px(10), 0, 0);
        box.addView(name);
        TextView hint = sd.text(t.hint, 14, false);
        hint.setGravity(Gravity.CENTER);
        hint.setTextColor(0xB3FFFFFF);
        box.addView(hint);
        return box;
    }

    private void go(int p) {
        page = Math.max(0, Math.min(pages.length - 1, p));
        title.setText(pages[page].title);
        tiles.removeAllViews();
        for (Tile t : pages[page].tiles) {
            tiles.addView(tile(t), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pages.length; i++) sb.append(i == page ? "●" : "○").append(' ');
        dots.setText(sb.toString().trim());
        prev.setEnabled(page > 0);
        prev.setAlpha(page > 0 ? 1f : 0.4f);
        next.setText(page == pages.length - 1 ? "Empezar" : "Siguiente");
    }
}
