package com.gresoft.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.content.res.Resources;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Asistente de voz modular: arma una lista de clips .mp3 de res/raw/ y los reproduce uno tras otro,
 * por encima de la musica, sin cortes y sin huecos.
 */
final class VoiceAnnouncer {

    private static final String TAG = "VoiceAnnouncer";
    static final float FUEL_RESERVE_PCT = 20f;
    static final int OIL_REMINDER_KM = 300;

    /** Ganancia aplicada a la voz (en milibelios: 1200 mB = +12 dB con limitador integrado). */
    private static final int VOICE_GAIN_MB = 1200;

    /** Pausa entre frases distintas y pausa al unir partes de una misma frase (hora + minutos, clima + grados). */
    private static final long GAP_PHRASE_MS = 170;
    private static final long GAP_JOIN_MS = 35;
    /** Amplitud PCM16 por encima de la cual se considera que hay voz (silencio de fondo ~ -40 dB). */
    private static final int LOUD = 450;
    private static final long TAIL_PAD_MS = 25;
    private static final long LEAD_PAD_MS = 15;

    private static final class Clip {
        String name;
        MediaPlayer mp;
        LoudnessEnhancer booster;
        long leadMs;     // silencio inicial medido
        long endMs;      // instante (desde el inicio del archivo) en que termina la voz
        long gapMs;      // pausa que va despues de este clip
    }

    private final Context ctx;
    private final Resources res;
    private final AudioManager am;
    private final SharedPreferences trims;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final ArrayDeque<Clip> ready = new ArrayDeque<>();
    private final List<Clip> live = new ArrayList<>();
    private AudioFocusRequest focusRequest;
    private boolean active;
    private boolean advanceDue;
    private boolean prepDone;
    private volatile int generation;
    private int playingCount;
    private int advanceToken;
    private Clip lastStarted;
    private Runnable onComplete;

    private final Runnable reassertFocus = () -> {
        if (active) requestFocus();
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        Log.i(TAG, "cambio de foco de audio " + change + " (el saludo continua)");
        if (active && (change == AudioManager.AUDIOFOCUS_LOSS
                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)) {
            main.removeCallbacks(reassertFocus);
            main.postDelayed(reassertFocus, 150L);
        }
    };

    VoiceAnnouncer(Context c) {
        ctx = c.getApplicationContext();
        res = ctx.getResources();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        trims = ctx.getSharedPreferences("voice_trim", Context.MODE_PRIVATE);
    }

    // ---------- Lista de clips ----------

    /** Arma la lista de nombres de res/raw (sin extension) para el conductor y la reproduce. */
    void play(String driver) {
        play(driver, null);
    }

    void play(String driver, Runnable onComplete) {
        boolean bt = LauncherPrefs.DRIVER_GREGORY.equalsIgnoreCase(driver);
        play(driver, bt, onComplete);
    }

    void play(String driver, boolean bluetooth, Runnable onComplete) {
        stop();
        this.onComplete = onComplete;
        final List<String> names = buildClips(driver, bluetooth);
        if (names.isEmpty()) {
            finish();
            return;
        }
        active = true;
        advanceDue = true;
        prepDone = false;
        playingCount = 0;
        final int gen = ++generation;
        requestFocus();
        new Thread(() -> prepare(names, gen), "VoicePrep").start();
    }

    private List<String> buildClips(String driver, boolean bluetooth) {
        List<String> out = new ArrayList<>();
        String clean = driver == null ? "" : driver.trim().toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]", "");
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        int min = now.get(Calendar.MINUTE);

        // a) Saludo segun la hora (si existe clip grabado para ese conductor)
        String greetPrefix = (h >= 5 && h < 12 ? "saludo_dias_" : h >= 12 && h < 19 ? "saludo_tarde_" : "saludo_noche_");
        if (!clean.isEmpty() && res.getIdentifier(greetPrefix + clean, "raw", ctx.getPackageName()) != 0) {
            out.add(greetPrefix + clean);
        }

        // b) Hora actual (formato de 12 horas)
        int h12 = h % 12 == 0 ? 12 : h % 12;
        out.add("hora_" + h12);
        if (min == 0) out.add("hora_en_punto");
        else if (min == 1) out.add("con_un_minuto");
        else if (min == 30) out.add("y_media");
        else out.add("minuto_" + min);

        // c) Clima actual, si esta disponible
        try {
            Weather w = Weather.cached(ctx);
            if (w != null) {
                out.add(weatherClip(w));
                out.add("grados_" + Math.max(1, Math.min(35, w.temp)));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "sin clima", e);
        }

        // d) Estado del auto
        out.add("sistemas_corsa_cien");
        try {
            LauncherPrefs prefs = new LauncherPrefs(ctx);
            float cap = prefs.tankCapacity() > 0 ? prefs.tankCapacity() : LauncherPrefs.TANK_L;
            if (prefs.liters() / cap * 100f < FUEL_RESERVE_PCT) out.add("combustible_reserva");
            if (Odometer.remainingKm(ctx) <= OIL_REMINDER_KM) out.add("recordatorio_cambioaceite");
        } catch (RuntimeException e) {
            Log.w(TAG, "sin estado del auto", e);
        }

