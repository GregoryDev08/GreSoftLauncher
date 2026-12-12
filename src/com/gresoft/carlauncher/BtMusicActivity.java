package com.gresoft.carlauncher;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/** Musica del telefono por Bluetooth: caratula grande, ecualizador, controles y cola (si el telefono la envia). */
public class BtMusicActivity extends DashActivity implements NowPlaying.Listener {

    private static final NowPlaying.Source BT = NowPlaying.Source.BT;

    private NowPlaying music;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ImageView blurred;
    private Bitmap blurredFor;
    private CoverView cover;
    private SpectrumView spectrum;
    private TextView title, artist, elapsed, total, status;
    private SeekBar progress;
    private ImageButton play;
    private Button covers, floating;
    private LinearLayout queue, side;
    private boolean dragging;
    private String queueShown;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        music = NowPlaying.get(this);
        build();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1); // ecualizador con audio real
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        queueShown = null;
        music.addListener(this);
        paintToggles();
        onNowPlayingChanged();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        music.removeListener(this);
        handler.removeCallbacks(tick);
        super.onPause();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            handler.postDelayed(this, 500);
        }
    };

    private void build() {
        blurred = new ImageView(this);
        blurred.setScaleType(ImageView.ScaleType.CENTER_CROP);
        blurred.setVisibility(View.GONE);
        LinearLayout page = page(R.drawable.bg_bt, blurred);

        LinearLayout top = topBar(page, "Música Bluetooth");
        status = text(13, true, Color.WHITE);
        status.setSingleLine(true);
        status.setPadding(px(12), px(7), px(12), px(7));
        status.setBackground(gradient(0x88000000, 0x55000000, 20));
        top.addView(status, size(-2, -2));
        top.addView(chip("Ajustes BT", v -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))),
                size(-2, 44));
        top.addView(chip("App original", v -> openStock("com.jancar.music/com.jancar.music.activity.BTMusicActivity",
                "com.jancar.bt", "com.syu.btmusic")), size(-2, 44));

        LinearLayout body = new LinearLayout(this);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        cover = new CoverView(this);
        body.addView(cover, new LinearLayout.LayoutParams(0, -1, 1.05f));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_VERTICAL);
        center.setPadding(px(10), 0, px(6), 0);
        body.addView(center, new LinearLayout.LayoutParams(0, -1, 1f));

        TextView source = text(12, true, CYAN);
        source.setText("SONANDO DESDE TU TELÉFONO");
        source.setLetterSpacing(0.18f);
        center.addView(source);
        title = text(30, true, Color.WHITE);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setShadowLayer(18, 0, 0, 0xCCEC4899);
        center.addView(title, new LinearLayout.LayoutParams(-1, -2));
        artist = text(18, false, 0xDDFFFFFF);
        artist.setSingleLine(true);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        center.addView(artist, new LinearLayout.LayoutParams(-1, -2));

        spectrum = new SpectrumView(this);
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(-1, 0, 1f);
        el.topMargin = px(6);
        center.addView(spectrum, el);

        progress = new SeekBar(this);
        progress.setMax(1000);
        progress.getProgressDrawable().setTint(PINK);
        progress.getThumb().setTint(Color.WHITE);
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                long d = music.duration(BT);
                if (d > 0) music.seek(BT, d * s.getProgress() / 1000);
            }
        });
        center.addView(progress, new LinearLayout.LayoutParams(-1, px(30)));
        LinearLayout times = new LinearLayout(this);
        times.setPadding(px(14), 0, px(14), 0);
        elapsed = text(13, true, 0xCCFFFFFF);
        total = text(13, true, 0xCCFFFFFF);
        total.setGravity(Gravity.END);
        times.addView(elapsed, new LinearLayout.LayoutParams(0, -2, 1f));
        times.addView(total, new LinearLayout.LayoutParams(0, -2, 1f));
        center.addView(times, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(0, px(4), 0, px(4));
        controls.addView(round(R.drawable.ic_prev, 0xAA312E81, 0xAA1E1B4B, 19, v -> music.skip(BT, false)),
                size(66, 66));
        play = round(R.drawable.ic_play, PINK, VIOLET, 24, v -> music.playPause(BT));
        controls.addView(play, size(88, 88));
        controls.addView(round(R.drawable.ic_next, 0xAA312E81, 0xAA1E1B4B, 19, v -> music.skip(BT, true)),
                size(66, 66));
        controls.addView(new VolumeDial(this, PINK), size(78, 78)); // perilla de volumen
        center.addView(controls, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout extra = new LinearLayout(this);
        extra.setGravity(Gravity.CENTER);
        floating = chip("Flotante", v -> toggleFloating());
        covers = chip("Carátulas", v -> toggleCovers());
        extra.addView(floating, size(-2, 40));
        extra.addView(covers, size(-2, 40));
        extra.addView(chip("Ecualizador", v -> openShortcut(LauncherPrefs.SHORTCUT_EQ)), size(-2, 40));
        extra.addView(chip("Teléfono", v -> openShortcut(LauncherPrefs.SHORTCUT_PHONE)), size(-2, 40));
        center.addView(extra, new LinearLayout.LayoutParams(-1, -2));

        // La cola solo ocupa sitio cuando el telefono la comparte
        side = card();
        side.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -1, 0.55f);
        sl.setMargins(px(4), px(6), 0, 0);
        body.addView(side, sl);
        TextView head = text(15, true, CYAN);
        head.setText("A continuación");
        side.addView(head);
        ScrollView scroll = new ScrollView(this);
        queue = new LinearLayout(this);
        queue.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(queue);
        side.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private void toggleFloating() {
        if (FloatingPlayer.isActive(this)) {
            FloatingPlayer.disable(this);
        } else {
            FloatingPlayer.enable(this);
        }
        paintToggles();
    }

    private void toggleCovers() {
        boolean on = !prefs.coversOnline();
        prefs.setCoversOnline(on);
        Toast.makeText(this, on ? "Carátulas: se buscan en iTunes enviando artista y título"
                : "Carátulas en internet desactivadas", Toast.LENGTH_LONG).show();
        paintToggles();
        music.addListener(this); // refresca y vuelve a pedir la caratula
        music.removeListener(this);
        music.refreshArt();
    }

    private void paintToggles() {
        light(floating, FloatingPlayer.isActive(this));
        light(covers, prefs.coversOnline());
    }

    private void openShortcut(String slot) {
        String target = prefs.shortcutTarget(slot);
        if (target == null || target.isEmpty()) {
            Toast.makeText(this, "Asigna una app desde la pantalla de inicio", Toast.LENGTH_LONG).show();
        } else {
            openStock(target);
        }
    }

    @Override
    public void onNowPlayingChanged() {
        NowPlaying.Track t = music.track(BT);
        boolean has = !t.title.isEmpty();
        boolean playing = music.isPlaying(BT);
        title.setText(has ? t.title : "Reproduce algo en tu teléfono");
        artist.setText(has ? t.artist : "Conéctalo por Bluetooth y aparecerá aquí");
        String pos = has && t.total > 1 && t.index > 0 ? "  ·  Canción " + t.index + " de " + t.total : "";
        status.setText(has ? (playing ? "● Reproduciendo" : "● En pausa") + pos : "○ Esperando teléfono");
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        cover.setArt(t.art);
        cover.setPlaying(playing);
        spectrum.setPlaying(playing);
        showBlurred(t.art);
        showQueue();
        updateTime();
    }

    /** La caratula, muy desenfocada, tine toda la pantalla con los colores del disco. */
    private void showBlurred(Bitmap art) {
        if (art == blurredFor) return;
        blurredFor = art;
        if (art == null) {
            blurred.setVisibility(View.GONE);
            return;
        }
        Bitmap tiny = Bitmap.createScaledBitmap(art, 24, 24, true);
        Bitmap soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(tiny, 96, 96, true), 384, 384, true);
        blurred.setImageBitmap(soft);
        blurred.setColorFilter(0xA6000000, android.graphics.PorterDuff.Mode.SRC_ATOP);
        blurred.setVisibility(View.VISIBLE);
    }

    private void showQueue() {
        final MediaController session = music.session(BT);
        List<MediaSession.QueueItem> items = session == null ? null : session.getQueue();
        StringBuilder key = new StringBuilder("q");
        if (items != null) {
            for (MediaSession.QueueItem i : items) key.append(i.getQueueId()).append(',');
        }
        if (key.toString().equals(queueShown)) return;
        queueShown = key.toString();
        queue.removeAllViews();
        side.setVisibility(items == null || items.isEmpty() ? View.GONE : View.VISIBLE);
        if (items == null) return;
        int n = 0;
        for (MediaSession.QueueItem item : items) {
            if (++n > 40) break;
            TextView row = text(15, false, Color.WHITE);
            CharSequence name = item.getDescription().getTitle();
            row.setText(n + "  " + (name == null ? "" : name));
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(0, px(9), 0, px(9));
            final long id = item.getQueueId();
            row.setOnClickListener(v -> session.getTransportControls().skipToQueueItem(id));
            queue.addView(row);
        }
    }

    private void updateTime() {
        long pos = music.position(BT), dur = music.duration(BT);
        elapsed.setText(pos >= 0 ? time(pos) : "--:--");
        total.setText(dur > 0 ? time(dur) : "--:--");
        if (!dragging) progress.setProgress(dur > 0 && pos >= 0 ? (int) (pos * 1000 / dur) : 0);
        progress.setEnabled(dur > 0 && music.session(BT) != null);
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }
}
