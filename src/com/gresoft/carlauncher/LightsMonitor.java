package com.gresoft.carlauncher;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

/**
 * Detecta si las luces del auto estan encendidas usando el servicio de sistema de Jancar.
 *
 * Segun el smali del launcher de fabrica (ivi-launcher), el cambio dia/noche llega por
 * ISystem / ISystemCallback del servicio com.jancar.services (accion ...action.system):
 *   - ScreenBrightnessId: NIGHT = 0 (luces encendidas), DAY = 1 (luces apagadas)
 *   - ISystem.getCurrentBrightnessId()  = transaccion 4  (devuelve el id actual)
 *   - ISystem.registerSystemCallback()  = transaccion 5
 *   - ISystemCallback.onScreenBrightnessChange(id, brightness)        = transaccion 3
 *   - ISystemCallback.onCurrentScreenBrightnessChange(id, brightness) = transaccion 4
 * Se usa Binder crudo (sin copiar el AIDL). Si el servicio no existe o no responde,
 * {@link #lightsOn()} devuelve null y la pantalla usa la hora como respaldo.
 */
final class LightsMonitor {

    interface Listener {
        /** on: true = luces encendidas, false = apagadas, null = sin senal. Siempre en el hilo principal. */
        void onLightsChanged(Boolean on);
    }

    private static final String TAG = "LightsMonitor";
    private static final String PKG = "com.jancar.services";
    private static final String ACTION_SYSTEM = "com.jancar.services.action.system";
    private static final String ACTION_READY = "com.jancar.services.ready";
    private static final String DESC_SYSTEM = "com.jancar.services.system.ISystem";
    private static final String DESC_CALLBACK = "com.jancar.services.system.ISystemCallback";

    private static final int TX_GET_CURRENT_BRIGHTNESS_ID = 4;
    private static final int TX_REGISTER_SYSTEM_CALLBACK = 5;
    private static final int CB_SCREEN_BRIGHTNESS_CHANGE = 3;
    private static final int CB_CURRENT_SCREEN_BRIGHTNESS_CHANGE = 4;

    private static final int ID_NIGHT = 0;
    private static final int ID_DAY = 1;

    /**
     * Voltaje de bateria: ICar.getExtraState(ExtraState.Id.BATTERY_VOLTAGE = 0) del servicio del auto
     * (accion com.jancar.services.action.car, descriptor com.jancar.services.car.ICar). Segun ICar$Stub del
     * smali de fabrica, getExtraState es la transaccion 0x1a (26) y devuelve un float; -1.0 = desconocido.
     * Viene de la misma familia de datos del bus CAN (combustible, cinturon...), asi que en un auto sin CAN
     * puede llegar como -1 o 0: en ese caso el voltaje queda oculto y se anota en Logcat (etiqueta LightsMonitor).
     */
    private static final String ACTION_CAR = "com.jancar.services.action.car";
    private static final String DESC_CAR = "com.jancar.services.car.ICar";
    private static final int TX_GET_EXTRA_STATE = 0x1a;
    private static final int EXTRA_STATE_BATTERY_VOLTAGE = 0;
    private static final float VOLT_MIN = 10.0f;
    private static final float VOLT_MAX = 16.0f;

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private IBinder service;
    private IBinder carService;
    private boolean bound;
    private boolean carBound;
    private boolean started;
    private Boolean lightsOn;
    private Float voltage;

    LightsMonitor(Context c, Listener l) {
        ctx = c.getApplicationContext();
        listener = l;
    }

    /** Ultimo voltaje valido (10.0-16.0 V) leido de ISystem, o null si no hay (la pantalla lo oculta). */
    Float voltage() {
        return voltage;
    }

