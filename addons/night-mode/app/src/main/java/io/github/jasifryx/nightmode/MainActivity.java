package io.github.jasifryx.nightmode;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Settings: the times, the night and day volumes, and the picture modes. A picture mode is saved by reading it
 * off the display ("dx ff"): set the display to the mode by hand, then press OK on the row. The display's address
 * comes from an adb extra (am start ... --es host <ip>) so it never sits in the source.
 */
public class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences p;
    private TextView status;
    private TextView[] rows;
    private String displayNow = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Prefs.of(this);
        readExtras(getIntent());
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(48);
        list.setPadding(pad, dp(32), pad, dp(32));
        list.setBackgroundColor(Color.rgb(11, 16, 32));
        TextView title = text(28);
        title.setText(R.string.app_name);
        list.addView(title);
        status = text(16);
        status.setTextColor(Color.rgb(170, 185, 210));
        status.setPadding(0, dp(8), 0, dp(16));
        list.addView(status);
        rows = new TextView[10];
        for (int i = 0; i < rows.length; i++) {
            final int row = i;
            TextView t = text(20);
            t.setFocusable(true);
            t.setBackgroundResource(R.drawable.row_background);
            t.setPadding(dp(16), dp(10), dp(16), dp(10));
            t.setOnClickListener(v -> press(row));
            t.setOnKeyListener((v, code, e) -> {
                if (e.getAction() != KeyEvent.ACTION_DOWN) return false;
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) return step(row, -1);
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) return step(row, 1);
                return false;
            });
            rows[i] = t;
            list.addView(t);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        setContentView(scroll);
        NightService.start(this);
        refresh();
        readDisplay();
        rows[0].requestFocus();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        readExtras(i);
        refresh();
        readDisplay();
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void readExtras(Intent i) {
        if (i == null) return;
        SharedPreferences.Editor e = p.edit();
        if (i.hasExtra("host")) e.putString(Prefs.HOST, i.getStringExtra("host"));
        if (i.hasExtra("set_id")) e.putString(Prefs.SET_ID, i.getStringExtra("set_id"));
        if (i.hasExtra("night_picture")) e.putString(Prefs.NIGHT_PICTURE, i.getStringExtra("night_picture"));
        if (i.hasExtra("day_picture")) e.putString(Prefs.DAY_PICTURE, i.getStringExtra("day_picture"));
        e.apply();
    }

    private void refresh() {
        String host = Prefs.host(p);
        status.setText((host.isEmpty() ? "No display address set." : "Display " + host + displayNow)
                + "\nNow on " + p.getString(Prefs.APPLIED, "-") + " settings. "
                + p.getString(Prefs.LAST, ""));
        rows[0].setText("Night mode: " + (Prefs.enabled(p) ? "On" : "Off"));
        rows[1].setText("Night starts  ◀ " + Prefs.clock(Prefs.nightStart(p)) + " ▶");
        rows[2].setText("Morning settings from  ◀ " + Prefs.clock(Prefs.dayStart(p)) + " ▶  (first time it's on)");
        rows[3].setText("Night picture: " + pictureLabel(true) + "   (OK = save the display's picture now)");
        rows[4].setText("Night volume  ◀ " + Prefs.volume(p, true) + " ▶");
        rows[5].setText("Day picture: " + pictureLabel(false) + "   (OK = save the display's picture now)");
        rows[6].setText("Day volume  ◀ " + Prefs.volume(p, false) + " ▶");
        rows[7].setText("Try night settings now");
        rows[8].setText("Try day settings now");
        rows[9].setText("Read the display again");
    }

    private String pictureLabel(boolean night) {
        String code = Prefs.picture(p, night);
        return code.isEmpty() ? "not saved (left alone)" : "code " + code;
    }

    private void press(int row) {
        switch (row) {
            case 0:
                p.edit().putBoolean(Prefs.ENABLED, !Prefs.enabled(p)).apply();
                refresh();
                break;
            case 3:
            case 5:
                final boolean night = row == 3;
                worker.execute(() -> {
                    String code = Lg.data(Display.send(this, "dx " + Prefs.setId(p) + " ff"));
                    if (code != null) p.edit().putString(night ? Prefs.NIGHT_PICTURE : Prefs.DAY_PICTURE, code).apply();
                    runOnUiThread(() -> { if (code == null) displayNow = " did not answer."; refresh(); });
                });
                break;
            case 7:
            case 8:
                final boolean n = row == 7;
                worker.execute(() -> {
                    boolean ok = NightService.apply(this, n);
                    runOnUiThread(() -> { if (!ok) displayNow = " did not answer."; refresh(); });
                    readDisplayNow();
                });
                break;
            case 9:
                readDisplay();
                break;
            default:
                break;
        }
    }

    private boolean step(int row, int dir) {
        SharedPreferences.Editor e = p.edit();
        switch (row) {
            case 1: e.putInt(Prefs.NIGHT_START, wrap(Prefs.nightStart(p) + dir * 15)); break;
            case 2: e.putInt(Prefs.DAY_START, wrap(Prefs.dayStart(p) + dir * 15)); break;
            case 4: e.putInt(Prefs.NIGHT_VOLUME, clamp(Prefs.volume(p, true) + dir)); break;
            case 6: e.putInt(Prefs.DAY_VOLUME, clamp(Prefs.volume(p, false) + dir)); break;
            default: return false;
        }
        e.apply();
        refresh();
        return true;
    }

    private void readDisplay() {
        worker.execute(this::readDisplayNow);
    }

    private void readDisplayNow() {
        String host = Prefs.host(p), id = Prefs.setId(p);
        String pic = Lg.data(Display.send(this, "dx " + id + " ff"));
        String vol = Lg.data(Display.send(this, "kf " + id + " ff"));
        String now;
        if (pic == null && vol == null) now = " did not answer (off?).";
        else now = ": picture code " + pic + ", volume "
                + (vol == null ? "?" : String.valueOf(Integer.parseInt(vol, 16))) + ".";
        runOnUiThread(() -> { displayNow = now; refresh(); });
    }

    private static int wrap(int m) { return ((m % 1440) + 1440) % 1440; }
    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }

    private TextView text(int sp) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.START);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
