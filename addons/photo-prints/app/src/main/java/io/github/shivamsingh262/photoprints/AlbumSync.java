package io.github.shivamsingh262.photoprints;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills the photos folder from a Google Photos shared-album link, at most once a day, when the slideshow or the
 * screensaver starts. Google offers no API for this, so it reads the album's public page for the photo addresses:
 * if Google changes that page the sync finds nothing and the photos already here stay. Album photos are named
 * album-*.jpg; other photos in the folder are left alone. The link is set once over ADB:
 * am start -n io.github.shivamsingh262.photoprints/.SlideshowActivity --es album 'https://photos.app.goo.gl/...'
 */
final class AlbumSync {
    private static final long DAY_MS = 24 * 60 * 60_000L;
    private static final Pattern PHOTO = Pattern.compile("\"(https://lh3\\.googleusercontent\\.com/pw/[A-Za-z0-9_-]+)\"");
    private static final Pattern TAKEN = Pattern.compile(",(1\\d{12}),");
    private static volatile boolean running;

    private AlbumSync() {
    }

    /** Saves a new link and syncs now; with null, syncs only when the last sync is a day old. */
    static void run(Context ctx, String newLink) {
        SharedPreferences p = ctx.getSharedPreferences("album", Context.MODE_PRIVATE);
        if (newLink != null) p.edit().putString("link", newLink.trim()).putLong("at", 0).apply();
        String link = p.getString("link", "");
        if (link.isEmpty() || running || System.currentTimeMillis() - p.getLong("at", 0) < DAY_MS) return;
        running = true;
        Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                if (sync(app, link)) p.edit().putLong("at", System.currentTimeMillis()).apply();
            } catch (Exception offline) {
                // Try again next start.
            } finally {
                running = false;
            }
        }).start();
    }

    private static boolean sync(Context ctx, String link) throws Exception {
        String page = new String(get(link), "UTF-8");
        Map<String, String> photos = new LinkedHashMap<>();   // address -> file name
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);
        Matcher m = PHOTO.matcher(page);
        while (m.find()) {
            String url = m.group(1);
            if (photos.containsKey(url)) continue;
            Matcher t = TAKEN.matcher(page.substring(m.end(), Math.min(page.length(), m.end() + 300)));
            String name = "album-" + Integer.toHexString(url.hashCode())
                    + (t.find() ? "-" + day.format(new Date(Long.parseLong(t.group(1)))) : "") + ".jpg";
            photos.put(url, name);
        }
        if (photos.isEmpty()) return false;
        File dir = Photos.folder(ctx);
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        for (Map.Entry<String, String> e : photos.entrySet()) {
            File f = new File(dir, e.getValue());
            if (f.isFile()) continue;
            File tmp = new File(dir, e.getValue() + ".part");
            try (OutputStream out = new FileOutputStream(tmp)) {
                out.write(get(e.getKey() + "=w1280-h1280"));
            }
            if (!tmp.renameTo(f)) tmp.delete();
        }
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.getName().startsWith("album-") && !photos.containsValue(f.getName())) f.delete();
            }
        }
        return true;
    }

    private static byte[] get(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36");
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }
}
