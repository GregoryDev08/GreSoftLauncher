package com.gresoft.carlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Motor del reproductor de musica propio: biblioteca (memoria interna y USB), cola, MediaPlayer, ecualizador y
 * sesion multimedia (para los botones del volante). Vive mientras viva el proceso del launcher.
 */
final class LocalPlayer {

    static final class Song {
        final String path, folder;
        final boolean usb;
        String title, artist;

        Song(String path, boolean usb) {
            this.path = path;
            this.usb = usb;
            File f = new File(path);
            String parent = f.getParent();
            folder = parent == null ? "/" : parent;
            String name = f.getName();
            int dot = name.lastIndexOf('.');
            if (dot > 0) name = name.substring(0, dot);
            int dash = name.indexOf(" - ");
            if (dash > 0) {
                artist = name.substring(0, dash).trim();
                title = name.substring(dash + 3).trim();
            } else {
                artist = "";
                title = name;
            }
        }
    }

    interface Listener {
        void onPlayerChanged();
    }

    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;
    private static final String TAG = "LocalPlayer";
    private static final String[] EXTENSIONS = {".mp3", ".m4a", ".aac", ".flac", ".wav", ".ogg", ".opus", ".wma", ".amr"};

    private static LocalPlayer instance;

    static LocalPlayer get(Context c) {
        if (instance == null) instance = new LocalPlayer(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final SharedPreferences p;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private final AudioManager audio;
    private final MediaSession session;
    private final MediaPlayer mp = new MediaPlayer();

    private List<Song> library = new ArrayList<>();
    private final List<Song> queue = new ArrayList<>();
    private final List<Integer> history = new ArrayList<>();
    private final Set<String> favorites;
    private int index = -1;
    private boolean prepared, wantPlay, resumeAfterLoss, scanning, shuffle;
    private int repeat, pendingSeek, failures;
    private float speed = 1f;
    private Bitmap art;
    private long sleepAt;
    private Equalizer eq;
    private BassBoost bass;

    private LocalPlayer(Context c) {
        ctx = c;
        p = c.getSharedPreferences("player", Context.MODE_PRIVATE);
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        favorites = new HashSet<>(p.getStringSet("favorites", new HashSet<String>()));
        shuffle = p.getBoolean("shuffle", false);
        repeat = p.getInt("repeat", REPEAT_ALL);

        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        mp.setOnPreparedListener(m -> {
            prepared = true;
            failures = 0;
            if (pendingSeek > 0) m.seekTo(pendingSeek);
            pendingSeek = 0;
            if (wantPlay) startNow();
            changed();
        });
        mp.setOnCompletionListener(m -> {
            if (!prepared) return;
            if (repeat == REPEAT_ONE) startNow();
            else if (!shuffle && repeat == REPEAT_OFF && index >= queue.size() - 1) {
                wantPlay = false;
                changed();
            } else next();
        });
        mp.setOnErrorListener((m, what, extra) -> {
            Log.w(TAG, "error de reproduccion " + what + "/" + extra);
            prepared = false;
            skipBroken();
            return true;
        });

        session = new MediaSession(c, "GreSoftPlayer");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { next(); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSeekTo(long pos) { seekTo((int) pos); }
        });
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);

        restore();
    }

    // ---------- Escuchas ----------

