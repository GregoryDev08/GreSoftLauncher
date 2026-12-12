package com.gresoft.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

/**
 * Control directo de la musica Bluetooth a traves del servicio de Bluetooth de fabrica
 * (com.jancar.btservice, interfaz IBluetooth). Es la via mas fiable en estas radios: no depende de que el
 * telefono acepte botones multimedia. Si el equipo no tiene el servicio, {@link #available()} es falso.
 */
final class BtBridge {

    private static final String TAG = "BtBridge";
    private static final String DESC = "com.jancar.btservice.bluetooth.IBluetooth";
    private static final String EXEC_DESC = "com.jancar.btservice.bluetooth.IBluetoothExecCallback";

    static final int NEXT = 8, PREV = 9, PLAY_PAUSE = 10, PLAY = 11, PAUSE = 12, STOP = 13;

    private static BtBridge instance;

    static synchronized BtBridge get(Context c) {
        if (instance == null) instance = new BtBridge(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private IBinder service;
    private boolean binding;

    private BtBridge(Context c) {
        ctx = c;
    }

    private Intent intent() {
        return new Intent("com.jancar.btservice.action.bluetooth").setPackage("com.jancar.btservice");
    }

    boolean available() {
        try {
            return ctx.getPackageManager().resolveService(intent(), 0) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Respuesta (exito/fallo) de las ordenes; no se usa, pero el servicio espera un receptor. */
    private final Binder exec = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (reply != null && (flags & IBinder.FLAG_ONEWAY) == 0) reply.writeNoException();
            return true;
        }
    };

    /** Conecta por adelantado para que el primer boton responda al instante. */
    void warmUp() {
        if (service != null && service.isBinderAlive()) return;
        if (binding || !available()) return;
        binding = true;
        boolean ok;
        try {
            ok = ctx.bindService(intent(), new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName n, IBinder b) {
                    service = b;
                    binding = false;
                }

                @Override
                public void onServiceDisconnected(ComponentName n) {
                    service = null;
                }
            }, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            ok = false;
        }
        if (!ok) binding = false;
    }

    /** Envia la orden; devuelve falso si el servicio todavia no esta enlazado (queda enlazandose). */
    boolean command(int code) {
        IBinder b = service;
        if (b == null || !b.isBinderAlive()) {
            warmUp();
            return false;
        }
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken(DESC);
            exec.attachInterface(null, EXEC_DESC);
            d.writeStrongBinder(exec);
            b.transact(code, d, r, 0);
            r.readException();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "orden " + code + " fallo: " + e);
            return false;
        } finally {
            d.recycle();
            r.recycle();
        }
    }
}
