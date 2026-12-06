package com.flowdrop;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Private, grant-only provider fixture used by the cooperating drag source APK. */
public final class DragTestContentProvider extends ContentProvider {
    public static final String PAYLOAD = "FLOWDROP_CROSS_APP_URI_GRANT_FIXTURE";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return "text/plain";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME});
        cursor.addRow(new Object[]{"drag-grant.txt"});
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) {
            throw new FileNotFoundException("Read-only drag fixture");
        }
        if (getContext() == null) {
            throw new FileNotFoundException("Provider context is unavailable");
        }
        File file = new File(getContext().getCacheDir(), "drag-grant-fixture.txt");
        try (FileOutputStream output = new FileOutputStream(file, false)) {
            output.write(PAYLOAD.getBytes(StandardCharsets.UTF_8));
        } catch (IOException error) {
            FileNotFoundException failure = new FileNotFoundException("Could not create drag fixture");
            failure.initCause(error);
            throw failure;
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
