package io.github.jasifryx.phoneremote;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** LG signage RS-232C commands as plain text on TCP 9761: "<cmd> <set id> <data>\r", answer "<c> <id> OK<data>x". */
final class Lg {
    static final int PORT = 9761;

    private Lg() {}

    /** Sends one command; returns the display's reply, or null when it is off or does not answer. */
    static String send(String host, String command) {
        if (host == null || host.isEmpty()) return null;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, PORT), 3000);
            s.setSoTimeout(4000);
            OutputStream out = s.getOutputStream();
            out.write((command + "\r").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            InputStream in = s.getInputStream();
            StringBuilder sb = new StringBuilder();
            int c;
            while ((c = in.read()) != -1) {
                sb.append((char) c);
                if (c == 'x' && sb.length() > 1) break; // the reply to dx also starts with x
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    static boolean ok(String reply) {
        return reply != null && reply.contains("OK");
    }

    /** The data after OK in a reply such as "x 01 OK05x", or null. */
    static String data(String reply) {
        if (!ok(reply)) return null;
        String d = reply.substring(reply.indexOf("OK") + 2);
        if (d.endsWith("x")) d = d.substring(0, d.length() - 1);
        return d.trim();
    }

    static String hex(int value) {
        return String.format("%02x", Math.max(0, Math.min(100, value)));
    }
}
