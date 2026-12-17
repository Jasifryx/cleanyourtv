package io.github.shivamsingh262.photoprints;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * The photos, read-only, for other screensavers signed with the same key (the Weather add-on's Weather Glance):
 * query content://io.github.shivamsingh262.photoprints.photos for the names, open .../NAME for one. Each query
 * also runs the daily album sync, so the album keeps filling while another screensaver is the one in use.
 */
public final class PhotoProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        AlbumSync.run(getContext(), null);
        MatrixCursor c = new MatrixCursor(new String[] {"name"});
        for (File f : Photos.list(getContext())) c.addRow(new Object[] {f.getName()});
        return c;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (!Photos.isImage(name)) throw new FileNotFoundException(name);
        return ParcelFileDescriptor.open(new File(Photos.folder(getContext()), name), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
