package com.gresoft.carlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Agente remoto de produccion:
 * - Sincroniza configuracion, licencia y packs de vehiculos (.zip) desde Google Apps Script.
 * - Descarga e instala actualizaciones del launcher (.apk) desde GitHub Releases.
 */
final class RemoteManager {

    static final String TAG = "RemoteOTA";
    static final String DEFAULT_ENDPOINT =
            "https://script.google.com/macros/s/AKfycbzKMo5S6xx3bFqt4SheAmo7yauGh_pzmT225jFoCsK-B7qBA56TCKNIXdKaZ_GLjiHgxw/exec";
    private static final long AUTO_SYNC_INTERVAL_MS = 6L * 60L * 60L * 1000L; // 6 horas

    private static volatile boolean syncing;
    private static volatile boolean downloadingOta;

    interface SyncCallback {
        void onComplete(boolean ok, String summary);
    }

    private RemoteManager() { }

    static File baseDir() {
        return new File(Environment.getExternalStorageDirectory(), "CarLauncher");
    }

    static File packDir() {
        return new File(baseDir(), "pack");
    }

    static File otaDir() {
        return new File(baseDir(), "ota");
    }

    static int currentVersionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (Exception e) {
            return 7;
        }
    }

    static String currentVersionName(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "7.0";
        } catch (Exception e) {
            return "7.0";
        }
    }

    /** Carga imagen del pack externo (/sdcard/CarLauncher/pack/) si existe; null si debe usar assets. */
    static Bitmap loadPackBitmap(String fileName, Bitmap.Config cfg) {
        try {
            File f = new File(packDir(), fileName);
            if (!f.isFile()) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = cfg;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean hasExternalPack() {
        File d = packDir();
        if (!d.isDirectory()) return false;
        File[] files = d.listFiles();
        return files != null && files.length > 0;
    }

    static void clearExternalPack(LauncherPrefs prefs) {
        deleteRecursive(packDir());
        prefs.setPackVersion(0);
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) deleteRecursive(c);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    static boolean isOnline(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return false;
        }
    }

    /** Sincronizacion silenciosa cada 6 horas si hay Wi-Fi. */
    static void syncIfDue(WebHomeActivity activity, LauncherPrefs prefs) {
        long now = System.currentTimeMillis();
        if (now - prefs.lastSyncTime() < AUTO_SYNC_INTERVAL_MS) return;
        if (!isOnline(activity)) return;
        syncNow(activity, prefs, false, null);
    }

    /** Sincroniza inmediatamente con Google Sheets y aplica configuracion / pack / aviso OTA. */
    static void syncNow(final WebHomeActivity activity, final LauncherPrefs prefs,
                        final boolean manual, final SyncCallback cb) {
        final Context app = activity.getApplicationContext();
        if (!isOnline(app)) {
            if (cb != null) cb.onComplete(false, "Sin conexión a internet");
            return;
        }
        if (syncing) {
            if (cb != null) cb.onComplete(false, "Sincronización en curso...");
            return;
        }
        syncing = true;

        new Thread(() -> {
            final Handler main = new Handler(Looper.getMainLooper());
            try {
                String id = prefs.deviceId(app);
                int ver = currentVersionCode(app);
                String base = prefs.remoteUrl();
                String sep = base.contains("?") ? "&" : "?";
                String fullUrl = base + sep + "id=" + URLEncoder.encode(id, "UTF-8") + "&v=" + ver
                        + "&vn=" + URLEncoder.encode(currentVersionName(app), "UTF-8");

                String body = httpGetString(fullUrl, 15000);
                JSONObject root = new JSONObject(body);
                if (root.has("error")) {
                    throw new Exception("Servidor: " + root.getString("error"));
                }

                prefs.setLastSyncTime(System.currentTimeMillis());

                String estado = root.optString("estado", "ACTIVO").toUpperCase(Locale.ROOT);
                String cliente = root.optString("cliente", "");
                prefs.setLicenseStatus(estado);
                if (!cliente.isEmpty()) prefs.setClientName(cliente);

                boolean uiChanged = false;
                JSONObject cfg = root.optJSONObject("config");
                if (cfg != null) {
                    double tank = cfg.optDouble("tanque_litros", -1);
                    if (tank > 5 && tank <= 200) {
                        prefs.setTankCapacity((float) tank);
                        uiChanged = true;
                    }
                    int placa = cfg.optInt("placa_digito", -1);
                    if (placa >= 0 && placa <= 9) {
                        prefs.setPicoDigit(placa);
                    }
                    if (!cfg.isNull("scv_activo")) {
                        prefs.setScvEnabled(cfg.optBoolean("scv_activo", true));
                        SpeedVolume.get(app).onSettingChanged();
                    }
                    String c1 = cfg.optString("conductor_1", "").trim();
                    String c2 = cfg.optString("conductor_2", "").trim();
                    if (!c1.isEmpty()) prefs.setDriverName(0, c1);
                    if (!c2.isEmpty()) prefs.setDriverName(1, c2);

                    String msg = cfg.optString("mensaje", "").trim();
                    String prevMsg = prefs.remoteMessage();
                    prefs.setRemoteMessage(msg);
                    if (!msg.isEmpty() && (!msg.equals(prevMsg) || manual)) {
                        final String toastMsg = msg;
                        main.post(() -> Toast.makeText(app, toastMsg, Toast.LENGTH_LONG).show());
                    }
                }

                // Pack externo (.zip) asignado en la hoja
                boolean packUpdated = false;
                JSONObject pack = root.optJSONObject("pack");
                if (pack != null) {
                    String packUrl = pack.optString("url", "").trim();
                    int packVer = pack.optInt("version", 0);
                    if (!packUrl.isEmpty() && packVer > prefs.packVersion()) {
                        File zipTmp = new File(otaDir(), "pack_dl.zip");
                        if (downloadBinary(packUrl, zipTmp, 45000) && extractZipToPack(zipTmp)) {
                            //noinspection ResultOfMethodCallIgnored
                            zipTmp.delete();
                            prefs.setPackVersion(packVer);
                            packUpdated = true;
                            uiChanged = true;
                        }
                    }
                }

                // Verificar nueva version OTA
                String otaNote = "";
                JSONObject ota = root.optJSONObject("ota");
                if (ota != null) {
                    int otaCode = ota.optInt("version_code", 0);
                    String otaName = ota.optString("version_name", "");
                    String apkUrl = ota.optString("apk_url", "").trim();
                    String notas = ota.optString("notas", "").trim();
                    prefs.setOtaInfo(otaCode, otaName, apkUrl, notas);
                    if (otaCode > ver && !apkUrl.isEmpty()) {
                        otaNote = " · Nueva v" + otaName + " disponible";
                        if (!manual) {
                            final String aviso = "Actualización v" + otaName + " disponible en Ajustes";
                            main.post(() -> Toast.makeText(app, aviso, Toast.LENGTH_LONG).show());
                        }
                    }
                }

                final boolean refreshTheme = uiChanged;
                final String summary = "Sincronizado (" + estado + ")"
                        + (packUpdated ? " · Pack v" + prefs.packVersion() + " aplicado" : "")
                        + otaNote;
                Log.i(TAG, summary);

                main.post(() -> {
                    if (refreshTheme && !activity.isFinishing()) {
                        activity.reloadPackAndTheme();
                    }
                    activity.refreshBanner();
                    if (cb != null) cb.onComplete(true, summary);
                });
            } catch (Exception e) {
                Log.w(TAG, "Error sincronizando con la nube", e);
                final String err = "Error de red: " + e.getMessage();
                main.post(() -> {
                    if (cb != null) cb.onComplete(false, err);
                });
            } finally {
                syncing = false;
            }
        }).start();
    }

    /** Descarga el APK de la nube y abre el instalador nativo de Android. */
    static void downloadAndInstallOta(final WebHomeActivity activity, final LauncherPrefs prefs,
                                      final SyncCallback cb) {
        final String apkUrl = prefs.otaApkUrl();
        final String verName = prefs.otaAvailableName();
        if (apkUrl.isEmpty()) {
            if (cb != null) cb.onComplete(false, "No hay URL de actualización configurada");
            return;
        }
        if (downloadingOta) {
            if (cb != null) cb.onComplete(false, "Descarga ya en progreso...");
            return;
        }
        downloadingOta = true;
        final Handler main = new Handler(Looper.getMainLooper());

        new Thread(() -> {
            try {
                File dir = otaDir();
                if (!dir.isDirectory() && !dir.mkdirs()) {
                    throw new Exception("No se pudo crear carpeta OTA");
                }
                File apkFile = new File(dir, "update.apk");
                if (!downloadBinary(apkUrl, apkFile, 90000) || apkFile.length() < 100000) {
                    throw new Exception("Descarga incompleta del APK");
                }
                Log.i(TAG, "APK OTA descargado (" + apkFile.length() + " bytes): " + apkFile.getAbsolutePath());

                main.post(() -> {
                    try {
                        Uri contentUri = ApkFileProvider.uriForOtaFile(apkFile.getName());
                        Intent install = new Intent(Intent.ACTION_VIEW);
                        install.setDataAndType(contentUri, "application/vnd.android.package-archive");
                        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        activity.startActivity(install);
                        if (cb != null) cb.onComplete(true, "Instalador abierto para v" + verName);
                    } catch (Exception ex) {
                        Log.e(TAG, "No se pudo abrir el instalador", ex);
                        if (cb != null) cb.onComplete(false, "Error al abrir instalador: " + ex.getMessage());
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "Fallo descarga OTA", e);
                final String msg = "Fallo OTA: " + e.getMessage();
                main.post(() -> {
                    if (cb != null) cb.onComplete(false, msg);
                });
            } finally {
                downloadingOta = false;
            }
        }).start();
    }

    /** Busca archivos .zip de packs en Descargas, memoria interna y pendrives USB. */
    static List<File> findAvailableZipPacks() {
        List<File> found = new ArrayList<>();
        List<File> roots = new ArrayList<>();
        File ext = Environment.getExternalStorageDirectory();
        roots.add(new File(ext, "Download"));
        roots.add(new File(ext, "CarLauncher"));
        roots.add(ext);

        File storage = new File("/storage");
        File[] mounts = storage.listFiles();
        if (mounts != null) {
            for (File m : mounts) {
                String n = m.getName();
                if ("emulated".equals(n) || "self".equals(n)) continue;
                roots.add(m);
                roots.add(new File(m, "CarLauncher"));
            }
        }

        for (File dir : roots) {
            if (dir == null || !dir.isDirectory()) continue;
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    boolean dup = false;
                    for (File existing : found) {
                        if (existing.getAbsolutePath().equals(f.getAbsolutePath())) {
                            dup = true;
                            break;
                        }
                    }
                    if (!dup) found.add(f);
                }
            }
        }
        return found;
    }

    /** Descomprime un archivo .zip local en /sdcard/CarLauncher/pack/ y aplica car.json si existe. */
    static boolean importLocalZip(File zipFile, LauncherPrefs prefs) {
        if (!extractZipToPack(zipFile)) return false;
        applyPackJsonIfPresent(prefs);
        if (prefs.packVersion() <= 0) prefs.setPackVersion(1);
        return true;
    }

    private static boolean extractZipToPack(File zipFile) {
        File dest = packDir();
        deleteRecursive(dest);
        if (!dest.mkdirs()) return false;

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile)))) {
            String canonicalDest = dest.getCanonicalPath() + File.separator;
            ZipEntry entry;
            byte[] buf = new byte[8192];
            int count = 0;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                // Aplanar subcarpetas si el ZIP traia una carpeta raiz (ej. corsa_pack/fondo_dia.jpg)
                String entryName = new File(entry.getName()).getName();
                if (entryName.isEmpty() || entryName.startsWith(".")) continue;

                File outFile = new File(dest, entryName);
                if (!outFile.getCanonicalPath().startsWith(canonicalDest)) continue;

                try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(outFile))) {
                    int n;
                    while ((n = zis.read(buf)) > 0) bos.write(buf, 0, n);
                }
                count++;
            }
            return count > 0;
        } catch (Exception e) {
            Log.w(TAG, "Error descomprimiendo pack ZIP", e);
            return false;
        }
    }

    private static void applyPackJsonIfPresent(LauncherPrefs prefs) {
        File cfgFile = new File(packDir(), "car.json");
        if (!cfgFile.isFile()) return;
        try (FileInputStream fis = new FileInputStream(cfgFile)) {
            byte[] raw = new byte[(int) cfgFile.length()];
            int read = fis.read(raw);
            if (read <= 0) return;
            JSONObject obj = new JSONObject(new String(raw, 0, read, StandardCharsets.UTF_8));
            double tank = obj.optDouble("tanque_litros", -1);
            if (tank > 5 && tank <= 200) prefs.setTankCapacity((float) tank);
            String c1 = obj.optString("conductor_1", "").trim();
            String c2 = obj.optString("conductor_2", "").trim();
            if (!c1.isEmpty()) prefs.setDriverName(0, c1);
            if (!c2.isEmpty()) prefs.setDriverName(1, c2);
        } catch (Exception e) {
            Log.w(TAG, "car.json invalido", e);
        }
    }

    // ---------- Utilidades HTTP con soporte de redirecciones 301/302/307/308 ----------

    private static HttpURLConnection openFollowingRedirects(String urlStr, int timeoutMs) throws Exception {
        String current = urlStr;
        for (int hops = 0; hops < 6; hops++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 7.1.2) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36");
            conn.setRequestProperty("Accept", "application/json, text/plain, */*");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new Exception("Redireccion vacia");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code >= 200 && code < 300) return conn;
            conn.disconnect();
            throw new Exception("HTTP " + code);
        }
        throw new Exception("Demasiadas redirecciones");
    }

    private static String httpGetString(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = openFollowingRedirects(urlStr, timeoutMs);
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    private static boolean downloadBinary(String urlStr, File target, int timeoutMs) {
        try {
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory()) //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            HttpURLConnection conn = openFollowingRedirects(urlStr, timeoutMs);
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(target))) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return true;
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            Log.w(TAG, "Error descargando archivo: " + urlStr, e);
            return false;
        }
    }
}
