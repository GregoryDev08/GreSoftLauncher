package com.gresoft.carlauncher;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Cajon de aplicaciones dinamico para conduccion:
 * - Filtros por pestanas deslizables horizontales (Todas, Favoritas, Navegacion, Multimedia, Sistema y carpetas propias).
 * - Selector instantaneo de tamano de iconos (M / G / XG).
 * - Reordenamiento por arrastrar y soltar (pulsacion larga o modo Organizar) + deslizamiento lateral entre pestanas.
 */
final class AppDrawerDialog {

    private static final String TAB_ALL = "Todas";
    private static final String TAB_FAV = "Favoritas";
    private static final String TAB_NAV = "Navegación";
    private static final String TAB_MEDIA = "Multimedia";
    private static final String TAB_SYS = "Sistema";

    private static final int BLUE = 0xFF4CC9F0;
    private static final int GREEN = 0xFF06D6A0;
    private static final int AMBER = 0xFFFFB703;
    private static final int RED = 0xFFEF476F;

    private static final class AppItem {
        final String key;
        final ComponentName component;
        final String label;
        final Drawable icon;
        String category; // "Favoritas", "Navegación", "Multimedia", "Sistema", o carpeta propia

        AppItem(String key, ComponentName component, String label, Drawable icon, String category) {
            this.key = key;
            this.component = component;
            this.label = label;
            this.icon = icon;
            this.category = category;
        }
    }

    private final WebHomeActivity a;
    private final Dialog dialog;
    private final float density;
    private final int touchSlop;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final List<AppItem> allApps = new ArrayList<>();
    private final List<AppItem> visibleApps = new ArrayList<>();
    private final List<String> tabs = new ArrayList<>();
    private String currentTab = TAB_ALL;
    private boolean organizeMode;

    private HorizontalScrollView tabsScroll;
    private LinearLayout tabsRow;
    private TextView organizeBtn;
    private final TextView[] sizeBtns = new TextView[3];
    private TextView hintTv;
    private ScrollView gridScroll;
    private FrameLayout gridHost;

    private int cols = 4;
    private int cellW, cellH, iconPx;
    private float labelSp = 13.5f;

    // Estado de Drag & Drop / Swipe
    private final List<FrameLayout> tileViews = new ArrayList<>();
    private int dragIdx = -1;
    private boolean dragging;
    private float downX, downY, lastX, lastY;
    private float dragOffsetX, dragOffsetY;
    private int activePointerId = -1;
    private Runnable longPressTask;
    private int pressedIdx = -1;

    static void show(WebHomeActivity a) {
        if (a == null || a.isFinishing()) return;
        new AppDrawerDialog(a).dialog.show();
    }

    private AppDrawerDialog(WebHomeActivity activity) {
        this.a = activity;
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        this.density = dm.density;
        this.touchSlop = ViewConfiguration.get(a).getScaledTouchSlop();

        loadApps();
        rebuildTabsList();

        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(a);
        root.setBackground(UiPalette.dialogBackground(px(24), a.getResources().getDisplayMetrics().density));

        ImageView flBottom = new ImageView(a);
        flBottom.setImageResource(R.drawable.sakura_flower);
        flBottom.setVisibility(UiPalette.sakura ? android.view.View.VISIBLE : android.view.View.GONE);
        flBottom.setAlpha(0.28f);
        flBottom.setRotation(-14f);
        FrameLayout.LayoutParams lpFb = new FrameLayout.LayoutParams(px(84), px(84), Gravity.BOTTOM | Gravity.START);
        lpFb.setMargins(px(8), 0, 0, px(8));
        root.addView(flBottom, lpFb);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(18), px(14), px(18), px(14));

