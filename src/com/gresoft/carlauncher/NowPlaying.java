package com.gresoft.carlauncher;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tracks what is playing from any source and routes controls back to it:
 * apps with a media session (Spotify, YouTube Music, y las sesiones de Jancar com.jancar.music / com.jancar.bt),
 * the factory USB/SD player (com.android.music.* broadcasts) and Bluetooth audio (com.bt.* broadcasts).
 *
 * Controles: cadena de comandos con verificacion. Cada pulsacion prueba una via y, si la fuente no reacciona
 * (el estado/pista no cambia en ~1 s), escala a la siguiente, sin doble pulsacion:
 *   1) MediaController.TransportControls de la sesion de esa fuente
 *   2) AudioManager.dispatchMediaKeyEvent (ACTION_DOWN + ACTION_UP)
 *   3) ACTION_MEDIA_BUTTON dirigido a los paquetes de audio/BT de Jancar
 * Progreso: posicion interpolada con PlaybackState (position + dt * speed), con respaldo en lo que informa
 * Jancar y, si la fuente nunca da posicion (AVRCP), en un temporizador propio desde el inicio de la pista.
 */
final class NowPlaying {

    private static final String TAG = "NowPlaying";

    enum Source { APP, LOCAL, BT, OTHER }

    interface Listener {
        void onNowPlayingChanged();
    }

    private static final String JANCAR_MUSIC_PKG = "com.jancar.music";
    private static final String JANCAR_BT_MUSIC = "com.jancar.music/com.jancar.music.activity.BTMusicActivity";

    // Acciones de transporte
    private static final int ACT_PLAYPAUSE = 0, ACT_NEXT = 1, ACT_PREV = 2, ACT_PLAY = 3;
    // Vias de envio
    private static final int ST_SESSION = 0, ST_KEY_AUDIO = 1, ST_KEY_BROADCAST = 2, ST_JANCAR_BT = 3;
    private static final String[] ST_NAMES = {"TransportControls", "AudioManager.dispatchMediaKeyEvent",
            "ACTION_MEDIA_BUTTON", "servicio Bluetooth de fabrica"};

    /** Paquetes de Jancar (y Bluetooth) que reciben los botones multimedia dirigidos. */
    private static final String[] PKGS_LOCAL = {"com.jancar.music"};
    private static final String[] PKGS_BT = {"com.jancar.bt", "com.jancar.bluetooth", "com.jancar.music",
            "com.android.bluetooth"};

    /** State reported by one source. */
    static final class Track {
        String title = "", artist = "";
        /** Posicion en la lista y total de pistas, si la fuente las entrega; -1 si no. */
        int index = -1, total = -1;
        Bitmap art;
        boolean playing;
        long updated;
        /** Posicion y duracion (ms) cuando la fuente las entrega (reproductor nativo de Jancar); -1 si no. */
        long positionMs = -1, durationMs = -1;
        long posAt;
        /** Temporizador propio (ms reproducidos desde que empezo la pista) para fuentes sin posicion. */
        long accumMs, resumedAt;

        void changePlaying(boolean p, long now) {
            if (p == playing) return;
            if (p) resumedAt = now;
            else accumMs += Math.max(0, now - resumedAt);
            playing = p;
        }

        void newTrack(long now) {
            positionMs = -1;
            durationMs = -1;
            accumMs = 0;
            resumedAt = playing ? now : 0;
        }

        long timerMs(long now) {
            return accumMs + (playing ? Math.max(0, now - resumedAt) : 0);
        }
    }

    private static NowPlaying instance;

