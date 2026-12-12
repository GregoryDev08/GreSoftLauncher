package com.gresoft.carlauncher;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.audiofx.Equalizer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pantalla del reproductor propio: biblioteca a la izquierda y reproduccion a la derecha. */
public class PlayerActivity extends Activity implements LocalPlayer.Listener {

    private static final int SRC_ALL = 0, SRC_LOCAL = 1, SRC_USB = 2;
    private static final int TAB_SONGS = 0, TAB_FOLDERS = 1, TAB_FAVORITES = 2, TAB_QUEUE = 3;

    private static final class Row {
        LocalPlayer.Song song;
        String folder;
        List<LocalPlayer.Song> songs;
        int position;
    }

    private LocalPlayer player;
    private final List<Row> rows = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Button[] sourceChips = new Button[3];
    private final Button[] tabs = new Button[4];
    private int source = SRC_ALL, tab = TAB_SONGS;
    private String openFolder;
    private String query = "";

    private ListView list;
    private TextView empty, listHeader, title, artist, elapsed, total;
    private SeekBar seek;
    private boolean seeking;
    private DiscView disc;
    private ImageButton playBtn;
    private Button shuffleBtn, repeatBtn, favBtn, sleepBtn, speedBtn, backFolder;
    private View root;
    private Bitmap backdropArt;
    private LocalPlayer.Song shownSong;
    private List<LocalPlayer.Song> shownLibrary;
    private boolean shownScanning;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        UiPalette.apply(new LauncherPrefs(this).themeStyle());
        player = LocalPlayer.get(this);
        setContentView(root = build());
        backdrop(null);
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.RECORD_AUDIO}, 1);
        } else if (player.library().isEmpty()) {
            player.scan();
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        player.scan();
    }

    @Override
    protected void onResume() {
        super.onResume();
        player.addListener(this);
        rebuild();
        onPlayerChanged();
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        player.removeListener(this);
        handler.removeCallbacks(tick);
        super.onPause();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateTime();
            handler.postDelayed(this, 500);
        }
    };

    // ---------- Construccion ----------

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private TextView text(float sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button chip(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(px(12), 0, px(12), 0);
        b.setSingleLine(true);
        light(b, false);
        b.setOnClickListener(l);
        return b;
    }

    private void light(Button b, boolean on) {
        b.setBackground(SakuraDialog.pill(on ? (UiPalette.accent & 0x00FFFFFF) | 0x99000000 : 0x22FFFFFF,
                on ? UiPalette.accent : 0x44FFFFFF, px(22), px(2)));
    }

    private static LinearLayout.LayoutParams weight(float w, int h) {
        return new LinearLayout.LayoutParams(0, h, w);
    }

    private LinearLayout.LayoutParams gap(int w, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMargins(px(3), 0, px(3), 0);
        return lp;
    }

    private View build() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(px(14), px(10), px(14), px(10));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(chip("‹ Inicio", v -> finish()), gap(ViewGroup.LayoutParams.WRAP_CONTENT, px(46)));
        String[] sources = {"Todo", "Local", "USB"};
        for (int i = 0; i < 3; i++) {
            final int s = i;
            sourceChips[i] = chip(sources[i], v -> {
                source = s;
                openFolder = null;
                rebuild();
            });
            top.addView(sourceChips[i], gap(px(76), px(46)));
        }
        EditText search = new EditText(this);
        search.setHint("Buscar canción o artista");
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0x88FFFFFF);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        search.setPadding(px(16), 0, px(16), 0);
        search.setBackground(SakuraDialog.pill(0x33000000, 0x44FFFFFF, px(22), px(2)));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim().toLowerCase(Locale.ROOT);
                rebuild();
            }
        });
        LinearLayout.LayoutParams sl = weight(1f, px(46));
        sl.setMargins(px(10), 0, px(6), 0);
        top.addView(search, sl);
        top.addView(chip("Actualizar", v -> player.scan()), gap(ViewGroup.LayoutParams.WRAP_CONTENT, px(46)));
        page.addView(top);

        LinearLayout body = new LinearLayout(this);
        page.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(0, px(8), px(12), 0);
        body.addView(left, weight(1.05f, ViewGroup.LayoutParams.MATCH_PARENT));
        buildLibrary(left);
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        right.setPadding(px(14), px(8), px(14), px(6));
        right.setBackground(SakuraDialog.pill(0x55000000, (UiPalette.accent & 0x00FFFFFF) | 0x66000000,
                px(24), px(1)));
        LinearLayout.LayoutParams rl = weight(0.95f, ViewGroup.LayoutParams.MATCH_PARENT);
        rl.setMargins(0, px(8), 0, 0);
        body.addView(right, rl);
        buildNowPlaying(right);
        return page;
    }

    private void buildLibrary(LinearLayout left) {
        LinearLayout bar = new LinearLayout(this);
        String[] names = {"Canciones", "Carpetas", "Favoritos", "Cola"};
        for (int i = 0; i < 4; i++) {
            final int t = i;
            tabs[i] = chip(names[i], v -> {
                tab = t;
                openFolder = null;
                rebuild();
            });
            LinearLayout.LayoutParams lp = weight(1f, px(44));
            lp.setMargins(px(2), 0, px(2), 0);
            bar.addView(tabs[i], lp);
        }
        left.addView(bar);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, px(6), 0, px(4));
        backFolder = chip("‹ Carpetas", v -> {
            openFolder = null;
            rebuild();
        });
        actions.addView(backFolder, gap(ViewGroup.LayoutParams.WRAP_CONTENT, px(40)));
        listHeader = text(14, false, 0xB3FFFFFF);
        listHeader.setSingleLine(true);
        listHeader.setEllipsize(TextUtils.TruncateAt.START);
        listHeader.setPadding(px(8), 0, px(8), 0);
        actions.addView(listHeader, weight(1f, ViewGroup.LayoutParams.WRAP_CONTENT));
        actions.addView(chip("▶ Reproducir todo", v -> playVisible(false)),
                gap(ViewGroup.LayoutParams.WRAP_CONTENT, px(40)));
        actions.addView(chip("Mezclar", v -> playVisible(true)),
                gap(ViewGroup.LayoutParams.WRAP_CONTENT, px(40)));
        left.addView(actions);

        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(0x22FFFFFF));
        list.setDividerHeight(1);
        list.setFastScrollEnabled(true);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> open(rows.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            Row r = rows.get(pos);
            if (r.song == null) return false;
            player.playNext(r.song);
            android.widget.Toast.makeText(this, "Sonará a continuación: " + r.song.title,
                    android.widget.Toast.LENGTH_SHORT).show();
            return true;
        });
        frame.addView(list);
        empty = text(17, false, 0xCCFFFFFF);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(px(24), 0, px(24), 0);
        frame.addView(empty);
        left.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private void buildNowPlaying(LinearLayout right) {
        disc = new DiscView(this);
        right.addView(disc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        title = text(22, true, Color.WHITE);
        artist = text(15, false, 0xB3FFFFFF);
        for (TextView t : new TextView[]{title, artist}) {
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(Gravity.CENTER);
            right.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout time = new LinearLayout(this);
        time.setGravity(Gravity.CENTER_VERTICAL);
        elapsed = text(13, false, 0xCCFFFFFF);
        total = text(13, false, 0xCCFFFFFF);
        seek = new SeekBar(this);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(UiPalette.accent));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                if (fromUser) elapsed.setText(fmt(value));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                seeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                player.seekTo(s.getProgress());
            }
        });
        time.addView(elapsed);
        time.addView(seek, weight(1f, px(36)));
        time.addView(total);
        right.addView(time, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout main = new LinearLayout(this);
        main.setGravity(Gravity.CENTER);
        shuffleBtn = chip("Aleatorio", v -> player.toggleShuffle());
        main.addView(shuffleBtn, gap(ViewGroup.LayoutParams.WRAP_CONTENT, px(44)));
        main.addView(round(R.drawable.ic_prev, 56, v -> player.previous()), gap(px(56), px(56)));
        playBtn = round(R.drawable.ic_play, 72, v -> player.toggle());
        main.addView(playBtn, gap(px(72), px(72)));
        main.addView(round(R.drawable.ic_next, 56, v -> player.next()), gap(px(56), px(56)));
        repeatBtn = chip("Repetir", v -> player.cycleRepeat());
        main.addView(repeatBtn, gap(ViewGroup.LayoutParams.WRAP_CONTENT, px(44)));
        right.addView(main);

        LinearLayout extra = new LinearLayout(this);
        extra.setPadding(0, px(6), 0, 0);
        favBtn = chip("♡", v -> player.toggleFavorite(player.current()));
        speedBtn = chip("1x", v -> player.cycleSpeed());
        sleepBtn = chip("Dormir", v -> player.cycleSleep());
        Button[] more = {favBtn, chip("-10 s", v -> player.seekTo(player.position() - 10000)),
                chip("+10 s", v -> player.seekTo(player.position() + 10000)),
                chip("Ecualizador", v -> showEqualizer()), speedBtn, sleepBtn};
        float[] w = {0.8f, 0.9f, 0.9f, 1.6f, 0.9f, 1.2f};
        for (int i = 0; i < more.length; i++) {
            more[i].setPadding(px(2), 0, px(2), 0);
            LinearLayout.LayoutParams lp = weight(w[i], px(42));
            lp.setMargins(px(2), 0, px(2), 0);
            extra.addView(more[i], lp);
        }
        right.addView(extra, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private ImageButton round(int icon, int sizeDp, View.OnClickListener l) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setColorFilter(Color.WHITE);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = px(sizeDp * 0.26f);
        b.setPadding(pad, pad, pad, pad);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(sizeDp > 60 ? (UiPalette.accent & 0x00FFFFFF) | 0xCC000000 : 0x22FFFFFF);
        g.setStroke(px(2), UiPalette.accent);
        b.setBackground(g);
        b.setOnClickListener(l);
        return b;
    }

    /** Fondo: degradado oscuro y, si hay caratula, la propia imagen muy difuminada detras. */
    private void backdrop(Bitmap art) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0B1022, 0xFF05060B, 0xFF160A24});
        if (art == null) {
            root.setBackground(base);
            return;
        }
        BitmapDrawable blur = new BitmapDrawable(getResources(), Bitmap.createScaledBitmap(art, 24, 15, true));
        blur.setFilterBitmap(true);
        GradientDrawable shade = new GradientDrawable();
        shade.setColor(0xC8050810);
        root.setBackground(new LayerDrawable(new Drawable[]{blur, shade}));
    }

    // ---------- Lista ----------

    private List<LocalPlayer.Song> filtered() {
        List<LocalPlayer.Song> out = new ArrayList<>();
        List<LocalPlayer.Song> base = tab == TAB_QUEUE ? player.queue() : player.library();
        for (LocalPlayer.Song s : base) {
            if (tab != TAB_QUEUE && source == SRC_LOCAL && s.usb) continue;
            if (tab != TAB_QUEUE && source == SRC_USB && !s.usb) continue;
            if (tab == TAB_FAVORITES && !player.isFavorite(s)) continue;
            if (!query.isEmpty() && !(s.title + " " + s.artist).toLowerCase(Locale.ROOT).contains(query)) continue;
            out.add(s);
        }
        return out;
    }

    private void rebuild() {
        for (int i = 0; i < 3; i++) light(sourceChips[i], i == source);
        for (int i = 0; i < 4; i++) light(tabs[i], i == tab);
        rows.clear();
        List<LocalPlayer.Song> songs = filtered();
        boolean folders = tab == TAB_FOLDERS && openFolder == null;
        if (folders) {
            Map<String, List<LocalPlayer.Song>> map = new LinkedHashMap<>();
            for (LocalPlayer.Song s : songs) {
                List<LocalPlayer.Song> l = map.get(s.folder);
                if (l == null) map.put(s.folder, l = new ArrayList<>());
                l.add(s);
            }
            for (Map.Entry<String, List<LocalPlayer.Song>> e : map.entrySet()) {
                Row r = new Row();
                r.folder = e.getKey();
                r.songs = e.getValue();
                rows.add(r);
            }
        } else {
            for (LocalPlayer.Song s : songs) {
                if (tab == TAB_FOLDERS && !s.folder.equals(openFolder)) continue;
                Row r = new Row();
                r.song = s;
                r.position = rows.size();
                rows.add(r);
            }
        }
        backFolder.setVisibility(tab == TAB_FOLDERS && openFolder != null ? View.VISIBLE : View.GONE);
        listHeader.setText(tab == TAB_FOLDERS && openFolder != null ? openFolder
                : rows.size() + (folders ? (rows.size() == 1 ? " carpeta" : " carpetas")
                : (rows.size() == 1 ? " canción" : " canciones")));
        String why = player.isScanning() ? "Buscando música…"
                : tab == TAB_FAVORITES ? "Aún no hay favoritos.\nToca ♡ mientras suena una canción."
                : tab == TAB_QUEUE ? "La cola está vacía."
                : source == SRC_USB ? "No se encontró música en USB.\nConecta la memoria y toca Actualizar."
                : "No se encontró música.\nCopia canciones al equipo o conecta una USB y toca Actualizar.";
        empty.setText(why);
        empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    private List<LocalPlayer.Song> visibleSongs() {
        List<LocalPlayer.Song> out = new ArrayList<>();
        for (Row r : rows) {
            if (r.song != null) out.add(r.song);
            else out.addAll(r.songs);
        }
        return out;
    }

    private void playVisible(boolean mix) {
        List<LocalPlayer.Song> songs = visibleSongs();
        if (songs.isEmpty()) return;
        if (mix != player.shuffle()) player.toggleShuffle();
        player.play(songs, mix ? (int) (Math.random() * songs.size()) : 0);
    }

    private void open(Row r) {
        if (r.song == null) {
            openFolder = r.folder;
            rebuild();
        } else if (tab == TAB_QUEUE && query.isEmpty()) {
            player.playAt(r.position);
        } else {
            List<LocalPlayer.Song> songs = visibleSongs();
            player.play(songs, songs.indexOf(r.song));
        }
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int i) {
            return rows.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View reuse, ViewGroup parent) {
            LinearLayout v = (LinearLayout) reuse;
            if (v == null) {
                v = new LinearLayout(PlayerActivity.this);
                v.setGravity(Gravity.CENTER_VERTICAL);
                v.setPadding(px(10), px(8), px(10), px(8));
                v.setMinimumHeight(px(62));
                LinearLayout col = new LinearLayout(PlayerActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                for (int k = 0; k < 2; k++) {
                    TextView t = text(k == 0 ? 17 : 13, k == 0, k == 0 ? Color.WHITE : 0x99FFFFFF);
                    t.setSingleLine(true);
                    t.setEllipsize(k == 0 ? TextUtils.TruncateAt.END : TextUtils.TruncateAt.START);
                    col.addView(t);
                }
                v.addView(col, weight(1f, ViewGroup.LayoutParams.WRAP_CONTENT));
                Button action = chip("", null);
                action.setFocusable(false); // la fila sigue siendo tocable
                v.addView(action, new LinearLayout.LayoutParams(px(48), px(44)));
            }
            LinearLayout col = (LinearLayout) v.getChildAt(0);
            TextView name = (TextView) col.getChildAt(0);
            TextView sub = (TextView) col.getChildAt(1);
            Button action = (Button) v.getChildAt(1);
            final Row r = rows.get(i);
            boolean now = false;
            if (r.song == null) {
                name.setText(new File(r.folder).getName() + "  (" + r.songs.size() + ")");
                sub.setText(r.folder);
                action.setText("▶");
                action.setOnClickListener(x -> player.play(r.songs, 0));
            } else {
                now = player.current() != null && player.current().path.equals(r.song.path);
                name.setText((now ? "♪ " : "") + r.song.title);
                sub.setText(r.song.artist.isEmpty() ? new File(r.song.folder).getName() : r.song.artist);
                action.setText(player.isFavorite(r.song) ? "♥" : "♡");
                action.setOnClickListener(x -> player.toggleFavorite(r.song));
            }
            name.setTextColor(now ? UiPalette.accent : Color.WHITE);
            v.setBackgroundColor(now ? 0x22FFFFFF : Color.TRANSPARENT);
            return v;
        }
    };

    // ---------- Estado de reproduccion ----------

    @Override
    public void onPlayerChanged() {
        LocalPlayer.Song s = player.current();
        title.setText(s == null ? "Elige una canción" : s.title);
        artist.setText(s == null ? "" : s.artist.isEmpty() ? new File(s.folder).getName() : s.artist);
        playBtn.setImageResource(player.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
        disc.setArt(player.art());
        disc.setPlaying(player.isPlaying(), player.audioSessionId());
        if (player.art() != backdropArt) {
            backdropArt = player.art();
            backdrop(backdropArt);
        }
        light(shuffleBtn, player.shuffle());
        repeatBtn.setText(player.repeat() == LocalPlayer.REPEAT_ONE ? "Repetir 1" : "Repetir");
        light(repeatBtn, player.repeat() != LocalPlayer.REPEAT_OFF);
        favBtn.setText(player.isFavorite(s) ? "♥" : "♡");
        light(favBtn, player.isFavorite(s));
        float sp = player.speed();
        speedBtn.setText((sp == Math.round(sp) ? String.valueOf(Math.round(sp)) : String.valueOf(sp)) + "x");
        light(speedBtn, sp != 1f);
        int sleep = player.sleepMinutes();
        sleepBtn.setText(sleep == 0 ? "Dormir" : sleep + " min");
        light(sleepBtn, sleep > 0);
        updateTime();
        if (shownLibrary != player.library() || shownScanning != player.isScanning()
                || tab == TAB_QUEUE || tab == TAB_FAVORITES) {
            shownLibrary = player.library();
            shownScanning = player.isScanning();
            rebuild();
        } else if (s != shownSong) {
            adapter.notifyDataSetChanged();
        } else {
            list.invalidateViews();
        }
        shownSong = s;
    }

    private void updateTime() {
        if (seeking) return;
        int duration = player.duration();
        int pos = player.position();
        seek.setMax(Math.max(1, duration));
        seek.setProgress(pos);
        elapsed.setText(fmt(pos));
        total.setText(duration > 0 ? fmt(duration) : "--:--");
    }

    private static String fmt(int ms) {
        int s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ---------- Ecualizador ----------

    private void showEqualizer() {
        final Equalizer eq = player.equalizer();
        final SakuraDialog sd = new SakuraDialog(this, "Ecualizador", 0.70f);
        if (eq == null) {
            sd.label("Este equipo no permite ecualizar desde la app. Usa el ecualizador del radio.");
            sd.show();
            return;
        }
        final List<Button> presets = new ArrayList<>();
        final List<SeekBar> bars = new ArrayList<>();
        final short min = eq.getBandLevelRange()[0];
        final short max = eq.getBandLevelRange()[1];
        LinearLayout row = null;
        for (short i = 0; i < eq.getNumberOfPresets(); i++) {
            if (i % 5 == 0) row = sd.row();
            final short preset = i;
            Button b = sd.button(eq.getPresetName(i), UiPalette.accent, null);
            b.setTextSize(14);
            b.setOnClickListener(v -> {
                player.setEqPreset(preset);
                for (int k = 0; k < presets.size(); k++) sd.select(presets.get(k), k == preset, UiPalette.accent);
                for (short band = 0; band < bars.size(); band++) bars.get(band).setProgress(eq.getBandLevel(band) - min);
            });
            sd.select(b, i == player.eqPreset(), UiPalette.accent);
            presets.add(b);
            sd.add(row, b);
        }
        for (short band = 0; band < eq.getNumberOfBands(); band++) {
            final short idx = band;
            LinearLayout line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            int hz = eq.getCenterFreq(band) / 1000;
            TextView label = sd.text(hz >= 1000 ? (hz / 1000f) + " kHz" : hz + " Hz", 15, true);
            line.addView(label, new LinearLayout.LayoutParams(px(90), ViewGroup.LayoutParams.WRAP_CONTENT));
            SeekBar bar = new SeekBar(this);
            bar.setMax(max - min);
            bar.setProgress(eq.getBandLevel(band) - min);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar s, int value, boolean fromUser) {
                    if (fromUser) player.setEqBand(idx, (short) (value + min));
                }

                @Override public void onStartTrackingTouch(SeekBar s) { }
                @Override public void onStopTrackingTouch(SeekBar s) { }
            });
            bars.add(bar);
            line.addView(bar, weight(1f, px(40)));
            sd.content.addView(line);
        }
        final Button[] bass = new Button[1];
        bass[0] = sd.fullButton("Refuerzo de bajos", UiPalette.accent, v -> {
            player.toggleBass();
            sd.select(bass[0], player.bassOn(), UiPalette.accent);
        });
        sd.select(bass[0], player.bassOn(), UiPalette.accent);
        sd.show();
    }
}
