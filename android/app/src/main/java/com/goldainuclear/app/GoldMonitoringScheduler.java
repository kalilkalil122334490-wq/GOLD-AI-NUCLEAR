package com.goldainuclear.app;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;

/** Schedules OS-managed background checks. PeriodicWorkRequest minimum is 15 minutes. */
final class GoldMonitoringScheduler {
    private static final String PERIODIC = "gold_signal_periodic_monitor";
    private static final String INITIAL = "gold_signal_initial_check";

    static void ensureScheduled(Context context) {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();
        PeriodicWorkRequest periodic = new PeriodicWorkRequest.Builder(
                GoldSignalWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .addTag("gold_ai_nuclear_monitor")
                .build();
        WorkManager manager = WorkManager.getInstance(context.getApplicationContext());
        manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic);

        OneTimeWorkRequest first = new OneTimeWorkRequest.Builder(GoldSignalWorker.class)
                .setConstraints(constraints)
                .addTag("gold_ai_nuclear_monitor")
                .build();
        manager.enqueueUniqueWork(INITIAL, ExistingWorkPolicy.KEEP, first);
    }

    private GoldMonitoringScheduler() { }
}
