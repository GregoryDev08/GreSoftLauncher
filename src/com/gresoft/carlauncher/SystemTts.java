package com.gresoft.carlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import java.util.HashMap;
import java.util.Locale;

/**
 * Voz del sistema (motor TextToSpeech de Android). Es la voz "nativa": no pesa nada en el APK, pero muchas radios
 * chinas no traen motor. Si no hay, {@link #available()} es falso y el launcher sugiere instalar uno (Google) o
 * usar la voz descargable de GreSoft. Espera a que el motor arranque (al encender tarda) y reintenta una vez.
 */
final class SystemTts implements TextToSpeech.OnInitListener {

    private static final String TAG = "SystemTts";
    static final String GOOGLE_TTS = "com.google.android.tts";

    private static SystemTts instance;

    static synchronized SystemTts get(Context c) {
        if (instance == null) instance = new SystemTts(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ready, failed;
    private String pendingText;
    private float pendingSpeed = 1f;
    private Runnable pendingDone;
    private int retries;

    private SystemTts(Context c) {
        ctx = c;
    }

    /** Hay algun motor TextToSpeech instalado. */
    boolean available() {
        Intent i = new Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE);
        return !ctx.getPackageManager().queryIntentServices(i, PackageManager.MATCH_DEFAULT_ONLY).isEmpty()
                || !ctx.getPackageManager().queryIntentServices(i, 0).isEmpty();
    }

    /** Abre la ficha de Google Speech Services en Play Store (o en el navegador). */
    void openInstall(Context from) {
        try {
            from.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + GOOGLE_TTS))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            try {
                from.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=" + GOOGLE_TTS))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Habla; onDone se llama siempre (tambien si no hay voz). */
    synchronized void speak(String text, float speed, Runnable onDone) {
        pendingText = text;
        pendingSpeed = speed;
        pendingDone = onDone;
        if (failed || !available()) {
            finish();
            return;
        }
        if (tts == null) {
            try {
                tts = new TextToSpeech(ctx, this);
            } catch (RuntimeException e) {
                failed = true;
                finish();
            }
            // si el motor tarda, no se queda esperando para siempre
            main.postDelayed(() -> {
                if (!ready && pendingText != null) finish();
            }, 20000);
        } else if (ready) {
            say();
        }
    }

    @Override
    public void onInit(final int status) {
        main.post(() -> {
            if (status != TextToSpeech.SUCCESS) {
                if (retries++ < 1) {
                    try {
                        if (tts != null) tts.shutdown();
                    } catch (RuntimeException ignored) {
                    }
                    tts = null;
                    main.postDelayed(() -> {
                        if (pendingText != null) speak(pendingText, pendingSpeed, pendingDone);
                    }, 4000);
                } else {
                    failed = true;
                    finish();
                }
                return;
            }
            Locale es = new Locale("es", "MX");
            int r = tts.isLanguageAvailable(es);
            if (r < TextToSpeech.LANG_AVAILABLE) {
                es = new Locale("es");
                r = tts.isLanguageAvailable(es);
            }
            if (r < TextToSpeech.LANG_AVAILABLE) {
                Log.w(TAG, "el motor no tiene español");
                failed = true;
                finish();
                return;
            }
            tts.setLanguage(es);
            ready = true;
            if (pendingText != null) say();
        });
    }

    @SuppressWarnings("deprecation")
    private void say() {
        final String text = pendingText;
        final Runnable done = pendingDone;
        pendingText = null;
        pendingDone = null;
        if (text == null) return;
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        final AudioManager.OnAudioFocusChangeListener focus = f -> { };
        try {
            am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
            tts.setSpeechRate(Math.max(0.5f, Math.min(2f, pendingSpeed)));
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { end(am, focus, done); }
                @Override public void onError(String id) { end(am, focus, done); }
            });
            HashMap<String, String> p = new HashMap<>();
            p.put(TextToSpeech.Engine.KEY_PARAM_STREAM, String.valueOf(AudioManager.STREAM_MUSIC));
            p.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "gs");
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, p);
            tts.playSilence(700, TextToSpeech.QUEUE_ADD, p);
            main.postDelayed(() -> end(am, focus, done), 25000); // red de seguridad
        } catch (RuntimeException e) {
            end(am, focus, done);
        }
    }

    private boolean ended;

    private void end(AudioManager am, AudioManager.OnAudioFocusChangeListener focus, Runnable done) {
        main.post(() -> {
            try {
                am.abandonAudioFocus(focus);
            } catch (RuntimeException ignored) {
            }
            if (done != null) done.run();
        });
    }

    private void finish() {
        Runnable d = pendingDone;
        pendingDone = null;
        pendingText = null;
        if (d != null) main.post(d);
    }
}