    static NowPlaying get(Context c) {
        if (instance == null) instance = new NowPlaying(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final List<Listener> listeners = new ArrayList<>();
    private final Track app = new Track(), local = new Track(), bt = new Track(), other = new Track();
    /** Tipo de medio de Jancar de la fuente "otra" (radio, video...); -1 si aun no se sabe. */
    private int otherType = -1;

    private final MediaSessionManager sessions;
    private final ComponentName notificationListener;
    private boolean sessionListenerOn;
    private final List<MediaController> registered = new ArrayList<>();
    private MediaController controller;      // app de terceros (Spotify...)
    private MediaController btController;    // sesion de Bluetooth (com.jancar.bt, AVRCP...)
    private MediaController localController; // sesion del reproductor nativo (com.jancar.music...)
    private JancarMedia jancar;

    private NowPlaying(Context c) {
        ctx = c;
        BtBridge.get(c).warmUp();
        sessions = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
        notificationListener = new ComponentName(c, MediaListener.class);

        IntentFilter f = new IntentFilter();
        f.addAction("com.android.music.metachanged");
        f.addAction("com.android.music.playstatechanged");
        f.addAction("com.bt.ACTION_AVRCP_MUSIC_ID3");
        f.addAction("com.bt.ACTION_BT_MUSIC_PLAY");
        f.addAction("com.bt.ACTION_BT_MUSIC_PAUSE");
        f.addAction("com.bt.ACTION_A2DP_RELEASE");
        f.addAction("com.bt.ACTION_AVRCP_RELEASE");
        c.registerReceiver(receiver, f);

        refreshSessions();

        try {
            jancar = new JancarMedia(c, jancarListener);
            jancar.start();
        } catch (Throwable t) {
            android.util.Log.w(TAG, "servicio de medios de Jancar no disponible", t);
        }
    }

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            i.setExtrasClassLoader(NowPlaying.class.getClassLoader());
            try {
                handle(a, i);
            } catch (RuntimeException e) {
                // Factory apps may attach extras we cannot unparcel; never crash the launcher for it.
                android.util.Log.w(TAG, "Ignoring broadcast " + a, e);
            }
        }

        private void handle(String a, Intent i) {
            long now = SystemClock.elapsedRealtime();
            switch (a) {
                case "com.android.music.metachanged":
                case "com.android.music.playstatechanged": {
                    if (i.hasExtra("track")) {
                        String t = nz(i.getStringExtra("track"));
                        if (!t.equals(local.title)) {
                            local.newTrack(now);
                            local.art = null;
                        }
                        local.title = t;
                    }
                    if (i.hasExtra("artist")) local.artist = nz(i.getStringExtra("artist"));
                    setPlayingReal(local, i.getBooleanExtra("playing", local.playing), now);
                    long d = numExtra(i, "duration");
                    long p = numExtra(i, "position");
                    if (d > 0) local.durationMs = d;
                    if (p >= 0) {
                        local.positionMs = p;
                        local.posAt = now;
                    }
                    local.updated = now;
                    break;
                }
                case "com.bt.ACTION_AVRCP_MUSIC_ID3": {
                    String t = nz(i.getStringExtra("extra_avrcp_id3_title"));
                    if (!t.equals(bt.title)) {
                        bt.newTrack(now);
                        bt.art = null;
                    }
                    bt.title = t;
                    bt.artist = nz(i.getStringExtra("extra_avrcp_id3_artist"));
                    readId3Extras(i);
                    if (!bt.title.isEmpty()) bt.updated = now;
                    break;
                }
                case "com.bt.ACTION_BT_MUSIC_PLAY":
                    setPlayingReal(bt, true, now);
                    bt.updated = now;
                    break;
                case "com.bt.ACTION_BT_MUSIC_PAUSE":
                    setPlayingReal(bt, false, now);
                    break;
                default: // A2DP/AVRCP released: phone disconnected
                    setPlayingReal(bt, false, now);
                    bt.title = "";
                    bt.artist = "";
                    bt.updated = 0;
                    bt.newTrack(now);
                    break;
            }
            notifyListeners();
        }
    };

    /** Algunos modulos BT mandan el tiempo total en el mismo broadcast ID3: se busca cualquier extra de duracion. */
    private void readId3Extras(Intent i) {
        Bundle b = i.getExtras();
        if (b == null) return;
        StringBuilder dump = new StringBuilder();
        for (String k : b.keySet()) {
            Object v = b.get(k);
            dump.append(k).append('=').append(v).append(' ');
            String lk = k.toLowerCase(Locale.ROOT);
            if (v instanceof Number && (lk.contains("time") || lk.contains("duration") || lk.contains("length")
                    || lk.contains("total"))) {
                long d = ((Number) v).longValue();
                if (d > 0) bt.durationMs = d < 20000 ? d * 1000L : d; // segundos o milisegundos
            }
        }
        android.util.Log.i(TAG, "ID3 extras: " + dump);
    }

