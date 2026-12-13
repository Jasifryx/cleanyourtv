package io.github.jasifryx.nightmode;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the display on the settings for the time of day. Each minute while the Streamer is awake, and a few times
 * right after the screen turns on, it compares the wanted settings (night or day) with the last ones it applied.
 * A change is sent once; if the display is off and does not answer, the next check tries again. So the night
 * settings arrive at the night time (or when the display is next on), and the day settings the first time the
 * display is on in the morning. Anything changed by hand in between is left alone.
 */
public class NightService extends Service {
    private static final String CHANNEL = "night";
    private static final long[] AFTER_SCREEN_ON_MS = {3000, 10000, 20000, 40000, 70000, 120000};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                for (long d : AFTER_SCREEN_ON_MS) main.postDelayed(NightService.this::check, d);
            } else {
                check();
            }
        }
    };

    static void start(Context c) {
        try {
            c.startForegroundService(new Intent(c, NightService.class));
        } catch (RuntimeException e) {
            Log.w(Prefs.TAG, "service not started: " + e.getMessage());
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.channel_name),
                NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_foreground)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_text))
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(changes, f);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        check();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        unregisterReceiver(changes);
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void check() {
        worker.execute(() -> check(this));
    }

    /** Runs on a worker thread. */
    static void check(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (!Prefs.enabled(p)) return;
        Calendar now = Calendar.getInstance();
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        boolean night = Prefs.isNight(minute, Prefs.nightStart(p), Prefs.dayStart(p));
        String want = night ? "night" : "day";
        String applied = p.getString(Prefs.APPLIED, "");
        if (applied.isEmpty()) {
            // First run: take the time of day as the starting point, without touching the display.
            p.edit().putString(Prefs.APPLIED, want).apply();
            return;
        }
        if (want.equals(applied)) return;
        if (apply(c, night)) p.edit().putString(Prefs.APPLIED, want).apply();
    }

    /** "night" or "day": what the schedule wants at this minute. */
    static String scheduled(Context c) {
        SharedPreferences p = Prefs.of(c);
        Calendar now = Calendar.getInstance();
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return Prefs.isNight(minute, Prefs.nightStart(p), Prefs.dayStart(p)) ? "night" : "day";
    }

    /** Sends the picture mode (when one is saved) and the volume. Runs on a worker thread. */
    static boolean apply(Context c, boolean night) {
        SharedPreferences p = Prefs.of(c);
        String host = Prefs.host(p), id = Prefs.setId(p);
        boolean ok = true;
        String picture = Prefs.picture(p, night);
        if (!picture.isEmpty()) ok = Lg.ok(Display.send(c, "dx " + id + " " + picture));
        if (ok) ok = Lg.ok(Display.send(c, "kf " + id + " " + Lg.hex(Prefs.volume(p, night))));
        String when = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date());
        if (ok) {
            p.edit().putString(Prefs.LAST, (night ? "Night" : "Day") + " settings sent at " + when).apply();
        } else {
            Log.i(Prefs.TAG, "display did not answer; will try again");
        }
        return ok;
    }
}
