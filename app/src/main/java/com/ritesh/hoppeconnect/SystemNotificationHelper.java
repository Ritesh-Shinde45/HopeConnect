package com.ritesh.hoppeconnect;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import androidx.activity.result.ActivityResultLauncher;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Fires native Android system tray notifications for Admin Announcements and "Mine" alerts
 * (my report status changes, sighting reports, police verification, help confirmations)
 * using zero-cost AWS polling.
 */
public final class SystemNotificationHelper {

    private static final String TAG = "SystemNotifHelper";

    public static final String CHANNEL_ANNOUNCEMENTS = "hopeconnect_announcements";
    public static final String CHANNEL_MY_ALERTS     = "hopeconnect_my_alerts";

    private static final String PREFS_AUTH        = "hoppe_prefs";
    private static final String PREFS_SEEN        = "hoppe_notif_seen";
    private static final String PREFS_NOTIF_PREFS = "NotificationPrefs";
    private static final String KEY_SEEN_IDS      = "seen_ids";
    private static final String KEY_BOOTSTRAPPED  = "bootstrapped_v1";
    private static final String KEY_LAST_SYNC_MS  = "last_sync_ms";

    private static final long MIN_SYNC_INTERVAL_MS = 15_000L;
    private static final long RECENT_WINDOW_MS     = 12L * 60 * 60 * 1000L;

    private SystemNotificationHelper() {}

    public static void ensureChannels(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;

        NotificationChannel announcements = new NotificationChannel(
                CHANNEL_ANNOUNCEMENTS,
                ctx.getString(R.string.notif_channel_announcements_name),
                NotificationManager.IMPORTANCE_HIGH);
        announcements.setDescription(ctx.getString(R.string.notif_channel_announcements_desc));
        announcements.enableVibration(true);
        nm.createNotificationChannel(announcements);

        NotificationChannel myAlerts = new NotificationChannel(
                CHANNEL_MY_ALERTS,
                ctx.getString(R.string.notif_channel_mine_name),
                NotificationManager.IMPORTANCE_HIGH);
        myAlerts.setDescription(ctx.getString(R.string.notif_channel_mine_desc));
        myAlerts.enableVibration(true);
        nm.createNotificationChannel(myAlerts);
    }

