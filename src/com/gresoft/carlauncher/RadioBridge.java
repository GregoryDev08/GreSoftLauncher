package com.gresoft.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.util.Log;

/**
 * Puente al servicio de radio de fabrica (com.jancar.services, interfaz IRadio). Las llamadas se hacen con
 * Parcel directamente (los codigos de transaccion salen del propio servicio del equipo), asi no hace falta
 * incluir sus clases. Si el equipo no tiene ese servicio, {@link #available()} es falso y la pantalla avisa.
 */
final class RadioBridge {

    interface Listener {
        void onFreq(int raw);
        void onSignal(int a, int b);
        void onStereo(boolean on);
        void onPs(String text);
        void onState();
    }

    private static final String TAG = "RadioBridge";
    private static final String RADIO = "com.jancar.services.radio.IRadio";
    private static final String CALLBACK = "com.jancar.services.radio.IRadioCallback";

    // IRadio
    private static final int OPEN = 1, CLOSE = 2, SET_FREQ = 3, GET_FREQ = 4, SET_BAND = 5, GET_BAND = 6,
            SCAN_UP = 8, SCAN_DOWN = 9, SCAN_ALL = 10, SCAN_STOP = 11, STEP = 12, GET_ZONE = 20,
            MUTE = 28, UNMUTE = 29;

    private static RadioBridge instance;

    static synchronized RadioBridge get(Context c) {
        if (instance == null) instance = new RadioBridge(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private IBinder service;
    private boolean binding;
    private Listener listener;
    private int lastFreq = -1;
    private final StringBuilder scan = new StringBuilder();

    private RadioBridge(Context c) {
        ctx = c;
    }

    void setListener(Listener l) {
        listener = l;
    }

    boolean ready() {
        return service != null && service.isBinderAlive();
    }

    boolean available() {
        try {
            return ctx.getPackageManager().resolveService(intent(), 0) != null;
        } catch (Exception e) {
            return false;
        }
    }

    private Intent intent() {
        return new Intent("com.jancar.services.action.radio").setPackage("com.jancar.services");
    }

    /** Conecta (si hace falta) y abre la radio; {@code then} se ejecuta en el hilo principal cuando esta lista. */
    void connect(final Runnable then) {
        if (ready()) {
            if (then != null) then.run();
            return;
        }
        if (binding) return;
        binding = true;
        try { // la radio de fabrica es quien maneja el chip: se asegura de que este viva
            ctx.startService(new Intent().setComponent(new ComponentName("com.jancar.radio", "com.jancar.radio.FmService")));
        } catch (Exception ignored) {
        }
        ServiceConnection sc = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName n, IBinder b) {
                service = b;
                binding = false;
                try {
                    Parcel d = Parcel.obtain(), r = Parcel.obtain();
                    d.writeInterfaceToken(RADIO);
                    d.writeStrongBinder(callback);
                    d.writeString(ctx.getPackageName());
                    b.transact(OPEN, d, r, 0);
                    r.readException();
                    d.recycle();
                    r.recycle();
                    Log.i(TAG, "radio abierta, freq=" + freq() + " banda=" + band());
                } catch (Exception e) {
                    Log.w(TAG, "open fallo: " + e);
                }
                if (then != null) main.post(then);
            }

            @Override
            public void onServiceDisconnected(ComponentName n) {
                service = null;
            }
        };
        boolean ok;
        try {
            ok = ctx.bindService(intent(), sc, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            ok = false;
        }
        if (!ok) {
            binding = false;
            Log.w(TAG, "no se pudo enlazar el servicio de radio");
        }
    }

    void close() {
        call(CLOSE);
    }

    int freq() {
        return callInt(GET_FREQ);
    }

    int band() {
        return callInt(GET_BAND);
    }

    int zone() {
        return callInt(GET_ZONE);
    }

    void setFreq(int raw) {
        call(SET_FREQ, raw);
    }

    void setBand(int b) {
        call(SET_BAND, b);
    }

    void step(int dir) {
        call(STEP, dir);
    }

    void seek(boolean up) {
        call(up ? SCAN_UP : SCAN_DOWN, 0);
    }

    void scanAll() {
        call(SCAN_ALL);
    }

    void stopScan() {
        call(SCAN_STOP);
    }

    /** Emisora siguiente / anterior: salta un canal (200 kHz en FM, 10 kHz en AM) dando la vuelta a la banda. */
    void nudge(int dir) {
        int b = band();
        int f = freq();
        if (f <= 0) return;
        int step = b == 1 ? 200 : 10, min = b == 1 ? 76000 : 530, max = b == 1 ? 108000 : 1710;
        f += dir * step;
        if (f > max) f = min;
        else if (f < min) f = max;
        setFreq(f);
    }

    /** "FM 98.3 MHz" / "AM 880 kHz" para mostrar. */
    String describe() {
        int b = band();
        int f = freq();
        if (f <= 0) return "";
        return b == 1 ? String.format(java.util.Locale.US, "FM %.1f MHz", f / 1000f) : "AM " + f + " kHz";
    }

    void mute(boolean on) {
        call(on ? MUTE : UNMUTE);
    }

    private void call(int code, int... ints) {
        callInt(code, ints);
    }

    private int callInt(int code, int... ints) {
        IBinder b = service;
        if (b == null) return -1;
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(RADIO);
            for (int i : ints) d.writeInt(i);
            b.transact(code, d, r, 0);
            r.readException();
            return r.dataAvail() >= 4 ? r.readInt() : 0;
        } catch (Exception e) {
            Log.w(TAG, "llamada " + code + " fallo: " + e);
            return -1;
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    /** Avisos del servicio (cambio de frecuencia, senal, estereo, RDS). */
    private final Binder callback = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            try {
                data.enforceInterface(CALLBACK);
                switch (code) {
                    case 1: // onSetFreq
                    case 4: { // onFreqChanged
                        final int f = data.readInt();
                        lastFreq = f;
                        main.post(() -> {
                            if (listener != null) listener.onFreq(f);
                        });
                        break;
                    }
                    case 9: { // onSignalUpdate
                        final int a = data.readInt(), b = data.readInt();
                        main.post(() -> {
                            if (listener != null) listener.onSignal(a, b);
                        });
                        break;
                    }
                    case 29: { // onStereo
                        data.readInt();
                        final boolean on = data.readInt() != 0;
                        main.post(() -> {
                            if (listener != null) listener.onStereo(on);
                        });
                        break;
                    }
                    case 21: { // onRdsPsChanged
                        data.readInt();
                        data.readInt();
                        final String s = data.readString();
                        main.post(() -> {
                            if (listener != null) listener.onPs(s);
                        });
                        break;
                    }
                    case 5: { // onScanResult(freq, strength)
                        int a = data.readInt(), b = data.readInt();
                        scan.append(a).append(':').append(b).append(' ');
                        break;
                    }
                    case 6:
                        scan.setLength(0);
                        break;
                    case 7:
                        Log.i(TAG, "busqueda: " + scan);
                        break;
                    default:
                        Log.i(TAG, "aviso " + code);
                        main.post(() -> {
                            if (listener != null) listener.onState();
                        });
                }
                if (reply != null && (flags & IBinder.FLAG_ONEWAY) == 0) reply.writeNoException();
                return true;
            } catch (Exception e) {
                Log.w(TAG, "aviso " + code + " fallo: " + e);
                return false;
            }
        }
    };
}
