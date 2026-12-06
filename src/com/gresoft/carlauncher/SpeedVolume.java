package com.gresoft.carlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.location.Location;
import android.media.AudioManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.util.Locale;

/**
 * SCV: volumen automatico por velocidad conectado al amplificador real de Jancar:
 * - >= 60 km/h durante 2.5 s -> sube +3 niveles
 * - >= 85 km/h durante 2.5 s -> sube +5 niveles
 * - <= 45 km/h durante 3.5 s -> restaura el volumen original exacto
 */
final class SpeedVolume {

    static final String TAG = "SCV";
    static final long UP_HOLD_MS = 2500;
    static final long DOWN_HOLD_MS = 3500;

    private static final String KEY_MCU_VOL = "mcu_system_volume";
    private static final String KEY_MCU_MAX = "mcu_max_volume";
    private static final String ACTION_AUDIO = "com.jancar.services.action.audio";
    private static final String PKG_SERVICES = "com.jancar.services";
    private static final String DESC_IAUDIO = "com.jancar.services.audio.IAudio";
    private static final int TX_GET_PARAM = 8;
    private static final int TX_SET_PARAM = 9;
    private static final int TX_GET_ACTIVE_VOLUME_ID = 0x2b;
    private static final int TX_GET_MASTER_MAX = 0x2d;
    private static final int PARAM_VOLUME_MASTER = 10;

    private static SpeedVolume instance;

    static synchronized SpeedVolume get(Context c) {
        if (instance == null) instance = new SpeedVolume(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final AudioManager am;
    private final LauncherPrefs prefs;

    private IBinder audioBinder;
    private boolean audioBound;

    private int boostStage;      // 0 = normal, 1 = +3, 2 = +5
    private int baseMcuVol = -1;
    private int lastAppliedMcu = -1;
    private int baseStreamVol = -1;
    private boolean usedStreamFallback;
    private long stage1Since;
    private long stage2Since;
    private long underSince;

    private SpeedVolume(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        prefs = new LauncherPrefs(c);
        bindAudioService();
    }

    private void bindAudioService() {
        if (audioBound) return;
        try {
            Intent i = new Intent(ACTION_AUDIO).setPackage(PKG_SERVICES);
            audioBound = ctx.bindService(i, audioConn, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            Log.w(TAG, "No se pudo enlazar IAudio", e);
        }
    }

    private final ServiceConnection audioConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            audioBinder = service;
            Log.i(TAG, "IAudio conectado: vol=" + getIAudioVolume() + " max=" + readMaxVolume());
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            audioBinder = null;
            audioBound = false;
        }
    };

    static float speedKmh(Location l, Location prev) {
        float fromGps = l.hasSpeed() ? l.getSpeed() * 3.6f : -1f;
        float calc = -1f;
        if (prev != null) {
            float dt = (l.getElapsedRealtimeNanos() - prev.getElapsedRealtimeNanos()) / 1e9f;
            if (dt <= 0.2f) dt = (l.getTime() - prev.getTime()) / 1000f;
            if (dt > 0.2f && dt < 10f) {
                float d = prev.distanceTo(l);
                if (!l.hasAccuracy() || l.getAccuracy() <= 25f) calc = d / dt * 3.6f;
            }
        }
        float v;
        if (fromGps > 0.5f) v = fromGps;
        else if (fromGps >= 0f && calc < 8f) v = fromGps;
        else v = calc >= 0f ? calc : Math.max(fromGps, 0f);
        return v < 0f || v > 160f ? 0f : v;
    }

    synchronized void onSpeed(float kmh) {
        if (audioBinder == null) bindAudioService();
        long now = SystemClock.elapsedRealtime();

        if (!prefs.scvEnabled()) {
            stage1Since = stage2Since = underSince = 0;
            if (boostStage > 0) restore(kmh, "SCV desactivado");
            return;
        }

        // Si el usuario giro la perilla manualmente mientras estaba activo, actualizar la base
        int steps1 = prefs.scvBoost1();
        int steps2 = prefs.scvBoost2();
        float up1 = prefs.scvSpeed1();
        float up2 = prefs.scvSpeed2();
        float down = prefs.scvRestoreSpeed();

        if (boostStage > 0 && !usedStreamFallback && lastAppliedMcu >= 0) {
            int curMcu = readMcuVolume();
            if (curMcu >= 0 && curMcu != lastAppliedMcu) {
                int stepOffset = boostStage == 2 ? steps2 : steps1;
                baseMcuVol = Math.max(0, curMcu - stepOffset);
                lastAppliedMcu = curMcu;
            }
        }

        if (kmh >= up2) {
            underSince = 0;
            if (stage2Since == 0) stage2Since = now;
            if (boostStage < 2 && now - stage2Since >= UP_HOLD_MS) {
                applyBoostStage(2, kmh);
            }
        } else if (kmh >= up1) {
            underSince = 0;
            stage2Since = 0;
            if (stage1Since == 0) stage1Since = now;
            if (boostStage == 0 && now - stage1Since >= UP_HOLD_MS) {
                applyBoostStage(1, kmh);
            }
        } else {
            stage1Since = 0;
            stage2Since = 0;
            if (boostStage > 0 && kmh <= down) {
                if (underSince == 0) underSince = now;
                else if (now - underSince >= DOWN_HOLD_MS) restore(kmh, "velocidad baja");
            } else {
                underSince = 0;
            }
        }
    }

    synchronized void onSettingChanged() {
        if (!prefs.scvEnabled() && boostStage > 0) restore(0f, "SCV desactivado en Ajustes");
    }

    private void applyBoostStage(int stage, float kmh) {
        int steps = stage == 2 ? prefs.scvBoost2() : prefs.scvBoost1();
        int curMcu = readMcuVolume();

        if (curMcu >= 0) {
            if (boostStage == 0) {
                baseMcuVol = curMcu;
                usedStreamFallback = false;
            }
            int base = baseMcuVol >= 0 ? baseMcuVol : curMcu;
            int max = Math.max(readMaxVolume(), base);
            int target = Math.max(base, Math.min(max, base + steps));
            int applied = writeMcuVolume(target);
            boostStage = stage;
            lastAppliedMcu = applied;
            Log.i(TAG, String.format(Locale.US,
                    "BOOST MCU etapa %d vel=%.1f km/h  base=%d  pedido=%d  actual=%d (max %d)",
                    stage, kmh, base, target, applied, max));
            return;
        }

        // Respaldo solo si IAudio no esta disponible
        if (am != null) {
            int curStream = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int maxStream = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (boostStage == 0) {
                baseStreamVol = curStream;
                usedStreamFallback = true;
            }
            int base = baseStreamVol >= 0 ? baseStreamVol : curStream;
            int streamSteps = Math.max(1, Math.round(steps / 2f));
            int target = Math.max(base, Math.min(maxStream, base + streamSteps));
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
            } catch (Exception ignored) { }
            boostStage = stage;
            Log.i(TAG, String.format(Locale.US,
                    "BOOST STREAM etapa %d vel=%.1f km/h  base=%d  pedido=%d (max %d)",
                    stage, kmh, base, target, maxStream));
        }
    }

