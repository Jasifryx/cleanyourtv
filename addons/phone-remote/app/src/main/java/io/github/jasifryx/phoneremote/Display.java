package io.github.jasifryx.phoneremote;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Sends a command to the display. When it does not answer at the saved address (or none is saved), the /24 network
 * is searched for its control port, at most once a minute, and a display found is saved.
 */
final class Display {
    private static final String LAST_SCAN = "last_scan";

    private Display() {}

    static synchronized String send(Context c, String command) {
        SharedPreferences p = Prefs.of(c);
        String host = p.getString(Prefs.HOST, "");
        String reply = Lg.send(host, command);
        if (reply != null) return reply;
        long now = System.currentTimeMillis();
        if (now - p.getLong(LAST_SCAN, 0) < 60_000L) return null;
        p.edit().putLong(LAST_SCAN, now).apply();
        String base = host.lastIndexOf('.') > 0 ? host : Prefs.ownAddress();
        if (base == null) return null;
        String found = scan(base.substring(0, base.lastIndexOf('.') + 1), Prefs.setId(p));
        if (found == null) return null;
        p.edit().putString(Prefs.HOST, found).apply();
        return Lg.send(found, command);
    }

    static String id(Context c) {
        return Prefs.setId(Prefs.of(c));
    }

    private static String scan(String prefix, String id) {
        ExecutorService pool = Executors.newFixedThreadPool(32);
        List<Future<String>> all = new ArrayList<>();
        for (int i = 1; i < 255; i++) {
            final String ip = prefix + i;
            all.add(pool.submit(() -> {
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(ip, Lg.PORT), 600);
                    return ip;
                } catch (Exception e) {
                    return null;
                }
            }));
        }
        String hit = null;
        for (Future<String> f : all) {
            try {
                String r = f.get(10, TimeUnit.SECONDS);
                if (r != null && hit == null && Lg.ok(Lg.send(r, "kf " + id + " ff"))) hit = r;
            } catch (Exception ignored) {
            }
        }
        pool.shutdownNow();
        return hit;
    }
}
