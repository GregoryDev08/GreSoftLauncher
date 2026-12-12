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


import java.util.Calendar;
import java.util.Locale;

/**
 * Motor de voz neural 100% offline basado en Sherpa-ONNX + Piper VITS y AudioTrack (USAGE_MEDIA).
 * No depende de ningun motor TextToSpeech del sistema ni de clips .mp3 fijos.
 */
final class VoiceAnnouncer {

    private static final String TAG = "VoiceAnnouncer";
    static final int OIL_REMINDER_KM = 300;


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
    static void resetCache(Context c) {
        TtsClient.get(c).reset();
    }

    void play(String driver, boolean bluetooth, Runnable onComplete) {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        String text = buildDynamicGreeting(driver, bluetooth, prefs);
        speak(text, prefs.selectedVoiceId(), prefs.voiceSpeed(), onComplete);
    }

    void speakTest(String voiceId, float speed, Runnable onComplete) {
        LauncherPrefs prefs = new LauncherPrefs(ctx);
        speak(buildTestPhrase(prefs), voiceId, speed, onComplete);
    }

    void speak(final String text, final String voiceId, final float speed, final Runnable onComplete) {
        stop();
        this.onComplete = onComplete;
        if (text == null || text.trim().isEmpty()) {
            finish();
            return;
        }
        // Orden: voz GreSoft descargada (recomendada) -> voz del sistema -> solo texto.
        boolean gresoft = !TtsClient.get(ctx).disabled() && VoiceManager.isInstalled(ctx, voiceId);
        if (!gresoft) {
            SystemTts.get(ctx).speak(text, speed, () -> main.post(this::finish));
            return;
        }
        active = true;
        final int gen = ++generation;
        requestFocus();

        new Thread(() -> {
            try {
                final long t0 = System.currentTimeMillis();
                TtsClient.Result r = TtsClient.get(ctx).synth(text, voiceId, speed);
                if (r == null || gen != generation) {
                    main.post(() -> finishIfGen(gen));
                    return;
                }
                short[] pcm = readPcm(r.path);
                //noinspection ResultOfMethodCallIgnored
                new java.io.File(r.path).delete();
                if (pcm == null || pcm.length == 0) {
                    main.post(() -> finishIfGen(gen));
                    return;
                }
                Log.i(TAG, String.format(Locale.US, "TTS ok voz=%s dur=%.1fs rate=%d gen=%dms texto=\"%s\"",
                        voiceId, pcm.length / (double) r.rate, r.rate, System.currentTimeMillis() - t0, text));
                playPcm(pcm, r.rate, gen);
            } catch (Throwable t) {
                Log.e(TAG, "Error con la voz offline", t);
            }
            main.post(() -> finishIfGen(gen));
        }, "SherpaTts").start();
    }

