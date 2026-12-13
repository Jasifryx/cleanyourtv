package io.github.jasifryx.sketchbook;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.PowerManager;

/**
 * Checks for a new drawing about once a minute while the screen is on, and every 15 minutes while it is off.
 * Each run schedules the next one (a one-off job), so nothing runs in between. The answer is usually a 304.
 */
public final class PollJob extends JobService {
    private static final int ID = 7701;
    private static final long AWAKE_MS = 60_000L, ASLEEP_MS = 15 * 60_000L;

    @Override
    public boolean onStartJob(JobParameters params) {
        Context app = getApplicationContext();
        new Thread(() -> {
            Sync.run(app);
            schedule(app);
            jobFinished(params, false);
        }, "sketchbook-poll").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }

    /** Schedules a check if none is pending (after a reboot, an update, or the job being dropped). */
    static void ensure(Context ctx) {
        if (!Sync.configured(ctx)) return;
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        if (js != null && js.getPendingJob(ID) == null) schedule(ctx);
    }

    static void schedule(Context ctx) {
        if (!Sync.configured(ctx)) return;
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        if (js == null) return;
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        long wait = pm != null && pm.isInteractive() ? AWAKE_MS : ASLEEP_MS;
        js.schedule(new JobInfo.Builder(ID, new ComponentName(ctx, PollJob.class))
                .setMinimumLatency(wait)
                .setOverrideDeadline(wait + 30_000L)
                .setPersisted(true)
                .build());
    }
}
