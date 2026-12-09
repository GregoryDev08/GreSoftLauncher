package com.gresoft.carlauncher;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.util.Calendar;
import java.util.Locale;

/**
 * Motor de voz neural 100% offline basado en Sherpa-ONNX + Piper VITS y AudioTrack (USAGE_MEDIA).
 * No depende de ningun motor TextToSpeech del sistema ni de clips .mp3 fijos.
 */
final class VoiceAnnouncer {

    private static final String TAG = "VoiceAnnouncer";
    static final int OIL_REMINDER_KM = 300;

    private static final Object TTS_LOCK = new Object();
    private static OfflineTts cachedTts;
    private static String cachedVoiceId;
    private static volatile boolean jniUnavailable;

    private final Context ctx;
    private final AudioManager am;
    private final Handler main = new Handler(Looper.getMainLooper());

    private AudioFocusRequest focusRequest;
    private AudioTrack activeTrack;
    private volatile boolean active;
    private volatile int generation;
    private Runnable onComplete;

    private final Runnable reassertFocus = () -> {
        if (active) requestFocus();
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (active && (change == AudioManager.AUDIOFOCUS_LOSS
                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)) {
            main.removeCallbacks(reassertFocus);
            main.postDelayed(reassertFocus, 150L);
        }
    };

    VoiceAnnouncer(Context c) {
        ctx = c.getApplicationContext();
        am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
    }

    /** Pre-extrae modelos incluidos en segundo plano al abrir la app para arranque instantaneo. */
    static void warmupAsync(final Context c) {
        final Context app = c.getApplicationContext();
        new Thread(() -> VoiceManager.ensureBundledVoices(app), "VoiceWarmup").start();
    }

    /** Libera el modelo en cache si el usuario cambio o elimino la voz activa en Ajustes. */
    static void resetCache() {
        synchronized (TTS_LOCK) {
            if (cachedTts != null) {
                try {
                    cachedTts.release();
                } catch (Throwable ignored) { }
                cachedTts = null;
                cachedVoiceId = null;
            }
        }
    }

    void play(String driver, boolean bluetooth, Runnable onComplete) {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        String text = buildDynamicGreeting(driver, bluetooth, prefs);
        speak(text, prefs.selectedVoiceId(), prefs.voiceSpeed(), onComplete);
    }

    void speakTest(String voiceId, float speed, Runnable onComplete) {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        String name = prefs.driverName(prefs.activeDriverIndex());
        String text = String.format(Locale.US,
                "Hola %s. Esta es una prueba de voz neural offline para tu %s. Todos los sistemas listos para conducir.",
                name, prefs.vehicleName());
        speak(text, voiceId, speed, onComplete);
    }

    void speak(final String text, final String voiceId, final float speed, final Runnable onComplete) {
        stop();
        this.onComplete = onComplete;
        if (text == null || text.trim().isEmpty() || jniUnavailable) {
            finish();
            return;
        }
        active = true;
        final int gen = ++generation;
        requestFocus();

        new Thread(() -> {
            try {
                OfflineTts tts = obtainTts(voiceId);
                if (tts == null || gen != generation) {
                    main.post(() -> finishIfGen(gen));
                    return;
                }
                GeneratedAudio audio = tts.generate(text, 0, speed);
                if (audio == null || audio.getSamples() == null || audio.getSamples().length == 0 || gen != generation) {
                    main.post(() -> finishIfGen(gen));
                    return;
                }
                playSamples(audio.getSamples(), audio.getSampleRate(), gen);
            } catch (UnsatisfiedLinkError | NoClassDefFoundError e) {
                jniUnavailable = true;
                Log.e(TAG, "Motor nativo Sherpa-ONNX no compatible con este dispositivo (JNI)", e);
            } catch (Throwable t) {
                Log.e(TAG, "Error sintetizando voz offline", t);
            }
            main.post(() -> finishIfGen(gen));
        }, "SherpaTts").start();
    }