    void addListener(Listener l) {
        listeners.add(l);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void changed() {
        for (Listener l : new ArrayList<>(listeners)) l.onPlayerChanged();
        Song s = current();
        if (s == null) return;
        NowPlaying.get(ctx).fromInternal(s.title, s.artist, art, isPlaying(), position(), duration());
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration()).build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_SEEK_TO)
                .setState(isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(), speed)
                .build());
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!isPlaying()) return;
            if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                sleepAt = 0;
                pause();
                return;
            }
            savePosition();
            changed();
            main.postDelayed(this, 2000);
        }
    };

    // ---------- Biblioteca ----------

    boolean isScanning() {
        return scanning;
    }

    List<Song> library() {
        return library;
    }

    /** Recorre la memoria interna y las unidades USB/SD en un hilo aparte. */
    void scan() {
        if (scanning) return;
        scanning = true;
        changed();
        new Thread(() -> {
            final Map<String, Song> found = new LinkedHashMap<>();
            try {
                File internal = Environment.getExternalStorageDirectory();
                walk(internal, false, found, 0);
                for (File volume : usbVolumes()) walk(volume, true, found, 0);
                fillFromMediaStore(found);
            } catch (RuntimeException e) {
                Log.w(TAG, "escaneo incompleto", e);
            }
            final List<Song> list = new ArrayList<>(found.values());
            Collections.sort(list, (a, b) -> {
                int f = a.folder.compareToIgnoreCase(b.folder);
                return f != 0 ? f : a.path.compareToIgnoreCase(b.path);
            });
            main.post(() -> {
                library = list;
                scanning = false;
                changed();
            });
        }, "player-scan").start();
    }

    private List<File> usbVolumes() {
        Map<String, File> out = new LinkedHashMap<>();
        for (String base : new String[]{"/storage", "/mnt/usb_storage", "/mnt/media_rw"}) {
            File[] children = new File(base).listFiles();
            if (children == null) continue;
            for (File f : children) {
                String n = f.getName();
                if (f.isDirectory() && !n.equals("emulated") && !n.equals("self")) out.put(f.getAbsolutePath(), f);
            }
        }
        // Volumenes que Android informa aunque /storage no se pueda listar
        for (File dir : ctx.getExternalFilesDirs(null)) {
            if (dir == null) continue;
            String path = dir.getAbsolutePath();
            int cut = path.indexOf("/Android/");
            if (cut > 0 && !path.startsWith("/storage/emulated")) {
                out.put(path.substring(0, cut), new File(path.substring(0, cut)));
            }
        }
        return new ArrayList<>(out.values());
    }

    private static boolean isAudio(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (String ext : EXTENSIONS) {
            if (n.endsWith(ext)) return true;
        }
        return false;
    }

    private void walk(File dir, boolean usb, Map<String, Song> out, int depth) {
        if (depth > 8 || out.size() >= 20000) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth == 0 && n.equals("Android")) continue;
                walk(f, usb, out, depth + 1);
            } else if (isAudio(n) && f.length() > 30_000) {
                out.put(f.getAbsolutePath(), new Song(f.getAbsolutePath(), usb));
            }
        }
    }

    private void fillFromMediaStore(Map<String, Song> found) {
        String[] cols = {MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST};
        try (Cursor c = ctx.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                MediaStore.Audio.Media.IS_MUSIC + " != 0", null, null)) {
            while (c != null && c.moveToNext()) {
                String path = c.getString(0);
                if (path == null || !new File(path).exists()) continue;
                Song s = found.get(path);
                if (s == null) {
                    s = new Song(path, !path.startsWith("/storage/emulated"));
                    found.put(path, s);
                }
                String title = c.getString(1);
                String artist = c.getString(2);
                if (title != null && !title.isEmpty()) s.title = title;
                if (artist != null && !artist.isEmpty() && !"<unknown>".equals(artist)) s.artist = artist;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "MediaStore no disponible", e);
        }
    }

    // ---------- Favoritos ----------

    boolean isFavorite(Song s) {
        return s != null && favorites.contains(s.path);
    }

    void toggleFavorite(Song s) {
        if (s == null) return;
        if (!favorites.remove(s.path)) favorites.add(s.path);
        p.edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
        changed();
    }

    // ---------- Cola y control ----------

    Song current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    List<Song> queue() {
        return queue;
    }

    int queueIndex() {
        return index;
    }

    Bitmap art() {
        return art;
    }

    int audioSessionId() {
        return mp.getAudioSessionId();
    }

    boolean isPlaying() {
        try {
            return prepared && mp.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    int position() {
        return prepared ? mp.getCurrentPosition() : pendingSeek;
    }

    int duration() {
        return prepared ? Math.max(0, mp.getDuration()) : 0;
    }

    void play(List<Song> list, int start) {
        if (list.isEmpty()) return;
        List<Song> copy = new ArrayList<>(list);
        queue.clear();
        queue.addAll(copy);
        history.clear();
        saveQueue();
        load(Math.max(0, Math.min(start, queue.size() - 1)), 0, true);
    }

    void playAt(int i) {
        if (i >= 0 && i < queue.size()) {
            if (index >= 0) history.add(index);
            load(i, 0, true);
        }
    }

    /** Inserta una cancion para que suene justo despues de la actual. */
    void playNext(Song s) {
        if (queue.isEmpty()) {
            play(Collections.singletonList(s), 0);
            return;
        }
        queue.add(index + 1, s);
        saveQueue();
        changed();
    }

    private void load(int i, int seek, boolean autoStart) {
        index = i;
        Song s = queue.get(i);
        prepared = false;
        wantPlay = autoStart;
        pendingSeek = seek;
        readTags(s);
        p.edit().putString("last", s.path).putInt("pos", seek).apply();
        try {
            mp.reset();
            mp.setDataSource(s.path);
            mp.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "no se pudo abrir " + s.path, e);
            skipBroken();
            return;
        }
        changed();
    }

    private void skipBroken() {
        if (!wantPlay || ++failures > 5 || queue.size() < 2) {
            wantPlay = false;
            failures = 0;
            changed();
            return;
        }
        main.postDelayed(this::next, 300);
    }

    private void readTags(Song s) {
        art = null;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(s.path);
            String title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            String artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            if (title != null && !title.trim().isEmpty()) s.title = title.trim();
            if (artist != null && !artist.trim().isEmpty()) s.artist = artist.trim();
            byte[] pic = r.getEmbeddedPicture();
            if (pic != null) art = decode(pic, null);
        } catch (RuntimeException e) {
            Log.w(TAG, "sin etiquetas: " + s.path);
        } finally {
            try {
                r.release();
            } catch (Exception ignored) { }
        }
        if (art != null) return;
        for (String name : new String[]{"cover.jpg", "folder.jpg", "Cover.jpg", "Folder.jpg", "cover.png"}) {
            File f = new File(s.folder, name);
            if (f.isFile()) {
                art = decode(null, f.getAbsolutePath());
                if (art != null) return;
            }
        }
    }

    private static Bitmap decode(byte[] data, String path) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        if (data != null) BitmapFactory.decodeByteArray(data, 0, data.length, o);
        else BitmapFactory.decodeFile(path, o);
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 800) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        return data != null ? BitmapFactory.decodeByteArray(data, 0, data.length, o) : BitmapFactory.decodeFile(path, o);
    }

    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            resumeAfterLoss = false;
            pause();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            boolean was = isPlaying();
            pause();
            resumeAfterLoss = was;
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            mp.setVolume(0.3f, 0.3f);
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            mp.setVolume(1f, 1f);
            if (resumeAfterLoss) resume();
            resumeAfterLoss = false;
        }
    };

    private void startNow() {
        if (audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        mp.start();
        applySpeed();
        applyEffects();
        session.setActive(true);
        main.removeCallbacks(ticker);
        main.postDelayed(ticker, 2000);
        changed();
    }

    void toggle() {
        if (isPlaying()) pause();
        else resume();
    }

    void pause() {
        wantPlay = false;
        resumeAfterLoss = false;
        if (isPlaying()) {
            mp.pause();
            savePosition();
        }
        changed();
    }

    /** Reproduce lo ultimo que sonaba; si no hay nada, toda la biblioteca. */
    void resume() {
        wantPlay = true;
        if (prepared) {
            startNow();
        } else if (current() != null) {
            load(index, pendingSeek, true);
        } else if (!library.isEmpty()) {
            play(library, 0);
        } else {
            scanThen(() -> {
                if (wantPlay && !library.isEmpty() && current() == null) play(library, 0);
            });
        }
    }

    private void scanThen(final Runnable r) {
        addListener(new Listener() {
            @Override
            public void onPlayerChanged() {
                if (scanning) return;
                removeListener(this);
                main.post(r);
            }
        });
        scan();
    }

    void next() {
        if (queue.isEmpty()) return;
        int n;
        if (shuffle && queue.size() > 1) {
            do {
                n = (int) (Math.random() * queue.size());
            } while (n == index);
        } else {
            n = (index + 1) % queue.size();
        }
        if (index >= 0) history.add(index);
        load(n, 0, true);
    }

    void previous() {
        if (queue.isEmpty()) return;
        if (prepared && mp.getCurrentPosition() > 4000) {
            seekTo(0);
            return;
        }
        int n = shuffle && !history.isEmpty() ? history.remove(history.size() - 1)
                : (index - 1 + queue.size()) % queue.size();
        load(Math.min(n, queue.size() - 1), 0, true);
    }

    void seekTo(int ms) {
        if (prepared) {
            mp.seekTo(Math.max(0, Math.min(ms, duration())));
        } else {
            pendingSeek = Math.max(0, ms);
        }
        main.postDelayed(this::changed, 120);
    }

    boolean shuffle() {
        return shuffle;
    }

    void toggleShuffle() {
        shuffle = !shuffle;
        history.clear();
        p.edit().putBoolean("shuffle", shuffle).apply();
        changed();
    }

    int repeat() {
        return repeat;
    }

    void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        p.edit().putInt("repeat", repeat).apply();
        changed();
    }

    float speed() {
        return speed;
    }

    void cycleSpeed() {
        speed = speed >= 1.5f ? 0.75f : speed + 0.25f;
        if (isPlaying()) applySpeed();
        changed();
    }

    private void applySpeed() {
        try {
            mp.setPlaybackParams(new PlaybackParams().setSpeed(speed));
        } catch (RuntimeException e) {
            speed = 1f;
        }
    }

    /** Minutos que faltan para el apagado automatico; 0 si esta desactivado. */
    int sleepMinutes() {
        return sleepAt == 0 ? 0 : (int) Math.max(1, Math.ceil((sleepAt - System.currentTimeMillis()) / 60000.0));
    }

    void cycleSleep() {
        int now = sleepMinutes();
        int next = now == 0 ? 15 : now <= 15 ? 30 : now <= 30 ? 60 : 0;
        sleepAt = next == 0 ? 0 : System.currentTimeMillis() + next * 60000L;
        changed();
    }

    // ---------- Ecualizador ----------

    /** null si el equipo no ofrece ecualizador por software. */
    Equalizer equalizer() {
        if (eq == null) {
            try {
                eq = new Equalizer(0, mp.getAudioSessionId());
                applyEffects();
            } catch (RuntimeException e) {
                Log.w(TAG, "ecualizador no disponible", e);
            }
        }
        return eq;
    }

    int eqPreset() {
        return p.getInt("eq_preset", -1);
    }

    void setEqPreset(int preset) {
        p.edit().putInt("eq_preset", preset).remove("eq_bands").apply();
        applyEffects();
    }

    void setEqBand(short band, short level) {
        if (equalizer() == null) return;
        try {
            eq.setBandLevel(band, level);
            StringBuilder sb = new StringBuilder();
            for (short i = 0; i < eq.getNumberOfBands(); i++) sb.append(eq.getBandLevel(i)).append(',');
            p.edit().putString("eq_bands", sb.toString()).putInt("eq_preset", -1).apply();
            eq.setEnabled(true);
        } catch (RuntimeException e) {
            Log.w(TAG, "banda no aplicada", e);
        }
    }

    boolean bassOn() {
        return p.getBoolean("bass", false);
    }

    void toggleBass() {
        p.edit().putBoolean("bass", !bassOn()).apply();
        applyEffects();
    }

    private void applyEffects() {
        try {
            int preset = eqPreset();
            String bands = p.getString("eq_bands", "");
            if (eq == null && (preset >= 0 || !bands.isEmpty())) eq = new Equalizer(0, mp.getAudioSessionId());
            if (eq != null) {
                if (preset >= 0 && preset < eq.getNumberOfPresets()) {
                    eq.usePreset((short) preset);
                } else if (!bands.isEmpty()) {
                    String[] v = bands.split(",");
                    for (short i = 0; i < Math.min(v.length, eq.getNumberOfBands()); i++) {
                        eq.setBandLevel(i, Short.parseShort(v[i]));
                    }
                }
                eq.setEnabled(preset >= 0 || !bands.isEmpty());
            }
            if (bass == null && bassOn()) bass = new BassBoost(0, mp.getAudioSessionId());
            if (bass != null) {
                if (bassOn()) bass.setStrength((short) 800);
                bass.setEnabled(bassOn());
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "efectos no aplicados", e);
        }
    }

    // ---------- Persistencia ----------

    private void savePosition() {
        if (prepared) p.edit().putInt("pos", mp.getCurrentPosition()).apply();
    }

    private void saveQueue() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(queue.size(), 1500); i++) sb.append(queue.get(i).path).append('\n');
        p.edit().putString("queue", sb.toString()).apply();
    }

    private void restore() {
        String last = p.getString("last", "");
        if (last.isEmpty() || !new File(last).exists()) return;
        Map<String, Integer> seen = new HashMap<>();
        for (String path : p.getString("queue", "").split("\n")) {
            if (path.isEmpty() || !new File(path).exists()) continue;
            seen.put(path, queue.size());
            queue.add(new Song(path, !path.startsWith("/storage/emulated")));
        }
        Integer at = seen.get(last);
        if (at == null) {
            queue.add(0, new Song(last, !last.startsWith("/storage/emulated")));
            at = 0;
        }
        index = at;
        pendingSeek = p.getInt("pos", 0);
    }
}
