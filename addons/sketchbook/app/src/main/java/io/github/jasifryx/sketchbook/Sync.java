package io.github.jasifryx.sketchbook;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Talks to the drawing server with the TV's read-only key, set once over ADB (SketchActivity): asks for the latest
 * drawing (an ETag makes an unchanged answer a 304), downloads a new one, and keeps a 960x540 copy as the card's
 * art. The server URL and key live only in this app's private prefs, never in the repo.
 */
final class Sync {
    static final String AUTHORITY = "io.github.jasifryx.sketchbook.art";
    static final Uri ART = Uri.parse("content://" + AUTHORITY + "/art");
    static final Uri LATEST = Uri.parse("content://" + AUTHORITY + "/latest");
    /** The Weather add-on holds the launcher's game_day line; it adds the "new drawing" row from LATEST. */
    static final Uri HOME_LINE = Uri.parse("content://io.github.sumyabazar1.weather.home/turns");
    static final long NEW_FOR_MS = 24 * 60 * 60_000L;
    private static final long STALE_MS = 45_000L;
    private static final int MAX_BYTES = 12 * 1024 * 1024;
    private static volatile boolean running;

    private Sync() {}

    static SharedPreferences cfg(Context c) { return c.getSharedPreferences("cfg", Context.MODE_PRIVATE); }
    static SharedPreferences state(Context c) { return c.getSharedPreferences("state", Context.MODE_PRIVATE); }
    static boolean configured(Context c) { return !cfg(c).getString("url", "").isEmpty() && !cfg(c).getString("key", "").isEmpty(); }
    static File latestFile(Context c) { return new File(c.getFilesDir(), "latest.img"); }
    static File artFile(Context c) { return new File(c.getFilesDir(), "art.jpg"); }

    /** A check in the background unless one ran in the last STALE_MS. */
    static void maybe(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (running || !configured(app)) return;
        if (System.currentTimeMillis() - state(app).getLong("checked", 0) < STALE_MS) return;
        new Thread(() -> run(app), "sketchbook-sync").start();
    }

    /** One check, on the caller's thread. True when a new drawing arrived. */
    static synchronized boolean run(Context ctx) {
        if (!configured(ctx)) return false;
        running = true;
        try {
            SharedPreferences st = state(ctx);
            String known = st.getString("id", "");
            HttpURLConnection c = open(ctx, "/api/latest");
            if (!known.isEmpty() && latestFile(ctx).exists()) c.setRequestProperty("If-None-Match", "\"" + known + "\"");
            int code = c.getResponseCode();
            st.edit().putLong("checked", System.currentTimeMillis()).apply();
            if (code == 304 || code == 204) { c.disconnect(); return false; }
            if (code != 200) { c.disconnect(); return false; }
            JSONObject latest = new JSONObject(new String(read(c.getInputStream(), 64 * 1024), StandardCharsets.UTF_8));
            c.disconnect();
            String id = latest.getString("id");
            if (id.equals(known) && latestFile(ctx).exists()) return false;
            byte[] img = image(ctx, id);
            if (img == null) return false;
            Bitmap art = makeArt(img);
            if (art == null) return false;
            writeAtomic(latestFile(ctx), img);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            art.compress(Bitmap.CompressFormat.JPEG, 90, out);
            art.recycle();
            writeAtomic(artFile(ctx), out.toByteArray());
            // A drawing sent before this TV was set up is shown, but not announced as new.
            long ts = latest.optLong("ts", System.currentTimeMillis());
            boolean fresh = ts > cfg(ctx).getLong("setup_at", 0);
            st.edit()
                    .putString("id", id)
                    .putLong("ts", ts)
                    .putString("note", latest.optString("note", ""))
                    .putLong("new_until", fresh ? System.currentTimeMillis() + NEW_FOR_MS : 0)
                    .apply();
            notifyAll(ctx);
            return true;
        } catch (Exception offline) {
            android.util.Log.w("Sketchbook", "check failed: " + offline);
            return false;
        } finally {
            running = false;
        }
    }

    /** The list of drawings, newest first, or null when the server can't be reached. */
    static JSONArray list(Context ctx) {
        try {
            HttpURLConnection c = open(ctx, "/api/drawings");
            if (c.getResponseCode() != 200) { c.disconnect(); return null; }
            JSONArray a = new JSONArray(new String(read(c.getInputStream(), 512 * 1024), StandardCharsets.UTF_8));
            c.disconnect();
            return a;
        } catch (Exception e) {
            return null;
        }
    }

    /** A drawing's bytes, from the cache folder or the server. */
    static byte[] image(Context ctx, String id) {
        if (!id.matches("[0-9a-z]{8,12}-[0-9a-f]{12}")) return null;
        File cached = new File(ctx.getCacheDir(), id + ".img");
        try {
            if (cached.exists()) {
                try (InputStream in = new java.io.FileInputStream(cached)) { return read(in, MAX_BYTES); }
            }
            HttpURLConnection c = open(ctx, "/api/drawings/" + id);
            if (c.getResponseCode() != 200) { c.disconnect(); return null; }
            byte[] b = read(c.getInputStream(), MAX_BYTES);
            c.disconnect();
            writeAtomic(cached, b);
            trimCache(ctx);
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    static void markSeen(Context ctx) {
        if (state(ctx).getLong("new_until", 0) == 0) return;
        state(ctx).edit().putLong("new_until", 0).apply();
        notifyAll(ctx);
    }

    static void notifyAll(Context ctx) {
        for (Uri u : new Uri[] {ART, LATEST}) {
            try {
                ctx.getContentResolver().notifyChange(u, null);
            } catch (RuntimeException ignored) {
                // Weather not installed, or not allowed: the next query catches up.
            }
        }
    }

    /** Decodes at most ~1920 wide, then fits it into 960x540 on black. Null for anything that isn't an image. */
    static Bitmap makeArt(byte[] img) {
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(img, 0, img.length, b);
        if (b.outWidth <= 0 || b.outHeight <= 0 || b.outWidth > 8192 || b.outHeight > 8192) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        int ss = 1;
        while (b.outWidth / (ss * 2) >= 960) ss *= 2;
        o.inSampleSize = ss;
        Bitmap src = BitmapFactory.decodeByteArray(img, 0, img.length, o);
        if (src == null) return null;
        Bitmap out = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        cv.drawColor(Color.BLACK);
        float s = Math.min(960f / src.getWidth(), 540f / src.getHeight());
        int w = Math.round(src.getWidth() * s), h = Math.round(src.getHeight() * s);
        int x = (960 - w) / 2, y = (540 - h) / 2;
        cv.drawBitmap(src, null, new Rect(x, y, x + w, y + h), new Paint(Paint.FILTER_BITMAP_FLAG));
        src.recycle();
        return out;
    }

    private static HttpURLConnection open(Context ctx, String path) throws IOException {
        String base = cfg(ctx).getString("url", "");
        if (!base.startsWith("https://")) throw new IOException("https only");
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(20_000);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setRequestProperty("Authorization", "Bearer " + cfg(ctx).getString("key", ""));
        return c;
    }

    private static byte[] read(InputStream in, int max) throws IOException {
        try (InputStream is = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > max) throw new IOException("too large");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static void writeAtomic(File f, byte[] b) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(b); }
        if (!tmp.renameTo(f)) throw new IOException("rename");
    }

    private static void trimCache(Context ctx) {
        File[] files = ctx.getCacheDir().listFiles((d, n) -> n.endsWith(".img"));
        if (files == null || files.length <= 24) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < files.length - 24; i++) //noinspection ResultOfMethodCallIgnored
            files[i].delete();
    }
}
