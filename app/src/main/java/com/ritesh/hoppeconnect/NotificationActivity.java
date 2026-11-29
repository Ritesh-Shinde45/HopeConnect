package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.tabs.TabLayout;
import com.google.gson.JsonObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class NotificationActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_TAB = "open_tab";

    private static final String TAG        = "NotificationActivity";
    private static final String PREFS      = "hoppe_prefs";
    private static final String READ_PREFS = "hoppe_notif_read";
    private static final String KEY_READ_IDS = "read_ids";

    private RecyclerView rv;
    private ProgressBar  progress;
    private LinearLayout emptyState;
    private TextView     tvUnreadCount, btnMarkAllRead, btnRefreshNotifs;
    private TabLayout    tabLayout;

    private NotificationAdapter adapter;
    private ActivityResultLauncher<String> notifPermissionLauncher;

    private final List<NotificationModel> allAnnouncements = new ArrayList<>();
    private final List<NotificationModel> allReports       = new ArrayList<>();
    private final List<NotificationModel> myReports        = new ArrayList<>();
    private final List<NotificationModel> displayed        = new ArrayList<>();

    private int    currentTab = 0;
    private String myUserId   = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notification);
        ThemeHelper.applyStatusBarAppearance(this, false);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        myUserId = prefs.getString("logged_in_user_id", "");

        rv               = findViewById(R.id.rvNotifications);
        progress         = findViewById(R.id.progressNotif);
        emptyState       = findViewById(R.id.emptyState);
        tvUnreadCount    = findViewById(R.id.tvUnreadCount);
        btnMarkAllRead   = findViewById(R.id.btnMarkAllRead);
        btnRefreshNotifs = findViewById(R.id.btnRefreshNotifs);
        tabLayout        = findViewById(R.id.tabLayout);

        notifPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (Boolean.TRUE.equals(granted)) {
                        NotificationSyncJobService.schedulePeriodic(this);
                    }
                });
        SystemNotificationHelper.requestPermissionIfNeeded(this, notifPermissionLauncher);

        findViewById(R.id.btnBack).setOnClickListener(v -> goHome());

        tabLayout.addTab(tabLayout.newTab().setText(getString(R.string.notif_tab_announcements)));
        tabLayout.addTab(tabLayout.newTab().setText(getString(R.string.notif_tab_reports)));
        tabLayout.addTab(tabLayout.newTab().setText(getString(R.string.notif_tab_mine)));

        currentTab = getIntent().getIntExtra(EXTRA_OPEN_TAB, 0);
        if (currentTab < 0 || currentTab > 2) currentTab = 0;
        TabLayout.Tab initialTab = tabLayout.getTabAt(currentTab);
        if (initialTab != null) initialTab.select();

        tabLayout.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                currentTab = tab.getPosition();
                applyTab();
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });

        rv.setLayoutManager(new LinearLayoutManager(this));

        adapter = new NotificationAdapter(this, displayed, notif -> {
            markNotificationRead(notif);
            updateUnreadCount();

            String id = notif.id != null ? notif.id : "";

            if (id.startsWith("SIGHTING:")) {
                String[] parts = id.split(":");
                if (parts.length >= 5) {
                    showSightingActionsDialog(parts[2], parts[3], parts[4], notif.title);
                }
            } else if (id.startsWith("FOLLOWUP:")) {
                String[] parts = id.split(":");
                if (parts.length >= 5) {
                    showFollowUpDialog(parts[1], parts[2], parts[4]);
                }
            } else if ((notif.type == NotificationModel.TYPE_REPORT || notif.type == NotificationModel.TYPE_MY_REPORT)
                    && !id.isEmpty() && !id.startsWith("NOTIF:")) {
                Intent i = new Intent(this, MissedPersonDetailActivity.class);
                i.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID, id);
                startActivity(i);
            }
        });

        rv.setAdapter(adapter);
        btnMarkAllRead.setOnClickListener(v -> markAllRead());
        if (btnRefreshNotifs != null) {
            btnRefreshNotifs.setOnClickListener(v -> loadAll());
        }
        loadAll();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int tab = intent.getIntExtra(EXTRA_OPEN_TAB, -1);
        if (tab >= 0 && tab <= 2 && tabLayout != null) {
            TabLayout.Tab t = tabLayout.getTabAt(tab);
            if (t != null) t.select();
        }
        loadAll();
    }

    @Override
    public void onBackPressed() {
        goHome();
    }

    private void goHome() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        finish();
    }

    private Set<String> getLocalReadIds() {
        SharedPreferences p = getSharedPreferences(READ_PREFS, MODE_PRIVATE);
        return new HashSet<>(p.getStringSet(KEY_READ_IDS, Collections.emptySet()));
    }

    private void saveLocalReadId(String readKey) {
        if (readKey == null || readKey.isEmpty()) return;
        SharedPreferences p = getSharedPreferences(READ_PREFS, MODE_PRIVATE);
        Set<String> set = new HashSet<>(p.getStringSet(KEY_READ_IDS, Collections.emptySet()));
        set.add(readKey);
        p.edit().putStringSet(KEY_READ_IDS, set).apply();
    }

    private String makeReadKey(NotificationModel n) {
        return n.type + "|" + (n.id != null ? n.id : "") + "|" + (n.statusTag != null ? n.statusTag : "");
    }

    private void markNotificationRead(NotificationModel n) {
        n.isRead = true;
        saveLocalReadId(makeReadKey(n));
        if (n.dbNotificationId != null && !n.dbNotificationId.isEmpty()) {
            final String dbId = n.dbNotificationId;
            new Thread(() -> {
                try {
                    Map<String, Object> fields = new HashMap<>();
                    fields.put("isRead", true);
                    fields.put("status", "read");
                    AwsApiClient.updateNotification(dbId, fields);
                } catch (Exception e) {
                    Log.w(TAG, "updateNotification failed: " + e.getMessage());
                }
            }).start();
        }
    }

    private void loadAll() {
        if (progress != null) progress.setVisibility(View.VISIBLE);
        if (emptyState != null) emptyState.setVisibility(View.GONE);

        new Thread(() -> {
            List<NotificationModel> freshAnnouncements = new ArrayList<>();
            List<NotificationModel> freshReports       = new ArrayList<>();
            List<NotificationModel> freshMyReports     = new ArrayList<>();
            Set<String> readSet = getLocalReadIds();

            try {
                loadAnnouncements(freshAnnouncements, readSet);
                loadApprovedReports(freshReports, readSet);
                if (!myUserId.isEmpty()) {
                    loadMyReports(freshMyReports, readSet);
                }

                sortByTime(freshAnnouncements);
                sortByTime(freshReports);
                sortByTime(freshMyReports);

                // Mark announcements & personal notifications as seen by system tray notifier
                // so already-viewed items do not trigger duplicate phone tray alerts.
                SystemNotificationHelper.markModelsSeen(this, freshAnnouncements);
                SystemNotificationHelper.markModelsSeen(this, freshMyReports);

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (progress != null) progress.setVisibility(View.GONE);
                    allAnnouncements.clear();
                    allAnnouncements.addAll(freshAnnouncements);
                    allReports.clear();
                    allReports.addAll(freshReports);
                    myReports.clear();
                    myReports.addAll(freshMyReports);
                    updateTabBadges();
                    applyTab();
                });
            } catch (Exception e) {
                Log.e(TAG, "loadAll error: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (progress != null) progress.setVisibility(View.GONE);
                    Toast.makeText(this,
                            getString(R.string.notif_load_failed, e.getMessage()),
                            Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void sortByTime(List<NotificationModel> list) {
        Collections.sort(list, (a, b) -> {
            long ta = a.timestampMs > 0 ? a.timestampMs : DateUtils.parseIsoMillis(a.time);
            long tb = b.timestampMs > 0 ? b.timestampMs : DateUtils.parseIsoMillis(b.time);
            return Long.compare(tb, ta);
        });
    }

    private void loadAnnouncements(List<NotificationModel> out, Set<String> readSet) {
        try {
            List<JsonObject> docs = AwsApiClient.listAnnouncements();
            for (JsonObject doc : docs) {
                String id       = AwsApiClient.str(doc, "announcementId", "");
                String title    = AwsApiClient.str(doc, "title", getString(R.string.notif_badge_announcement));
                String message  = AwsApiClient.str(doc, "message", "");
                String audience = AwsApiClient.str(doc, "audience", "");
                long createdAt  = resolveTimestamp(doc);
                String sentAt   = AwsApiClient.str(doc, "sentAt", formatMs(createdAt));
                String body     = message + (audience.isEmpty() ? "" : "  •  " + audience);

                NotificationModel model = new NotificationModel(
                        id, "", title, body, sentAt, createdAt, "", false,
                        NotificationModel.TYPE_ANNOUNCEMENT, "announcement");
                model.isRead = readSet.contains(makeReadKey(model));
                out.add(model);
            }
        } catch (Exception e) {
            Log.w(TAG, "loadAnnouncements: " + e.getMessage());
        }
    }

    private void loadApprovedReports(List<NotificationModel> out, Set<String> readSet) {
        try {
            List<JsonObject> docs = AwsApiClient.listCases("active", null, null, 50);
            for (JsonObject doc : docs) {
                String id       = AwsApiClient.str(doc, "reportId", "");
                String name     = AwsApiClient.str(doc, "name", getString(R.string.notif_unknown_person));
                String location = AwsApiClient.str(doc, "lastSeenLocation", AwsApiClient.str(doc, "location", ""));
                String gender   = AwsApiClient.str(doc, "gender", "");
                long createdAt  = resolveTimestamp(doc);
                String body     = name
                        + (gender.isEmpty() ? "" : " • " + gender)
                        + (location.isEmpty() ? "" : " • " + location);

                NotificationModel model = new NotificationModel(
                        id, "",
                        getString(R.string.notif_new_approved_report),
                        body, formatMs(createdAt), createdAt, extractPhoto(doc), false,
                        NotificationModel.TYPE_REPORT, "active");
                model.isRead = readSet.contains(makeReadKey(model));
                out.add(model);
            }
        } catch (Exception e) {
            Log.w(TAG, "loadApprovedReports: " + e.getMessage());
        }
    }

    private void loadMyReports(List<NotificationModel> out, Set<String> readSet) {
        try {
            List<JsonObject> myReportDocs = AwsApiClient.listCases("all", myUserId, null, 40);
            for (JsonObject doc : myReportDocs) {
                String id       = AwsApiClient.str(doc, "reportId", "");
                String name     = AwsApiClient.str(doc, "name", getString(R.string.notif_unknown_person));
                String status   = AwsApiClient.str(doc, "status", "pending").toLowerCase();
                long createdAt  = resolveTimestamp(doc);
                String photoUrl = extractPhoto(doc);

                String title;
                String body;
                boolean defaultUnread;

                switch (status) {
                    case "found":
                        title = getString(R.string.notif_status_found_title, name);
                        body  = getString(R.string.notif_status_found_body);
                        defaultUnread = true;
                        break;
                    case "active":
                        title = getString(R.string.notif_status_approved_title);
                        body  = getString(R.string.notif_status_approved_body, name);
                        defaultUnread = false;
                        break;
                    case "fake":
                    case "rejected":
                        title = getString(R.string.notif_status_flagged_title);
                        body  = getString(R.string.notif_status_flagged_body, name);
                        defaultUnread = true;
                        break;
                    case "resolved":
                        title = getString(R.string.notif_status_resolved_title);
                        body  = getString(R.string.notif_status_resolved_body, name);
                        defaultUnread = false;
                        break;
                    default:
                        title = getString(R.string.notif_status_pending_title);
                        body  = getString(R.string.notif_status_pending_body, name);
                        defaultUnread = false;
                        break;
                }

                NotificationModel model = new NotificationModel(
                        id, "", title, body,
                        formatMs(createdAt), createdAt, photoUrl, !defaultUnread,
                        NotificationModel.TYPE_MY_REPORT, status);
                if (readSet.contains(makeReadKey(model))) {
                    model.isRead = true;
                }
                out.add(model);
            }

            loadAllMyUserNotifications(out, readSet);
        } catch (Exception e) {
            Log.w(TAG, "loadMyReports: " + e.getMessage());
        }
    }

    private void loadAllMyUserNotifications(List<NotificationModel> out, Set<String> readSet) {
        try {
            List<JsonObject> notifDocs = AwsApiClient.listNotifications(myUserId, null, 40);
            for (JsonObject doc : notifDocs) {
                String dbNotifId     = AwsApiClient.str(doc, "notificationId", "");
                String type          = AwsApiClient.str(doc, "type", "general").toLowerCase();
                String title         = AwsApiClient.str(doc, "title", getString(R.string.notifications_title));
                String message       = AwsApiClient.str(doc, "message", "");
                long createdAt       = resolveTimestamp(doc);
                String sentAt        = AwsApiClient.str(doc, "sentAt", formatMs(createdAt));
                String watcherUserId = AwsApiClient.str(doc, "watcherUserId", "");
                String watcherName   = AwsApiClient.str(doc, "watcherName", "");
                String watcherPhone  = AwsApiClient.str(doc, "watcherPhone", "");
                String watcherLoc    = AwsApiClient.str(doc, "watcherLocation", "");
                String reportId      = AwsApiClient.str(doc, "reportId", "");
                String sightingId    = AwsApiClient.str(doc, "sightingId", "");
                boolean isRead       = AwsApiClient.boolVal(doc, "isRead");
                boolean resolved     = AwsApiClient.boolVal(doc, "resolved");

                if ("sighting".equals(type)) {
                    String body = message.isEmpty()
                            ? getString(R.string.notif_sighting_saw_at, watcherName, watcherLoc)
                            : message;
                    String compositeId = "SIGHTING:" + sightingId + ":"
                            + watcherUserId + ":" + watcherPhone + ":" + reportId;

                    NotificationModel sightingModel = new NotificationModel(
                            compositeId, dbNotifId, title, body, sentAt, createdAt, "",
                            isRead, NotificationModel.TYPE_MY_REPORT, "sighting");
                    if (readSet.contains(makeReadKey(sightingModel))) {
                        sightingModel.isRead = true;
                    }
                    out.add(sightingModel);

                    if (!resolved && !sightingId.isEmpty()) {
                        String followUpId = "FOLLOWUP:" + sightingId + ":"
                                + watcherUserId + ":" + watcherPhone + ":" + reportId;
                        NotificationModel followModel = new NotificationModel(
                                followUpId, "",
                                getString(R.string.notif_followup_title, watcherName),
                                getString(R.string.notif_followup_body,
                                        AwsApiClient.str(doc, "reportName", getString(R.string.notif_unknown_person))),
                                sentAt, createdAt > 0 ? createdAt + 1 : 0L, "", false,
                                NotificationModel.TYPE_MY_REPORT, "sighting");
                        if (readSet.contains(makeReadKey(followModel))) {
                            followModel.isRead = true;
                        }
                        out.add(followModel);
                    }
                } else {
                    String modelId = !reportId.isEmpty() ? reportId : ("NOTIF:" + dbNotifId);
                    NotificationModel generic = new NotificationModel(
                            modelId, dbNotifId, title, message, sentAt, createdAt, "",
                            isRead, NotificationModel.TYPE_MY_REPORT, type);
                    if (readSet.contains(makeReadKey(generic))) {
                        generic.isRead = true;
                    }
                    out.add(generic);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "loadAllMyUserNotifications: " + e.getMessage());
        }
    }

    private long resolveTimestamp(JsonObject doc) {
        long ms = AwsApiClient.longVal(doc, "createdAt");
        if (ms > 0) return ms;
        String sentAt = AwsApiClient.str(doc, "sentAt", "");
        if (!sentAt.isEmpty()) {
            return DateUtils.parseIsoMillis(sentAt);
        }
        return 0L;
    }

    private void showSightingActionsDialog(String watcherUserId, String watcherPhone,
                                           String reportId, String title) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(new String[]{
                        getString(R.string.notif_action_call_watcher),
                        getString(R.string.notif_action_chat_watcher)
                }, (d, which) -> {
                    if (which == 0) {
                        if (!watcherPhone.isEmpty()) {
                            startActivity(new Intent(Intent.ACTION_DIAL,
                                    Uri.parse("tel:" + watcherPhone.replaceAll("[^0-9+]", ""))));
                        } else {
                            Toast.makeText(this, getString(R.string.notif_phone_unavailable), Toast.LENGTH_SHORT).show();
                        }
                    } else {
                        if (!watcherUserId.isEmpty()) {
                            Intent i = new Intent(this, ChatsActivity.class);
                            i.putExtra("direct_user_id", watcherUserId);
                            i.putExtra("direct_user_name", getString(R.string.notif_watcher_label));
                            startActivity(i);
                        }
                    }
                })
                .setNegativeButton(getString(R.string.common_close), null)
                .show();
    }

    private void showFollowUpDialog(String sightingId, String watcherUserId, String reportId) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.notif_followup_dialog_title))
                .setMessage(getString(R.string.notif_followup_dialog_msg))
                .setPositiveButton(getString(R.string.notif_followup_yes), (d, w) ->
                        markCaseResolvedByWatcher(sightingId, watcherUserId, reportId))
                .setNegativeButton(getString(R.string.notif_followup_no), (d, w) -> {
                    markFollowUpAnswered(sightingId);
                    Toast.makeText(this, getString(R.string.notif_thanks_feedback), Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void markCaseResolvedByWatcher(String sightingId, String watcherUserId,
                                           String reportId) {
        new Thread(() -> {
            try {
                String ts = new SimpleDateFormat("dd MMM yyyy, hh:mm a",
                        Locale.getDefault()).format(new Date());
                SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                String myName = prefs.getString("logged_in_name", "user");
                String myUid  = prefs.getString("logged_in_user_id", "");

                Map<String, Object> sightingUpdate = new HashMap<>();
                sightingUpdate.put("status", "resolved");
                sightingUpdate.put("resolved", true);
                AwsApiClient.patch("/sightings/" + AwsApiClient.enc(sightingId), sightingUpdate);

                if (!reportId.isEmpty()) {
                    try {
                        Map<String, Object> reportUpdate = new HashMap<>();
                        reportUpdate.put("status", "found");
                        AwsApiClient.updateCase(reportId, reportUpdate);
                    } catch (Exception re) {
                        Log.w(TAG, "Could not update report status: " + re.getMessage());
                    }
                }

                Map<String, Object> helpData = new HashMap<>();
                helpData.put("watcherUserId", watcherUserId);
                helpData.put("helperId", watcherUserId);
                helpData.put("reporterUserId", myUid);
                helpData.put("reportId", reportId);
                helpData.put("resolvedAt", ts);
                helpData.put("message", "Helped locate a missing person reported by " + myName);
                AwsApiClient.createHelp(helpData);

                Map<String, Object> notifData = new HashMap<>();
                notifData.put("userId", watcherUserId);
                notifData.put("type", "help_confirmed");
                notifData.put("title", "🌟 You helped find a missing person!");
                notifData.put("message", "Your sighting report helped resolve the case. Thank you!");
                notifData.put("sentAt", ts);
                notifData.put("isRead", false);
                notifData.put("reportId", reportId);
                AwsApiClient.createNotification(notifData);

                runOnUiThread(() -> {
                    Toast.makeText(this, getString(R.string.notif_watcher_notified), Toast.LENGTH_LONG).show();
                    loadAll();
                });

            } catch (Exception e) {
                Log.e(TAG, "markCaseResolvedByWatcher: " + e.getMessage(), e);
                runOnUiThread(() -> Toast.makeText(this,
                        "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void markFollowUpAnswered(String sightingId) {
        new Thread(() -> {
            try {
                Map<String, Object> update = new HashMap<>();
                update.put("resolved", true);
                AwsApiClient.patch("/sightings/" + AwsApiClient.enc(sightingId), update);
            } catch (Exception e) {
                Log.w(TAG, "markFollowUpAnswered: " + e.getMessage());
            }
        }).start();
    }

    private void updateTabBadges() {
        if (tabLayout == null) return;
        setTabTitle(0, R.string.notif_tab_announcements, countUnread(allAnnouncements));
        setTabTitle(1, R.string.notif_tab_reports, countUnread(allReports));
        setTabTitle(2, R.string.notif_tab_mine, countUnread(myReports));
    }

    private void setTabTitle(int index, int titleRes, int unread) {
        TabLayout.Tab t = tabLayout.getTabAt(index);
        if (t == null) return;
        String base = getString(titleRes);
        t.setText(unread > 0 ? base + " (" + unread + ")" : base);
    }

    private int countUnread(List<NotificationModel> list) {
        int c = 0;
        for (NotificationModel n : list) if (!n.isRead) c++;
        return c;
    }

    private void applyTab() {
        displayed.clear();
        switch (currentTab) {
            case 0: displayed.addAll(allAnnouncements); break;
            case 1: displayed.addAll(allReports);       break;
            case 2: displayed.addAll(myReports);        break;
        }
        adapter.notifyDataSetChanged();
        updateUnreadCount();

        boolean isEmpty = displayed.isEmpty();
        if (emptyState != null) emptyState.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        if (rv != null)         rv.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    private void markAllRead() {
        List<NotificationModel> toMark = new ArrayList<>(displayed);
        for (NotificationModel n : toMark) {
            markNotificationRead(n);
        }
        adapter.notifyDataSetChanged();
        updateTabBadges();
        updateUnreadCount();
    }

    private void updateUnreadCount() {
        int unread = countUnread(displayed);
        updateTabBadges();
        if (tvUnreadCount != null) {
            tvUnreadCount.setText(unread == 0
                    ? getString(R.string.notif_all_caught_up)
                    : getString(R.string.notif_unread_count, unread));
        }
    }

    private String extractPhoto(JsonObject data) {
        List<String> urls = AwsApiClient.strList(data, "photoUrls");
        if (!urls.isEmpty()) return urls.get(0);
        return AwsApiClient.resolveMediaUrl(AwsApiClient.str(data, "photoUrl", ""));
    }

    private String formatMs(long ms) {
        if (ms <= 0) return "—";
        return new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(new Date(ms));
    }
}
