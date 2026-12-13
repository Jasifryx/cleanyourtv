package io.github.jasifryx.phoneremote;

import android.content.Context;
import android.content.SharedPreferences;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Collections;

final class Prefs {
    static final String TAG = "PhoneRemote";
    static final int PORT = 8780;
    static final String SECRET = "secret";
    static final String HOST = "display_host";
    static final String SET_ID = "set_id";
    static final String PINNED = "pinned"; // comma-separated packages shown first on the page

    static final String DEFAULT_PINNED = "io.gh.reisxd.tizentube.cobalt,com.nuvio.tv,com.spotify.tv.android,"
            + "io.github.jasifryx.retrobatgo";

    private Prefs() {}

    static SharedPreferences of(Context c) {
        return c.getSharedPreferences("phone_remote", Context.MODE_PRIVATE);
    }

    /** The unguessable part of the page's address, made on first use (128 random bits). */
    static synchronized String secret(Context c) {
        SharedPreferences p = of(c);
        String s = p.getString(SECRET, "");
        if (s.isEmpty()) {
            s = newSecret();
            p.edit().putString(SECRET, s).apply();
        }
        return s;
    }

    static String newSecret() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    static String setId(SharedPreferences p) { return p.getString(SET_ID, "01"); }

    /** This TV's IPv4 address on the home network, or null. */
    static String ownAddress() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static String url(Context c) {
        String ip = ownAddress();
        return "http://" + (ip == null ? "<tv address>" : ip) + ":" + PORT + "/" + secret(c) + "/";
    }
}
