package com.ritesh.hoppeconnect;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.util.Log;

/**
 * Lightweight periodic JobService (15-min interval) that polls AWS Free-Tier APIs
 * for new Admin Announcements and "Mine" alerts and displays Android system tray notifications.
 */
public class NotificationSyncJobService extends JobService {

    private static final String TAG = "NotifSyncJob";
    private static final int JOB_ID = 4501;
    private static final long INTERVAL_MS = 15L * 60 * 1000L;

    public static void schedulePeriodic(Context context) {
        if (context == null) return;
        Context appCtx = context.getApplicationContext();
        JobScheduler scheduler = (JobScheduler) appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) return;

        for (JobInfo existing : scheduler.getAllPendingJobs()) {
            if (existing.getId() == JOB_ID) {
                return;
            }
        }

        ComponentName component = new ComponentName(appCtx, NotificationSyncJobService.class);
        JobInfo job = new JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(INTERVAL_MS)
                .setPersisted(true)
                .build();

        int result = scheduler.schedule(job);
        Log.d(TAG, "Scheduled notification sync job: " + result);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                SystemNotificationHelper.syncAndNotify(getApplicationContext(), true);
            } catch (Exception e) {
                Log.w(TAG, "Background sync error: " + e.getMessage());
            } finally {
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