        // e) Cierre segun fuente preferida del conductor
        if (bluetooth) {
            out.add("recordatorio_cinturon_musicabt");
            out.add("excelente_viaje");
        } else {
            out.add("recordatorio_cinturon_musica");
            out.add("disfruta_mucho_camino");
        }
        return out;
    }

    /** Condicion del clima segun el codigo WMO de Open-Meteo y si es de dia. */
    private static String weatherClip(Weather w) {
        int c = w.code;
        if (c >= 95) return "tormenta_electrica";
        if (c == 0 || c == 1) return w.isDay ? "cielo_despejado" : "noche_despejada";
        if (c == 2) return "parcialmente_nublado";
        if ((c >= 51 && c <= 67) || (c >= 80 && c <= 82)) return "lloviendo";
        return "bastante_nublado";
    }

    /** Pausa tras un clip: corta si le sigue la otra mitad de la frase (hora -> minutos, clima -> grados). */
    private static long gapAfter(String name) {
        if (name.matches("hora_\\d+")) return GAP_JOIN_MS;
        switch (name) {
            case "tormenta_electrica":
            case "cielo_despejado":
            case "noche_despejada":
            case "parcialmente_nublado":
            case "lloviendo":
            case "bastante_nublado":
                return GAP_JOIN_MS;
            default:
                return GAP_PHRASE_MS;
        }
    }

    // ---------- Preparacion (hilo aparte) ----------

    /** Carga y prepara los clips por adelantado, en orden, y los entrega al hilo principal. */
    private void prepare(List<String> names, int gen) {
        for (String n : names) {
            if (gen != generation) return;
            final Clip c = load(n);
            if (c == null) continue;
            main.post(() -> onReady(c, gen));
        }
        main.post(() -> onPrepDone(gen));
    }

    private Clip load(String name) {
        int id = res.getIdentifier(name, "raw", ctx.getPackageName());
        if (id == 0) {
            Log.w(TAG, "falta res/raw/" + name + ".mp3, se omite");
            return null;
        }
        MediaPlayer mp = null;
        AssetFileDescriptor afd = null;
        try {
            afd = res.openRawResourceFd(id);
            if (afd == null) return null;
            long[] trim = trimFor(name, id, afd.getLength());
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            mp.setVolume(1.0f, 1.0f);
            mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            mp.prepare();

            int dur = mp.getDuration();
            Clip c = new Clip();
            c.name = name;
            c.mp = mp;
            c.gapMs = gapAfter(name);

            try {
                LoudnessEnhancer booster = new LoudnessEnhancer(mp.getAudioSessionId());
                booster.setTargetGain(VOICE_GAIN_MB);
                booster.setEnabled(true);
                c.booster = booster;
            } catch (Throwable t) {
                Log.w(TAG, "LoudnessEnhancer no disponible para " + name, t);
            }

            if (trim != null && trim[1] > trim[0] && dur > 0) {
                c.leadMs = Math.min(trim[0], dur);
                c.endMs = Math.min(trim[1], dur);
            } else {
                c.leadMs = 0;
                c.endMs = Math.max(dur, 0);
            }
            return c;
        } catch (Exception e) {
            Log.w(TAG, "clip omitido: " + name, e);
            if (mp != null) {
                try {
                    mp.release();
                } catch (Exception ignored) { }
            }
            return null;
        } finally {
            if (afd != null) {
                try {
                    afd.close();
                } catch (Exception ignored) { }
            }
        }
    }

    // ---------- Medicion de silencio (una sola vez por clip, se guarda) ----------

    private long[] trimFor(String name, int resId, long length) {
        String cached = trims.getString(name, null);
        if (cached != null) {
            try {
                String[] p = cached.split(",");
                if (p.length == 3 && Long.parseLong(p[2]) == length) {
                    return new long[]{Long.parseLong(p[0]), Long.parseLong(p[1])};
                }
            } catch (NumberFormatException ignored) { }
        }
        AssetFileDescriptor afd = null;
        try {
            afd = res.openRawResourceFd(resId);
            long[] t = analyze(afd);
            if (t != null) {
                trims.edit().putString(name, t[0] + "," + t[1] + "," + length).apply();
                Log.i(TAG, name + ": voz de " + t[0] + " a " + t[1] + " ms");
            }
            return t;
        } catch (Throwable e) {
            Log.w(TAG, "no se pudo medir el silencio de " + name, e);
            return null;
        } finally {
            if (afd != null) {
                try {
                    afd.close();
                } catch (Exception ignored) { }
            }
        }
    }

    private static long[] analyze(AssetFileDescriptor afd) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            ex.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (fmt == null) return null;
            ex.selectTrack(track);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();

            int rate = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
            int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inEos = false, outEos = false;
            long frames = 0;
            long firstLoud = -1, lastLoud = -1;
            long deadline = SystemClock.uptimeMillis() + 6000;

            while (!outEos && SystemClock.uptimeMillis() < deadline) {
                if (!inEos) {
                    int ii = codec.dequeueInputBuffer(4000);
                    if (ii >= 0) {
                        ByteBuffer ib = codec.getInputBuffer(ii);
                        int n = ib == null ? -1 : ex.readSampleData(ib, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inEos = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 4000);
                if (oi >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(oi);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        ShortBuffer sb = ob.order(ByteOrder.nativeOrder()).asShortBuffer();
                        int chs = Math.max(1, ch);
                        int n = sb.remaining() / chs;
                        for (int f = 0; f < n; f++) {
                            boolean loud = false;
                            for (int k = 0; k < chs; k++) {
                                int v = sb.get(f * chs + k);
                                if (v > LOUD || v < -LOUD) {
                                    loud = true;
                                    break;
                                }
                            }
                            if (loud) {
                                long ms = (frames + f) * 1000L / rate;
                                if (firstLoud < 0) firstLoud = ms;
                                lastLoud = ms;
                            }
                        }
                        frames += n;
                    }
                    outEos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    codec.releaseOutputBuffer(oi, false);
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                }
            }
            if (firstLoud < 0) return null;
            return new long[]{Math.max(0, firstLoud - LEAD_PAD_MS), lastLoud + TAIL_PAD_MS};
        } finally {
            try {
                if (codec != null) {
                    codec.stop();
                    codec.release();
                }
            } catch (Exception ignored) { }
            ex.release();
        }
    }

    // ---------- Reproduccion encadenada (hilo principal) ----------

    private void onReady(Clip c, int gen) {
        if (gen != generation || !active) {
            release(c);
            return;
        }
        ready.add(c);
        if (advanceDue) startNext();
    }

    private void onPrepDone(int gen) {
        if (gen != generation) return;
        prepDone = true;
        checkFinished();
    }

    private void startNext() {
        final Clip c = ready.poll();
        if (c == null) return;
        advanceDue = false;
        lastStarted = c;
        playingCount++;
        live.add(c);
        final int token = ++advanceToken;
        c.mp.setOnCompletionListener(m -> onClipDone(c, token));
        c.mp.setOnErrorListener((m, what, extra) -> {
            Log.w(TAG, "error al reproducir " + c.name + " (" + what + "/" + extra + ")");
            onClipDone(c, token);
            return true;
        });
        requestFocus();
        try {
            if (c.leadMs > 0) c.mp.seekTo((int) c.leadMs);
            c.mp.start();
        } catch (IllegalStateException e) {
            Log.w(TAG, "no se pudo iniciar " + c.name, e);
            onClipDone(c, token);
            return;
        }
        Clip next = ready.peek();
        long nextLead = next == null ? 0 : next.leadMs;
        long delay = Math.max(0, (c.endMs - c.leadMs) + c.gapMs - nextLead);
        main.postDelayed(() -> advance(token), delay);
    }

    private void advance(int token) {
        if (token != advanceToken || !active) return;
        advanceToken++;
        advanceDue = true;
        if (!ready.isEmpty()) startNext();
        else checkFinished();
    }

    private void onClipDone(Clip c, int token) {
        if (!live.remove(c)) return;
        release(c);
        playingCount--;
        if (c == lastStarted && token == advanceToken) advance(token);
        checkFinished();
    }

    private void checkFinished() {
        if (active && prepDone && ready.isEmpty() && playingCount == 0) finish();
    }

    private void finish() {
        active = false;
        main.removeCallbacks(reassertFocus);
        abandonFocus();
        Runnable cb = onComplete;
        onComplete = null;
        if (cb != null) cb.run();
    }

    /** Corta el saludo (si suena) y suelta el foco de audio. */
    void stop() {
        generation++;
        onComplete = null;
        active = false;
        advanceDue = false;
        advanceToken++;
        main.removeCallbacksAndMessages(null);
        for (Clip c : new ArrayList<>(live)) release(c);
        live.clear();
        Clip c;
        while ((c = ready.poll()) != null) release(c);
        playingCount = 0;
        abandonFocus();
    }

    private void release(Clip c) {
        LoudnessEnhancer booster = c.booster;
        c.booster = null;
        if (booster != null) {
            try {
                booster.setEnabled(false);
                booster.release();
            } catch (Throwable ignored) { }
        }
        MediaPlayer mp = c.mp;
        c.mp = null;
        if (mp == null) return;
        try {
            mp.setOnCompletionListener(null);
            mp.setOnErrorListener(null);
            mp.release();
        } catch (Exception ignored) { }
    }

    // ---------- Foco de audio ----------

    private void requestFocus() {
        if (am == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusRequest == null) {
                    focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build())
                            .setOnAudioFocusChangeListener(focusListener)
                            .build();
                }
                am.requestAudioFocus(focusRequest);
            } else {
                //noinspection deprecation
                am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "no se pudo pedir el foco de audio", e);
        }
    }

    private void abandonFocus() {
        if (am == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (focusRequest != null) am.abandonAudioFocusRequest(focusRequest);
                focusRequest = null;
            } else {
                //noinspection deprecation
                am.abandonAudioFocus(focusListener);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "no se pudo soltar el foco de audio", e);
        }
    }
}
