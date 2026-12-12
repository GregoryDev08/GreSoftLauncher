package com.gresoft.carlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Reproductor flotante sobre otras apps (Waze, Maps...): una burbuja con la caratula que se puede arrastrar;
 * al tocarla se abre un mini reproductor. Solo se ve cuando el launcher no esta en pantalla.
 */
final class FloatingPlayer implements NowPlaying.Listener {

    private static final String PREF = "floating";
    private static final long AUTO_CLOSE_MS = 12000;
    private static FloatingPlayer instance;

    private final Context ctx;
    private final WindowManager windows;
    private final SharedPreferences store;
    private final NowPlaying music;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams params;
    private LinearLayout view, panel;
    private Disc disc;
    private TextView title, artist, sourceTag;
    private ImageButton play;

    // ---------- Activacion ----------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static boolean isActive(Context c) {
        return prefs(c).getBoolean("on", false) && Settings.canDrawOverlays(c);
    }

    /** Activa el flotante; si falta el permiso de "mostrar sobre otras apps", abre la pantalla para darlo. */
    static void enable(Context c) {
        prefs(c).edit().putBoolean("on", true).apply();
        if (Settings.canDrawOverlays(c)) {
            Toast.makeText(c, "Reproductor flotante activado: aparecerá al salir del launcher",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(c, "Activa \"Mostrar sobre otras apps\" para GreSoft Launcher", Toast.LENGTH_LONG).show();
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (RuntimeException e) {
            Toast.makeText(c, "Tu radio no ofrece esa pantalla de permisos", Toast.LENGTH_LONG).show();
        }
    }

    static void disable(Context c) {
        prefs(c).edit().putBoolean("on", false).apply();
        update(c);
    }

    /** Muestra u oculta la burbuja segun la preferencia, el permiso y si el launcher esta a la vista. */
    static void update(Context c) {
        boolean show = isActive(c) && !GreSoftApp.launcherVisible();
        if (show && instance == null) {
            FloatingPlayer f = new FloatingPlayer(c.getApplicationContext());
            if (f.attach()) instance = f;
        } else if (!show && instance != null) {
            instance.detach();
            instance = null;
        }
    }

    // ---------- Ventana ----------

    private FloatingPlayer(Context c) {
        ctx = c;
        windows = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        store = prefs(c);
        music = NowPlaying.get(c);
    }

    private int px(float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    private boolean attach() {
        build();
        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        params = new WindowManager.LayoutParams(-2, -2, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = store.getInt("x", px(12));
        params.y = store.getInt("y", px(110));
        try {
            windows.addView(view, params);
        } catch (RuntimeException e) {
            android.util.Log.w("FloatingPlayer", "no se pudo mostrar", e);
            return false;
        }
        music.addListener(this);
        expand(store.getBoolean("open", true));
        return true;
    }

    private void detach() {
        handler.removeCallbacksAndMessages(null);
        music.removeListener(this);
        try {
            windows.removeView(view);
        } catch (RuntimeException ignored) {
            // ya no estaba en pantalla
        }
    }

    private void build() {
        view = new LinearLayout(ctx);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(px(6), px(6), px(6), px(6));

        disc = new Disc(ctx);
        disc.setOnTouchListener(drag);
        view.addView(disc, new LinearLayout.LayoutParams(px(68), px(68)));

        panel = new LinearLayout(ctx);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setVisibility(View.GONE);
        view.addView(panel);

        LinearLayout info = new LinearLayout(ctx);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(px(10), 0, px(8), 0);
        sourceTag = label(11, true, 0xFF67E8F9);
        title = label(16, true, Color.WHITE);
        artist = label(13, false, 0xCCFFFFFF);
        info.addView(sourceTag);
        info.addView(title);
        info.addView(artist);
        info.setOnClickListener(v -> openApp());
        panel.addView(info, new LinearLayout.LayoutParams(px(190), -2));

        panel.addView(button(R.drawable.ic_prev, 0x66FFFFFF, 14, v -> music.skip(false)), cell(52));
        play = button(R.drawable.ic_play, 0xFFEC4899, 15, v -> music.playPause());
        panel.addView(play, cell(60));
        panel.addView(button(R.drawable.ic_next, 0x66FFFFFF, 14, v -> music.skip(true)), cell(52));
        TextView close = label(20, true, Color.WHITE);
        close.setText("✕");
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> expand(false));
        panel.addView(close, new LinearLayout.LayoutParams(px(44), px(52)));
    }

    private TextView label(float sp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams cell(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(dp), px(dp));
        lp.setMargins(px(3), 0, px(3), 0);
        return lp;
    }

    private ImageButton button(int icon, int color, int padDp, View.OnClickListener l) {
        ImageButton b = new ImageButton(ctx);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setColorFilter(Color.WHITE);
        b.setPadding(px(padDp), px(padDp), px(padDp), px(padDp));
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        b.setBackground(g);
        b.setOnClickListener(v -> {
            keepOpen();
            l.onClick(v);
        });
        return b;
    }

    private void expand(boolean open) {
        panel.setVisibility(open ? View.VISIBLE : View.GONE);
        if (open) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xF22A0B4F, 0xF20B1030});
            g.setCornerRadius(px(44));
            g.setStroke(px(2), 0xAAEC4899);
            view.setBackground(g);
            keepOpen();
        } else {
            view.setBackground(null);
        }
        store.edit().putBoolean("open", open).apply();
        onNowPlayingChanged();
    }

    /** El panel ya no se cierra solo: queda abierto hasta que se toca la X (se recuerda entre arranques). */
    private void keepOpen() {
    }

    private void openApp() {
        Intent i = new Intent(ctx, WebHomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    private final View.OnTouchListener drag = new View.OnTouchListener() {
        private float downX, downY;
        private int startX, startY;
        private boolean moved;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = params.x;
                    startY = params.y;
                    moved = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
                    if (!moved && Math.hypot(dx, dy) < slop) return true;
                    moved = true;
                    params.x = Math.max(0, startX + (int) dx);
                    params.y = Math.max(0, startY + (int) dy);
                    windows.updateViewLayout(view, params);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (moved) store.edit().putInt("x", params.x).putInt("y", params.y).apply();
                    else expand(panel.getVisibility() != View.VISIBLE);
                    return true;
                default:
                    return true;
            }
        }
    };

    @Override
    public void onNowPlayingChanged() {
        NowPlaying.Source s = music.current();
        NowPlaying.Track t = s == null ? null : music.track(s);
        boolean has = t != null && !t.title.isEmpty();
        String src = s == null ? "" : music.label(s);
        sourceTag.setText(s == null ? "SIN REPRODUCCIÓN" : (src.toUpperCase(java.util.Locale.ROOT)
                + (music.isPlaying(s) ? "  ▶" : "  ❚❚")));
        if (has) {
            title.setText(t.title);
            artist.setText(t.artist);
        } else if (s == NowPlaying.Source.OTHER && music.otherIsRadio() && RadioBridge.get(ctx).ready()) {
            title.setText(RadioBridge.get(ctx).describe());
            artist.setText("Radio");
        } else if (s != null) {
            title.setText(src);
            artist.setText("Toca los controles para manejarlo");
        } else {
            title.setText("Nada sonando");
            artist.setText("Toca para abrir el launcher");
        }
        play.setImageResource(s != null && music.isPlaying(s) ? R.drawable.ic_pause : R.drawable.ic_play);
        disc.setArt(has ? t.art : null);
    }

    /** Burbuja redonda: la caratula (o una nota) con borde de color. */
    private static final class Disc extends View {

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private Bitmap art;

        Disc(Context c) {
            super(c);
        }

        void setArt(Bitmap b) {
            art = b;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 2;
            p.setStyle(Paint.Style.FILL);
            if (art != null) {
                BitmapShader shader = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                float scale = r * 2 / Math.min(art.getWidth(), art.getHeight());
                Matrix m = new Matrix();
                m.setScale(scale, scale);
                m.postTranslate(cx - art.getWidth() * scale / 2, cy - art.getHeight() * scale / 2);
                shader.setLocalMatrix(m);
                p.setShader(shader);
                c.drawCircle(cx, cy, r, p);
                p.setShader(null);
            } else {
                p.setColor(0xF27C3AED);
                c.drawCircle(cx, cy, r, p);
                p.setColor(0xFFFFFFFF);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(r);
                c.drawText("♫", cx, cy + r * 0.35f, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.1f);
            p.setColor(0xFFEC4899);
            c.drawCircle(cx, cy, r - r * 0.05f, p);
        }
    }
}
