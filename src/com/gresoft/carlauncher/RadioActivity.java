package com.gresoft.carlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Pantalla de radio: dial, bandas y memorias. La sintonia se manda al servicio de radio de fabrica mediante
 * {@link RadioBridge}; si el equipo no lo tiene, la pantalla lo indica y ofrece abrir la radio original.
 */
public class RadioActivity extends DashActivity implements RadioBridge.Listener {

    private static final String[] BANDS = {"FM1", "FM2", "AM"};
    private static final int PRESETS = 12;
    /** Degradado de cada columna de memorias. */
    private static final int[][] TILES = {{0xDDEC4899, 0xDD9D174D}, {0xDDA855F7, 0xDD5B21B6},
            {0xDD6366F1, 0xDD3730A3}, {0xDD3B82F6, 0xDD1E3A8A}, {0xDD06B6D4, 0xDD155E75},
            {0xDD10B981, 0xDD065F46}};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private SharedPreferences store;
    private int band;
    private float frequency;
    private TextView digits, unit;
    private RadioDialView dial;
    private SpectrumView spectrum;
    private TextView notice;
    private RadioBridge radio;
    private boolean fromHardware;
    private final Runnable sendFreq = () -> sendToRadio();
    private final Button[] bandChips = new Button[BANDS.length];
    private final Button[] presets = new Button[PRESETS];

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = getSharedPreferences("radio", MODE_PRIVATE);
        band = Math.max(0, Math.min(BANDS.length - 1, store.getInt("band", 0)));
        build();
        showBand(band);
        radio = RadioBridge.get(this);
        wakeChip();
        if (radio.available()) {
            notice.setText("Conectando con la radio…");
            radio.setListener(this);
            radio.connect(this::syncFromRadio);
        } else {
            notice.setText("Este equipo no tiene el servicio de radio compatible. Usa \"Radio original\".");
        }
    }

    private static boolean chipWoken;

    /**
     * El chip de radio solo se enciende (y el audio se conecta) cuando la app de fabrica lo arranca; el servicio
     * al que hablamos solo cambia la frecuencia. Por eso, la primera vez tras encender el equipo se abre un
     * instante la radio original y se vuelve aqui: el chip queda encendido y ya sintoniza desde nuestra pantalla.
     */
    private void wakeChip() {
        if (chipWoken) return;
        try {
            Intent i = new Intent().setComponent(new android.content.ComponentName("com.jancar.radio",
                    "com.jancar.radio.activity.RadioMainActivity"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
            chipWoken = true;
            final int myTask = getTaskId();
            handler.postDelayed(() -> {
                try {
                    ((android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).moveTaskToFront(myTask, 0);
                    return;
                } catch (RuntimeException e) {
                    android.util.Log.w("RadioActivity", "moveTaskToFront", e);
                }
                Intent back = new Intent(this, RadioActivity.class);
                back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                startActivity(back);
            }, 4500);
        } catch (RuntimeException e) {
            android.util.Log.w("RadioActivity", "no se pudo encender el chip", e);
        }
    }

    @Override
    protected void onDestroy() {
        if (radio != null) radio.setListener(null);
        handler.removeCallbacks(sendFreq);
        super.onDestroy();
    }

    /** Toma la banda y la frecuencia que tiene la radio en este momento. */
    private void syncFromRadio() {
        if (!radio.ready()) {
            notice.setText("No se pudo conectar con la radio. Prueba \"Radio original\".");
            return;
        }
        int hb = radio.band();
        int hf = radio.freq();
        notice.setText("Radio conectada");
        if (hb == 0 && band != 2) band = 2;
        else if (hb == 1 && band == 2) band = 0;
        showBandUi(band);
        if (hf > 0) {
            fromHardware = true;
            tune(am() ? hf : hf / 1000f);
            fromHardware = false;
        }
    }

    private void sendToRadio() {
        if (radio == null || !radio.ready()) return;
        radio.setFreq(Math.round(am() ? frequency : frequency * 1000f));
    }

    @Override public void onFreq(int raw) {
        float f = am() ? raw : raw / 1000f;
        if (raw > 0 && Math.abs(f - frequency) > step() / 4) {
            fromHardware = true;
            tune(f);
            fromHardware = false;
        }
    }

    @Override public void onSignal(int a, int b) { }

    @Override public void onStereo(boolean on) { }

    @Override public void onPs(String text) {
        if (text != null && !text.trim().isEmpty()) notice.setText(text.trim());
    }

    @Override public void onState() { }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(watchAudio);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(watchAudio);
        super.onPause();
    }

    /** Las barras solo se mueven cuando de verdad hay audio sonando en el equipo. */
    private final Runnable watchAudio = new Runnable() {
        @Override
        public void run() {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            spectrum.setPlaying(am != null && am.isMusicActive());
            handler.postDelayed(this, 1000);
        }
    };

    private boolean am() {
        return band == 2;
    }

    private float min() {
        return am() ? 530 : 76f;
    }

    private float max() {
        return am() ? 1710 : 108f;
    }

    private float step() {
        return am() ? 10 : 0.1f;
    }

    private String format(float f) {
        return am() ? String.valueOf(Math.round(f)) : String.format(Locale.US, "%.1f", f);
    }

    private void build() {
        LinearLayout page = page(R.drawable.bg_radio, null);
        LinearLayout top = topBar(page, "Radio");
        for (int i = 0; i < BANDS.length; i++) {
            final int n = i;
            bandChips[i] = chip(BANDS[i], v -> showBand(n));
            top.addView(bandChips[i], size(68, 44));
        }
        String stock = prefs.stockRadio();
        top.addView(chip("Radio original", v -> openStock(stock.isEmpty() ? "com.jancar.radio" : stock,
                "com.jancar.radio", "com.syu.radio", "com.xyauto.radio", "com.ts.radio", "com.nwd.radio")),
                size(-2, 44));

        // Cabecera: la antena del fondo queda libre a la izquierda y la frecuencia sobre el cielo
        LinearLayout hero = new LinearLayout(this);
        page.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1.35f));
        hero.addView(new View(this), new LinearLayout.LayoutParams(0, -1, 0.75f));
        LinearLayout reading = new LinearLayout(this);
        reading.setOrientation(LinearLayout.VERTICAL);
        reading.setGravity(Gravity.CENTER);
        hero.addView(reading, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout number = new LinearLayout(this);
        number.setGravity(Gravity.CENTER);
        digits = text(84, true, Color.WHITE);
        digits.setIncludeFontPadding(false);
        float glyph = digits.getTextSize();
        digits.getPaint().setShader(new LinearGradient(0, 0, 0, glyph,
                new int[]{0xFFFFFFFF, 0xFFF9A8D4, 0xFF67E8F9}, null, Shader.TileMode.CLAMP));
        unit = text(22, true, CYAN);
        unit.setPadding(px(10), px(32), 0, 0);
        number.addView(digits);
        number.addView(unit);
        reading.addView(number, new LinearLayout.LayoutParams(-1, -2));
        spectrum = new SpectrumView(this);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-1, px(40));
        el.setMargins(px(30), px(4), px(30), 0);
        reading.addView(spectrum, el);
        notice = text(13, true, 0xFFFDE68A);
        notice.setGravity(Gravity.CENTER);
        notice.setShadowLayer(8, 0, 0, 0xFF000000);
        notice.setPadding(0, px(4), 0, 0);
        reading.addView(notice, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout tuner = card();
        tuner.setOrientation(LinearLayout.HORIZONTAL);
        tuner.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(tuner, new LinearLayout.LayoutParams(-1, 0, 0.8f));
        tuner.addView(key("◀◀", v -> tune(frequency - 5 * step())), size(60, 54));
        tuner.addView(key("−", v -> tune(frequency - step())), size(54, 54));
        dial = new RadioDialView(this, PINK);
        dial.setListener(this::tune);
        tuner.addView(dial, new LinearLayout.LayoutParams(0, -1, 1f));
        tuner.addView(key("+", v -> tune(frequency + step())), size(54, 54));
        tuner.addView(key("▶▶", v -> tune(frequency + 5 * step())), size(60, 54));

        LinearLayout memory = new LinearLayout(this);
        memory.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(-1, 0, 0.85f);
        ml.topMargin = px(5);
        page.addView(memory, ml);
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int k = 0; k < PRESETS / 2; k++) {
                final int n = r * (PRESETS / 2) + k;
                presets[n] = chip("", v -> recall(n));
                presets[n].setTextSize(18);
                presets[n].setPadding(0, 0, 0, 0);
                presets[n].setOnLongClickListener(v -> {
                    save(n);
                    return true;
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                lp.setMargins(px(3), px(3), px(3), px(3));
                row.addView(presets[n], lp);
            }
            memory.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
        }
        TextView hint = text(11, false, 0xDDFFFFFF);
        hint.setText("Memorias: toca para sintonizar · mantén pulsado para guardar");
        hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(8, 0, 0, 0xFF000000);
        memory.addView(hint, new LinearLayout.LayoutParams(-1, -2));
    }

    private Button key(String label, View.OnClickListener l) {
        Button b = chip(label, l);
        b.setTextSize(20);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(gradient(0xCC7C3AED, 0xCC312E81, 30));
        return b;
    }

    private void showBand(int b) {
        boolean changedType = (b == 2) != (band == 2);
        showBandUi(b);
        if (changedType && radio != null && radio.ready()) radio.setBand(am() ? 0 : 1);
        tune(store.getFloat("freq_" + b, am() ? 880 : 98.1f));
    }

    private void showBandUi(int b) {
        band = b;
        store.edit().putInt("band", b).apply();
        for (int i = 0; i < BANDS.length; i++) light(bandChips[i], i == b);
        unit.setText(am() ? "kHz" : "MHz");
    }

    private void tune(float f) {
        // Al pasar un extremo de la banda se continua por el otro, como en un auto
        if (f < min() - step() / 2) f = max();
        else if (f > max() + step() / 2) f = min();
        frequency = min() + Math.round((f - min()) / step()) * step();
        store.edit().putFloat("freq_" + band, frequency).apply();
        digits.setText(format(frequency));
        dial.set(min(), max(), step(), frequency);
        paintPresets();
        if (!fromHardware) {
            handler.removeCallbacks(sendFreq);
            handler.postDelayed(sendFreq, 150);
        }
    }

    private String presetKey(int n) {
        return "preset_" + band + "_" + n;
    }

    private void recall(int n) {
        float f = store.getFloat(presetKey(n), 0);
        if (f > 0) tune(f);
        else save(n);
    }

    private void save(int n) {
        store.edit().putFloat(presetKey(n), frequency).apply();
        Toast.makeText(this, format(frequency) + " guardada en la memoria " + (n + 1), Toast.LENGTH_SHORT).show();
        paintPresets();
    }

    private void paintPresets() {
        for (int i = 0; i < PRESETS; i++) {
            float f = store.getFloat(presetKey(i), 0);
            int[] colors = TILES[i % TILES.length];
            presets[i].setText(f > 0 ? format(f) : "+ " + (i + 1));
            // vacias: el mismo color pero apagado; la que suena lleva borde blanco grueso
            android.graphics.drawable.GradientDrawable g = f > 0 ? gradient(colors[0], colors[1], 18)
                    : gradient((colors[0] & 0x00FFFFFF) | 0x55000000, (colors[1] & 0x00FFFFFF) | 0x55000000, 18);
            if (f > 0 && Math.abs(f - frequency) < step() / 2) g.setStroke(px(3), Color.WHITE);
            presets[i].setBackground(g);
        }
    }
}
