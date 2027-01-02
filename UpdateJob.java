package com.olproducciones.radio;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** Tarea periodica: busca actualizaciones cada 1 a 1,5 horas, aunque la app este cerrada. */
public class UpdateJob extends JobService {
    static final int ID = 4201;

    static void schedule(Context ctx) {
        try {
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js.getPendingJob(ID) != null) return;
            JobInfo.Builder b = new JobInfo.Builder(ID, new ComponentName(ctx, UpdateJob.class))
                .setPeriodic(90L * 60 * 1000, 30L * 60 * 1000)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true);
            js.schedule(b.build());
        } catch (Exception e) { }
    }

    @Override public boolean onStartJob(final JobParameters p) {
        final Context ctx = getApplicationContext();
        new Thread(() -> { try { Updater.background(ctx); } finally { jobFinished(p, false); } }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return false; }
}