    /** Vuelve a pedir el voltaje a ICar.getExtraState(0); si el servicio no responde o da -1, queda en null. */
    void refreshVoltage() {
        IBinder s = carService;
        if (s == null) {
            voltage = null;
            return;
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_CAR);
            data.writeInt(EXTRA_STATE_BATTERY_VOLTAGE);
            s.transact(TX_GET_EXTRA_STATE, data, reply, 0);
            reply.readException();
            float raw = reply.readFloat();
            voltage = decodeVoltage(raw);
            if (voltage == null && raw != lastRawLogged) {
                lastRawLogged = raw;
                Log.i(TAG, "getExtraState(BATTERY_VOLTAGE) = " + raw + " (fuera de 10-16 V: sin dato de bateria)");
            }
        } catch (Exception e) {
            voltage = null;
            Log.w(TAG, "voltaje no disponible", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private float lastRawLogged = Float.NaN;

    private static Float decodeVoltage(float v) {
        return v >= VOLT_MIN && v <= VOLT_MAX ? v : null; // NaN, -1.0 (desconocido) o fuera de rango: sin dato
    }

    /** true = luces encendidas, false = apagadas, null = el servicio de Jancar no ha dado senal. */
    Boolean lightsOn() {
        return lightsOn;
    }

    void start() {
        if (started) return;
        started = true;
        try {
            ctx.registerReceiver(readyReceiver, new IntentFilter(ACTION_READY));
        } catch (Exception e) {
            Log.w(TAG, "no se pudo escuchar " + ACTION_READY, e);
        }
        connect();
    }

    void stop() {
        if (!started) return;
        started = false;
        try {
            ctx.unregisterReceiver(readyReceiver);
        } catch (Exception ignored) {
            // ya estaba desregistrado
        }
        if (bound) {
            try {
                ctx.unbindService(conn);
            } catch (Exception ignored) {
                // ya estaba desligado
            }
            bound = false;
        }
        if (carBound) {
            try {
                ctx.unbindService(carConn);
            } catch (Exception ignored) {
                // ya estaba desligado
            }
            carBound = false;
        }
        service = null;
        carService = null;
    }

    private void connect() {
        if (!started) return;
        if (!carBound) {
            try {
                carBound = ctx.bindService(new Intent(ACTION_CAR).setPackage(PKG), carConn, Context.BIND_AUTO_CREATE);
                if (!carBound) Log.w(TAG, "el servicio " + ACTION_CAR + " no existe en esta radio");
            } catch (Exception e) {
                Log.w(TAG, "bindService (car) fallo", e);
                carBound = false;
            }
        }
        if (bound) return;
        try {
            Intent i = new Intent(ACTION_SYSTEM).setPackage(PKG);
            bound = ctx.bindService(i, conn, Context.BIND_AUTO_CREATE);
            if (!bound) Log.w(TAG, "el servicio " + ACTION_SYSTEM + " no existe en esta radio");
        } catch (Exception e) {
            Log.w(TAG, "bindService fallo", e);
            bound = false;
        }
    }

    private final BroadcastReceiver readyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            // El servicio de Jancar termino de arrancar: volver a intentar la conexion.
            connect();
        }
    };

    private final ServiceConnection carConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            carService = binder;
            refreshVoltage();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            carService = null;
            voltage = null;
        }
    };

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = binder;
            register();
            queryCurrent();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
        }
    };

    private void register() {
        IBinder s = service;
        if (s == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SYSTEM);
            data.writeStrongBinder(callback);
            s.transact(TX_REGISTER_SYSTEM_CALLBACK, data, reply, 0);
            reply.readException();
        } catch (Exception e) {
            Log.w(TAG, "registerSystemCallback fallo", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void queryCurrent() {
        IBinder s = service;
        if (s == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SYSTEM);
            s.transact(TX_GET_CURRENT_BRIGHTNESS_ID, data, reply, 0);
            reply.readException();
            apply(reply.readInt());
        } catch (Exception e) {
            Log.w(TAG, "getCurrentBrightnessId fallo", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /** Convierte el ScreenBrightnessId de Jancar en luces on/off y avisa en el hilo principal. */
    private void apply(int id) {
        final Boolean on = id == ID_NIGHT ? Boolean.TRUE : id == ID_DAY ? Boolean.FALSE : null;
        if (on == null) return;
        main.post(() -> {
            if (on.equals(lightsOn)) return;
            lightsOn = on;
            listener.onLightsChanged(on);
        });
    }

    /** Objeto que el servicio de Jancar llama cuando cambia el brillo dia/noche. */
    private final Binder callback = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code >= 1 && code <= 20) {
                try {
                    if (code == CB_SCREEN_BRIGHTNESS_CHANGE || code == CB_CURRENT_SCREEN_BRIGHTNESS_CHANGE) {
                        data.enforceInterface(DESC_CALLBACK);
                        apply(data.readInt());
                    }
                } catch (RuntimeException e) {
                    Log.w(TAG, "callback " + code + " ilegible", e);
                }
                if (reply != null && (flags & IBinder.FLAG_ONEWAY) == 0) reply.writeNoException();
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    };
}
