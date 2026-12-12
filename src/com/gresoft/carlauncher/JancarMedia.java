package com.gresoft.carlauncher;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.nio.ByteBuffer;

/**
 * Lee de la radio Jancar lo que suena en su reproductor nativo (com.jancar.music) y en el audio
 * Bluetooth, igual que hace el launcher de fabrica: servicio com.jancar.services.action.media
 * (IMedia / IMediaInfoCallback). Se usa Binder crudo, sin copiar el AIDL.
 *
 * Codigos tomados del smali del launcher de fabrica (ivi-launcher):
 *   IMedia.registerMediaInfoCallback(cb) = 5, IMedia.requestMediaInfoAndStateEvent() = 0x16,
 *   IMedia.seekTo(int msec) = 0x14
 *   IMediaInfoCallback.onMediaChange(type, name, info, artW, artH, artPixels, index, total, popup) = 1
 *   IMediaInfoCallback.onPlayStateChange(type, state, position, duration) = 2
 * Tipos (IVIMedia.Type): MUSIC = 0, A2DP = 7. Estados (IVIMedia.MediaState): STOPPED 1, PAUSED 2, PLAYING 3.
 * Si el servicio no existe o no responde, simplemente no llegan eventos.
 */
final class JancarMedia {

    interface Listener {
        /** Cambio de pista (hilo principal). {@code art} puede ser null. */
        void onMediaChange(int mediaType, String name, String info, Bitmap art, int index, int total);

        /** Estado de reproduccion (hilo principal). Posicion y duracion tal como las envia Jancar. */
        void onPlayState(int mediaType, int state, int position, int duration);
    }

    static final int TYPE_MUSIC = 0;
    static final int TYPE_A2DP = 7;
    static final int STATE_PLAYING = 3;

    private static final String TAG = "JancarMedia";
    private static final String PKG = "com.jancar.services";
    private static final String ACTION_MEDIA = "com.jancar.services.action.media";
    private static final String ACTION_READY = "com.jancar.services.ready";
    private static final String DESC_MEDIA = "com.jancar.services.media.IMedia";
    private static final String DESC_CALLBACK = "com.jancar.services.media.IMediaInfoCallback";

    private static final int TX_REGISTER_INFO_CALLBACK = 5;
    private static final int TX_REQUEST_INFO_AND_STATE = 0x16;
    private static final int TX_SEEK_TO = 0x14;
    private static final int CB_MEDIA_CHANGE = 1;
    private static final int CB_PLAY_STATE_CHANGE = 2;

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());

    private IBinder service;
    private boolean bound;
    private boolean started;

    JancarMedia(Context c, Listener l) {
        ctx = c.getApplicationContext();
        listener = l;
    }

    boolean isConnected() {
        return service != null;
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
        service = null;
    }

    /** Pide a Jancar que vuelva a enviar la pista y el estado actuales. */
    void requestInfo() {
        IBinder s = service;
        if (s == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_MEDIA);
            s.transact(TX_REQUEST_INFO_AND_STATE, data, reply, 0);
            reply.readException();
        } catch (Exception e) {
            Log.w(TAG, "requestMediaInfoAndStateEvent fallo", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /** Salta a una posicion (ms) del reproductor nativo. */
    void seekTo(int msec) {
        IBinder s = service;
        if (s == null) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_MEDIA);
            data.writeInt(msec);
            s.transact(TX_SEEK_TO, data, reply, 0);
            reply.readException();
        } catch (Exception e) {
            Log.w(TAG, "seekTo fallo", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void connect() {
        if (!started || bound) return;
        try {
            bound = ctx.bindService(new Intent(ACTION_MEDIA).setPackage(PKG), conn, Context.BIND_AUTO_CREATE);
            if (!bound) Log.w(TAG, "el servicio " + ACTION_MEDIA + " no existe en esta radio");
        } catch (Exception e) {
            Log.w(TAG, "bindService fallo", e);
            bound = false;
        }
    }

    private final BroadcastReceiver readyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            connect();
        }
    };

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = binder;
            register();
            requestInfo();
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
            data.writeInterfaceToken(DESC_MEDIA);
            data.writeStrongBinder(callback);
            s.transact(TX_REGISTER_INFO_CALLBACK, data, reply, 0);
            reply.readException();
        } catch (Exception e) {
            Log.w(TAG, "registerMediaInfoCallback fallo", e);
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /** Arma la caratula como lo hace IVIMedia.ArtImage: ARGB_8888, o RGB_565 si son 2 bytes por pixel. */
    private static Bitmap art(int w, int h, byte[] px) {
        if (w <= 0 || h <= 0 || px == null || px.length == 0) return null;
        try {
            Bitmap.Config cfg = px.length == w * h * 2 ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888;
            if (cfg == Bitmap.Config.ARGB_8888 && px.length < w * h * 4) return null;
            Bitmap b = Bitmap.createBitmap(w, h, cfg);
            b.copyPixelsFromBuffer(ByteBuffer.wrap(px));
            return b;
        } catch (RuntimeException e) {
            Log.w(TAG, "caratula ilegible", e);
            return null;
        }
    }

    /** Objeto que el servicio de Jancar llama al cambiar la pista o el estado. */
    private final Binder callback = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code >= 1 && code <= 10) {
                try {
                    data.enforceInterface(DESC_CALLBACK);
                    if (code == CB_MEDIA_CHANGE) {
                        final int type = data.readInt();
                        final String name = data.readString();
                        final String info = data.readString();
                        int w = data.readInt();
                        int h = data.readInt();
                        byte[] px = data.createByteArray();
                        final Bitmap bmp = art(w, h, px);
                        int idx = -1, tot = -1;
                        try {
                            idx = data.readInt();
                            tot = data.readInt();
                        } catch (RuntimeException ignored) {
                        }
                        final int fi = idx, ft = tot;
                        main.post(() -> listener.onMediaChange(type, name, info, bmp, fi, ft));
                    } else if (code == CB_PLAY_STATE_CHANGE) {
                        final int type = data.readInt();
                        final int state = data.readInt();
                        final int pos = data.readInt();
                        final int dur = data.readInt();
                        main.post(() -> listener.onPlayState(type, state, pos, dur));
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
