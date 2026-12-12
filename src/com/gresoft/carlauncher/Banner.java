package com.gresoft.carlauncher;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Aviso destacado en la parte alta del inicio. Muestra, por prioridad: version nueva del launcher, mensaje que
 * llega de la nube (Google Sheets) y la sugerencia de descargar el mapa sin internet. Se puede cerrar con la X:
 * el aviso de version vuelve a las 24 h, el mensaje no reaparece (hasta que cambie el texto) y el mapa a los 7 dias.
 */
final class Banner {

    private static final long DAY = 24L * 3600_000L;

    private final WebHomeActivity a;
    private LinearLayout view;
    private TextView text;
    private Runnable onTap, onClose;
    private static boolean voiceBusy;

    Banner(WebHomeActivity activity) {
        a = activity;
    }

    private int px(float dp) {
        return Math.round(dp * a.getResources().getDisplayMetrics().density);
    }

    private void build() {
        view = new LinearLayout(a);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(px(16), px(8), px(8), px(8));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xF2008F5D, 0xF2007A8A});
        g.setCornerRadius(px(26));
        g.setStroke(px(2), 0xFF00FFA3);
        view.setBackground(g);
        view.setElevation(px(8));
        text = new TextView(a);
        text.setTextColor(Color.WHITE);
        text.setTextSize(15);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.addView(text, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView x = new TextView(a);
        x.setText("✕");
        x.setTextColor(Color.WHITE);
        x.setTextSize(18);
        x.setGravity(Gravity.CENTER);
        x.setOnClickListener(v -> {
            if (onClose != null) onClose.run();
            hide();
        });
        view.addView(x, new LinearLayout.LayoutParams(px(40), px(36)));
        view.setOnClickListener(v -> {
            if (onTap != null) onTap.run();
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(px(560), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = px(34);
        ((ViewGroup) a.getWindow().getDecorView()).addView(view, lp);
    }

    private void hide() {
        if (view != null) view.setVisibility(View.GONE);
    }

    private void show(String msg, Runnable tap, Runnable close) {
        if (view == null) build();
        text.setText(msg);
        onTap = tap;
        onClose = close;
        view.setVisibility(View.VISIBLE);
    }

    /** Decide que aviso mostrar (si hay alguno). */
    void refresh() {
        if (a.isFinishing()) return;
        final LauncherPrefs p = a.prefs;
        long now = System.currentTimeMillis();
        android.content.SharedPreferences s = a.getSharedPreferences("banner", android.content.Context.MODE_PRIVATE);

        int cur = RemoteManager.currentVersionCode(a);
        if (p.otaAvailableCode() > cur && !p.otaApkUrl().isEmpty() && now > s.getLong("ota_snooze", 0)) {
            final int code = p.otaAvailableCode();
            show("⬆ Nueva versión " + p.otaAvailableName() + " disponible · toca para actualizar",
                    () -> SettingsDialog.showRemoteTab(a),
                    () -> s.edit().putLong("ota_snooze", System.currentTimeMillis() + DAY).apply());
            return;
        }
        final String msg = p.remoteMessage();
        if (!msg.isEmpty() && !String.valueOf(msg.hashCode()).equals(s.getString("msg_closed", ""))) {
            show("📢 " + msg, null, () -> s.edit().putString("msg_closed", String.valueOf(msg.hashCode())).apply());
            return;
        }
        final String voiceId = p.selectedVoiceId();
        if (!VoiceManager.isInstalled(a, voiceId) && now > s.getLong("voice_snooze", 0)
                && p.tutorialDone() && p.setupDone() && !voiceBusy) {
            final VoiceManager.VoiceInfo vi = VoiceManager.findCatalogInfo(voiceId);
            show("🔊 Activa la voz GreSoft (recomendada, " + (vi == null ? 21 : vi.sizeMb) + " MB) · toca para descargar",
                    () -> {
                        if (vi == null) return;
                        voiceBusy = true;
                        Toast.makeText(a, "Descargando la voz…", Toast.LENGTH_LONG).show();
                        hide();
                        VoiceManager.downloadVoice(a, vi, new VoiceManager.DownloadListener() {
                            @Override public void onProgress(int percent, String status) { }
                            @Override public void onFinished(boolean ok, String message) {
                                voiceBusy = false;
                                a.runOnUiThread(() -> {
                                    VoiceAnnouncer.resetCache(a);
                                    Toast.makeText(a, ok ? "Voz lista" : "No se pudo descargar la voz: " + message,
                                            Toast.LENGTH_LONG).show();
                                    refresh();
                                });
                            }
                        });
                    },
                    () -> s.edit().putLong("voice_snooze", System.currentTimeMillis() + 7 * DAY).apply());
            return;
        }
        final MapDownloader md = MapDownloader.get(a);
        if (!md.installed() && !md.running() && p.onlineMap() && now > s.getLong("map_snooze", 0)
                && p.tutorialDone() && p.setupDone()) {
            show("🗺 Descarga el mapa sin internet (130 MB) · toca para empezar",
                    () -> {
                        md.start();
                        Toast.makeText(a, "Descargando el mapa… puedes seguir usando el launcher", Toast.LENGTH_LONG).show();
                        hide();
                    },
                    () -> s.edit().putLong("map_snooze", System.currentTimeMillis() + 7 * DAY).apply());
            return;
        }
        hide();
    }
}