        // 1. Barra superior: titulo + tamanos (M / G / XG) + Organizar + Cerrar
        LinearLayout topBar = new LinearLayout(a);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = txt("Aplicaciones", 21, true, Color.WHITE);
        topBar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout sizeGroup = new LinearLayout(a);
        sizeGroup.setOrientation(LinearLayout.HORIZONTAL);
        sizeGroup.setGravity(Gravity.CENTER_VERTICAL);
        sizeGroup.setPadding(px(4), px(3), px(4), px(3));
        sizeGroup.setBackground(SakuraDialog.pill(0x22FFFFFF, 0x38FFFFFF, px(12), px(1)));
        String[] sizeLabels = {"M", "G", "XG"};
        for (int i = 0; i < 3; i++) {
            final int sz = i;
            TextView sb = txt(sizeLabels[i], 13, true, Color.WHITE);
            sb.setGravity(Gravity.CENTER);
            sb.setPadding(px(12), px(6), px(12), px(6));
            sb.setOnClickListener(v -> {
                a.prefs.setAppIconSize(sz);
                paintSizeButtons();
                renderGrid();
            });
            sizeBtns[i] = sb;
            sizeGroup.addView(sb);
        }
        LinearLayout.LayoutParams lpSg = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSg.setMargins(0, 0, px(10), 0);
        topBar.addView(sizeGroup, lpSg);

        organizeBtn = txt("⇄ Organizar", 13.5f, true, Color.WHITE);
        organizeBtn.setPadding(px(14), px(8), px(14), px(8));
        organizeBtn.setOnClickListener(v -> {
            organizeMode = !organizeMode;
            paintOrganizeButton();
            updateHint();
            renderGrid();
        });
        LinearLayout.LayoutParams lpOrg = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpOrg.setMargins(0, 0, px(10), 0);
        topBar.addView(organizeBtn, lpOrg);