    public static boolean hasPostPermission(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true;
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static void requestPermissionIfNeeded(Activity activity,
                                                 ActivityResultLauncher<String> launcher) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        if (hasPostPermission(activity)) return;
        if (launcher != null) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            ActivityCompat.requestPermissions(
                    activity,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    901);
        }
    }

    public static void syncAndNotifyAsync(Context ctx) {
        final Context appCtx = ctx.getApplicationContext();
        SharedPreferences seenPrefs = appCtx.getSharedPreferences(PREFS_SEEN, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long last = seenPrefs.getLong(KEY_LAST_SYNC_MS, 0L);
        if (now - last < MIN_SYNC_INTERVAL_MS) return;

        new Thread(() -> syncAndNotify(appCtx, false)).start();
    }

    public static void syncAndNotify(Context ctx, boolean force) {
        Context appCtx = ctx.getApplicationContext();
        ensureChannels(appCtx);

        SharedPreferences auth = appCtx.getSharedPreferences(PREFS_AUTH, Context.MODE_PRIVATE);
        String userId = auth.getString("logged_in_user_id", "");
        if (userId == null || userId.trim().isEmpty()) return;

        SharedPreferences notifSettings = appCtx.getSharedPreferences(PREFS_NOTIF_PREFS, Context.MODE_PRIVATE);
        boolean allEnabled = notifSettings.getBoolean("all_notifications", true);
        boolean announcementsEnabled = allEnabled && notifSettings.getBoolean("events", true);
        boolean mineEnabled = allEnabled && notifSettings.getBoolean("new_posts", true);

        SharedPreferences seenPrefs = appCtx.getSharedPreferences(PREFS_SEEN, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (!force) {
            long last = seenPrefs.getLong(KEY_LAST_SYNC_MS, 0L);
            if (now - last < MIN_SYNC_INTERVAL_MS) return;
        }
        seenPrefs.edit().putLong(KEY_LAST_SYNC_MS, now).apply();

        boolean isBootstrap = !seenPrefs.getBoolean(KEY_BOOTSTRAPPED, false);
        Set<String> seen = new HashSet<>(seenPrefs.getStringSet(KEY_SEEN_IDS, Collections.emptySet()));
        boolean changed = false;

        try {
            // 1. Admin Announcements -> Android System Tray
            List<JsonObject> announcements = AwsApiClient.listAnnouncements();
            for (JsonObject doc : announcements) {
                String id = AwsApiClient.str(doc, "announcementId", "");
                if (id.isEmpty()) continue;
                String key = "ann|" + id;
                if (seen.contains(key)) continue;

                seen.add(key);
                changed = true;

                long createdAt = AwsApiClient.longVal(doc, "createdAt");
                boolean recent = createdAt > 0 && (now - createdAt) <= RECENT_WINDOW_MS;
                if (announcementsEnabled && (!isBootstrap || recent)) {
                    String title = AwsApiClient.str(doc, "title",
                            appCtx.getString(R.string.notif_badge_announcement));
                    String message = AwsApiClient.str(doc, "message", "");
                    postTrayNotification(
                            appCtx,
                            CHANNEL_ANNOUNCEMENTS,
                            ("ann_" + id).hashCode(),
                            appCtx.getString(R.string.notif_sys_announcement_prefix, title),
                            message,
                            0);
                }
            }

            // 2. User's own notifications (Sightings, Help Confirmed, Police Verified) -> Mine Tray
            List<JsonObject> myNotifs = AwsApiClient.listNotifications(userId, null, 30);
            for (JsonObject doc : myNotifs) {
                String notifId = AwsApiClient.str(doc, "notificationId", "");
                if (notifId.isEmpty()) continue;
                boolean isRead = AwsApiClient.boolVal(doc, "isRead");
                String key = "notif|" + notifId;
                if (seen.contains(key)) continue;

                seen.add(key);
                changed = true;
                if (isRead) continue;

                long createdAt = AwsApiClient.longVal(doc, "createdAt");
                boolean recent = createdAt > 0 && (now - createdAt) <= RECENT_WINDOW_MS;
                if (mineEnabled && (!isBootstrap || recent)) {
                    String title = AwsApiClient.str(doc, "title",
                            appCtx.getString(R.string.notif_badge_my_report));
                    String message = AwsApiClient.str(doc, "message", "");
                    postTrayNotification(
                            appCtx,
                            CHANNEL_MY_ALERTS,
                            ("notif_" + notifId).hashCode(),
                            title,
                            message,
                            2);
                }
            }

            // 3. My Submitted Report Status Updates (approved, found, rejected, resolved) -> Mine Tray
            List<JsonObject> myCases = AwsApiClient.listCases("all", userId, null, 40);
            for (JsonObject doc : myCases) {
                String reportId = AwsApiClient.str(doc, "reportId", "");
                String status   = AwsApiClient.str(doc, "status", "pending").toLowerCase();
                if (reportId.isEmpty() || "pending".equals(status)) continue;

                String key = "case|" + reportId + "|" + status;
                if (seen.contains(key)) continue;

                seen.add(key);
                changed = true;

                long createdAt = AwsApiClient.longVal(doc, "updatedAt");
                if (createdAt <= 0) createdAt = AwsApiClient.longVal(doc, "createdAt");
                boolean recent = createdAt > 0 && (now - createdAt) <= RECENT_WINDOW_MS;
                if (mineEnabled && (!isBootstrap || recent)) {
                    String name = AwsApiClient.str(doc, "name", appCtx.getString(R.string.notif_unknown_person));
                    String title;
                    String body;
                    switch (status) {
                        case "found":
                            title = appCtx.getString(R.string.notif_status_found_title, name);
                            body  = appCtx.getString(R.string.notif_status_found_body);
                            break;
                        case "active":
                            title = appCtx.getString(R.string.notif_status_approved_title);
                            body  = appCtx.getString(R.string.notif_status_approved_body, name);
                            break;
                        case "fake":
                        case "rejected":
                            title = appCtx.getString(R.string.notif_status_flagged_title);
                            body  = appCtx.getString(R.string.notif_status_flagged_body, name);
                            break;
                        case "resolved":
                            title = appCtx.getString(R.string.notif_status_resolved_title);
                            body  = appCtx.getString(R.string.notif_status_resolved_body, name);
                            break;
                        default:
                            continue;
                    }
                    postTrayNotification(
                            appCtx,
                            CHANNEL_MY_ALERTS,
                            key.hashCode(),
                            title,
                            body,
                            2);
                }
            }

            if (isBootstrap || changed) {
                seenPrefs.edit()
                        .putBoolean(KEY_BOOTSTRAPPED, true)
                        .putStringSet(KEY_SEEN_IDS, seen)
                        .apply();
            }
        } catch (Exception e) {
            Log.w(TAG, "syncAndNotify failed: " + e.getMessage());
        }
    }

    public static void markModelsSeen(Context ctx, List<NotificationModel> models) {
        if (ctx == null || models == null || models.isEmpty()) return;
        SharedPreferences seenPrefs = ctx.getApplicationContext()
                .getSharedPreferences(PREFS_SEEN, Context.MODE_PRIVATE);
        Set<String> seen = new HashSet<>(seenPrefs.getStringSet(KEY_SEEN_IDS, Collections.emptySet()));
        boolean changed = false;
        for (NotificationModel n : models) {
            if (n.type == NotificationModel.TYPE_ANNOUNCEMENT && n.id != null && !n.id.isEmpty()) {
                if (seen.add("ann|" + n.id)) changed = true;
            } else if (n.type == NotificationModel.TYPE_MY_REPORT) {
                if (n.dbNotificationId != null && !n.dbNotificationId.isEmpty()) {
                    if (seen.add("notif|" + n.dbNotificationId)) changed = true;
                }
                if (n.id != null && !n.id.isEmpty() && n.statusTag != null && !n.statusTag.isEmpty()
                        && !n.id.startsWith("SIGHTING:") && !n.id.startsWith("FOLLOWUP:") && !n.id.startsWith("NOTIF:")) {
                    if (seen.add("case|" + n.id + "|" + n.statusTag.toLowerCase())) changed = true;
                }
            }
        }
        if (changed) {
            seenPrefs.edit()
                    .putBoolean(KEY_BOOTSTRAPPED, true)
                    .putStringSet(KEY_SEEN_IDS, seen)
                    .apply();
        }
    }

    private static void postTrayNotification(Context ctx, String channelId, int notifId,
                                             String title, String body, int openTab) {
        if (!hasPostPermission(ctx)) return;
        ensureChannels(ctx);

        Intent intent = new Intent(ctx, NotificationActivity.class);
        intent.putExtra(NotificationActivity.EXTRA_OPEN_TAB, openTab);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(
                ctx,
                Math.abs(notifId),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(ctx, channelId)
                .setSmallIcon(R.drawable.ic_notifications)
                .setContentTitle(title)
                .setContentText(body != null ? body : "")
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body != null ? body : ""))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        try {
            NotificationManagerCompat.from(ctx).notify(notifId, builder.build());
        } catch (SecurityException se) {
            Log.w(TAG, "Missing notification permission: " + se.getMessage());
        }
    }
}