    private static long numExtra(Intent i, String key) {
        try {
            Object v = i.getExtras() == null ? null : i.getExtras().get(key);
            return v instanceof Number ? ((Number) v).longValue() : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** Cambio real de estado de reproduccion: anula el icono optimista de los botones. */
    private void setPlayingReal(Track t, boolean p, long now) {
        if (t.playing != p) uiPlaying = null;
        t.changePlaying(p, now);
    }

    // ---------- Sesiones de medios (apps, Bluetooth y reproductor nativo de Jancar) ----------

    private final MediaController.Callback sessionCallback = new MediaController.Callback() {
        public void onMetadataChanged(MediaMetadata m) { readSession(); }
        public void onPlaybackStateChanged(PlaybackState s) { readSession(); }
        public void onSessionDestroyed() { refreshSessions(); }
    };

    /** Clasifica una sesion por paquete: Bluetooth, reproductor nativo de la radio o app de terceros. */
    private static Source classify(String pkg) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        if (p.contains("bluetooth") || p.contains(".bt.") || p.endsWith(".bt") || p.contains("avrcp")
                || p.contains("a2dp")) return Source.BT;
        if (p.startsWith("com.jancar") || p.contains("android.music")) return Source.LOCAL;
        return Source.APP;
    }

    private static boolean isPlaying(MediaController c) {
        if (c == null) return false;
        PlaybackState s = c.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    private static MediaController better(MediaController cur, MediaController cand) {
        if (cur == null) return cand;
        return isPlaying(cand) && !isPlaying(cur) ? cand : cur;
    }

    private void refreshSessions() {
        List<MediaController> list = null;
        try {
            list = sessions.getActiveSessions(notificationListener);
            if (!sessionListenerOn) {
                sessions.addOnActiveSessionsChangedListener(l -> refreshSessions(), notificationListener);
                sessionListenerOn = true;
            }
        } catch (SecurityException ignored) {
            // Notification access not granted: app sessions are not visible. Se reintenta en el siguiente refresh.
        }
        for (MediaController c : registered) {
            try {
                c.unregisterCallback(sessionCallback);
            } catch (RuntimeException ignored) {
                // ya estaba desregistrado
            }
        }
        registered.clear();
        MediaController appPick = null, btPick = null, localPick = null;
        if (list != null) {
            for (MediaController c : list) {
                String pkg = c.getPackageName();
                if ("com.android.server.telecom".equals(pkg) || ctx.getPackageName().equals(pkg)) continue;
                try {
                    c.registerCallback(sessionCallback, main);
                    registered.add(c);
                } catch (RuntimeException e) {
                    android.util.Log.w(TAG, "no se pudo escuchar la sesion de " + pkg, e);
                }
                Source kind = classify(pkg);
                if (kind == Source.BT) btPick = better(btPick, c);
                else if (kind == Source.LOCAL) localPick = better(localPick, c);
                else appPick = better(appPick, c);
            }
        }
        controller = appPick;
        btController = btPick;
        localController = localPick;
        readSession();
    }

    private void readSession() {
        long now = SystemClock.elapsedRealtime();
        if (controller == null) {
            app.title = "";
            app.artist = "";
            app.art = null;
            app.changePlaying(false, now);
            app.updated = 0;
        } else {
            applyController(app, controller, true, now);
        }
        if (btController != null) applyController(bt, btController, false, now);
        if (localController != null && !internalOwnsLocal) applyController(local, localController, false, now);
        notifyListeners();
    }

    /**
     * Copia a un Track lo que dice la sesion. Para BT/local (merge=false) solo pisa titulo/artista si la sesion
     * trae titulo, asi no borra lo que ya informo Jancar por su servicio.
     */
    private void applyController(Track t, MediaController c, boolean isApp, long now) {
        MediaMetadata m = c.getMetadata();
        PlaybackState s = c.getPlaybackState();
        String title = m == null ? "" : nz(m.getString(MediaMetadata.METADATA_KEY_TITLE));
        boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
        boolean changed = false;
        if (isApp || !title.isEmpty()) {
            changed = !title.equals(t.title);
            if (changed) t.art = null;
            t.title = title;
            t.artist = m == null ? "" : nz(m.getString(MediaMetadata.METADATA_KEY_ARTIST));
            Bitmap art = m == null ? null : m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null && m != null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null && m != null) art = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            if (art != null || isApp) t.art = art;
            if (changed) t.newTrack(now);
        }
        if (s != null) {
            if (t.playing != playing) uiPlaying = null;
            t.changePlaying(playing, now);
        }
        if (playing || changed || (isApp && !t.title.isEmpty())) t.updated = now;
    }

    // ---------- Reproductor propio ----------

    /** true mientras la fuente LOCAL de la tarjeta la alimenta el reproductor del launcher. */
    private boolean internalOwnsLocal;

    private boolean usesInternal() {
        return internalOwnsLocal || LauncherPrefs.TARGET_PLAYER.equals(
                new LauncherPrefs(ctx).shortcutTarget(LauncherPrefs.SHORTCUT_LOCAL));
    }

    void fromInternal(String title, String artist, Bitmap art, boolean playing, long positionMs, long durationMs) {
        long now = SystemClock.elapsedRealtime();
        internalOwnsLocal = true;
        if (!title.equals(local.title)) local.newTrack(now);
        local.title = title;
        local.artist = artist;
        local.art = art;
        if (local.playing != playing) uiPlaying = null;
        local.changePlaying(playing, now);
        local.positionMs = positionMs;
        local.durationMs = durationMs;
        local.posAt = now;
        local.updated = now;
        notifyListeners();
    }

    // ---------- Reproductor nativo y Bluetooth de Jancar (IMedia) ----------

    private Track jancarTrack(int mediaType) {
        if (mediaType == JancarMedia.TYPE_A2DP) return bt;
        if (mediaType == JancarMedia.TYPE_MUSIC) return local;
        // Radio, video y otras salidas de la radio no tienen MediaSession: se muestran como fuente "otra".
        // Las apps de terceros (Spotify...) llegan tambien por MediaSession: si ya suenan por ahi se ignoran.
        if (app.playing && SystemClock.elapsedRealtime() - app.updated < 5000) return null;
        otherType = mediaType;
        android.util.Log.i(TAG, "medio de Jancar tipo " + mediaType);
        return other;
    }

    /** Nombre de la fuente "otra" segun el tipo que informa la radio (1 radio, 2 video). */
    private String otherLabel() {
        if (otherType == 1) return "Radio"; // confirmado en la radio: el tipo 1 es la radio
        if (otherType == 2) return "Video";
        return "Audio del equipo";
    }

    boolean otherIsRadio() {
        return otherType == 1;
    }

    private final JancarMedia.Listener jancarListener = new JancarMedia.Listener() {
        @Override
        public void onMediaChange(int type, String name, String info, Bitmap art, int index, int total) {
            Track t = jancarTrack(type);
            if (t == null) return;
            if (t == local && internalOwnsLocal) return;
            long now = SystemClock.elapsedRealtime();
            boolean changed = !nz(name).equals(t.title);
            t.title = nz(name);
            t.artist = nz(info);
            t.art = art;
            t.index = index;
            t.total = total;
            if (changed) {
                t.newTrack(now);
                // Jancar puede mandar el estado (duracion) antes que el titulo: se vuelve a pedir.
                main.postDelayed(() -> { if (jancar != null) jancar.requestInfo(); }, 400);
            }
            if (!t.title.isEmpty()) t.updated = now;
            notifyListeners();
        }

        @Override
        public void onPlayState(int type, int state, int position, int duration) {
            Track t = jancarTrack(type);
            if (t == null) return;
            long now = SystemClock.elapsedRealtime();
            if (t == local && internalOwnsLocal) {
                if (state != JancarMedia.STATE_PLAYING) return;
                internalOwnsLocal = false; // otra app local empezo a sonar
            }
            // Algunas versiones envian segundos en lugar de milisegundos.
            long mult = duration > 0 && duration < 20000 ? 1000L : 1L;
            setPlayingReal(t, state == JancarMedia.STATE_PLAYING, now);
            if (position >= 0) {
                t.positionMs = position * mult;
                t.posAt = now;
            }
            if (duration > 0) t.durationMs = duration * mult;
            if (t.playing) t.updated = now;
            notifyListeners();
        }
    };

    // ---------- Public API ----------

    /** The source to show: whatever is playing (most recent first), else the last one used. */
    Source current() {
        Source best = null;
        long bestTime = -1;
        for (Source s : Source.values()) {
            Track t = track(s);
            if (t.playing && t.updated > bestTime) { best = s; bestTime = t.updated; }
        }
        if (best != null) return best;
        for (Source s : Source.values()) {
            Track t = track(s);
            if (t.updated > 0 && t.updated > bestTime) { best = s; bestTime = t.updated; }
        }
        return best;
    }

    Track track(Source s) {
        return s == Source.APP ? app : s == Source.LOCAL ? local : s == Source.BT ? bt : other;
    }

    private MediaController controllerFor(Source s) {
        return s == Source.APP ? controller : s == Source.BT ? btController : s == Source.LOCAL ? localController : null;
    }

    /** Estado play/pausa para el icono: refleja al instante lo que se acaba de pulsar, hasta que la fuente confirme. */
    boolean isPlaying(Source s) {
        if (s == null) return false;
        if (uiPlaying != null && SystemClock.elapsedRealtime() < uiPlayingUntil && s == uiSource) return uiPlaying;
        return track(s).playing;
    }

    String label(Source s) {
        if (s == Source.BT) return "Bluetooth";
        if (s == Source.LOCAL) return "USB";
        if (s == Source.OTHER) return otherLabel();
        if (controller != null) {
            try {
                PackageManager pm = ctx.getPackageManager();
                return pm.getApplicationLabel(pm.getApplicationInfo(controller.getPackageName(), 0)).toString();
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        return "Música";
    }

    // ---------- Controles: Anterior / Play-Pausa / Siguiente ----------

    private int cmdSeq;
    private int autoToken;
    private Boolean uiPlaying;
    private long uiPlayingUntil;
    private Source uiSource;

    /** Fuente a la que van los botones: la que suena o, si no hay, la ultima usada (BT / LOCAL). */
    private Source controlSource() {
        Source s = current();
        if (s != null) return s;
        try {
            return LauncherPrefs.SRC_BT.equals(new LauncherPrefs(ctx).lastSource()) ? Source.BT : Source.LOCAL;
        } catch (RuntimeException e) {
            return Source.LOCAL;
        }
    }

    void playPause() {
        autoToken++;
        Source s = controlSource();
        if (s == Source.OTHER && otherIsRadio()) {
            RadioBridge r = RadioBridge.get(ctx);
            boolean on = isPlaying(s);
            r.connect(() -> r.mute(on));
            uiSource = s;
            uiPlaying = !on;
            uiPlayingUntil = SystemClock.elapsedRealtime() + 1800;
            notifyListeners();
            return;
        }
        if (s == Source.LOCAL && usesInternal()) {
            LocalPlayer.get(ctx).toggle();
            return;
        }
        boolean playingNow = isPlaying(s);
        uiSource = s;
        uiPlaying = !playingNow;
        uiPlayingUntil = SystemClock.elapsedRealtime() + 1800;
        main.postDelayed(this::notifyListeners, 1850);
        notifyListeners();
        dispatch(s, ACT_PLAYPAUSE);
    }

    void skip(boolean next) {
        autoToken++;
        Source s = controlSource();
        if (s == Source.OTHER && otherIsRadio()) {
            RadioBridge r = RadioBridge.get(ctx);
            r.connect(() -> r.nudge(next ? 1 : -1));
            return;
        }
        if (s == Source.LOCAL && usesInternal()) {
            if (next) LocalPlayer.get(ctx).next(); else LocalPlayer.get(ctx).previous();
            return;
        }
        dispatch(s, next ? ACT_NEXT : ACT_PREV);
    }

    private List<Integer> stagesFor(Source s) {
        List<Integer> st = new ArrayList<>();
        if (s == Source.BT && BtBridge.get(ctx).available()) st.add(ST_JANCAR_BT);
        st.add(ST_SESSION);
        st.add(ST_KEY_AUDIO);
        if (s != Source.APP) st.add(ST_KEY_BROADCAST);
        else if (controller != null) st.add(ST_KEY_BROADCAST);
        return st;
    }

    /** Envia el comando por la primera via y escala a las siguientes solo si la fuente no reacciona. */
    private void dispatch(final Source src, final int action) {
        final int token = ++cmdSeq;
        final Track t = track(src);
        final boolean playingBefore = t.playing;
        final String titleBefore = t.title;
        final long posBefore = resolve(src)[0];
        runStage(src, action, token, stagesFor(src), 0, playingBefore, titleBefore, posBefore);
    }

    private boolean reacted(Source src, int action, boolean playingBefore, String titleBefore, long posBefore) {
        Track t = track(src);
        if (action == ACT_PLAY) return t.playing;
        if (action == ACT_PLAYPAUSE) return t.playing != playingBefore;
        if (!t.title.equals(titleBefore)) return true;
        long pos = resolve(src)[0];
        return posBefore > 3000 && pos >= 0 && pos < posBefore - 2500; // "anterior" reinicia la pista
    }

    private void runStage(final Source src, final int action, final int token, final List<Integer> stages,
                          final int idx, final boolean playingBefore, final String titleBefore,
                          final long posBefore) {
        if (token != cmdSeq || idx >= stages.size()) return;
        boolean sent = false;
        try {
            sent = send(stages.get(idx), src, action);
        } catch (RuntimeException e) {
            android.util.Log.w(TAG, "via " + ST_NAMES[stages.get(idx)] + " fallo", e);
        }
        android.util.Log.i(TAG, "comando " + action + " (" + src + ") via " + ST_NAMES[stages.get(idx)]
                + " -> " + (sent ? "enviado" : "no disponible"));
        // Pide el estado fresco a Jancar poco despues: el icono y el progreso se actualizan sin esperar.
        main.postDelayed(() -> { if (jancar != null) jancar.requestInfo(); }, 600);
        if (idx + 1 >= stages.size()) return;
        long wait = !sent ? 0 : (action == ACT_NEXT || action == ACT_PREV) ? 1600 : 1000;
        main.postDelayed(() -> {
            if (token != cmdSeq) return;
            if (reacted(src, action, playingBefore, titleBefore, posBefore)) {
                android.util.Log.i(TAG, "la fuente " + src + " reacciono via " + ST_NAMES[stages.get(idx)]);
                return;
            }
            runStage(src, action, token, stages, idx + 1, playingBefore, titleBefore, posBefore);
        }, wait);
    }

    private boolean send(int stage, Source src, int action) {
        switch (stage) {
            case ST_JANCAR_BT:
                return BtBridge.get(ctx).command(action == ACT_NEXT ? BtBridge.NEXT
                        : action == ACT_PREV ? BtBridge.PREV
                        : action == ACT_PLAY ? BtBridge.PLAY : BtBridge.PLAY_PAUSE);
            case ST_SESSION:
                return sendSession(src, action);
            case ST_KEY_AUDIO:
                return sendKeyAudio(action);
            default:
                return sendKeyBroadcast(src, action);
        }
    }

    private boolean sendSession(Source src, int action) {
        MediaController c = controllerFor(src);
        if (c == null) return false;
        MediaController.TransportControls t = c.getTransportControls();
        switch (action) {
            case ACT_NEXT:
                t.skipToNext();
                break;
            case ACT_PREV:
                t.skipToPrevious();
                break;
            case ACT_PLAY:
                t.play();
                break;
            default:
                if (isPlaying(c)) t.pause();
                else t.play();
                break;
        }
        return true;
    }

    private static int keyCode(int action) {
        switch (action) {
            case ACT_NEXT:
                return KeyEvent.KEYCODE_MEDIA_NEXT;
            case ACT_PREV:
                return KeyEvent.KEYCODE_MEDIA_PREVIOUS;
            case ACT_PLAY:
                return KeyEvent.KEYCODE_MEDIA_PLAY;
            default:
                return KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        }
    }

    private boolean sendKeyAudio(int action) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        int code = keyCode(action);
        long now = SystemClock.uptimeMillis();
        am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
        am.dispatchMediaKeyEvent(new KeyEvent(now, now + 20, KeyEvent.ACTION_UP, code, 0));
        return true;
    }

    private boolean isInstalled(String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** ACTION_MEDIA_BUTTON (DOWN y UP) dirigido a cada app de audio/BT de Jancar instalada y a la de la sesion. */
    private boolean sendKeyBroadcast(Source src, int action) {
        List<String> pkgs = new ArrayList<>();
        String[] base = src == Source.BT ? PKGS_BT : PKGS_LOCAL;
        for (String p : base) {
            if (isInstalled(p) && !pkgs.contains(p)) pkgs.add(p);
        }
        MediaController c = controllerFor(src);
        if (c != null && !pkgs.contains(c.getPackageName())) pkgs.add(c.getPackageName());
        if (pkgs.isEmpty()) return false;
        int code = keyCode(action);
        long now = SystemClock.uptimeMillis();
        for (String pkg : pkgs) {
            for (int step = 0; step < 2; step++) {
                KeyEvent ev = new KeyEvent(now, now + step * 20, step == 0 ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
                        code, 0);
                Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg)
                        .putExtra(Intent.EXTRA_KEY_EVENT, ev);
                try {
                    ctx.sendBroadcast(i);
                } catch (RuntimeException e) {
                    android.util.Log.w(TAG, "MEDIA_BUTTON a " + pkg + " fallo", e);
                }
            }
        }
        android.util.Log.i(TAG, "MEDIA_BUTTON enviado a " + pkgs);
        return true;
    }

    /**
     * Autoplay en segundo plano al elegir conductor (sin abrir ninguna Activity): conductor con fuente Bluetooth,
     * conductor con fuente local -> Envia PLAY por la cadena de comandos y reintenta (a los 2.5, 6 y 10 s)
     * mientras la fuente no suene. Cualquier pulsacion manual de los botones cancela los reintentos.
     */
    void autoplay(final boolean bluetooth) {
        final int token = ++autoToken;
        final Source src = bluetooth ? Source.BT : Source.LOCAL;
        if (src == Source.LOCAL && usesInternal()) {
            LocalPlayer.get(ctx).resume();
            return;
        }
        final long[] delays = {0, 2500, 6000, 10000};
        for (final long d : delays) {
            main.postDelayed(() -> {
                if (token != autoToken) return;
                if (d != 0 && track(src).playing) return;
                try {
                    wakeBackground(src);
                    dispatch(src, ACT_PLAY);
                } catch (RuntimeException e) {
                    android.util.Log.w(TAG, "autoplay fallo", e);
                }
            }, d);
        }
    }

    /** Despierta el proceso de la app de audio sin traer su Activity al frente (servicio exportado de reproduccion). */
    private void wakeBackground(Source src) {
        String[] pkgs = src == Source.BT ? PKGS_BT : PKGS_LOCAL;
        PackageManager pm = ctx.getPackageManager();
        for (String pkg : pkgs) {
            try {
                PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SERVICES);
                if (pi.services == null) continue;
                for (ServiceInfo si : pi.services) {
                    String n = si.name.toLowerCase(Locale.ROOT);
                    if (si.exported && si.enabled && (n.contains("music") || n.contains("player")
                            || n.contains("playback") || n.contains("media"))) {
                        ctx.startService(new Intent().setClassName(pkg, si.name));
                        android.util.Log.i(TAG, "servicio iniciado en segundo plano: " + pkg + "/" + si.name);
                        return;
                    }
                }
            } catch (PackageManager.NameNotFoundException ignored) {
                // no instalado
            } catch (RuntimeException e) {
                android.util.Log.w(TAG, "no se pudo despertar " + pkg, e);
            }
        }
    }

    /** Opens the screen that belongs to the current source. */
    void open(Context c) {
        Source s = current();
        LauncherPrefs lp = new LauncherPrefs(c);
        if (s == Source.BT) {
            launchTarget(c, lp.shortcutTarget(LauncherPrefs.SHORTCUT_BT), JANCAR_MUSIC_PKG);
        } else if (s == Source.APP && controller != null) {
            Intent i = c.getPackageManager().getLaunchIntentForPackage(controller.getPackageName());
            if (i != null) c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } else {
            launchTarget(c, lp.shortcutTarget(LauncherPrefs.SHORTCUT_LOCAL), JANCAR_MUSIC_PKG);
        }
    }

    private static void launchTarget(Context c, String target, String fallbackPkg) {
        if (LauncherPrefs.TARGET_BT.equals(target)) {
            c.startActivity(new Intent(c, BtMusicActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (LauncherPrefs.TARGET_PLAYER.equals(target)) {
            c.startActivity(new Intent(c, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        if (target != null && !target.isEmpty()) {
            if (target.contains("/")) {
                ComponentName cn = ComponentName.unflattenFromString(target);
                if (cn != null) {
                    try {
                        c.startActivity(new Intent(Intent.ACTION_MAIN)
                                .addCategory(Intent.CATEGORY_LAUNCHER)
                                .setComponent(cn)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        return;
                    } catch (RuntimeException ignored) { }
                }
            }
            String pkg = target.contains("/") ? target.substring(0, target.indexOf('/')) : target;
            Intent i = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
        }
        Intent fb = c.getPackageManager().getLaunchIntentForPackage(fallbackPkg);
        if (fb != null) c.startActivity(fb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ---------- Pantalla de Bluetooth: siempre sobre una fuente concreta ----------

    /** Vuelve a pedir las caratulas (al activarlas) y avisa a las pantallas. */
    void refreshArt() {
        notifyListeners();
    }

    MediaController session(Source s) {
        return controllerFor(s);
    }

    long position(Source s) {
        return resolve(s)[0];
    }

    long duration(Source s) {
        return resolve(s)[1];
    }

    void seek(Source s, long ms) {
        MediaController c = controllerFor(s);
        if (c != null) c.getTransportControls().seekTo(Math.max(0, ms));
    }

    void playPause(Source s) {
        autoToken++;
        boolean playingNow = isPlaying(s);
        uiSource = s;
        uiPlaying = !playingNow;
        uiPlayingUntil = SystemClock.elapsedRealtime() + 1800;
        main.postDelayed(this::notifyListeners, 1850);
        notifyListeners();
        dispatch(s, ACT_PLAYPAUSE);
    }

    void skip(Source s, boolean next) {
        autoToken++;
        dispatch(s, next ? ACT_NEXT : ACT_PREV);
    }

    // ---------- Posicion y duracion ----------

    /** {posicion, duracion} en ms de la fuente (-1 si no se conoce), nunca pasan de la duracion. */
    private long[] resolve(Source s) {
        if (s == null) return new long[]{-1, -1};
        long now = SystemClock.elapsedRealtime();
        Track t = track(s);
        long pos = -1, dur = -1;

        // 1) Sesion de medios de la fuente: se vuelve a consultar en cada llamada (metadatos tardios de BT incluidos).
        MediaController c = controllerFor(s);
        if (c != null) {
            MediaMetadata m = c.getMetadata();
            long d = m == null ? 0 : m.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (d > 0) dur = d;
            PlaybackState st = c.getPlaybackState();
            if (st != null && st.getPosition() >= 0) {
                long p = st.getPosition();
                if (st.getState() == PlaybackState.STATE_PLAYING) {
                    float speed = st.getPlaybackSpeed();
                    if (speed <= 0f) speed = 1f;
                    p += (long) ((now - st.getLastPositionUpdateTime()) * speed);
                }
                pos = Math.max(0, p);
            }
        }

        if (s != Source.APP) {
            // 2) Lo que informa Jancar / los broadcasts de la radio.
            if (dur <= 0 && t.durationMs > 0) dur = t.durationMs;
            if (pos < 0 && t.positionMs >= 0 && (t.positionMs > 0 || t.durationMs > 0)) {
                pos = t.positionMs + (t.playing ? now - t.posAt : 0);
            }
            if (dur <= 0 && t.playing) refreshJancar(); // reproduciendo sin duracion: pedirla
            // 3) Sin posicion de ninguna fuente (AVRCP): temporizador propio desde el inicio de la pista.
            if (pos < 0 && !t.title.isEmpty()) pos = t.timerMs(now);
        }
        if (pos >= 0 && dur > 0) pos = Math.min(pos, dur);
        return new long[]{pos, dur};
    }

    /** Posicion actual (ms); -1 si no se conoce. */
    long positionMs() {
        return resolve(current())[0];
    }

    /** Duracion (ms) de la pista actual; -1 si no se conoce. */
    long durationMs() {
        long d = resolve(current())[1];
        return d > 0 ? d : -1;
    }

    private long lastJancarRefresh;

    /** Pide a Jancar pista y estado de nuevo, como maximo cada 3 s (USB y Bluetooth). */
    private void refreshJancar() {
        long now = SystemClock.elapsedRealtime();
        if (jancar == null || now - lastJancarRefresh < 3000) return;
        lastJancarRefresh = now;
        try {
            jancar.requestInfo();
        } catch (RuntimeException e) {
            android.util.Log.w(TAG, "requestInfo fallo", e);
        }
    }

    /**
     * true si se puede saltar a otra posicion: la sesion anuncia PlaybackState.ACTION_SEEK_TO o es el
     * reproductor nativo de Jancar. Por Bluetooth (AVRCP) es false: el seek no existe.
     */
    boolean canSeek() {
        Source s = current();
        if (s == Source.LOCAL && internalOwnsLocal) return true;
        if (s == Source.APP) {
            if (controller == null) return false;
            PlaybackState st = controller.getPlaybackState();
            return st != null && (st.getActions() & PlaybackState.ACTION_SEEK_TO) != 0;
        }
        return s == Source.LOCAL && jancar != null && jancar.isConnected();
    }

    /** Salta a la posicion indicada (ms). */
    void seekTo(long ms) {
        if (!canSeek()) return;
        Source s = current();
        if (s == Source.LOCAL && internalOwnsLocal) {
            LocalPlayer.get(ctx).seekTo((int) Math.max(0, ms));
        } else if (s == Source.APP && controller != null) {
            controller.getTransportControls().seekTo(Math.max(0, ms));
        } else if (s == Source.LOCAL && jancar != null) {
            jancar.seekTo((int) Math.max(0, ms));
        }
    }

    void addListener(Listener l) {
        listeners.add(l);
        refreshSessions();
        if (jancar != null) jancar.requestInfo();
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyListeners() {
        // Por Bluetooth (AVRCP) la caratula casi nunca llega: se busca en internet por artista + titulo,
        // en un hilo aparte. Nunca debe impedir que se actualicen titulo, artista, estado ni progreso.
        try {
            ensureArt(app);
            ensureArt(local);
            ensureArt(bt);
        } catch (Throwable t) {
            android.util.Log.w(TAG, "caratula: error ignorado", t);
        }
        rememberSource();
        for (Listener l : new ArrayList<>(listeners)) l.onNowPlayingChanged();
    }

    /** Guarda en LauncherPrefs la ultima fuente activa (BT o LOCAL) para que la tarjeta abra la musica correcta. */
    private void rememberSource() {
        try {
            Source s = current();
            if ((s == Source.BT || s == Source.LOCAL) && track(s).playing) {
                new LauncherPrefs(ctx).setLastSource(s == Source.BT ? LauncherPrefs.SRC_BT : LauncherPrefs.SRC_LOCAL);
            }
        } catch (RuntimeException e) {
            android.util.Log.w(TAG, "no se pudo guardar la fuente", e);
        }
    }

    // ---------- Caratulas desde iTunes (cache en memoria, hilo secundario) ----------

    private static final long ART_RETRY_MS = 60_000;
    private static final int ART_CACHE_MAX = 30;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> artCache = new HashMap<>();
    private final Map<String, Long> artRetryAt = new HashMap<>();

    private static String artKey(Track t) {
        return (t.artist + " - " + t.title).toLowerCase(Locale.ROOT);
    }

    /** Si la pista no trae caratula pero tiene titulo y artista, la busca en iTunes sin bloquear la UI. */
    private void ensureArt(final Track t) {
        if (t.art != null || t.title.isEmpty() || t.artist.isEmpty()) return;
        if (!new LauncherPrefs(ctx).coversOnline()) return;
        final String key = artKey(t);
        synchronized (artCache) {
            Bitmap cached = artCache.get(key);
            if (cached != null) {
                t.art = cached;
                return;
            }
            Long retryAt = artRetryAt.get(key);
            long now = SystemClock.elapsedRealtime();
            if (retryAt != null && now < retryAt) return; // ya se esta buscando o fallo hace poco
            artRetryAt.put(key, now + ART_RETRY_MS);
        }
        final String artist = t.artist;
        final String title = t.title;
        new Thread(() -> {
            final Bitmap bmp = fetchItunesArt(artist, title);
            if (bmp == null) return;
            synchronized (artCache) {
                if (artCache.size() >= ART_CACHE_MAX) artCache.clear();
                artCache.put(key, bmp);
            }
            main.post(() -> {
                if (t.art == null && key.equals(artKey(t))) {
                    t.art = bmp; // solo la caratula: no toca el estado ni el progreso
                    for (Listener l : new ArrayList<>(listeners)) l.onNowPlayingChanged();
                }
            });
        }, "NowPlayingArt").start();
    }

    /** GET https://itunes.apple.com/search?term=artista+titulo&entity=song&limit=1 -> artworkUrl100. */
    private static Bitmap fetchItunesArt(String artist, String title) {
        HttpURLConnection search = null;
        HttpURLConnection image = null;
        try {
            String term = URLEncoder.encode(artist + " " + title, "UTF-8");
            search = (HttpURLConnection) new URL(
                    "https://itunes.apple.com/search?term=" + term + "&entity=song&limit=1").openConnection();
            search.setConnectTimeout(6000);
            search.setReadTimeout(8000);
            if (search.getResponseCode() != 200) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (InputStream in = search.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            }
            JSONArray results = new JSONObject(bos.toString("UTF-8")).optJSONArray("results");
            if (results == null || results.length() == 0) return null;
            String url = results.getJSONObject(0).optString("artworkUrl100", "");
            if (url.isEmpty()) return null;
            url = url.replace("100x100bb", "600x600bb"); // iTunes sirve el mismo arte mas grande
            image = (HttpURLConnection) new URL(url).openConnection();
            image.setConnectTimeout(6000);
            image.setReadTimeout(8000);
            if (image.getResponseCode() != 200) return null;
            try (InputStream in = image.getInputStream()) {
                return android.graphics.BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            android.util.Log.w(TAG, "caratula iTunes no disponible", e);
            return null;
        } finally {
            if (search != null) search.disconnect();
            if (image != null) image.disconnect();
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }
}
