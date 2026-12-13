package io.github.sumyabazar1.weather;

import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;

/**
 * The weather as one line on the Clean Your TV Home, through the launcher's game_day slot (docs/modules.md): a row
 * with start_ms 0 is a status line, shown as top_line over word with no countdown. Each query answers from the
 * last reading and, when that is over 30 minutes old, fetches a new one and calls notifyChange. The launcher
 * queries whenever Home comes back, so the line stays fresh without a background service.
 */
public final class HomeLineProvider extends ContentProvider {
    static final String AUTHORITY = "io.github.sumyabazar1.weather.home";
    static final Uri URI = Uri.parse("content://" + AUTHORITY + "/turns");
    private static final long FRESH_MS = 30 * 60_000L, KEEP_MS = 3 * 60 * 60_000L;
    private static final String[] COLUMNS = {"top_line", "word", "start_ms", "end_ms", "colour", "calendar", "turn_seconds"};
    private static volatile boolean fetching;

    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        Context ctx = getContext();
        SharedPreferences line = ctx.getSharedPreferences("home_line", Context.MODE_PRIVATE);
        long at = line.getLong("at", 0), now = System.currentTimeMillis();
        if (now - at > FRESH_MS) refresh(ctx);
        MatrixCursor c = new MatrixCursor(COLUMNS);
        addNowPlaying(ctx, c, now);
        String top = line.getString("top", "");
        if (!top.isEmpty() && now < at + KEEP_MS) {
            c.addRow(new Object[] {top, line.getString("word", ""), 0L, at + KEEP_MS, 0xFF5AB4F0, "weather", 30});
        }
        c.setNotificationUri(ctx.getContentResolver(), URI);
        return c;
    }

    /** The track a player is playing now, first, so the line opens on it; nothing while paused or stopped. */
    private static void addNowPlaying(Context ctx, MatrixCursor c, long now) {
        try {
            MediaSessionManager msm = ctx.getSystemService(MediaSessionManager.class);
            for (MediaController mc : msm.getActiveSessions(new ComponentName(ctx, MediaWatcher.class))) {
                PlaybackState st = mc.getPlaybackState();
                MediaMetadata md = mc.getMetadata();
                if (st == null || st.getState() != PlaybackState.STATE_PLAYING || md == null) continue;
                String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
                String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
                if (title == null || title.isEmpty()) continue;
                String top = artist == null || artist.isEmpty() ? "Now playing" : "Now playing · " + artist;
                c.addRow(new Object[] {top, title, 0L, now + 10 * 60_000L, 0xFF1ED760, "music", 30});
                return;
            }
        } catch (SecurityException listenerOff) {
            // The notification listener is not enabled: weather only.
        }
    }

    /** One fetch at a time, off the caller's thread, for the city chosen in the app. */
    private static void refresh(Context ctx) {
        SharedPreferences place = ctx.getSharedPreferences("place", Context.MODE_PRIVATE);
        String name = place.getString("name", "");
        if (name.isEmpty() || fetching) return;
        fetching = true;
        new Thread(() -> {
            try {
                Forecast.Report r = Forecast.fetch(Double.longBitsToDouble(place.getLong("lat", 0)),
                        Double.longBitsToDouble(place.getLong("lon", 0)), Forecast.MIN_DAYS);
                boolean f = ctx.getSharedPreferences("options", Context.MODE_PRIVATE).getBoolean("fahrenheit",
                        "f".equalsIgnoreCase(ctx.getString(R.string.temperature_unit).trim()));
                ctx.getSharedPreferences("home_line", Context.MODE_PRIVATE).edit()
                        .putString("top", name + " · " + Forecast.degrees(r.tempC, f) + "°")
                        .putString("word", ctx.getString(Forecast.sky(r.code, r.day)))
                        .putLong("at", System.currentTimeMillis())
                        .commit();
                ctx.getContentResolver().notifyChange(URI, null);
            } catch (Exception offline) {
                // Keep the last line until it is KEEP_MS old; the next query tries again.
            } finally {
                fetching = false;
            }
        }).start();
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
