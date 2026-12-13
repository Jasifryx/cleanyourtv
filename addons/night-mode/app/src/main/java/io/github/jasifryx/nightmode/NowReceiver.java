package io.github.jasifryx.nightmode;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * "Night now" / "Day now" from another add-on with the same signing key (the Phone Remote). The switch is sent at
 * once and the schedule counts the current period as done, so it is not undone until the next night or morning.
 * Result code: 1 sent, 2 the display did not answer.
 */
public class NowReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        boolean night = i.getBooleanExtra("night", true);
        Context app = c.getApplicationContext();
        PendingResult r = goAsync();
        new Thread(() -> {
            try {
                boolean ok = NightService.apply(app, night);
                if (ok) Prefs.of(app).edit().putString(Prefs.APPLIED, NightService.scheduled(app)).apply();
                r.setResultCode(ok ? 1 : 2);
            } finally {
                r.finish();
            }
        }).start();
    }
}
