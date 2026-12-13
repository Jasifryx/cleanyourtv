package io.github.jasifryx.nightmode;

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
 * Sends a command to the saved display address. When the display does not answer there, it may have been given a
 * new address by the router: at most every 10 minutes the /24 network is searched for the control port, and a
 * display found at a new address is saved and asked again.
 */
final class Display {
    private static final String LAST_SCAN = "last_scan";

    private Display() {}

    static String send(Context c, String command) {
        SharedPreferences p = Prefs.of(c);
        String host = Prefs.host(p);
        String reply = Lg.send(host, command);
        if (reply != null || host.lastIndexOf('.') < 0) return reply;
        long now = System.currentTimeMillis();
        if (now - p.getLong(LAST_SCAN, 0) < 10 * 60_000L) return null;
        p.edit().putLong(LAST_SCAN, now).apply();
        String found = scan(host.substring(0, host.lastIndexOf('.') + 1), host);
        if (found == null) return null;
        p.edit().putString(Prefs.HOST, found).apply();
        return Lg.send(found, command);
    }

    private static String scan(String prefix, String skip) {
        ExecutorService pool = Executors.newFixedThreadPool(32);
        List<Future<String>> all = new ArrayList<>();
        for (int i = 1; i < 255; i++) {
            final String ip = prefix + i;
            if (ip.equals(skip)) continue;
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
                if (r != null && hit == null && Lg.ok(Lg.send(r, "kf 01 ff"))) hit = r;
            } catch (Exception ignored) {
            }
        }
        pool.shutdownNow();
        return hit;
    }
}