    private OfflineTts obtainTts(String requestedVoiceId) {
        VoiceManager.ensureBundledVoices(ctx);
        String id = requestedVoiceId;
        VoiceManager.VoicePaths paths = VoiceManager.resolveVoicePaths(ctx, id);
        if (paths == null) {
            id = LauncherPrefs.DEFAULT_VOICE_ID;
            paths = VoiceManager.resolveVoicePaths(ctx, id);
        }
        if (paths == null) {
            id = LauncherPrefs.ALT_VOICE_ID;
            paths = VoiceManager.resolveVoicePaths(ctx, id);
        }
        if (paths == null) return null;

        synchronized (TTS_LOCK) {
            if (cachedTts != null && id.equals(cachedVoiceId)) {
                return cachedTts;
            }
            if (cachedTts != null) {
                try {
                    cachedTts.release();
                } catch (Throwable ignored) { }
                cachedTts = null;
                cachedVoiceId = null;
            }
            try {
                OfflineTtsVitsModelConfig vits = new OfflineTtsVitsModelConfig();
                vits.setModel(paths.modelPath);
                vits.setTokens(paths.tokensPath);
                vits.setDataDir(paths.dataDirPath);

                OfflineTtsModelConfig modelCfg = new OfflineTtsModelConfig();
                modelCfg.setVits(vits);
                modelCfg.setNumThreads(2);
                modelCfg.setDebug(false);
                modelCfg.setProvider("cpu");

                OfflineTtsConfig cfg = new OfflineTtsConfig();
                cfg.setModel(modelCfg);

                cachedTts = new OfflineTts(null, cfg);
                cachedVoiceId = id;
                return cachedTts;
            } catch (UnsatisfiedLinkError | NoClassDefFoundError e) {
                jniUnavailable = true;
                cachedTts = null;
                cachedVoiceId = null;
                Log.e(TAG, "No se pudo cargar libsherpa-onnx-jni.so en este dispositivo", e);
                return null;
            } catch (Throwable t) {
                cachedTts = null;
                cachedVoiceId = null;
                Log.e(TAG, "Error inicializando OfflineTts", t);
                return null;
            }
        }
    }

    private void playSamples(float[] samples, int sampleRate, int gen) {
        if (gen != generation || sampleRate <= 0) return;
        short[] pcm = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            float v = samples[i] * 1.15f; // leve ganancia segura con limitador
            if (v > 1f) v = 1f;
            else if (v < -1f) v = -1f;
            pcm[i] = (short) (v * 32767f);
        }

