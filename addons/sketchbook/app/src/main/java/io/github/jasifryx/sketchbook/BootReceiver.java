package io.github.jasifryx.sketchbook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the checks again after a reboot or an update of this app. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        PollJob.schedule(ctx);
    }
}