        topBar.addView(SakuraDialog.closeButton(a, dialog), new LinearLayout.LayoutParams(px(42), px(42)));
        col.addView(topBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 2. Pestanas horizontales deslizables (sin menus desplegables)
        tabsScroll = new HorizontalScrollView(a);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabsScroll.setPadding(0, px(10), 0, px(6));
        tabsRow = new LinearLayout(a);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setGravity(Gravity.CENTER_VERTICAL);
        tabsScroll.addView(tabsRow);
        col.addView(tabsScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 3. Ayuda contextual corta
        hintTv = txt("", 12, false, 0xFFB8C4E0);
        hintTv.setPadding(px(2), 0, px(2), px(6));
        col.addView(hintTv);

        // 4. Grilla tactil con Drag & Drop y swipe horizontal entre pestanas
        FrameLayout gridWrap = new FrameLayout(a);
        gridWrap.setBackground(SakuraDialog.pill(0x16000000, 0x2CFFFFFF, px(16), px(1)));
        gridWrap.setPadding(px(8), px(8), px(8), px(8));

        gridScroll = new ScrollView(a);
        gridScroll.setVerticalScrollBarEnabled(true);
        gridHost = new FrameLayout(a);
        gridScroll.addView(gridHost, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        gridWrap.addView(gridScroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        col.addView(gridWrap, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(col, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout((int) (dm.widthPixels * 0.92f), (int) (dm.heightPixels * 0.90f));
            w.setDimAmount(0.68f);
        }

        paintSizeButtons();
        paintOrganizeButton();
        updateHint();
        renderTabs();
        setupTouchOnGrid();
        gridHost.post(this::renderGrid);
    }

    // ---------- Carga, orden y categorizacion ----------

    private void loadApps() {
        allApps.clear();
        PackageManager pm = a.getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);

        Map<String, AppItem> byKey = new HashMap<>();
        List<AppItem> fresh = new ArrayList<>();
        String selfPkg = a.getPackageName();

        for (ResolveInfo ri : resolved) {
            String pkg = ri.activityInfo.packageName;
            if (selfPkg.equals(pkg)) continue;
            ComponentName cn = new ComponentName(pkg, ri.activityInfo.name);
            String key = cn.flattenToShortString();
            String label = String.valueOf(ri.loadLabel(pm));
            Drawable icon;
            try {
                icon = ri.loadIcon(pm);
            } catch (Exception e) {
                icon = a.getDrawable(R.drawable.ic_apps);
            }
            String savedCat = mapSavedCategory(a.prefs.appFolder(key));
            String cat = savedCat != null ? savedCat : autoCategory(pkg, label);
            AppItem item = new AppItem(key, cn, label, icon, cat);
            byKey.put(key, item);
            fresh.add(item);
        }

        Collections.sort(fresh, (x, y) -> x.label.compareToIgnoreCase(y.label));
        List<String> savedOrder = a.prefs.appOrder();
        for (String k : savedOrder) {
            AppItem it = byKey.remove(k);
            if (it != null) allApps.add(it);
        }
        for (AppItem it : fresh) {
            if (byKey.containsKey(it.key)) {
                allApps.add(it);
            }
        }
    }

    private String mapSavedCategory(String saved) {
        if (saved == null) return null;
        if ("M".equals(saved)) return TAB_FAV;
        if ("S".equals(saved)) return TAB_SYS;
        if (TAB_FAV.equals(saved) || TAB_NAV.equals(saved) || TAB_MEDIA.equals(saved) || TAB_SYS.equals(saved)) {
            return saved;
        }
        for (String cf : a.prefs.customFolders()) {
            if (cf.equals(saved)) return cf;
        }
        return null;
    }

    private static String autoCategory(String pkg, String label) {
        String s = (pkg + " " + label).toLowerCase(Locale.ROOT);
        if (s.contains("waze") || s.contains("maps") || s.contains("nav") || s.contains("gps")
                || s.contains("car") || s.contains("obd") || s.contains("torque") || s.contains("auto")) {
            return TAB_NAV;
        }
        if (s.contains("music") || s.contains("radio") || s.contains("spotify") || s.contains("youtube")
                || s.contains("video") || s.contains("player") || s.contains("audio") || s.contains("bt")
                || s.contains("bluetooth") || s.contains("fm") || s.contains("sound") || s.contains("aux")) {
            return TAB_MEDIA;
        }
        if (s.contains("setting") || s.contains("file") || s.contains("gestor") || s.contains("apk")
                || s.contains("install") || s.contains("update") || s.contains("clock") || s.contains("cal")
                || s.contains("android") || s.contains("system") || s.contains("wifi")) {
            return TAB_SYS;
        }
        return TAB_FAV;
    }

    private void rebuildTabsList() {
        tabs.clear();
        tabs.add(TAB_ALL);
        tabs.add(TAB_FAV);
        tabs.add(TAB_NAV);
        tabs.add(TAB_MEDIA);
        tabs.add(TAB_SYS);
        tabs.addAll(a.prefs.customFolders());
        if (!tabs.contains(currentTab)) currentTab = TAB_ALL;
    }

    // ---------- UI de controles superiores ----------

    private void paintSizeButtons() {
        int cur = a.prefs.appIconSize();
        for (int i = 0; i < 3; i++) {
            boolean sel = (i == cur);
            sizeBtns[i].setBackground(sel ? SakuraDialog.pill(UiPalette.accent, Color.WHITE, px(9), px(1.5f)) : null);
            sizeBtns[i].setTextColor(sel ? Color.WHITE : 0xFFB8C4E0);
        }
    }

    private void paintOrganizeButton() {
        organizeBtn.setBackground(SakuraDialog.pill(
                organizeMode ? GREEN : 0x24FFFFFF,
                organizeMode ? Color.WHITE : BLUE,
                px(12), px(organizeMode ? 2f : 1.5f)));
        organizeBtn.setTextColor(organizeMode ? 0xFF04261B : Color.WHITE);
    }

    private void updateHint() {
        hintTv.setText(organizeMode
                ? "Modo Organizar activo: arrastra para reordenar · toca una app para moverla de carpeta."
                : "Desliza izq/der para cambiar de carpeta · mantén pulsada una app para moverla de lugar.");
    }

    private void renderTabs() {
        tabsRow.removeAllViews();
        final List<String> custom = a.prefs.customFolders();
        for (final String tab : tabs) {
            boolean sel = tab.equals(currentTab);
            boolean isCustom = custom.contains(tab);
            int accent = isCustom ? AMBER : (TAB_FAV.equals(tab) ? UiPalette.accent : BLUE);
            TextView tv = txt(tab, 14, true, sel ? Color.WHITE : 0xFFD0DAF0);
            tv.setPadding(px(16), px(8), px(16), px(8));
            tv.setBackground(SakuraDialog.pill(
                    sel ? ((accent & 0x00FFFFFF) | 0xCC000000) : 0x1EFFFFFF,
                    sel ? Color.WHITE : accent,
                    px(16), px(sel ? 2f : 1f)));
            tv.setOnClickListener(v -> {
                currentTab = tab;
                renderTabs();
                renderGrid();
            });
            if (isCustom) {
                tv.setOnLongClickListener(v -> {
                    showManageCustomFolderDialog(tab);
                    return true;
                });
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, px(8), 0);
            tabsRow.addView(tv, lp);
        }

        TextView addBtn = txt("+ Carpeta", 13.5f, true, GREEN);
        addBtn.setPadding(px(14), px(8), px(14), px(8));
        addBtn.setBackground(SakuraDialog.pill(0x1E06D6A0, GREEN, px(16), px(1.5f)));
        addBtn.setOnClickListener(v -> showCreateFolderDialog());
        tabsRow.addView(addBtn);
    }

    // ---------- Grilla de apps y Drag & Drop ----------

    private void computeGridMetrics() {
        int sizeMode = a.prefs.appIconSize();
        if (sizeMode == 0) { // M
            cols = 5;
            iconPx = px(46);
            labelSp = 12f;
            cellH = px(94);
        } else if (sizeMode == 2) { // XG
            cols = 3;
            iconPx = px(82);
            labelSp = 15f;
            cellH = px(142);
        } else { // G
            cols = 4;
            iconPx = px(64);
            labelSp = 13.5f;
            cellH = px(116);
        }
        int w = gridScroll.getWidth() - gridScroll.getPaddingLeft() - gridScroll.getPaddingRight();
        if (w <= 0) {
            w = (int) (a.getResources().getDisplayMetrics().widthPixels * 0.84f);
        }
        cellW = Math.max(px(90), w / cols);
    }

    private void renderGrid() {
        visibleApps.clear();
        for (AppItem it : allApps) {
            if (TAB_ALL.equals(currentTab) || currentTab.equals(it.category)) {
                visibleApps.add(it);
            }
        }
        computeGridMetrics();
        gridHost.removeAllViews();
        tileViews.clear();

        if (visibleApps.isEmpty()) {
            TextView empty = txt("No hay aplicaciones en \"" + currentTab + "\".\nActiva \"⇄ Organizar\" y toca cualquier app para moverla aquí.",
                    14.5f, false, 0xFFB8C4E0);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(px(24), px(48), px(24), px(48));
            gridHost.addView(empty, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
            return;
        }

        int totalRows = (visibleApps.size() + cols - 1) / cols;
        gridHost.setMinimumHeight(totalRows * cellH);

        for (int i = 0; i < visibleApps.size(); i++) {
            FrameLayout tile = buildTile(visibleApps.get(i));
            tileViews.add(tile);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(cellW, cellH);
            lp.leftMargin = (i % cols) * cellW;
            lp.topMargin = (i / cols) * cellH;
            gridHost.addView(tile, lp);
        }
    }

    private FrameLayout buildTile(AppItem item) {
        FrameLayout cell = new FrameLayout(a);
        cell.setPadding(px(5), px(5), px(5), px(5));

        LinearLayout inner = new LinearLayout(a);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.CENTER);
        inner.setPadding(px(6), px(8), px(6), px(6));
        inner.setBackground(SakuraDialog.pill(
                organizeMode ? 0x28FFFFFF : 0x1AFFFFFF,
                organizeMode ? BLUE : 0x33FFFFFF,
                px(16), px(organizeMode ? 1.5f : 1f)));

        ImageView iv = new ImageView(a);
        iv.setImageDrawable(item.icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lpIv = new LinearLayout.LayoutParams(iconPx, iconPx);
        lpIv.setMargins(0, 0, 0, px(5));
        inner.addView(iv, lpIv);

        TextView tv = txt(item.label, labelSp, true, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        inner.addView(tv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        cell.addView(inner, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return cell;
    }

    private void setupTouchOnGrid() {
        gridHost.setOnTouchListener((v, ev) -> {
            if (visibleApps.isEmpty() || tileViews.isEmpty()) return false;
            int action = ev.getActionMasked();
            float x = ev.getX();
            float y = ev.getY();

            switch (action) {
                case MotionEvent.ACTION_DOWN: {
                    cancelLongPress();
                    activePointerId = ev.getPointerId(0);
                    downX = lastX = x;
                    downY = lastY = y;
                    dragging = false;
                    dragIdx = -1;
                    pressedIdx = hitIndex(x, y);
                    if (pressedIdx >= 0) {
                        highlightTile(pressedIdx, true);
                        if (!organizeMode) {
                            final int target = pressedIdx;
                            longPressTask = () -> startDrag(target, downX, downY);
                            main.postDelayed(longPressTask, 340);
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    float dx = x - downX;
                    float dy = y - downY;
                    if (!dragging) {
                        if (organizeMode && pressedIdx >= 0
                                && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                            startDrag(pressedIdx, x, y);
                        } else if (!organizeMode && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                            cancelLongPress();
                            if (pressedIdx >= 0) highlightTile(pressedIdx, false);
                            // Permitir scroll vertical normal cuando desliza verticalmente
                            if (Math.abs(dy) > Math.abs(dx)) {
                                gridScroll.requestDisallowInterceptTouchEvent(false);
                                return false;
                            }
                        }
                    }
                    if (dragging && dragIdx >= 0 && dragIdx < tileViews.size()) {
                        updateDrag(x, y);
                        return true;
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    cancelLongPress();
                    if (dragging) {
                        finishDrag();
                        return true;
                    }
                    if (pressedIdx >= 0) highlightTile(pressedIdx, false);
                    float dx = x - downX;
                    float dy = y - downY;
                    if (!organizeMode && Math.abs(dx) > px(56) && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                        switchTabByDelta(dx < 0 ? 1 : -1);
                        pressedIdx = -1;
                        return true;
                    }
                    if (Math.abs(dx) <= touchSlop && Math.abs(dy) <= touchSlop && pressedIdx >= 0 && pressedIdx < visibleApps.size()) {
                        AppItem clicked = visibleApps.get(pressedIdx);
                        if (organizeMode) showAssignFolderDialog(clicked);
                        else launchApp(clicked);
                    }
                    pressedIdx = -1;
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    cancelLongPress();
                    if (dragging) finishDrag();
                    if (pressedIdx >= 0) highlightTile(pressedIdx, false);
                    pressedIdx = -1;
                    return true;
                }
            }
            return false;
        });
    }

    private int hitIndex(float x, float y) {
        if (cellW <= 0 || cellH <= 0) return -1;
        int col = (int) (x / cellW);
        int row = (int) (y / cellH);
        if (col < 0 || col >= cols || row < 0) return -1;
        int idx = row * cols + col;
        return (idx >= 0 && idx < visibleApps.size()) ? idx : -1;
    }

    private void startDrag(int idx, float x, float y) {
        if (idx < 0 || idx >= tileViews.size()) return;
        dragging = true;
        dragIdx = idx;
        gridScroll.requestDisallowInterceptTouchEvent(true);
        FrameLayout tile = tileViews.get(idx);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tile.getLayoutParams();
        dragOffsetX = x - lp.leftMargin;
        dragOffsetY = y - lp.topMargin;
        tile.bringToFront();
        tile.setScaleX(1.10f);
        tile.setScaleY(1.10f);
        tile.setAlpha(0.92f);
        View inner = tile.getChildAt(0);
        if (inner != null) inner.setBackground(SakuraDialog.pill(0xCCFF4D8D, Color.WHITE, px(16), px(2.5f)));
    }

    private void updateDrag(float x, float y) {
        FrameLayout dragged = tileViews.get(dragIdx);
        float targetLeft = x - dragOffsetX;
        float targetTop = y - dragOffsetY;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) dragged.getLayoutParams();
        lp.leftMargin = Math.round(targetLeft);
        lp.topMargin = Math.round(targetTop);
        dragged.setLayoutParams(lp);

        // Auto-scroll cerca de los bordes superior o inferior
        int scrollY = gridScroll.getScrollY();
        int viewH = gridScroll.getHeight();
        float relY = y - scrollY;
        if (relY < px(42) && scrollY > 0) {
            gridScroll.scrollBy(0, -px(14));
        } else if (relY > viewH - px(42)) {
            gridScroll.scrollBy(0, px(14));
        }

        int totalRows = (visibleApps.size() + cols - 1) / cols;
        int col = Math.max(0, Math.min(cols - 1, (int) (x / cellW)));
        int row = Math.max(0, Math.min(totalRows - 1, (int) (y / cellH)));
        int overIdx = Math.max(0, Math.min(visibleApps.size() - 1, row * cols + col));

        if (overIdx != dragIdx) {
            reorderVisibleAndGlobal(dragIdx, overIdx);
            dragIdx = overIdx;
            layoutNonDraggedTiles();
        }
    }

    private void reorderVisibleAndGlobal(int fromVis, int toVis) {
        AppItem moved = visibleApps.remove(fromVis);
        visibleApps.add(toVis, moved);
        FrameLayout movedTile = tileViews.remove(fromVis);
        tileViews.add(toVis, movedTile);

        // Refleja el movimiento en allApps para persistir orden global consistente
        allApps.remove(moved);
        if (toVis == 0) {
            AppItem anchor = visibleApps.size() > 1 ? visibleApps.get(1) : null;
            int gIdx = anchor != null ? allApps.indexOf(anchor) : 0;
            allApps.add(Math.max(0, gIdx), moved);
        } else {
            AppItem prev = visibleApps.get(toVis - 1);
            int gIdx = allApps.indexOf(prev);
            allApps.add(gIdx >= 0 ? gIdx + 1 : allApps.size(), moved);
        }
    }

    private void layoutNonDraggedTiles() {
        for (int i = 0; i < tileViews.size(); i++) {
            if (i == dragIdx) continue;
            FrameLayout tv = tileViews.get(i);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tv.getLayoutParams();
            int wantL = (i % cols) * cellW;
            int wantT = (i / cols) * cellH;
            if (lp.leftMargin != wantL || lp.topMargin != wantT) {
                lp.leftMargin = wantL;
                lp.topMargin = wantT;
                tv.setLayoutParams(lp);
            }
        }
    }

    private void finishDrag() {
        dragging = false;
        gridScroll.requestDisallowInterceptTouchEvent(false);
        if (dragIdx >= 0 && dragIdx < tileViews.size()) {
            FrameLayout tile = tileViews.get(dragIdx);
            tile.setScaleX(1f);
            tile.setScaleY(1f);
            tile.setAlpha(1f);
            highlightTile(dragIdx, false);
            layoutNonDraggedTiles();
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tile.getLayoutParams();
            lp.leftMargin = (dragIdx % cols) * cellW;
            lp.topMargin = (dragIdx / cols) * cellH;
            tile.setLayoutParams(lp);
        }
        dragIdx = -1;
        pressedIdx = -1;
        persistOrder();
    }

    private void persistOrder() {
        List<String> keys = new ArrayList<>(allApps.size());
        for (AppItem it : allApps) keys.add(it.key);
        a.prefs.setAppOrder(keys);
    }

    private void highlightTile(int idx, boolean pressed) {
        if (idx < 0 || idx >= tileViews.size()) return;
        View inner = tileViews.get(idx).getChildAt(0);
        if (inner == null) return;
        if (pressed) {
            inner.setBackground(SakuraDialog.pill((UiPalette.accent & 0x00FFFFFF) | 0x66000000, UiPalette.accent, px(16), px(2f)));
        } else {
            inner.setBackground(SakuraDialog.pill(
                    organizeMode ? 0x28FFFFFF : 0x1AFFFFFF,
                    organizeMode ? BLUE : 0x33FFFFFF,
                    px(16), px(organizeMode ? 1.5f : 1f)));
        }
    }

    private void cancelLongPress() {
        if (longPressTask != null) {
            main.removeCallbacks(longPressTask);
            longPressTask = null;
        }
    }

    private void switchTabByDelta(int delta) {
        int cur = tabs.indexOf(currentTab);
        if (cur < 0) return;
        int next = Math.max(0, Math.min(tabs.size() - 1, cur + delta));
        if (next != cur) {
            currentTab = tabs.get(next);
            renderTabs();
            renderGrid();
        }
    }

    private void launchApp(AppItem item) {
        dialog.dismiss();
        a.launchComponent(item.component);
    }

    // ---------- Dialogos de carpetas ----------

    private void showAssignFolderDialog(final AppItem item) {
        final SakuraDialog sd = new SakuraDialog(a, item.label, 0.56f);
        sd.label("Mover a carpeta (actual: " + item.category + "):");
        List<String> targets = new ArrayList<>();
        targets.add(TAB_FAV);
        targets.add(TAB_NAV);
        targets.add(TAB_MEDIA);
        targets.add(TAB_SYS);
        targets.addAll(a.prefs.customFolders());

        LinearLayout row = null;
        for (int i = 0; i < targets.size(); i++) {
            if (i % 2 == 0) row = sd.row();
            final String cat = targets.get(i);
            Button b = sd.button(cat, cat.equals(item.category) ? GREEN : BLUE, v -> {
                item.category = cat;
                a.prefs.setAppCategory(item.key, cat);
                sd.dismiss();
                renderGrid();
            });
            sd.select(b, cat.equals(item.category), GREEN);
            sd.add(row, b);
        }
        sd.fullButton("Cerrar", RED, v -> sd.dismiss());
        sd.show();
    }

    private void showCreateFolderDialog() {
        final SakuraDialog sd = new SakuraDialog(a, "Nueva carpeta", 0.52f);
        sd.label("Escribe un nombre corto para la carpeta:");
        final EditText input = sd.input("Ej. Viajes", "", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        LinearLayout row = sd.row();
        sd.add(row, sd.button("Cancelar", RED, v -> sd.dismiss()));
        sd.add(row, sd.button("Crear", GREEN, v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                Toast.makeText(a, "Ingresa un nombre válido", Toast.LENGTH_SHORT).show();
                return;
            }
            a.prefs.addCustomFolder(name);
            rebuildTabsList();
            currentTab = name;
            renderTabs();
            renderGrid();
            sd.dismiss();
        }));
        sd.show();
    }

    private void showManageCustomFolderDialog(final String folderName) {
        final SakuraDialog sd = new SakuraDialog(a, "Carpeta: " + folderName, 0.52f);
        sd.label("Renombrar o eliminar esta carpeta personalizada:");
        final EditText input = sd.input("Nombre de la carpeta", folderName, android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        LinearLayout row = sd.row();
        sd.add(row, sd.button("Eliminar", RED, v -> {
            a.prefs.deleteCustomFolder(folderName);
            loadApps();
            rebuildTabsList();
            currentTab = TAB_ALL;
            renderTabs();
            renderGrid();
            sd.dismiss();
        }));
        sd.add(row, sd.button("Guardar nombre", GREEN, v -> {
            String next = input.getText().toString().trim();
            if (!next.isEmpty()) {
                a.prefs.renameCustomFolder(folderName, next);
                loadApps();
                rebuildTabsList();
                currentTab = next;
                renderTabs();
                renderGrid();
            }
            sd.dismiss();
        }));
        sd.show();
    }

    private TextView txt(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }
}
