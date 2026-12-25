package com.zinwa.p26touch;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/** Non-exported. The system installer gets a temporary read grant for one verified APK only. */
public final class UpdateApkProvider extends ContentProvider {
    static final String MIME = "application/vnd.android.package-archive";
    static final String AUTHORITY = "com.zinwa.p26touch.updates";

    @Override public boolean onCreate() { return true; }

    private File resolve(Uri uri) {
        String path = uri.getEncodedPath();
        if (!AUTHORITY.equals(uri.getAuthority()) || path == null || !path.matches("/[0-9a-f]{64}[.]apk")) {
            throw new IllegalArgumentException("Invalid update path");
        }
        return new File(UpdateRelease.directory(getContext()), path.substring(1));
    }

    @Override public String getType(Uri uri) { return MIME; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        File apk = resolve(uri);
        if (projection == null) projection = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(projection, 1);
        if (apk.isFile()) {
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String column : projection) {
                if (OpenableColumns.SIZE.equals(column)) row.add(apk.length());
                else if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add("P26TouchSuite.apk");
                else row.add(null);
            }
        }
        return cursor;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) {
        throw new UnsupportedOperationException();
    }
}
