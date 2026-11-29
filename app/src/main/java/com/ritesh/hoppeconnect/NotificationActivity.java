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
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class NotificationActivity extends AppCompatActivity {

    private static final String TAG   = "NotificationActivity";
    private static final String PREFS = "hoppe_prefs";

    private RecyclerView rv;
    private ProgressBar  progress;
    private LinearLayout emptyState;
    private TextView     tvUnreadCount, btnMarkAllRead;
    private TabLayout    tabLayout;

    private NotificationAdapter adapter;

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

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        myUserId = prefs.getString("logged_in_user_id", "");

        rv             = findViewById(R.id.rvNotifications);
        progress       = findViewById(R.id.progressNotif);
        emptyState     = findViewById(R.id.emptyState);
        tvUnreadCount  = findViewById(R.id.tvUnreadCount);
        btnMarkAllRead = findViewById(R.id.btnMarkAllRead);
        tabLayout      = findViewById(R.id.tabLayout);

       
        findViewById(R.id.btnBack).setOnClickListener(v -> goHome());

        tabLayout.addTab(tabLayout.newTab().setText("📢 Announcements"));
        tabLayout.addTab(tabLayout.newTab().setText("🔍 Reports"));
        tabLayout.addTab(tabLayout.newTab().setText("👤 Mine"));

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
            notif.isRead = true;
            adapter.notifyDataSetChanged();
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
            } else if (notif.type == NotificationModel.TYPE_REPORT
                    || notif.type == NotificationModel.TYPE_MY_REPORT) {
                Intent i = new Intent(this, MissedPersonDetailActivity.class);
                i.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID, notif.id);
                startActivity(i);
            }
        });

        rv.setAdapter(adapter);
        btnMarkAllRead.setOnClickListener(v -> markAllRead());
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

   
    private void loadAll() {
        allAnnouncements.clear();
        allReports.clear();
        myReports.clear();

        if (progress   != null) progress.setVisibility(View.VISIBLE);
        if (emptyState != null) emptyState.setVisibility(View.GONE);

        new Thread(() -> {
            try {
                loadAnnouncements();
                loadApprovedReports();
                if (!myUserId.isEmpty()) loadMyReports();

                sortByTime(allAnnouncements);
                sortByTime(allReports);
                sortByTime(myReports);

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (progress != null) progress.setVisibility(View.GONE);
                    applyTab();
                });
            } catch (Exception e) {
                Log.e(TAG, "loadAll error: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (progress != null) progress.setVisibility(View.GONE);
                    Toast.makeText(this,
                            "Failed to load: " + e.getMessage(),
                            Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void sortByTime(List<NotificationModel> list) {
        Collections.sort(list, (a, b) -> Long.compare(parseTimestamp(b.time), parseTimestamp(a.time)));
    }

    private long parseTimestamp(String raw) {
        return DateUtils.parseIsoMillis(raw);
    }

    private void loadAnnouncements() {
        try {
            List<JsonObject> docs = AwsApiClient.listAnnouncements();
            for (JsonObject doc : docs) {
                String id       = AwsApiClient.str(doc, "announcementId", "");
                String title    = AwsApiClient.str(doc, "title",    "Announcement");
                String message  = AwsApiClient.str(doc, "message",  "");
                String audience = AwsApiClient.str(doc, "audience", "All Users");
                String sentAt   = AwsApiClient.str(doc, "sentAt",   formatMs(AwsApiClient.longVal(doc, "createdAt")));

                allAnnouncements.add(new NotificationModel(
                        id, title,
                        message + (audience.isEmpty() ? "" : "  •  To: " + audience),
                        sentAt, "", false,
                        NotificationModel.TYPE_ANNOUNCEMENT));
            }
        } catch (Exception e) {
            Log.w(TAG, "loadAnnouncements: " + e.getMessage());
        }
    }

    private void loadApprovedReports() {
        try {
            List<JsonObject> docs = AwsApiClient.listCases("active", null, null, 50);
            for (JsonObject doc : docs) {
                String id       = AwsApiClient.str(doc, "reportId", "");
                String name     = AwsApiClient.str(doc, "name",     "Unknown");
                String location = AwsApiClient.str(doc, "lastSeenLocation", AwsApiClient.str(doc, "location", ""));
                String gender   = AwsApiClient.str(doc, "gender",   "");
                long createdAt  = AwsApiClient.longVal(doc, "createdAt");
                String body     = name
                        + (gender.isEmpty()   ? "" : " • " + gender)
                        + (location.isEmpty() ? "" : " • " + location);

                allReports.add(new NotificationModel(
                        id,
                        "New approved missing person",
                        body, formatMs(createdAt), extractPhoto(doc), false,
                        NotificationModel.TYPE_REPORT));
            }
        } catch (Exception e) {
            Log.w(TAG, "loadApprovedReports: " + e.getMessage());
        }
    }

    private void loadMyReports() {
        try {
            List<JsonObject> myReportDocs = AwsApiClient.listCases("all", myUserId, null, 40);
            for (JsonObject doc : myReportDocs) {
                String id       = AwsApiClient.str(doc, "reportId", "");
                String name     = AwsApiClient.str(doc, "name",   "Unknown");
                String status   = AwsApiClient.str(doc, "status", "pending");
                long createdAt  = AwsApiClient.longVal(doc, "createdAt");
                String photoUrl = extractPhoto(doc);

                String  title;
                String  body;
                boolean isUnread;

                switch (status) {
                    case "found":
                        title = "🎉 " + name + " has been FOUND!";
                        body  = "The missing person you reported has been found.";
                        isUnread = true; break;
                    case "active":
                        title = "✅ Report approved";
                        body  = name + "'s report is now visible to the public.";
                        isUnread = false; break;
                    case "fake": case "rejected":
                        title = "❌ Report flagged";
                        body  = name + "'s report was flagged by an admin.";
                        isUnread = true; break;
                    case "resolved":
                        title = "✅ Case resolved";
                        body  = name + "'s case has been marked resolved.";
                        isUnread = false; break;
                    default:
                        title = "⏳ Report pending approval";
                        body  = name + " is waiting for admin review.";
                        isUnread = false; break;
                }

                myReports.add(new NotificationModel(
                        id, title, body,
                        formatMs(createdAt), photoUrl, !isUnread,
                        NotificationModel.TYPE_MY_REPORT));
            }

            loadSightingNotifications();
        } catch (Exception e) {
            Log.w(TAG, "loadMyReports: " + e.getMessage());
        }
    }

    private void loadSightingNotifications() {
        try {
            List<JsonObject> notifDocs = AwsApiClient.listNotifications(myUserId, "sighting", 30);
            for (JsonObject doc : notifDocs) {
                String title         = AwsApiClient.str(doc, "title",           "👀 Sighting Report");
                String message       = AwsApiClient.str(doc, "message",         "");
                String sentAt        = AwsApiClient.str(doc, "sentAt",          formatMs(AwsApiClient.longVal(doc, "createdAt")));
                String watcherUserId = AwsApiClient.str(doc, "watcherUserId",   "");
                String watcherName   = AwsApiClient.str(doc, "watcherName",     "");
                String watcherPhone  = AwsApiClient.str(doc, "watcherPhone",    "");
                String watcherLoc    = AwsApiClient.str(doc, "watcherLocation", "");
                String reportId      = AwsApiClient.str(doc, "reportId",        "");
                String sightingId    = AwsApiClient.str(doc, "sightingId",      "");
                boolean isRead       = AwsApiClient.boolVal(doc, "isRead");
                boolean resolved     = AwsApiClient.boolVal(doc, "resolved");

                String body = message.isEmpty()
                        ? watcherName + " saw them at: " + watcherLoc : message;

                String compositeId = "SIGHTING:" + sightingId + ":"
                        + watcherUserId + ":" + watcherPhone + ":" + reportId;

                myReports.add(new NotificationModel(
                        compositeId, title, body, sentAt, "",
                        isRead, NotificationModel.TYPE_MY_REPORT));

                if (!resolved) {
                    String followUpId = "FOLLOWUP:" + sightingId + ":"
                            + watcherUserId + ":" + watcherPhone + ":" + reportId;
                    myReports.add(new NotificationModel(
                            followUpId,
                            "❓ Did " + watcherName + "'s help resolve the case?",
                            "Tap Yes if they helped you find "
                                    + AwsApiClient.str(doc, "reportName", "the person")
                                    + ", or No if not.",
                            sentAt, "", false,
                            NotificationModel.TYPE_MY_REPORT));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "loadSightingNotifications: " + e.getMessage());
        }
    }

   
    private void showSightingActionsDialog(String watcherUserId, String watcherPhone,
                                           String reportId, String title) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(new String[]{"📞 Call Watcher", "💬 Chat with Watcher"}, (d, which) -> {
                    if (which == 0) {
                        if (!watcherPhone.isEmpty())
                            startActivity(new Intent(Intent.ACTION_DIAL,
                                    Uri.parse("tel:" + watcherPhone.replaceAll("[^0-9+]", ""))));
                        else Toast.makeText(this, "Phone not available", Toast.LENGTH_SHORT).show();
                    } else {
                        if (!watcherUserId.isEmpty()) {
                            Intent i = new Intent(this, ChatsActivity.class);
                            i.putExtra("direct_user_id",   watcherUserId);
                            i.putExtra("direct_user_name", "Watcher");
                            startActivity(i);
                        }
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showFollowUpDialog(String sightingId, String watcherUserId, String reportId) {
        new AlertDialog.Builder(this)
                .setTitle("Did their help resolve the case?")
                .setMessage("If yes, the watcher earns a help badge and gets notified.")
                .setPositiveButton("✅ Yes, they helped!", (d, w) ->
                        markCaseResolvedByWatcher(sightingId, watcherUserId, reportId))
                .setNegativeButton("❌ No", (d, w) -> {
                    markFollowUpAnswered(sightingId);
                    Toast.makeText(this, "Thank you for the feedback", Toast.LENGTH_SHORT).show();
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
                String myName = prefs.getString("logged_in_name",    "user");
                String myUid  = prefs.getString("logged_in_user_id", "");

                Map<String, Object> sightingUpdate = new HashMap<>();
                sightingUpdate.put("status",   "resolved");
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
                helpData.put("watcherUserId",  watcherUserId);
                helpData.put("helperId",       watcherUserId);
                helpData.put("reporterUserId", myUid);
                helpData.put("reportId",       reportId);
                helpData.put("resolvedAt",     ts);
                helpData.put("message",        "Helped locate a missing person reported by " + myName);
                AwsApiClient.createHelp(helpData);

                Map<String, Object> notifData = new HashMap<>();
                notifData.put("userId",   watcherUserId);
                notifData.put("type",     "help_confirmed");
                notifData.put("title",    "🌟 You helped find a missing person!");
                notifData.put("message",  "Your sighting report helped resolve the case. Thank you!");
                notifData.put("sentAt",   ts);
                notifData.put("isRead",   false);
                notifData.put("reportId", reportId);
                AwsApiClient.createNotification(notifData);

                runOnUiThread(() -> {
                    Toast.makeText(this, "✅ Watcher notified!", Toast.LENGTH_LONG).show();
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
        for (NotificationModel n : displayed) n.isRead = true;
        adapter.notifyDataSetChanged();
        updateUnreadCount();
    }

    private void updateUnreadCount() {
        int unread = 0;
        for (NotificationModel n : displayed) if (!n.isRead) unread++;
        if (tvUnreadCount != null)
            tvUnreadCount.setText(unread == 0 ? "All caught up ✓" : unread + " unread");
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