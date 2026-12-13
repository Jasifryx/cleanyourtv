package io.github.jasifryx.sketchbook;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Read-only, for the launcher and the Weather add-on's Home line:
 * <ul>
 *   <li>{@code /art}: the latest drawing as a 960x540 JPEG (the card's live art).</li>
 *   <li>{@code /latest}: one row, id, ts, note, from, new_until (0 once it has been opened on the TV).</li>
 * </ul>
 * Each read also starts a check when the last one is stale, so Home coming back brings a new drawing in.
 * It is exported without a permission, like every Home provider: any app on this TV can see the latest drawing.
 */
public final class ArtProvider extends ContentProvider {
    private static final String[] COLUMNS = {"id", "ts", "note", "from", "new_until"};

    @Override public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"art".equals(uri.getLastPathSegment()) || !"r".equals(mode)) throw new FileNotFoundException(uri.toString());
        Context ctx = getContext();
        PollJob.ensure(ctx);
        Sync.maybe(ctx);
        File f = Sync.artFile(ctx);
        if (!f.exists()) throw new FileNotFoundException("no drawing yet");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        Context ctx = getContext();
        PollJob.ensure(ctx);
        Sync.maybe(ctx);
        MatrixCursor c = new MatrixCursor(COLUMNS);
        SharedPreferences st = Sync.state(ctx);
        String id = st.getString("id", "");
        if ("latest".equals(uri.getLastPathSegment()) && !id.isEmpty()) {
            c.addRow(new Object[] {id, st.getLong("ts", 0), st.getString("note", ""),
                    Sync.cfg(ctx).getString("from", ""), st.getLong("new_until", 0)});
        }
        c.setNotificationUri(ctx.getContentResolver(), Sync.LATEST);
        return c;
    }

    @Override public String getType(Uri uri) { return "art".equals(uri.getLastPathSegment()) ? "image/jpeg" : null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
