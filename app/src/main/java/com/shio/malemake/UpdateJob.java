package com.shio.malemake;

import android.app.job.*;
import android.content.*;
import java.util.concurrent.TimeUnit;

public final class UpdateJob extends JobService {
    private static final int JOB=706;
    private volatile Thread worker;

    static void schedule(Context ctx) {
        JobScheduler jobs=ctx.getSystemService(JobScheduler.class);
        if (!Updates.auto(ctx)) {
            jobs.cancel(JOB);
            ctx.getSystemService(android.app.NotificationManager.class).cancel(Updates.ID);
        } else if (jobs.getPendingJob(JOB)==null) {
            jobs.schedule(new JobInfo.Builder(JOB,new ComponentName(ctx,UpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(TimeUnit.HOURS.toMillis(12)).setPersisted(true).build());
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!Updates.auto(this)) return false;
        worker=new Thread(() -> {
            try {
                Release r=Updates.check(this,false);
                if (!Thread.currentThread().isInterrupted()) Updates.notifyAvailable(this,r);
            } catch (Exception ignored) { /* Try again next interval or on app launch. */ }
            finally {
                if (worker==Thread.currentThread()) jobFinished(params,false);
            }
        },"check-release");
        worker.start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        Thread t=worker;
        worker=null;
        if (t!=null) t.interrupt();
        return false;
    }
}