    private void restore(float kmh, String why) {
        int targetMcu = baseMcuVol;
        int targetStream = baseStreamVol;
        boolean wasFallback = usedStreamFallback;

        boostStage = 0;
        stage1Since = stage2Since = underSince = 0;
        lastAppliedMcu = -1;
        usedStreamFallback = false;

        if (!wasFallback && targetMcu >= 0) {
            int applied = writeMcuVolume(targetMcu);
            Log.i(TAG, String.format(Locale.US,
                    "RESTORE MCU (%s) vel=%.1f km/h  base=%d  actual=%d",
                    why, kmh, targetMcu, applied));
        } else if (wasFallback && am != null && targetStream >= 0) {
            try {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStream, 0);
                Log.i(TAG, String.format(Locale.US,
                        "RESTORE STREAM (%s) vel=%.1f km/h  base=%d",
                        why, kmh, targetStream));
            } catch (Exception ignored) { }
        }
    }

    private int readMaxVolume() {
        int mcuMax = Settings.System.getInt(ctx.getContentResolver(), KEY_MCU_MAX, -1);
        if (mcuMax > 0) return mcuMax;
        int masterMax = getIAudioMasterMax();
        if (masterMax > 0) return masterMax;
        return 40;
    }

    private int readMcuVolume() {
        int iaudio = getIAudioVolume();
        if (iaudio >= 0) return iaudio;
        return Settings.System.getInt(ctx.getContentResolver(), KEY_MCU_VOL, -1);
    }

    private int writeMcuVolume(int target) {
        int clamped = Math.max(0, Math.min(readMaxVolume(), target));
        setIAudioVolume(clamped);
        try {
            Settings.System.putInt(ctx.getContentResolver(), KEY_MCU_VOL, clamped);
        } catch (Exception ignored) { }
        int after = readMcuVolume();
        return after >= 0 ? after : clamped;
    }

    private int getActiveVolumeId() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return PARAM_VOLUME_MASTER;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            s.transact(TX_GET_ACTIVE_VOLUME_ID, data, reply, 0);
            reply.readException();
            int id = reply.readInt();
            return id > 0 ? id : PARAM_VOLUME_MASTER;
        } catch (Exception e) {
            return PARAM_VOLUME_MASTER;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private int getIAudioMasterMax() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return -1;
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            s.transact(TX_GET_MASTER_MAX, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (Exception e) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private int getIAudioVolume() {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return -1;
        int volId = getActiveVolumeId();
        Parcel data = Parcel.obtain(), reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_IAUDIO);
            data.writeInt(volId);
            s.transact(TX_GET_PARAM, data, reply, 0);
            reply.readException();
            return reply.readInt();
        } catch (Exception e) {
            return -1;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    private void setIAudioVolume(int value) {
        IBinder s = audioBinder;
        if (s == null || !s.isBinderAlive()) return;
        int activeId = getActiveVolumeId();
        int[] ids = activeId == PARAM_VOLUME_MASTER
                ? new int[]{PARAM_VOLUME_MASTER}
                : new int[]{activeId, PARAM_VOLUME_MASTER};
        for (int id : ids) {
            Parcel data = Parcel.obtain(), reply = Parcel.obtain();
            try {
                data.writeInterfaceToken(DESC_IAUDIO);
                data.writeInt(id);
                data.writeInt(value);
                s.transact(TX_SET_PARAM, data, reply, 0);
                reply.readException();
            } catch (RemoteException ignored) {
            } finally {
                data.recycle();
                reply.recycle();
            }
        }
    }
}
