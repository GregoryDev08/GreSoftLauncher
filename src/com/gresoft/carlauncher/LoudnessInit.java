package com.gresoft.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Activa el interruptor "Volumen" (AudioParam.Id.LOUDNESS = 27) directamente en el servicio
 * de audio de Jancar (com.jancar.services.audio.IAudio) al encender o despertar de ACC.
 */
final class LoudnessInit {

    private static final String TAG = "LoudnessInit";

    private static final String ACTION_AUDIO_SERVICE = "com.jancar.services.action.audio";
    private static final String PKG_SERVICES = "com.jancar.services";
    private static final String DESCRIPTOR_IAUDIO = "com.jancar.services.audio.IAudio";

    // Constantes extraidas de com.jancar.sdk.audio.AudioParam$Id y IAudio$Stub$Proxy
    private static final int PARAM_ID_LOUDNESS = 27;
    private static final int TRANSACTION_IS_PARAM_AVAILABLE = 4;
    private static final int TRANSACTION_GET_PARAM_MAX = 6;
    private static final int TRANSACTION_GET_PARAM = 8;
    private static final int TRANSACTION_SET_PARAM = 9;

    // Primera pasada inmediata + segunda pasada a los 3 s por si el MCU reinicia el DSP al arrancar
    private static final long[] DELAYS_MS = {0L, 3000L};
    private static final AtomicBoolean running = new AtomicBoolean();

    private LoudnessInit() { }

    static void apply(Context c) {
        apply(c, null);
    }

    static void apply(Context c, final Runnable done) {
        final Context app = c.getApplicationContext();
        if (!running.compareAndSet(false, true)) {
            if (done != null) done.run();
            return;
        }
        Thread t = new Thread(() -> {
            try {
                for (int i = 0; i < DELAYS_MS.length; i++) {
                    if (DELAYS_MS[i] > 0) Thread.sleep(DELAYS_MS[i]);
                    boolean ok = enableLoudnessViaBinder(app);
                    if (!ok) {
                        fallbackSetParameters(app);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Throwable e) {
                Log.e(TAG, "Error activando LOUDNESS(27)", e);
            } finally {
                running.set(false);
                if (done != null) done.run();
            }
        }, "LoudnessInit");
        t.start();
    }

    private static boolean enableLoudnessViaBinder(Context app) {
        Intent intent = resolveAudioServiceIntent(app);
        final AtomicReference<IBinder> binderRef = new AtomicReference<>();
        final CountDownLatch latch = new CountDownLatch(1);

        ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                binderRef.set(service);
                latch.countDown();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                binderRef.set(null);
            }
        };

        boolean bound = false;
        try {
            bound = app.bindService(intent, conn, Context.BIND_AUTO_CREATE);
            if (!bound) {
                Log.w(TAG, "bindService devolvio false para " + intent);
                return false;
            }
            if (!latch.await(2500L, TimeUnit.MILLISECONDS)) {
                Log.w(TAG, "Timeout esperando onServiceConnected de " + ACTION_AUDIO_SERVICE);
                return false;
            }
            IBinder remote = binderRef.get();
            if (remote == null || !remote.isBinderAlive()) {
                Log.w(TAG, "IBinder nulo o inactivo");
                return false;
            }

            boolean available = transactInt(remote, TRANSACTION_IS_PARAM_AVAILABLE, PARAM_ID_LOUDNESS) != 0;
            int max = transactInt(remote, TRANSACTION_GET_PARAM_MAX, PARAM_ID_LOUDNESS);
            int target = max > 0 ? max : 1;
            int before = transactInt(remote, TRANSACTION_GET_PARAM, PARAM_ID_LOUDNESS);

            transactSetParam(remote, PARAM_ID_LOUDNESS, target);
            int after = transactInt(remote, TRANSACTION_GET_PARAM, PARAM_ID_LOUDNESS);

            Log.i(TAG, "LOUDNESS(27): available=" + available
                    + " antes=" + before + " max=" + max + " -> ahora=" + after);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Throwable e) {
            Log.e(TAG, "Fallo en transaccion Binder IAudio.setParam(27)", e);
            return false;
        } finally {
            if (bound) {
                try {
                    app.unbindService(conn);
                } catch (Throwable ignored) { }
            }
        }
    }

    private static Intent resolveAudioServiceIntent(Context app) {
        PackageManager pm = app.getPackageManager();
        Intent explicitPkg = new Intent(ACTION_AUDIO_SERVICE).setPackage(PKG_SERVICES);
        List<ResolveInfo> services = pm.queryIntentServices(explicitPkg, 0);
        if (services == null || services.isEmpty()) {
            services = pm.queryIntentServices(new Intent(ACTION_AUDIO_SERVICE), 0);
        }
        if (services != null && !services.isEmpty() && services.get(0).serviceInfo != null) {
            String pkg = services.get(0).serviceInfo.packageName;
            String cls = services.get(0).serviceInfo.name;
            return new Intent(ACTION_AUDIO_SERVICE).setComponent(new ComponentName(pkg, cls));
        }
        return explicitPkg;
    }

    private static int transactInt(IBinder remote, int code, int paramId) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR_IAUDIO);
            data.writeInt(paramId);
            remote.transact(code, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void transactSetParam(IBinder remote, int paramId, int value) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR_IAUDIO);
            data.writeInt(paramId);
            data.writeInt(value);
            remote.transact(TRANSACTION_SET_PARAM, data, reply, 0);
            reply.readException();
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void fallbackSetParameters(Context app) {
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.setParameters("loudness=1");
                Log.i(TAG, "Fallback AudioManager.setParameters(loudness=1) enviado");
            }
        } catch (Throwable e) {
            Log.e(TAG, "Fallback setParameters fallo", e);
        }
    }
}
