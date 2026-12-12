package com.gresoft.carlauncher;

import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.util.Log;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.BufferedOutputStream;

/**
 * Sintetizador de voz offline en un PROCESO APARTE (:tts). El motor nativo (Sherpa-ONNX) puede cerrarse de golpe
 * en algunas radios; aislado aqui, si eso pasa solo se pierde la voz y el launcher sigue funcionando.
 * Recibe el texto, genera el audio, lo guarda como PCM de 16 bits en la cache y responde con la ruta.
 */
public class TtsService extends Service {

    static final int MSG_SYNTH = 1, MSG_RESULT = 2, MSG_ERROR = 3, MSG_RESET = 4;
    static final String K_TEXT = "text", K_VOICE = "voice", K_SPEED = "speed", K_SEQ = "seq", K_RATE = "rate",
            K_PATH = "path";

    private static final String TAG = "TtsService";

    private HandlerThread thread;
    private Messenger messenger;
    private OfflineTts tts;
    private String ttsVoice;

    @Override
    public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("TtsSynth");
        thread.start();
        messenger = new Messenger(new Handler(thread.getLooper()) {
            @Override
            public void handleMessage(Message m) {
                if (m.what == MSG_RESET) {
                    release();
                } else if (m.what == MSG_SYNTH) {
                    synth(m);
                }
            }
        });
    }

    @Override
    public IBinder onBind(Intent i) {
        return messenger.getBinder();
    }

    @Override
    public void onDestroy() {
        release();
        if (thread != null) thread.quitSafely();
        super.onDestroy();
    }

    private void release() {
        if (tts != null) {
            try {
                tts.release();
            } catch (Throwable ignored) {
            }
            tts = null;
            ttsVoice = null;
        }
    }

    private void synth(Message m) {
        Bundle b = m.getData();
        int seq = b.getInt(K_SEQ);
        Messenger to = m.replyTo;
        try {
            OfflineTts engine = obtain(b.getString(K_VOICE));
            if (engine == null) {
                reply(to, MSG_ERROR, seq, 0, null);
                return;
            }
            GeneratedAudio audio = engine.generate(b.getString(K_TEXT), 0, b.getFloat(K_SPEED, 1f));
            float[] x = audio == null ? null : audio.getSamples();
            if (x == null || x.length == 0 || audio.getSampleRate() <= 0) {
                reply(to, MSG_ERROR, seq, 0, null);
                return;
            }
            File f = new File(getCacheDir(), "tts_" + seq + ".pcm");
            try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(f), 1 << 16)) {
                for (float v : x) {
                    float s = v * 1.15f; // leve ganancia con limitador
                    if (s > 1f) s = 1f;
                    else if (s < -1f) s = -1f;
                    int p = (int) (s * 32767f);
                    out.write(p & 0xFF);
                    out.write((p >> 8) & 0xFF);
                }
            }
            reply(to, MSG_RESULT, seq, audio.getSampleRate(), f.getAbsolutePath());
        } catch (Throwable t) {
            Log.e(TAG, "Error sintetizando voz offline", t);
            reply(to, MSG_ERROR, seq, 0, null);
        }
    }

    private void reply(Messenger to, int what, int seq, int rate, String path) {
        if (to == null) return;
        Message r = Message.obtain(null, what);
        Bundle d = new Bundle();
        d.putInt(K_SEQ, seq);
        d.putInt(K_RATE, rate);
        if (path != null) d.putString(K_PATH, path);
        r.setData(d);
        try {
            to.send(r);
        } catch (Exception ignored) {
        }
    }

    private OfflineTts obtain(String requestedVoiceId) {
        VoiceManager.ensureBundledVoices(this);
        String id = requestedVoiceId;
        VoiceManager.VoicePaths paths = VoiceManager.resolveVoicePaths(this, id);
        if (paths == null) {
            id = LauncherPrefs.DEFAULT_VOICE_ID;
            paths = VoiceManager.resolveVoicePaths(this, id);
        }
        if (paths == null) {
            id = LauncherPrefs.ALT_VOICE_ID;
            paths = VoiceManager.resolveVoicePaths(this, id);
        }
        if (paths == null) return null;
        if (tts != null && id.equals(ttsVoice)) return tts;
        release();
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
            tts = new OfflineTts(null, cfg);
            ttsVoice = id;
            return tts;
        } catch (Throwable t) {
            Log.e(TAG, "Error inicializando OfflineTts", t);
            tts = null;
            ttsVoice = null;
            return null;
        }
    }
}
