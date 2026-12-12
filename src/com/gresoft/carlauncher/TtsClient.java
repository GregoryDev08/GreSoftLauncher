package com.gresoft.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.util.Log;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Cliente del sintetizador en proceso aparte ({@link TtsService}). Si ese proceso se cierra (fallo del motor
 * nativo), el launcher no se entera mas que por un aviso: se cuenta el fallo y tras 3 seguidos se deja la voz
 * offline desactivada hasta que una sintesis funcione.
 */
final class TtsClient {

    /** Resultado de una sintesis: audio PCM 16 bits mono en un archivo temporal. */
    static final class Result {
        final String path;
        final int rate;

        Result(String path, int rate) {
            this.path = path;
            this.rate = rate;
        }
    }

    private static final String TAG = "TtsClient";
    private static final int MAX_CRASHES = 3;

    private static TtsClient instance;

    static synchronized TtsClient get(Context c) {
        if (instance == null) instance = new TtsClient(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger seq = new AtomicInteger();
    private volatile Messenger service;
    private volatile boolean binding;
    private volatile CountDownLatch waiting;
    private volatile Result result;
    private volatile int expected = -1;

    private TtsClient(Context c) {
        ctx = c;
    }

    private final Messenger inbox = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message m) {
            Bundle d = m.getData();
            if (d.getInt(TtsService.K_SEQ) != expected) return;
            if (m.what == TtsService.MSG_RESULT) {
                result = new Result(d.getString(TtsService.K_PATH), d.getInt(TtsService.K_RATE));
            }
            CountDownLatch l = waiting;
            if (l != null) l.countDown();
        }
    });

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            // Un proceso nuevo mientras se esperaba una respuesta: el anterior se cerro
            crashed();
            try {
                b.linkToDeath(() -> {
                    service = null;
                    crashed();
                }, 0);
            } catch (Exception ignored) {
            }
            service = new Messenger(b);
            binding = false;
            synchronized (TtsClient.this) {
                TtsClient.this.notifyAll();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            service = null;
            crashed();
        }
    };

    /** Cuenta un cierre del proceso de voz si habia una sintesis esperando (una sola vez por peticion). */
    private void crashed() {
        CountDownLatch l = waiting;
        if (l == null || l.getCount() == 0) return;
        synchronized (l) {
            if (l.getCount() == 0) return;
            int c = prefs().getInt("crashes", 0) + 1;
            prefs().edit().putInt("crashes", c).commit();
            Log.w(TAG, "El proceso de voz se cerro (" + c + "/" + MAX_CRASHES + ")");
            l.countDown();
            if (c >= MAX_CRASHES) {
                try {
                    ctx.unbindService(conn);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private android.content.SharedPreferences prefs() {
        return ctx.getSharedPreferences("voice_guard", Context.MODE_PRIVATE);
    }

    boolean disabled() {
        return prefs().getInt("crashes", 0) >= MAX_CRASHES;
    }

    private boolean connect() {
        if (service != null) return true;
        synchronized (this) {
            if (!binding) {
                binding = true;
                boolean ok;
                try {
                    ok = ctx.bindService(new Intent(ctx, TtsService.class), conn, Context.BIND_AUTO_CREATE);
                } catch (Exception e) {
                    ok = false;
                }
                if (!ok) {
                    binding = false;
                    return false;
                }
            }
            long end = System.currentTimeMillis() + 8000;
            while (service == null && System.currentTimeMillis() < end) {
                try {
                    wait(300);
                } catch (InterruptedException e) {
                    return false;
                }
            }
        }
        return service != null;
    }

    /** Genera el audio (bloquea; llamar fuera del hilo principal). Devuelve null si no se pudo. */
    Result synth(String text, String voiceId, float speed) {
        if (disabled()) return null;
        if (!connect()) return null;
        int id = seq.incrementAndGet();
        CountDownLatch latch = new CountDownLatch(1);
        result = null;
        expected = id;
        waiting = latch;
        Message m = Message.obtain(null, TtsService.MSG_SYNTH);
        Bundle b = new Bundle();
        b.putString(TtsService.K_TEXT, text);
        b.putString(TtsService.K_VOICE, voiceId);
        b.putFloat(TtsService.K_SPEED, speed);
        b.putInt(TtsService.K_SEQ, id);
        m.setData(b);
        m.replyTo = inbox;
        try {
            service.send(m);
            if (!latch.await(90, TimeUnit.SECONDS)) return null;
        } catch (Exception e) {
            return null;
        } finally {
            waiting = null;
        }
        Result r = result;
        if (r != null) prefs().edit().putInt("crashes", 0).apply();
        return r;
    }

    /** Libera el modelo cargado (al cambiar o borrar la voz). */
    void reset() {
        Messenger s = service;
        if (s == null) return;
        try {
            s.send(Message.obtain(null, TtsService.MSG_RESET));
        } catch (Exception ignored) {
        }
    }
}
