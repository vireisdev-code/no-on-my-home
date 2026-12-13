package io.nomh.guard;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.util.Log;

/**
 * Job periodico (1 h, exige rede) que baixa a lista e aplica. O JobScheduler persiste jobs
 * entre reboots; o BootReceiver tambem agenda um job imediato no boot.
 *
 *  - JOB_PERIODIC: repete a cada hora -> e isso que faz a lista "se auto atualizar".
 *  - JOB_NOW: execucao unica imediata (boot, botao, broadcast manual).
 */
public class SyncJobService extends JobService {
    static final String TAG = "NomhGuard";
    static final int JOB_PERIODIC = 1001;
    static final int JOB_NOW = 1002;

    private static ComponentName component(Context c) {
        return new ComponentName(c, SyncJobService.class);
    }

    static void schedulePeriodic(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        JobInfo job = new JobInfo.Builder(JOB_PERIODIC, component(c))
                .setPeriodic(60L * 60L * 1000L)                 // 1 hora
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)                             // sobrevive a reboot
                .build();
        int r = js.schedule(job);
        Log.i(TAG, "job periodico agendado: " + (r == JobScheduler.RESULT_SUCCESS ? "ok" : "falhou " + r));
    }

    static void syncNow(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        JobInfo job = new JobInfo.Builder(JOB_NOW, component(c))
                .setOverrideDeadline(0)                         // roda ja
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build();
        js.schedule(job);
        Log.i(TAG, "sync imediato agendado");
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context ctx = getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                Guard.sync(ctx);
                jobFinished(params, false);
            }
        }, "nomh-sync").start();
        return true;   // trabalho em thread propria
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;   // se o sistema interromper, reagende
    }
}
