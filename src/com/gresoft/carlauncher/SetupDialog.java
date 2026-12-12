package com.gresoft.carlauncher;

import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Primeros datos tras el tutorial: nombre del conductor (y otros, opcional), nombre del auto y accesos de inicio. */
final class SetupDialog {

    private static final int GREEN = 0xFF22C55E;
    private static final int NAME_INPUT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS;

    private SetupDialog() { }

    static void start(WebHomeActivity a, Runnable onDone) {
        askDrivers(a, onDone);
    }

    private static void askDrivers(final WebHomeActivity a, final Runnable onDone) {
        final SakuraDialog sd = new SakuraDialog(a, "¿Cuál es tu nombre?", 0.56f);
        sd.mandatory();
        final List<EditText> fields = new ArrayList<>();
        final int stored = Math.max(1, a.prefs.driverCount());
        fields.add(sd.input("Escribe tu nombre", a.prefs.storedDriverName(0), NAME_INPUT));
        for (int i = 1; i < stored; i++) {
            fields.add(sd.input("Otro conductor", a.prefs.storedDriverName(i), NAME_INPUT));
        }
        // Enlace discreto para sumar conductores sin estorbar a quien conduce solo
        final TextView more = sd.text("+ Agregar otro conductor (opcional)", 15, false);
        more.setTextColor(0xB3FFFFFF);
        more.setGravity(Gravity.CENTER);
        more.setPadding(0, sd.px(8), 0, sd.px(8));
        more.setVisibility(fields.size() < LauncherPrefs.MAX_DRIVERS ? View.VISIBLE : View.GONE);
        more.setOnClickListener(v -> {
            EditText e = sd.input("Nombre del otro conductor", "", NAME_INPUT);
            sd.content.removeView(e);
            sd.content.addView(e, sd.content.indexOfChild(more));
            fields.add(e);
            e.requestFocus();
            if (fields.size() >= LauncherPrefs.MAX_DRIVERS) more.setVisibility(View.GONE);
        });
        sd.content.addView(more);

        sd.fullButton("Continuar", GREEN, v -> {
            if (value(fields.get(0)).isEmpty()) {
                fields.get(0).setError("Escribe tu nombre para continuar");
                return;
            }
            int count = 0;
            for (EditText e : fields) {
                String name = value(e);
                if (!name.isEmpty()) a.prefs.setDriverName(count++, name);
            }
            a.prefs.setDriverCount(count);
            a.prefs.setActiveDriver(0);
            sd.dismiss();
            askVehicle(a, onDone);
        });
        sd.show();
    }

    private static void askVehicle(final WebHomeActivity a, final Runnable onDone) {
        final SakuraDialog sd = new SakuraDialog(a, "¿Cómo se llama tu auto?", 0.56f);
        sd.mandatory();
        sd.label("Un apodo, o su marca y modelo.");
        final EditText car = sd.input("Nombre, o marca y modelo", a.prefs.storedVehicleName(), NAME_INPUT);
        sd.fullButton("Continuar", GREEN, v -> {
            if (value(car).isEmpty()) {
                car.setError("Escribe un nombre para continuar");
                return;
            }
            a.prefs.setVehicleName(value(car));
            sd.dismiss();
            askShortcuts(a, onDone);
        });
        sd.show();
    }

    private static void askShortcuts(final WebHomeActivity a, final Runnable onDone) {
        final SakuraDialog sd = new SakuraDialog(a, "Tus accesos de inicio", 0.70f);
        sd.mandatory();
        sd.label("Toca uno para cambiar su app. Puedes dejarlos así.");
        final String[] slots = {LauncherPrefs.SHORTCUT_PHONE, LauncherPrefs.SHORTCUT_EQ,
                LauncherPrefs.SHORTCUT_RADIO, LauncherPrefs.SHORTCUT_LOCAL, LauncherPrefs.SHORTCUT_BT};
        final String[] labels = {"Teléfono", "Ecualizador", "Radio", "Música local", "Música BT"};
        final int[] icons = {R.drawable.nv_phone, R.drawable.nv_equalizer, R.drawable.nv_radio,
                R.drawable.nv_music, R.drawable.nv_music_bt};
        android.widget.LinearLayout row = sd.row();
        for (int i = 0; i < slots.length; i++) {
            final int idx = i;
            final Button b = sd.button(labels[i], UiPalette.accent, null);
            b.setTextSize(15);
            final Runnable paint = () -> {
                android.graphics.drawable.Drawable icon = Shortcuts.appIcon(a, slots[idx]);
                CharSequence name = Shortcuts.appName(a, slots[idx]);
                if (icon == null) {
                    icon = a.getDrawable(icons[idx]).mutate();
                    icon.setTint(Color.WHITE);
                }
                icon.setBounds(0, 0, sd.px(44), sd.px(44));
                b.setCompoundDrawables(null, icon, null, null);
                b.setText(name == null ? labels[idx] : name);
            };
            paint.run();
            b.setOnClickListener(v -> HomeDialogs.showShortcutPicker(a, slots[idx], labels[idx], paint));
            sd.add(row, b);
        }
        sd.fullButton("Listo", GREEN, v -> {
            a.prefs.setSetupDone();
            sd.dismiss();
            a.refreshHome();
            if (onDone != null) onDone.run();
        });
        sd.show();
    }

    private static String value(EditText e) {
        return e.getText().toString().trim();
    }
}
