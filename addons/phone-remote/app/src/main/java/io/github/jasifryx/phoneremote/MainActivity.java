package io.github.jasifryx.phoneremote;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Shows the page's address and whether the server is running. The display's address can be given over adb
 * (am start ... --es host <ip> --es set_id 01) so it never sits in the source; otherwise it is found on first use.
 */
public class MainActivity extends Activity {
    private TextView info;
    private long lastNewLink;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        readExtras(getIntent());
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(48);
        list.setPadding(pad, dp(32), pad, dp(32));
        list.setBackgroundColor(Color.rgb(11, 16, 32));
        TextView title = text(28);
        title.setText(R.string.app_name);
        list.addView(title);
        info = text(20);
        info.setPadding(0, dp(16), 0, dp(24));
        list.addView(info);
        list.addView(row("Accessibility settings (switch Phone Remote on)",
                () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        list.addView(row("New link (press OK twice; the old link stops working)", () -> {
            long now = SystemClock.uptimeMillis();
            if (now - lastNewLink < 5000) {
                Prefs.of(this).edit().putString(Prefs.SECRET, Prefs.newSecret()).apply();
                lastNewLink = 0;
                refresh();
            } else {
                lastNewLink = now;
            }
        }));
        setContentView(list);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        readExtras(i);
        refresh();
    }

    private void readExtras(Intent i) {
        String host = i.getStringExtra("host"), id = i.getStringExtra("set_id");
        if (host != null) Prefs.of(this).edit().putString(Prefs.HOST, host).apply();
        if (id != null) Prefs.of(this).edit().putString(Prefs.SET_ID, id).apply();
    }

    private void refresh() {
        if (info == null) return;
        info.setText((RemoteService.running ? "Running. " : "Not running: switch it on in Accessibility settings. ")
                + "On a phone on the home Wi-Fi, open:\n\n" + Prefs.url(this)
                + "\n\nthen add it to the home screen. Keep the link private: it is the only key.");
    }

    private TextView row(String label, Runnable action) {
        TextView t = text(20);
        t.setText(label);
        t.setFocusable(true);
        t.setBackgroundResource(R.drawable.row_background);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private TextView text(int sp) {
        TextView t = new TextView(this);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