    private static short[] readPcm(String path) {
        try (java.io.FileInputStream in = new java.io.FileInputStream(path)) {
            byte[] raw = new byte[(int) new java.io.File(path).length()];
            int off = 0;
            while (off < raw.length) {
                int n = in.read(raw, off, raw.length - off);
                if (n <= 0) break;
                off += n;
            }
            short[] pcm = new short[off / 2];
            for (int i = 0; i < pcm.length; i++) pcm[i] = (short) ((raw[2 * i] & 0xFF) | (raw[2 * i + 1] << 8));
            return pcm;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private void playPcm(short[] pcm, int sampleRate, int gen) {
        if (gen != generation || sampleRate <= 0) return;

        int minBuf = AudioTrack.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufSize = Math.max(minBuf, Math.min(pcm.length * 2, sampleRate * 2));

        // Constructor de la API 21 (AudioTrack.Builder pide Android 6): asi funciona tambien en radios con Android 5.
        AudioTrack track = new AudioTrack(
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                bufSize, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);

        synchronized (this) {
            if (gen != generation) {
                track.release();
                return;
            }
            activeTrack = track;
        }

        // Como StradaOS: se pide el audio (bajando la musica) y se deja un silencio al final; en varias radios chinas
        // el sonido se corta al terminar y se comia el final de la frase.
        final android.media.AudioManager audio = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        final android.media.AudioManager.OnAudioFocusChangeListener focus = f -> { };
        try {
            audio.requestAudioFocus(focus, android.media.AudioManager.STREAM_MUSIC,
                    android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        } catch (RuntimeException ignored) { }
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
                track.write(new short[sampleRate * 7 / 10], 0, sampleRate * 7 / 10); // silencio final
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
            try {
                audio.abandonAudioFocus(focus);
            } catch (RuntimeException ignored) { }
        }
    }

    // ---------- Construccion de frases dinamicas naturales en espanol ----------

    private static final java.util.Random RND = new java.util.Random();

    private static String pick(String... options) {
        return options[RND.nextInt(options.length)];
    }

    private String buildDynamicGreeting(String driver, boolean bluetooth, LauncherPrefs prefs) {
        Calendar now = Calendar.getInstance();
        int h = now.get(Calendar.HOUR_OF_DAY);
        int min = now.get(Calendar.MINUTE);

        String name = (driver == null || driver.trim().isEmpty()) ? "piloto" : driver.trim();
        String saludo;
        if (h >= 5 && h < 12) {
            saludo = pick("Buenos días, " + name + ".", "Qué tal, " + name + ", buenos días.",
                    "Hola " + name + ", muy buenos días.", "Buen día, " + name + ". Qué gusto verte.",
                    "Arriba " + name + ", buenos días.");
        } else if (h >= 12 && h < 19) {
            saludo = pick("Buenas tardes, " + name + ".", "Hola " + name + ", buenas tardes.",
                    "Qué tal, " + name + ", buenas tardes.", "Bienvenido de nuevo, " + name + ". Buenas tardes.",
                    "Hola " + name + ", que tengas una excelente tarde.");
        } else {
            saludo = pick("Buenas noches, " + name + ".", "Hola " + name + ", buenas noches.",
                    "Qué tal, " + name + ", buenas noches.", "Bienvenido, " + name + ". Buenas noches.",
                    "Hola " + name + ", conduce con cuidado esta noche.");
        }

        StringBuilder sb = new StringBuilder(saludo).append(' ');
        sb.append(formatTimeNatural(h, min)).append(' ');

        try {
            Weather w = Weather.cached(ctx);
            if (w != null) {
                String desc = w.description().toLowerCase(Locale.ROOT);
                String t = numberToSpanish(w.temp);
                sb.append(pick("El clima marca " + t + " grados, " + desc + ". ",
                        "Afuera hay " + t + " grados, con condición de " + desc + ". ",
                        "Ahora mismo tenemos " + t + " grados, " + desc + ". "));
            }
        } catch (RuntimeException ignored) { }

        String vehicle = prefs.vehicleName();
        float liters = prefs.liters();
        float reserve = prefs.fuelReserveLiters();
        int rangeKm = prefs.estimatedRangeKm();
        String lt = decimalToSpanish(liters);
        String rg = numberToSpanish(rangeKm);

        if (liters <= reserve) {
            sb.append(pick(
                    "Atención: tu " + vehicle + " está en reserva con " + lt + " litros, autonomía aproximada de " + rg + " kilómetros. ",
                    "Ojo, el combustible está bajo: quedan " + lt + " litros, unos " + rg + " kilómetros de autonomía. Conviene cargar pronto. "));
        } else {
            sb.append(pick(
                    "Tu " + vehicle + " tiene " + lt + " litros de combustible y una autonomía estimada de " + rg + " kilómetros. ",
                    "Cuentas con " + lt + " litros en el tanque, suficiente para unos " + rg + " kilómetros. ",
                    "El tanque marca " + lt + " litros, lo que te da cerca de " + rg + " kilómetros de recorrido. "));
        }

        int remOil = Odometer.remainingKm(ctx);
        if (remOil <= 0) {
            sb.append(pick("El cambio de aceite está vencido, recuerda programarlo pronto. ",
                    "Tu cambio de aceite ya pasó de fecha, te sugiero hacerlo cuanto antes. "));
        } else if (remOil <= OIL_REMINDER_KM) {
            sb.append(pick("Recuerda que faltan " + numberToSpanish(remOil) + " kilómetros para el cambio de aceite. ",
                    "Dentro de " + numberToSpanish(remOil) + " kilómetros toca cambiar el aceite. "));
        }

        sb.append(pick("Por favor abróchate el cinturón. ", "Recuerda abrocharte el cinturón. ",
                "Cinturón puesto y listo. ", "Revisa tus espejos y abróchate el cinturón. "));
        if (bluetooth) {
            sb.append(pick("Iniciando tu música por Bluetooth, excelente viaje.",
                    "En seguida reproduzco tu música Bluetooth, buen camino.",
                    "Conectando tu música Bluetooth. Que disfrutes el recorrido.",
                    "Pongo tu música Bluetooth, y a disfrutar del camino."));
        } else {
            sb.append(pick("Iniciando tu música local, disfruta el recorrido.",
                    "Reproduciendo tu música ahora, que tengas un excelente viaje.",
                    "Pongo tu música favorita, buen viaje.",
                    "Empieza tu lista de música local. Feliz camino."));
        }
        return sb.toString();
    }

    private static int testCounter;

    /** Frases de prueba variadas (saludos, datos del vehiculo, avisos y despedidas) que rotan en cada pulsacion. */
    private String buildTestPhrase(LauncherPrefs prefs) {
        String name = prefs.driverName(prefs.activeDriverIndex());
        String vehicle = prefs.vehicleName();
        String[] bank = {
                "Hola " + name + ". Esta es una prueba de voz neural sin conexión para tu " + vehicle
                        + ". Todos los sistemas están listos para conducir.",
                "Buenos días, " + name + ". Hoy es un gran día para salir a la carretera. ¿Listo para el viaje?",
                "Atención: faltan " + numberToSpanish(250) + " kilómetros para el próximo cambio de aceite. Programa tu mantenimiento.",
                "Tu autonomía estimada es de " + numberToSpanish(420) + " kilómetros con " + decimalToSpanish(38.5f)
                        + " litros de combustible. Excelente.",
                "Buenas noches, " + name + ". Conduce con precaución, las luces están encendidas y todo funciona correctamente.",
                "¡Bienvenido a bordo! Revisa tus espejos, abróchate el cinturón y disfruta de la música. Buen viaje."
        };
        return bank[(testCounter++) % bank.length];
    }

    private static String formatTimeNatural(int h24, int min) {
        int h12 = h24 % 12;
        if (h12 == 0) h12 = 12;
        String prefix = (h12 == 1) ? "Es la una" : "Son las " + numberToSpanish(h12);
        if (min == 0) return prefix + " en punto.";
        if (min == 15) return prefix + " y cuarto.";
        if (min == 30) return prefix + " y media.";
        if (min == 1) return prefix + " con un minuto.";
        return prefix + " con " + numberToSpanish(min) + " minutos.";
    }

    // ---------- Numeros en palabras (el sintetizador suena mas natural que leyendo digitos) ----------

    private static final String[] UNI = {"cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve",
            "diez", "once", "doce", "trece", "catorce", "quince", "dieciséis", "diecisiete", "dieciocho", "diecinueve",
            "veinte", "veintiuno", "veintidós", "veintitrés", "veinticuatro", "veinticinco", "veintiséis", "veintisiete",
            "veintiocho", "veintinueve"};
    private static final String[] DEC = {"", "", "", "treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa"};
    private static final String[] CEN = {"", "ciento", "doscientos", "trescientos", "cuatrocientos", "quinientos",
            "seiscientos", "setecientos", "ochocientos", "novecientos"};

    static String numberToSpanish(int n) {
        if (n < 0) return "menos " + numberToSpanish(-n);
        if (n < 30) return UNI[n];
        if (n < 100) {
            int d = n / 10, u = n % 10;
            return u == 0 ? DEC[d] : DEC[d] + " y " + UNI[u];
        }
        if (n == 100) return "cien";
        if (n < 1000) {
            int c = n / 100, r = n % 100;
            return r == 0 ? CEN[c] : CEN[c] + " " + numberToSpanish(r);
        }
        if (n < 1000000) {
            int m = n / 1000, r = n % 1000;
            String head = m == 1 ? "mil" : numberToSpanish(m).replaceAll("uno$", "un") + " mil";
            return r == 0 ? head : head + " " + numberToSpanish(r);
        }
        return String.valueOf(n);
    }

    static String decimalToSpanish(float v) {
        int whole = (int) v;
        int tenth = Math.round((v - whole) * 10f);
        if (tenth >= 10) { whole++; tenth = 0; }
        String w = numberToSpanish(whole).replaceAll("uno$", "un");
        return tenth == 0 ? w : w + " coma " + numberToSpanish(tenth);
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