        int minBuf = AudioTrack.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufSize = Math.max(minBuf, Math.min(pcm.length * 2, sampleRate * 2));

        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(bufSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();

        synchronized (this) {
            if (gen != generation) {
                track.release();
                return;
            }
            activeTrack = track;
        }

        try {
            track.play();
            int offset = 0;
            while (offset < pcm.length && gen == generation && active) {
                int chunk = Math.min(2048, pcm.length - offset);
                int written = track.write(pcm, offset, chunk);
                if (written <= 0) break;
                offset += written;
            }
            if (gen == generation && active) {
                // Esperar drenado final del buffer antes de pasar a autoplay
                long tailMs = Math.min(600L, (long) bufSize * 500L / sampleRate);
                try {
                    Thread.sleep(tailMs);
                } catch (InterruptedException ignored) { }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Error reproduciendo AudioTrack", t);
        } finally {
            synchronized (this) {
                if (activeTrack == track) activeTrack = null;
            }
            try {
                track.stop();
            } catch (Exception ignored) { }
            try {
                track.release();
            } catch (Exception ignored) { }
        }
    }

    // ---------- Construccion de frases dinamicas naturales en espanol ----------

    private String buildDynamicGreeting(String driver, boolean bluetooth, LauncherPrefs prefs) {
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        int min = now.get(Calendar.MINUTE);
        int seed = now.get(Calendar.DAY_OF_YEAR) + h + min;

        String name = (driver == null || driver.trim().isEmpty()) ? "piloto" : driver.trim();
        String saludo;
        if (h >= 5 && h < 12) {
            saludo = (seed % 2 == 0) ? "Buenos días, " + name + "." : "Qué tal, " + name + ", buenos días.";
        } else if (h >= 12 && h < 19) {
            saludo = (seed % 2 == 0) ? "Buenas tardes, " + name + "." : "Hola " + name + ", buenas tardes.";
        } else {
            saludo = (seed % 2 == 0) ? "Buenas noches, " + name + "." : "Hola " + name + ", buenas noches.";
        }

        StringBuilder sb = new StringBuilder(saludo).append(' ');
        sb.append(formatTimeNatural(h, min)).append(' ');

        try {
            Weather w = Weather.cached(ctx);
            if (w != null) {
                sb.append("El clima marca ").append(w.temp).append(" grados, ")
                  .append(w.description().toLowerCase(Locale.ROOT)).append(". ");
            }
        } catch (RuntimeException ignored) { }

        String vehicle = prefs.vehicleName();
        float liters = prefs.liters();
        float reserve = prefs.fuelReserveLiters();
        int rangeKm = prefs.estimatedRangeKm();

        if (liters <= reserve) {
            sb.append(String.format(Locale.US,
                    "Atención: tu %s está en reserva con %.1f litros, autonomía aproximada de %d kilómetros. ",
                    vehicle, liters, rangeKm));
        } else {
            sb.append(String.format(Locale.US,
                    "Tu %s tiene %.1f litros de combustible y una autonomía estimada de %d kilómetros. ",
                    vehicle, liters, rangeKm));
        }

        int remOil = Odometer.remainingKm(ctx);
        if (remOil <= 0) {
            sb.append("El cambio de aceite está vencido, recuerda programarlo pronto. ");
        } else if (remOil <= OIL_REMINDER_KM) {
            sb.append("Recuerda que faltan ").append(remOil).append(" kilómetros para el cambio de aceite. ");
        }

        if (bluetooth) {
            sb.append((seed % 2 == 0)
                    ? "Por favor abróchate el cinturón. Iniciando tu música por Bluetooth, excelente viaje."
                    : "Cinturón puesto y listo. En seguida reproduzco tu música Bluetooth, buen camino.");
        } else {
            sb.append((seed % 2 == 0)
                    ? "Por favor abróchate el cinturón. Iniciando tu música local, disfruta el recorrido."
                    : "Cinturón asegurado. Reproduciendo tu música ahora, que tengas un excelente viaje.");
        }
        return sb.toString();
    }

    private static String formatTimeNatural(int h24, int min) {
        int h12 = h24 % 12;
        if (h12 == 0) h12 = 12;
        String prefix = (h12 == 1) ? "Es la una" : "Son las " + h12;
        if (min == 0) return prefix + " en punto.";
        if (min == 15) return prefix + " y cuarto.";
        if (min == 30) return prefix + " y media.";
        if (min == 1) return prefix + " con un minuto.";
        return prefix + " y " + min + ".";
    }

    private void finishIfGen(int gen) {
        if (gen == generation) finish();
    }

    private void finish() {
        active = false;
        main.removeCallbacks(reassertFocus);
        abandonFocus();
        Runnable cb = onComplete;
        onComplete = null;
        if (cb != null) cb.run();
    }

    void stop() {
        generation++;
        onComplete = null;
        active = false;
        main.removeCallbacksAndMessages(null);
        AudioTrack t;
        synchronized (this) {
            t = activeTrack;
            activeTrack = null;
        }
        if (t != null) {
            try {
                t.pause();
                t.flush();
                t.stop();
            } catch (Exception ignored) { }
        }
        abandonFocus();
    }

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
            Log.w(TAG, "no se pudo pedir foco de audio", e);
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
            Log.w(TAG, "no se pudo soltar foco de audio", e);
        }
    }
}
