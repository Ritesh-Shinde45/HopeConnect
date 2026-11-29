package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.gson.JsonObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AdminOverviewFragment extends Fragment {

    private static final String TAG = "AdminOverviewFragment";

    private TextView tvTotalUsers, tvAnnouncementCount, tvBlockedUsers, tvTotalReports;
    private TextView tvPendingCount, tvResolvedCount;
    private TextView tvCctvAlertsCount, tvSightingsCount;
    private TextView tvStatApproved, tvStatPending, tvStatFake, tvStatResolved;
    private TextView tvLogEmpty;
    private View progressApproved, progressPending, progressFake, progressResolved;
    private RecyclerView rvLog;
    private SwipeRefreshLayout swipeRefresh;
    private ActivityLogAdapter logAdapter;
    private final List<ActivityLogItem> logItems = new ArrayList<>();

    private LinearLayout totalUsersCard, announcementsCard, blockedUsersCard;
    private LinearLayout totalReportsCard, pendingApprovalCard, resolvedCasesCard;
    private LinearLayout exportAsCard, filterByDatesCard;
    private LinearLayout cardCctvAlerts, cardSightingLeads, cardPoliceCommand, cardPublishOfficial;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        try {
            View v = inflater.inflate(R.layout.admin_dashboard, container, false);
            Log.d(TAG, "admin_dashboard inflated successfully");
            return v;
        } catch (Exception e) {
            Log.e(TAG, "Inflation error: " + e.getMessage(), e);
            TextView fallback = new TextView(getContext());
            fallback.setText("Dashboard layout error: " + e.getMessage());
            fallback.setPadding(32, 100, 32, 32);
            return fallback;
        }
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);

        try {
           
            tvTotalUsers        = v.findViewById(R.id.tv_total_users);
            tvAnnouncementCount = v.findViewById(R.id.tv_announcement_count);
            tvBlockedUsers      = v.findViewById(R.id.tv_blocked_users);
            tvTotalReports      = v.findViewById(R.id.tv_total_reports);
            tvPendingCount      = v.findViewById(R.id.tv_pending_count);
            tvResolvedCount     = v.findViewById(R.id.tv_resolved_count);
            tvCctvAlertsCount   = v.findViewById(R.id.tv_cctv_alerts_count);
            tvSightingsCount    = v.findViewById(R.id.tv_sightings_count);
            tvStatApproved      = v.findViewById(R.id.tv_stat_approved);
            tvStatPending       = v.findViewById(R.id.tv_stat_pending);
            tvStatFake          = v.findViewById(R.id.tv_stat_fake);
            tvStatResolved      = v.findViewById(R.id.tv_stat_resolved);
            progressApproved    = v.findViewById(R.id.progress_approved);
            progressPending     = v.findViewById(R.id.progress_pending);
            progressFake        = v.findViewById(R.id.progress_fake);
            progressResolved    = v.findViewById(R.id.progress_resolved);
            rvLog               = v.findViewById(R.id.rv_activity_log);
            tvLogEmpty          = v.findViewById(R.id.tv_log_empty);
            swipeRefresh        = v.findViewById(R.id.swipe_refresh_dashboard);

           
            totalUsersCard      = v.findViewById(R.id.totalUsersCard);
            announcementsCard   = v.findViewById(R.id.announcementsCard);
            blockedUsersCard    = v.findViewById(R.id.blockedUsersCard);
            totalReportsCard    = v.findViewById(R.id.totalReportsCard);
            pendingApprovalCard = v.findViewById(R.id.pendingApprovalCard);
            resolvedCasesCard   = v.findViewById(R.id.resolvedCasesCard);
            exportAsCard        = v.findViewById(R.id.exportAsCard);
            filterByDatesCard   = v.findViewById(R.id.filterByDatesCard);
            cardCctvAlerts      = v.findViewById(R.id.cardCctvAlerts);
            cardSightingLeads   = v.findViewById(R.id.cardSightingLeads);
            cardPoliceCommand   = v.findViewById(R.id.cardPoliceCommand);
            cardPublishOfficial = v.findViewById(R.id.cardPublishOfficial);

            if (cardCctvAlerts != null)
                cardCctvAlerts.setOnClickListener(x -> showCctvAlertsDialog());
            if (cardSightingLeads != null)
                cardSightingLeads.setOnClickListener(x -> showSightingsTriageDialog());
            if (cardPoliceCommand != null)
                cardPoliceCommand.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), PoliceDashboardActivity.class)));
            if (cardPublishOfficial != null)
                cardPublishOfficial.setOnClickListener(x -> {
                    Intent i = new Intent(getContext(), NewReportActivity.class);
                    i.putExtra(NewReportActivity.EXTRA_OFFICIAL_POLICE_MODE, true);
                    i.putExtra(NewReportActivity.EXTRA_POLICE_STATION, "Admin Command Desk");
                    startActivity(i);
                });

           
            if (swipeRefresh == null) {
                Log.e(TAG, "swipeRefresh is null — admin_dashboard.xml may be wrong version");
                return;
            }
            if (rvLog == null) {
                Log.e(TAG, "rvLog is null");
                return;
            }

            rvLog.setLayoutManager(new LinearLayoutManager(getContext()));
            logAdapter = new ActivityLogAdapter(logItems);
            rvLog.setAdapter(logAdapter);

           
            if (totalUsersCard != null)
                totalUsersCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminUsersListActivity.class)
                                .putExtra("filter", "all")));

            if (blockedUsersCard != null)
                blockedUsersCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminUsersListActivity.class)
                                .putExtra("filter", "suspended")));

            if (totalReportsCard != null)
                totalReportsCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminReportsListActivity.class)
                                .putExtra("filter", "all")));

            if (pendingApprovalCard != null)
                pendingApprovalCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminReportsListActivity.class)
                                .putExtra("filter", "pending")));

            if (resolvedCasesCard != null)
                resolvedCasesCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminReportsListActivity.class)
                                .putExtra("filter", "resolved")));

            if (announcementsCard != null)
                announcementsCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminAnnouncementActivity.class)));

            if (exportAsCard != null)
                exportAsCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminExportActivity.class)));

            if (filterByDatesCard != null)
                filterByDatesCard.setOnClickListener(x ->
                        startActivity(new Intent(getContext(), AdminReportsListActivity.class)
                                .putExtra("filter", "date")));

            swipeRefresh.setOnRefreshListener(this::load);
            load();

        } catch (Exception e) {
            Log.e(TAG, "onViewCreated error: " + e.getMessage(), e);
        }
    }

    private void load() {
        if (swipeRefresh == null) {
            Log.e(TAG, "load() called but swipeRefresh is null");
            return;
        }
        swipeRefresh.setRefreshing(true);

        new Thread(() -> {
            try {
                List<JsonObject> userDocs = AwsApiClient.listUsers("", "");
                int totalUsers = userDocs.size();
                int blocked    = 0;
                for (JsonObject u : userDocs) {
                    String st = AwsApiClient.str(u, "status", "active");
                    if ("suspended".equalsIgnoreCase(st) || AwsApiClient.boolVal(u, "isBlocked")) {
                        blocked++;
                    }
                }

                List<JsonObject> reportDocs = AwsApiClient.listCases("all", null, null, 200);
                int total    = reportDocs.size();
                int pending  = 0, approved = 0, fake = 0, resolved = 0;

                for (JsonObject r : reportDocs) {
                    String status = AwsApiClient.str(r, "status", "pending").toLowerCase();
                    switch (status) {
                        case "pending":  pending++;  break;
                        case "active":   approved++; break;
                        case "found":
                        case "resolved": resolved++; break;
                        case "fake":
                        case "rejected": fake++;     break;
                    }
                }

                List<ActivityLogItem> logs = new ArrayList<>();
                SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
                int maxLogs = Math.min(5, reportDocs.size());
                for (int i = 0; i < maxLogs; i++) {
                    JsonObject r = reportDocs.get(i);
                    String name   = AwsApiClient.str(r, "name", "Unknown");
                    String status = AwsApiClient.str(r, "status", "pending").toLowerCase();
                    long created  = AwsApiClient.longVal(r, "createdAt");
                    String date   = created > 0 ? fmt.format(new Date(created)) : "—";
                    String type;
                    switch (status) {
                        case "active":   type = "success"; break;
                        case "pending":  type = "warning"; break;
                        case "fake":
                        case "rejected": type = "danger";  break;
                        default:         type = "info";    break;
                    }
                    logs.add(new ActivityLogItem(
                            "Report: " + name + " [" + status + "]", date, type));
                }

                int announcementCount = 0;
                try {
                    announcementCount = AwsApiClient.listAnnouncements().size();
                } catch (Exception ignored) {}

                int alertsCount = 0;
                try {
                    alertsCount = AwsApiClient.listAlerts(50).size();
                } catch (Exception ignored) {}

                int sightingsCount = 0;
                try {
                    sightingsCount = AwsApiClient.listSightings(null, null).size();
                } catch (Exception ignored) {}

                final int fuTotal         = totalUsers;
                final int fuBlocked       = blocked;
                final int fAnnouncements  = announcementCount;
                final int fAlerts         = alertsCount;
                final int fSightings      = sightingsCount;
                final int ftTotal         = total;
                final int ftPending       = pending;
                final int ftApproved      = approved;
                final int ftFake          = fake;
                final int ftResolved      = resolved;
                final List<ActivityLogItem> finalLogs = logs;

                if (!isAdded() || getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (!isAdded() || getView() == null || swipeRefresh == null) return;
                    swipeRefresh.setRefreshing(false);

                   
                    setText(tvTotalUsers,        String.valueOf(fuTotal));
                    setText(tvBlockedUsers,       String.valueOf(fuBlocked));
                    setText(tvTotalReports,       String.valueOf(ftTotal));
                    setText(tvAnnouncementCount,  String.valueOf(fAnnouncements));
                    setText(tvPendingCount,       String.valueOf(ftPending));
                    setText(tvResolvedCount,      String.valueOf(ftResolved));
                    setText(tvCctvAlertsCount,    String.valueOf(fAlerts));
                    setText(tvSightingsCount,     String.valueOf(fSightings));

                    String suffix = " / " + ftTotal;
                    setText(tvStatApproved, ftApproved + suffix);
                    setText(tvStatPending,  ftPending  + suffix);
                    setText(tvStatFake,     ftFake     + suffix);
                    setText(tvStatResolved, ftResolved + suffix);

                    if (ftTotal > 0) {
                        animateBar(progressApproved, ftApproved, ftTotal);
                        animateBar(progressPending,  ftPending,  ftTotal);
                        animateBar(progressFake,     ftFake,     ftTotal);
                        animateBar(progressResolved, ftResolved, ftTotal);
                    }

                    logItems.clear();
                    logItems.addAll(finalLogs);
                    if (logAdapter != null) logAdapter.notifyDataSetChanged();
                    if (tvLogEmpty != null)
                        tvLogEmpty.setVisibility(
                                finalLogs.isEmpty() ? View.VISIBLE : View.GONE);
                });

            } catch (Exception e) {
                Log.e(TAG, "load error: " + e.getMessage(), e);
                if (getActivity() != null)
                    getActivity().runOnUiThread(() -> {
                        if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                    });
            }
        }).start();
    }

    private void setText(TextView tv, String text) {
        if (tv != null) tv.setText(text);
    }

    private void animateBar(View bar, int count, int total) {
        if (bar == null) return;
        bar.post(() -> {
            View parent = (View) bar.getParent();
            if (parent == null) return;
            int parentW = parent.getWidth();
            int w = total > 0 ? (int) ((float) count / total * parentW) : 0;
            ViewGroup.LayoutParams lp = bar.getLayoutParams();
            lp.width = Math.max(w, 0);
            bar.setLayoutParams(lp);
        });
    }

    private void showCctvAlertsDialog() {
        if (!isAdded()) return;
        android.widget.Toast.makeText(getContext(), "Loading live AI & CCTV alerts...", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                List<JsonObject> alerts = AwsApiClient.listAlerts(30);
                String[] rows = new String[alerts.size()];
                String[] ids = new String[alerts.size()];
                for (int i = 0; i < alerts.size(); i++) {
                    JsonObject a = alerts.get(i);
                    ids[i] = AwsApiClient.str(a, "alertId", "");
                    String name = AwsApiClient.str(a, "personName", "Candidate");
                    String sim = AwsApiClient.str(a, "similarity", "80");
                    String src = AwsApiClient.str(a, "source", "CCTV / AI");
                    String st = AwsApiClient.str(a, "status", "pending_dispatch");
                    rows[i] = "[" + sim + "%] " + name + " (" + st + ")\n" + src;
                }
                if (!isAdded() || getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (rows.length == 0) {
                        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                                .setTitle("AI & CCTV Match Alerts")
                                .setMessage("No CCTV or Rekognition match alerts recorded yet.")
                                .setPositiveButton("OK", null)
                                .show();
                        return;
                    }
                    new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                            .setTitle("AI & CCTV Alerts (Tap to Dispatch)")
                            .setItems(rows, (d, idx) -> new Thread(() -> {
                                try {
                                    AwsApiClient.updateAlertStatus(ids[idx], "dispatched");
                                    if (getActivity() != null)
                                        getActivity().runOnUiThread(() -> {
                                            android.widget.Toast.makeText(getContext(), "Patrol dispatched ✓", android.widget.Toast.LENGTH_SHORT).show();
                                            load();
                                        });
                                } catch (Exception ignored) {}
                            }).start())
                            .setNegativeButton("Close", null)
                            .show();
                });
            } catch (Exception e) {
                if (getActivity() != null)
                    getActivity().runOnUiThread(() ->
                            android.widget.Toast.makeText(getContext(), "Alerts error: " + e.getMessage(), android.widget.Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void showSightingsTriageDialog() {
        if (!isAdded()) return;
        new Thread(() -> {
            try {
                List<JsonObject> sightings = AwsApiClient.listSightings(null, null);
                int max = Math.min(25, sightings.size());
                String[] rows = new String[max];
                String[] reportIds = new String[max];
                for (int i = 0; i < max; i++) {
                    JsonObject s = sightings.get(i);
                    reportIds[i] = AwsApiClient.str(s, "reportId", "");
                    String rName = AwsApiClient.str(s, "reportName", "Case");
                    String loc = AwsApiClient.str(s, "watcherLocation", AwsApiClient.str(s, "location", "N/A"));
                    String who = AwsApiClient.str(s, "watcherName", "Watcher");
                    String st = AwsApiClient.str(s, "status", "pending");
                    rows[i] = "[" + st.toUpperCase(Locale.ROOT) + "] " + rName + " — " + loc + " (by " + who + ")";
                }
                if (!isAdded() || getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (rows.length == 0) {
                        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                                .setTitle("Citizen Sighting Leads")
                                .setMessage("No sighting leads submitted yet.")
                                .setPositiveButton("OK", null)
                                .show();
                        return;
                    }
                    new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                            .setTitle("Sighting Leads (Tap to Open Case)")
                            .setItems(rows, (d, idx) -> {
                                if (!reportIds[idx].isEmpty()) {
                                    Intent intent = new Intent(getContext(), MissedPersonDetailActivity.class);
                                    intent.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID, reportIds[idx]);
                                    intent.putExtra(MissedPersonDetailActivity.EXTRA_IS_ADMIN, true);
                                    startActivity(intent);
                                }
                            })
                            .setNegativeButton("Close", null)
                            .show();
                });
            } catch (Exception e) {
                if (getActivity() != null)
                    getActivity().runOnUiThread(() ->
                            android.widget.Toast.makeText(getContext(), "Sightings error: " + e.getMessage(), android.widget.Toast.LENGTH_SHORT).show());
            }
        }).start();
    }
}