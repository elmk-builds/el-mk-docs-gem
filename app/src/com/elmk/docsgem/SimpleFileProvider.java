package com.elmk.docsgem;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;

/**
 * A minimal stand-in for androidx FileProvider, so the app needs no support library.
 * Files under the app's own cache/files directories are exposed read-only through
 * content://com.elmk.docsgem.fileprovider/<encoded absolute path>.
 */
public class SimpleFileProvider extends ContentProvider {

    public static final String AUTHORITY = "com.elmk.docsgem.fileprovider";

    public static Uri uriFor(Context c, File f) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath(Uri.encode(f.getAbsolutePath())).build();
    }

    private static File fileOf(Uri uri) {
        String p = uri.getPath();
        if (p == null) return null;
        if (p.startsWith("/")) p = p.substring(1);
        return new File(Uri.decode(p));
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        File f = fileOf(uri);
        if (f == null || !f.isFile()) throw new java.io.FileNotFoundException(String.valueOf(uri));
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        if (n != null && n.toLowerCase().endsWith(".pdf")) return "application/pdf";
        if (n != null && n.toLowerCase().endsWith(".png")) return "image/png";
        return "image/jpeg";
    }

    @Override public Cursor query(Uri uri, String[] projection, String sel, String[] args, String sort) {
        File f = fileOf(uri);
        if (f == null) return null;
        String[] cols = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else row[i] = null;
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
