package com.gresoft.carlauncher;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** ContentProvider nativo (sin AndroidX) para servir APKs descargados al instalador de Android. */
public final class ApkFileProvider extends ContentProvider {

    static final String AUTHORITY = "com.gresoft.carlauncher.fileprovider";

    static Uri uriForOtaFile(String fileName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath("ota")
                .appendPath(fileName)
                .build();
    }

    private File resolveFile(Uri uri) throws FileNotFoundException {
        if (uri == null || uri.getPath() == null) throw new FileNotFoundException("URI vacia");
        String rel = uri.getPath();
        while (rel.startsWith("/")) rel = rel.substring(1);
        if (rel.contains("..")) throw new FileNotFoundException("Ruta invalida");
        File base = new File(Environment.getExternalStorageDirectory(), "CarLauncher");
        File target = new File(base, rel);
        if (!target.exists() || !target.isFile()) {
            throw new FileNotFoundException("No existe: " + target.getAbsolutePath());
        }
        return target;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolveFile(uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        String p = uri != null ? uri.getPath() : "";
        if (p != null && p.endsWith(".apk")) return "application/vnd.android.package-archive";
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            File f = resolveFile(uri);
            String[] cols = projection != null ? projection
                    : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            MatrixCursor mc = new MatrixCursor(cols, 1);
            Object[] row = new Object[cols.length];
            for (int i = 0; i < cols.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
                else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
                else row[i] = null;
            }
            mc.addRow(row);
            return mc;
        } catch (FileNotFoundException e) {
            return new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, 0);
        }
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
