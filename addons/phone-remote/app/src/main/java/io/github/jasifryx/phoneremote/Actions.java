package io.github.jasifryx.phoneremote;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.KeyEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** What the page's buttons do. Each returns {"ok":..,"msg":..} as JSON (apps returns the list). */
final class Actions {
    private static final String HOME_APP = "com.gathin.tvhome";
    private static final String NIGHT_APP = "io.github.jasifryx.nightmode";
    // AccessibilityService.GLOBAL_ACTION_DPAD_* (API 33).
    private static final int DPAD_UP = 16, DPAD_DOWN = 17, DPAD_LEFT = 18, DPAD_RIGHT = 19, DPAD_CENTER = 20;

    private final RemoteService svc;
    private final HandlerThread replies = new HandlerThread("phone-remote-replies");

    Actions(RemoteService svc) {
        this.svc = svc;
        replies.start();
    }

    void close() {
        replies.quitSafely();
    }

    String run(String name, Map<String, String> a) {
        try {
            switch (name) {
                case "apps": return apps();
                case "launch": return launch(a.get("pkg"));
                case "key": return key(a.get("k"));
                case "night": return night("1".equals(a.get("on")));
                case "input": return input(a.get("hdmi"));
                case "vol": return volume(a.get("d"));
                default: return result(false, "Unknown action");
            }
        } catch (Exception e) {
            return result(false, "Error: " + e.getMessage());
        }
    }

    private List<ResolveInfo> launchable() {
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        return svc.getPackageManager().queryIntentActivities(i, 0);
    }

    private String apps() throws Exception {
        PackageManager pm = svc.getPackageManager();
        List<String> pinned = Arrays.asList(
                Prefs.of(svc).getString(Prefs.PINNED, Prefs.DEFAULT_PINNED).split(","));
        List<JSONObject> list = new ArrayList<>();
        for (ResolveInfo r : launchable()) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(svc.getPackageName())) continue;
            JSONObject o = new JSONObject();
            o.put("pkg", pkg);
            o.put("label", String.valueOf(r.loadLabel(pm)));
            o.put("pin", pinned.indexOf(pkg));
            list.add(o);
        }
        list.sort((x, y) -> {
            int px = x.optInt("pin"), py = y.optInt("pin");
            if (px >= 0 || py >= 0) return px < 0 ? 1 : py < 0 ? -1 : Integer.compare(px, py);
            return x.optString("label").compareToIgnoreCase(y.optString("label"));
        });
        return new JSONArray(list).toString();
    }

    private String launch(String pkg) {
        if (pkg == null) return result(false, "No app");
        boolean known = false;
        for (ResolveInfo r : launchable()) known |= r.activityInfo.packageName.equals(pkg);
        if (!known && !pkg.equals(HOME_APP)) return result(false, "Not an app on this TV");
        PackageManager pm = svc.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) return result(false, "Cannot open it");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        svc.startActivity(i);
        return result(true, "Opened");
    }

    private String key(String k) {
        if (k == null) return result(false, "No key");
        switch (k) {
            case "up": return global(DPAD_UP);
            case "down": return global(DPAD_DOWN);
            case "left": return global(DPAD_LEFT);
            case "right": return global(DPAD_RIGHT);
            case "ok": return global(DPAD_CENTER);
            case "back": return global(AccessibilityService.GLOBAL_ACTION_BACK);
            case "home":
                // The Home key goes to this launcher, not the system's own home: open it the same way.
                String r = launch(HOME_APP);
                return r.contains("true") ? r : global(AccessibilityService.GLOBAL_ACTION_HOME);
            case "playpause":
                AudioManager am = svc.getSystemService(AudioManager.class);
                long t = SystemClock.uptimeMillis();
                am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
                return result(true, "");
            default: return result(false, "Unknown key");
        }
    }

    private String global(int action) {
        return result(svc.performGlobalAction(action), "");
    }

    /** Asks the Night Mode add-on to switch now; it answers 1 (sent), 2 (display did not answer). */
    private String night(boolean on) throws InterruptedException {
        Intent i = new Intent(NIGHT_APP + ".NOW").setPackage(NIGHT_APP).putExtra("night", on);
        CountDownLatch done = new CountDownLatch(1);
        int[] code = {0};
        svc.sendOrderedBroadcast(i, null, new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent x) {
                code[0] = getResultCode();
                done.countDown();
            }
        }, new Handler(replies.getLooper()), 0, null, null);
        if (!done.await(20, TimeUnit.SECONDS)) return result(false, "Night Mode did not answer");
        if (code[0] == 1) return result(true, on ? "Night settings on" : "Day settings on");
        if (code[0] == 2) return result(false, "The display did not answer (is it on?)");
        return result(false, "Night Mode needs updating");
    }

    private String input(String hdmi) {
        String data = "1".equals(hdmi) ? "a0" : "2".equals(hdmi) ? "a1" : null;
        if (data == null) return result(false, "Unknown input");
        String reply = Display.send(svc, "xb " + Display.id(svc) + " " + data);
        return Lg.ok(reply) ? result(true, "HDMI " + hdmi) : result(false, "The display did not answer (is it on?)");
    }

    private String volume(String d) {
        String id = Display.id(svc);
        if ("mute".equals(d)) {
            String now = Lg.data(Display.send(svc, "ke " + id + " ff")); // 00 = muted, 01 = sound on
            if (now == null) return result(false, "The display did not answer (is it on?)");
            boolean muted = now.endsWith("0");
            return Lg.ok(Display.send(svc, "ke " + id + (muted ? " 01" : " 00")))
                    ? result(true, muted ? "Sound on" : "Muted") : result(false, "No answer");
        }
        int step = "up".equals(d) ? 2 : "down".equals(d) ? -2 : 0;
        if (step == 0) return result(false, "Unknown");
        String now = Lg.data(Display.send(svc, "kf " + id + " ff"));
        if (now == null) return result(false, "The display did not answer (is it on?)");
        int v = Math.max(0, Math.min(100, Integer.parseInt(now, 16) + step));
        return Lg.ok(Display.send(svc, "kf " + id + " " + Lg.hex(v)))
                ? result(true, "Volume " + v) : result(false, "No answer");
    }

    private static String result(boolean ok, String msg) {
        try {
            return new JSONObject().put("ok", ok).put("msg", msg).toString();
        } catch (Exception e) {
            return "{\"ok\":false}";
        }
    }
}
