package com.gresoft.carlauncher;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Gestiona los modelos de voz neural Sherpa-ONNX + Piper VITS en almacenamiento interno:
 * - Extrae las 2 voces incluidas en assets/voices/ a getFilesDir()/voices/ en el primer inicio.
 * - Descarga, descomprime (.tar.bz2) y elimina voces adicionales desde GitHub k2-fsa/sherpa-onnx.
 */
final class VoiceManager {

    private static final String TAG = "VoiceManager";
    private static final String TTS_MODELS_BASE =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/";

    static final class VoiceInfo {
        final String id;
        final String title;
        final String subtitle;
        final boolean bundled;
        final int sizeMb;

        VoiceInfo(String id, String title, String subtitle, boolean bundled, int sizeMb) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.bundled = bundled;
            this.sizeMb = sizeMb;
        }
    }

    static final class VoicePaths {
        final String modelPath;
        final String tokensPath;
        final String dataDirPath;

        VoicePaths(String modelPath, String tokensPath, String dataDirPath) {
            this.modelPath = modelPath;
            this.tokensPath = tokensPath;
            this.dataDirPath = dataDirPath;
        }
    }

    interface DownloadListener {
        void onProgress(int percent, String status);
        void onFinished(boolean ok, String message);
    }

    static final VoiceInfo[] CATALOG = {
            new VoiceInfo(LauncherPrefs.DEFAULT_VOICE_ID, "Claude (Femenina · LatAm)",
                    "Recomendada · femenina, español de México", false, 21),
            new VoiceInfo(LauncherPrefs.ALT_VOICE_ID, "Aldo (Masculina · LatAm)",
                    "Masculina, español de México", false, 21),
            new VoiceInfo("vits-piper-es_AR-daniela-high-int8", "Daniela (Femenina · Argentina)",
                    "Español rioplatense alta calidad", false, 35),
            new VoiceInfo("vits-piper-es_ES-davefx-medium-int8", "David (Masculina · España)",
                    "Español peninsular claro", false, 21),
            new VoiceInfo("vits-piper-es_ES-miro-high-int8", "Miró (Femenina · España)",
                    "Español peninsular alta calidad", false, 21),
            new VoiceInfo("vits-piper-es_ES-sharvard-medium-int8", "Sharvard (Bilingüe · España)",
                    "Español neutro multi-hablante", false, 23),
            new VoiceInfo("vits-piper-es_ES-glados-medium-int8", "GLaDOS (Sintética · España)",
                    "Estilo asistente futurista", false, 21),
            new VoiceInfo("vits-piper-es_ES-carlfm-x_low-int8", "Carlos (Ligera · España)",
                    "Descarga rápida y bajo consumo", false, 13)
    };

    private static final Object EXTRACT_LOCK = new Object();

    private VoiceManager() { }

    static File voicesRoot(Context c) {
        return new File(c.getFilesDir(), "voices");
    }

    static File voiceDir(Context c, String voiceId) {
        return new File(voicesRoot(c), voiceId);
    }

    static File sharedEspeakDir(Context c) {
        return new File(voicesRoot(c), "espeak-ng-data");
    }

    static VoiceInfo findCatalogInfo(String id) {
        for (VoiceInfo v : CATALOG) {
            if (v.id.equals(id)) return v;
        }
        return null;
    }

    static boolean isInstalled(Context c, String voiceId) {
        return resolveVoicePaths(c, voiceId) != null;
    }

    static List<VoiceInfo> installedVoices(Context c) {
        ensureBundledVoices(c);
        List<VoiceInfo> out = new ArrayList<>();
        for (VoiceInfo v : CATALOG) {
            if (isInstalled(c, v.id)) out.add(v);
        }
        return out;
    }

    /** Extrae las 2 voces incluidas en assets/voices/ y espeak-ng-data.zip la primera vez. */
    static void ensureBundledVoices(Context c) {
        synchronized (EXTRACT_LOCK) {
            Context app = c.getApplicationContext();
            final java.util.List<String> inApk;
            try {
                String[] names = app.getAssets().list("voices");
                if (names == null || names.length == 0) return; // APK ligero: las voces se descargan
                inApk = java.util.Arrays.asList(names);
            } catch (IOException e) {
                return;
            }
            File root = voicesRoot(app);
            if (!root.isDirectory() && !root.mkdirs()) return;

            // Una extraccion interrumpida deja archivos a medias que cierran la app al leerlos: se marca como
            // completa solo al terminar y, si falta la marca, se vuelve a extraer desde cero.
            File espeak = sharedEspeakDir(app);
            File espeakOk = new File(root, ".espeak_ok");
            if (!new File(espeak, "phontab").isFile() || !espeakOk.isFile()) {
                deleteRecursive(espeak);
                extractAssetZip(app.getAssets(), "voices/espeak-ng-data.zip", root);
                markDone(espeakOk);
            }

            for (VoiceInfo v : CATALOG) {
                if (!inApk.contains(v.id)) continue;
                File vDir = voiceDir(app, v.id);
                File ok = new File(vDir, ".complete");
                if (ok.isFile() && findOnnx(vDir) != null && new File(vDir, "tokens.txt").isFile()) continue;
                deleteRecursive(vDir);
                copyAssetDir(app.getAssets(), "voices/" + v.id, vDir);
                if (findOnnx(vDir) != null) markDone(ok);
            }
        }
    }

    private static void markDone(File f) {
        try {
            if (f.getParentFile() != null) //noinspection ResultOfMethodCallIgnored
                f.getParentFile().mkdirs();
            //noinspection ResultOfMethodCallIgnored
            f.createNewFile();
        } catch (IOException ignored) {
        }
    }

    /** Borra la voz incluida para que se extraiga de nuevo en el proximo uso. */
    static void invalidateBundled(Context c) {
        synchronized (EXTRACT_LOCK) {
            Context app = c.getApplicationContext();
            new File(voicesRoot(app), ".espeak_ok").delete();
            for (VoiceInfo v : CATALOG) {
                if (v.bundled) new File(voiceDir(app, v.id), ".complete").delete();
            }
        }
    }

    static VoicePaths resolveVoicePaths(Context c, String voiceId) {
        File dir = voiceDir(c, voiceId);
        if (!dir.isDirectory()) return null;
        File onnx = findOnnx(dir);
        File tokens = findNamed(dir, "tokens.txt");
        if (onnx == null || tokens == null) return null;

        File ownEspeak = new File(dir, "espeak-ng-data");
        File espeak = (ownEspeak.isDirectory() && new File(ownEspeak, "phontab").isFile())
                ? ownEspeak : sharedEspeakDir(c);
        if (!espeak.isDirectory()) return null;
        return new VoicePaths(onnx.getAbsolutePath(), tokens.getAbsolutePath(), espeak.getAbsolutePath());
    }

    private static File findOnnx(File dir) {
        if (dir == null || !dir.isDirectory()) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".onnx")) return f;
        }
        return null;
    }

    private static File findNamed(File dir, String name) {
        if (dir == null || !dir.isDirectory()) return null;
        File direct = new File(dir, name);
        if (direct.isFile()) return direct;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isDirectory()) {
                File sub = new File(f, name);
                if (sub.isFile()) return sub;
            }
        }
        return null;
    }

    private static void extractAssetZip(AssetManager am, String assetPath, File destDir) {
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(am.open(assetPath)))) {
            String canonical = destDir.getCanonicalPath() + File.separator;
            ZipEntry entry;
            byte[] buf = new byte[16384];
            while ((entry = zis.getNextEntry()) != null) {
                File out = new File(destDir, entry.getName());
                if (!out.getCanonicalPath().startsWith(canonical)) continue;
                if (entry.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null && !parent.isDirectory()) //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(out))) {
                        int n;
                        while ((n = zis.read(buf)) > 0) bos.write(buf, 0, n);
                    }
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Error extrayendo " + assetPath, e);
        }
    }

    private static void copyAssetDir(AssetManager am, String assetDir, File destDir) {
        try {
            String[] items = am.list(assetDir);
            if (items == null || items.length == 0) return;
            if (!destDir.isDirectory()) //noinspection ResultOfMethodCallIgnored
                destDir.mkdirs();
            byte[] buf = new byte[16384];
            for (String item : items) {
                String src = assetDir + "/" + item;
                String[] children = am.list(src);
                if (children != null && children.length > 0) {
                    copyAssetDir(am, src, new File(destDir, item));
                } else {
                    try (InputStream in = new BufferedInputStream(am.open(src));
                         BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(new File(destDir, item)))) {
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Error copiando " + assetDir, e);
        }
    }

    /** Descarga un paquete .tar.bz2 de tts-models y lo descomprime en getFilesDir()/voices/<id>/. */
    static void downloadVoice(final Context c, final VoiceInfo info, final DownloadListener listener) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            File tmpArchive = new File(app.getCacheDir(), info.id + ".tar.bz2");
            File targetDir = voiceDir(app, info.id);
            File stageDir = new File(app.getCacheDir(), "stage_" + info.id);
            try {
                deleteRecursive(stageDir);
                if (!stageDir.mkdirs()) throw new IOException("No se pudo crear carpeta temporal");

                String urlStr = TTS_MODELS_BASE + info.id + ".tar.bz2";
                HttpURLConnection conn = openFollowingRedirects(urlStr, 25000);
                int total = conn.getContentLength();
                long downloaded = 0;
                byte[] buf = new byte[16384];

                if (listener != null) listener.onProgress(0, "Conectando...");
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(tmpArchive))) {
                    int n;
                    int lastPct = -1;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        downloaded += n;
                        if (total > 0 && listener != null) {
                            int pct = (int) Math.min(80, (downloaded * 80L) / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                listener.onProgress(pct, "Descargando " + (downloaded / (1024 * 1024))
                                        + " / " + Math.max(1, total / (1024 * 1024)) + " MB...");
                            }
                        }
                    }
                } finally {
                    conn.disconnect();
                }

                if (listener != null) listener.onProgress(85, "Descomprimiendo modelo de voz...");
                extractTarBz2(tmpArchive, stageDir);

                // Mover archivos a voices/<id>/ aplanando la carpeta raiz del tar.bz2 si existe
                File contentRoot = stageDir;
                File[] children = stageDir.listFiles();
                if (children != null && children.length == 1 && children[0].isDirectory()) {
                    contentRoot = children[0];
                }
                deleteRecursive(targetDir);
                if (!contentRoot.renameTo(targetDir)) {
                    copyDir(contentRoot, targetDir);
                }

                if (resolveVoicePaths(app, info.id) == null) {
                    deleteRecursive(targetDir);
                    throw new IOException("El paquete descargado no contiene un modelo Piper válido");
                }
                if (listener != null) {
                    listener.onProgress(100, "Instalada");
                    listener.onFinished(true, "Voz instalada: " + info.title);
                }
            } catch (Exception e) {
                Log.w(TAG, "Error descargando voz " + info.id, e);
                deleteRecursive(targetDir);
                if (listener != null) {
                    listener.onFinished(false, "Error descargando voz: " + e.getMessage());
                }
            } finally {
                //noinspection ResultOfMethodCallIgnored
                tmpArchive.delete();
                deleteRecursive(stageDir);
            }
        }, "VoiceDL").start();
    }

    static boolean deleteVoice(Context c, String voiceId) {
        VoiceInfo info = findCatalogInfo(voiceId);
        if (info != null && info.bundled) return false;
        deleteRecursive(voiceDir(c, voiceId));
        LauncherPrefs prefs = new LauncherPrefs(c);
        if (voiceId.equals(prefs.selectedVoiceId())) {
            prefs.setSelectedVoiceId(LauncherPrefs.DEFAULT_VOICE_ID);
        }
        return true;
    }

    private static void extractTarBz2(File archive, File destDir) throws IOException {
        String canonical = destDir.getCanonicalPath() + File.separator;
        byte[] buf = new byte[16384];
        try (FileInputStream fis = new FileInputStream(archive);
             BufferedInputStream bis = new BufferedInputStream(fis);
             BZip2CompressorInputStream bzis = new BZip2CompressorInputStream(bis);
             TarArchiveInputStream tais = new TarArchiveInputStream(bzis)) {
            TarArchiveEntry entry;
            while ((entry = tais.getNextTarEntry()) != null) {
                if (entry.isSymbolicLink()) continue;
                File out = new File(destDir, entry.getName());
                if (!out.getCanonicalPath().startsWith(canonical)) continue;
                if (entry.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    out.mkdirs();
                } else {
                    File parent = out.getParentFile();
                    if (parent != null && !parent.isDirectory()) //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                    try (BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(out))) {
                        int n;
                        while ((n = tais.read(buf)) > 0) bos.write(buf, 0, n);
                    }
                }
            }
        }
    }

    private static HttpURLConnection openFollowingRedirects(String urlStr, int timeoutMs) throws IOException {
        String current = urlStr;
        for (int hops = 0; hops < 6; hops++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "GreSoftLauncher/9.3");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new IOException("Redirección vacía");
                current = new URL(new URL(current), loc).toString();
                continue;
            }
            if (code >= 200 && code < 300) return conn;
            conn.disconnect();
            throw new IOException("HTTP " + code);
        }
        throw new IOException("Demasiadas redirecciones");
    }

    private static void copyDir(File src, File dst) throws IOException {
        if (!dst.isDirectory()) //noinspection ResultOfMethodCallIgnored
            dst.mkdirs();
        File[] files = src.listFiles();
        if (files == null) return;
        byte[] buf = new byte[16384];
        for (File f : files) {
            File out = new File(dst, f.getName());
            if (f.isDirectory()) {
                copyDir(f, out);
            } else {
                try (InputStream in = new FileInputStream(f);
                     FileOutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        }
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursive(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
