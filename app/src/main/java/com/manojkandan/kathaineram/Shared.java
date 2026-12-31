package com.manojkandan.kathaineram;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Lets the one app a parent picks in the share screen read the one file being shared. Read only. */
public class Shared extends ContentProvider {
    static File file(Context c, String name) {
        File d = new File(c.getCacheDir(), "share");
        d.mkdirs();
        return name != null && name.matches("[a-z-]{1,30}\\.(kathai|jpg)") ? new File(d, name) : null;
    }

    static Uri uri(Context c, String name) { return Uri.parse("content://" + c.getPackageName() + ".shared/" + name); }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return String.valueOf(u.getLastPathSegment()).endsWith(".jpg") ? "image/jpeg" : "application/octet-stream"; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        File f = file(getContext(), u.getLastPathSegment());
        if (f == null || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        File f = file(getContext(), u.getLastPathSegment());
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        if (f != null) c.addRow(new Object[]{f.getName(), f.length()});
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
