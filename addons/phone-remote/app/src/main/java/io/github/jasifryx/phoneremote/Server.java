package io.github.jasifryx.phoneremote;

import android.util.Log;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A small HTTP server on the home network. Every address starts with the secret; anything else, and any caller
 * outside the private address ranges, gets the same plain 404 / 403. The page posts to api/... next to itself.
 */
final class Server {
    private final RemoteService svc;
    private final Actions actions;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private volatile boolean stopped;
    private volatile ServerSocket socket;
    private byte[] page, icon;

    Server(RemoteService svc) {
        this.svc = svc;
        this.actions = new Actions(svc);
    }

    void start() {
        Thread t = new Thread(this::loop, "phone-remote-http");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        stopped = true;
        try {
            if (socket != null) socket.close();
        } catch (IOException ignored) {
        }
        pool.shutdownNow();
        actions.close();
    }

    private void loop() {
        while (!stopped) {
            try (ServerSocket ss = new ServerSocket()) {
                ss.setReuseAddress(true);
                ss.bind(new InetSocketAddress(Prefs.PORT));
                socket = ss;
                while (!stopped) {
                    Socket s = ss.accept();
                    pool.execute(() -> handle(s));
                }
            } catch (Exception e) {
                if (stopped) return;
                Log.w(Prefs.TAG, "server: " + e.getMessage());
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(5000);
            OutputStream out = sock.getOutputStream();
            InetAddress from = sock.getInetAddress();
            if (!(from.isSiteLocalAddress() || from.isLoopbackAddress() || from.isLinkLocalAddress())) {
                send(out, 403, "text/plain", bytes("Forbidden"));
                return;
            }
            InputStream in = new BufferedInputStream(sock.getInputStream());
            String request = line(in);
            if (request == null) return;
            String[] parts = request.split(" ");
            if (parts.length < 2) return;
            String method = parts[0], target = parts[1];
            int length = 0;
            for (int i = 0; i < 64; i++) {
                String h = line(in);
                if (h == null || h.isEmpty()) break;
                if (h.toLowerCase().startsWith("content-length:")) {
                    try {
                        length = Integer.parseInt(h.substring(15).trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            for (int i = 0; i < Math.min(length, 4096); i++) if (in.read() < 0) break;

            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) {
                path = target.substring(0, q);
                query = target.substring(q + 1);
            }
            String secret = Prefs.secret(svc);
            String[] seg = path.split("/", 3); // "", secret, rest
            if (seg.length < 2 || !same(seg[1], secret)) {
                send(out, 404, "text/plain", bytes("Not found"));
                return;
            }
            if (seg.length == 2) {
                redirect(out, "/" + secret + "/");
                return;
            }
            String rest = seg[2];
            switch (rest) {
                case "":
                    send(out, 200, "text/html; charset=utf-8", page());
                    return;
                case "icon.png":
                    send(out, 200, "image/png", icon());
                    return;
                case "manifest.json":
                    send(out, 200, "application/manifest+json", bytes("{\"name\":\"TV Remote\",\"short_name\":"
                            + "\"Remote\",\"start_url\":\".\",\"display\":\"standalone\",\"background_color\":"
                            + "\"#0b1020\",\"theme_color\":\"#0b1020\",\"icons\":[{\"src\":\"icon.png\","
                            + "\"sizes\":\"192x192\",\"type\":\"image/png\"}]}"));
                    return;
                default:
                    break;
            }
            if (!rest.startsWith("api/")) {
                send(out, 404, "text/plain", bytes("Not found"));
                return;
            }
            String name = rest.substring(4);
            if (!name.equals("apps") && !method.equals("POST")) {
                send(out, 405, "text/plain", bytes("POST only"));
                return;
            }
            send(out, 200, "application/json", bytes(actions.run(name, params(query))));
        } catch (Exception e) {
            Log.w(Prefs.TAG, "request: " + e.getMessage());
        }
    }

    private synchronized byte[] page() throws IOException {
        if (page == null) {
            try (InputStream in = svc.getAssets().open("remote.html")) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
                page = b.toByteArray();
            }
        }
        return page;
    }

    private synchronized byte[] icon() {
        if (icon == null) icon = Icon.png(192);
        return icon;
    }

    private static Map<String, String> params(String query) {
        Map<String, String> m = new HashMap<>();
        for (String kv : query.split("&")) {
            int e = kv.indexOf('=');
            if (e <= 0) continue;
            try {
                m.put(URLDecoder.decode(kv.substring(0, e), "UTF-8"), URLDecoder.decode(kv.substring(e + 1), "UTF-8"));
            } catch (Exception ignored) {
            }
        }
        return m;
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(bytes(a), bytes(b));
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') return sb.toString();
            if (c != '\r') sb.append((char) c);
            if (sb.length() > 8192) return null;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static void redirect(OutputStream out, String to) throws IOException {
        out.write(bytes("HTTP/1.1 302 Found\r\nLocation: " + to + "\r\nContent-Length: 0\r\n"
                + "Referrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"));
        out.flush();
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws IOException {
        String reason = code == 200 ? "OK" : code == 403 ? "Forbidden" : code == 405 ? "Method Not Allowed" : "Not Found";
        out.write(bytes("HTTP/1.1 " + code + " " + reason + "\r\nContent-Type: " + type + "\r\nContent-Length: "
                + body.length + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n"
                + "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nConnection: close\r\n\r\n"));
        out.write(body);
        out.flush();
    }
}
