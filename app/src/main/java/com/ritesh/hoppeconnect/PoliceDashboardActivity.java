package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.chip.Chip;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import io.appwrite.Query;
import io.appwrite.services.Databases;

/**
 * Phase 2: In-App Police Command Portal for case triage, FIR verification,
 * official police report upload, and sighting/match actioning.
 */
public class PoliceDashboardActivity extends AppCompatActivity {

    public static final String PREFS             = "hoppe_prefs";
    public static final String KEY_STATION       = "police_station";
    public static final String KEY_BADGE         = "police_badge_id";

    private final List<ReportModel> allCases  = new ArrayList<>();
    private final List<ReportModel> displayed = new ArrayList<>();

    private PoliceCaseAdapter adapter;
    private CaseRepository caseRepo;
    private SwipeRefreshLayout swipeRefresh;
    private TextView tvStationBadge, tvKpiCritical, tvKpiPending, tvKpiSightings, tvEmpty;
    private String activeFilter = "all";
    private String stationName  = "Station Desk";
    private String badgeId      = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_police_dashboard);
        ThemeHelper.applyStatusBarAppearance(this, false);
        AppwriteService.init(this);
        caseRepo = CaseRepositoryFactory.create(this);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        stationName = prefs.getString(KEY_STATION, "Station Desk");
        badgeId     = prefs.getString(KEY_BADGE, "");

        bindViews();
        setupFilters();
        loadData();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadData();
    }

    private void bindViews() {
        tvStationBadge = findViewById(R.id.tvPoliceStationBadge);
        tvKpiCritical  = findViewById(R.id.tvKpiCritical);
        tvKpiPending   = findViewById(R.id.tvKpiPending);
        tvKpiSightings = findViewById(R.id.tvKpiSightings);
        tvEmpty        = findViewById(R.id.tvPoliceEmpty);
        swipeRefresh   = findViewById(R.id.policeSwipeRefresh);

        String badgeText = badgeId.isEmpty() ? stationName : stationName + " • Badge " + badgeId;
        badgeText += CloudConfig.isAwsEnabled(this) ? " • AWS" : " • Appwrite";
        tvStationBadge.setText(badgeText);

        findViewById(R.id.ivPoliceBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnPoliceUpload).setOnClickListener(v -> openOfficialUploadDialog());
        findViewById(R.id.btnPoliceCloud).setOnClickListener(v -> openCloudConfigDialog());
        findViewById(R.id.cardKpiSightings).setOnClickListener(v -> openSightingsAndCctvDialog());

        RecyclerView rv = findViewById(R.id.rvPoliceCases);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new PoliceCaseAdapter(this, displayed, new PoliceCaseAdapter.Listener() {
            @Override
            public void onVerifyFir(ReportModel model) {
                showVerifyFirDialog(model);
            }

            @Override
            public void onMarkFound(ReportModel model) {
                confirmMarkFound(model);
            }

            @Override
            public void onOpenDetail(ReportModel model) {
                ReportModelCache.put(model);
                Intent i = new Intent(PoliceDashboardActivity.this, MissedPersonDetailActivity.class);
                i.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID, model.id);
                i.putExtra(MissedPersonDetailActivity.EXTRA_IS_ADMIN, true);
                startActivity(i);
            }
        });
        rv.setAdapter(adapter);
        swipeRefresh.setOnRefreshListener(this::loadData);
    }

    private void setupFilters() {
        Chip cAll      = findViewById(R.id.chipPoliceAll);
        Chip cCritical = findViewById(R.id.chipPoliceCritical);
        Chip cPending  = findViewById(R.id.chipPolicePending);
        Chip cActive   = findViewById(R.id.chipPoliceActive);
        Chip cFound    = findViewById(R.id.chipPoliceFound);

        cAll.setOnClickListener(v -> { activeFilter = "all"; applyFilter(); });
        cCritical.setOnClickListener(v -> { activeFilter = "critical"; applyFilter(); });
        cPending.setOnClickListener(v -> { activeFilter = "pending"; applyFilter(); });
        cActive.setOnClickListener(v -> { activeFilter = "active"; applyFilter(); });
        cFound.setOnClickListener(v -> { activeFilter = "found"; applyFilter(); });
    }

    private void loadData() {
        if (swipeRefresh != null) swipeRefresh.setRefreshing(true);

        caseRepo.fetchCasesByStatus("all", 100, new CaseRepository.Callback<List<ReportModel>>() {
            @Override
            public void onSuccess(List<ReportModel> result) {
                PoliceUtils.sortByTriagePriority(result, System.currentTimeMillis());
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                    allCases.clear();
                    allCases.addAll(result);
                    updateKpis();
                    applyFilter();
                });
            }

            @Override
            public void onError(Exception error) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (swipeRefresh != null) swipeRefresh.setRefreshing(false);
                    Toast.makeText(PoliceDashboardActivity.this,
                            "Load failed: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });

        // Count pending sighting leads
        new Thread(() -> {
            try {
                Databases db = AppwriteService.getDatabases();
                long count = AppwriteHelper.listDocuments(
                        db, AppwriteService.DB_ID, AppwriteService.COL_SIGHTINGS,
                        java.util.Collections.singletonList(Query.Companion.equal("status", "pending"))
                ).getTotal();
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing() && tvKpiSightings != null) {
                        tvKpiSightings.setText(String.valueOf(count));
                    }
                });
            } catch (Exception ignored) {}
        }).start();
    }

    private void updateKpis() {
        long now = System.currentTimeMillis();
        int critical = 0;
        int pending = 0;
        for (ReportModel m : allCases) {
            String st = m.status != null ? m.status.toLowerCase(Locale.ROOT) : "pending";
            if ("pending".equals(st)) pending++;
            if (("active".equals(st) || "pending".equals(st))
                    && DateUtils.isWithinCritical72Hours(m.createdAt, now)) {
                critical++;
            }
        }
        tvKpiCritical.setText(String.valueOf(critical));
        tvKpiPending.setText(String.valueOf(pending));
    }

    private void applyFilter() {
        displayed.clear();
        long now = System.currentTimeMillis();
        for (ReportModel m : allCases) {
            String st = m.status != null ? m.status.toLowerCase(Locale.ROOT) : "pending";
            boolean match;
            switch (activeFilter) {
                case "critical":
                    match = ("active".equals(st) || "pending".equals(st))
                            && DateUtils.isWithinCritical72Hours(m.createdAt, now);
                    break;
                case "pending":
                    match = "pending".equals(st);
                    break;
                case "active":
                    match = "active".equals(st);
                    break;
                case "found":
                    match = "found".equals(st) || "resolved".equals(st);
                    break;
                default:
                    match = !"fake".equals(st) && !"rejected".equals(st);
                    break;
            }
            if (match) displayed.add(m);
        }
        adapter.notifyDataSetChanged();
        if (tvEmpty != null) {
            tvEmpty.setVisibility(displayed.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void showVerifyFirDialog(ReportModel model) {
        EditText etFir = new EditText(this);
        etFir.setHint("FIR / DD Entry # (optional)");
        etFir.setPadding(48, 28, 48, 24);

        new AlertDialog.Builder(this)
                .setTitle("Verify & Publish Case")
                .setMessage("Approve " + (model.name != null ? model.name : "this report")
                        + " as an active verified case from " + stationName + "?")
                .setView(etFir)
                .setPositiveButton("Verify & Publish", (d, w) -> {
                    String fir = etFir.getText().toString().trim();
                    verifyAndApproveCase(model, fir);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void verifyAndApproveCase(ReportModel model, String firNumber) {
        new Thread(() -> {
            try {
                Databases db = AppwriteService.getDatabases();
                String updatedDesc = PoliceUtils.formatOfficialFirDescription(
                        stationName, firNumber, model.description);
                Map<String, Object> update = new HashMap<>();
                update.put("status", "active");
                update.put("description", updatedDesc);
                AppwriteHelper.updateDocument(
                        db, AppwriteService.DB_ID, AppwriteService.COL_REPORTS, model.id, update);

                // Notify reporter if available
                if (model.userId != null && !model.userId.isEmpty()) {
                    try {
                        Map<String, Object> notif = new HashMap<>();
                        notif.put("userId", model.userId);
                        notif.put("type", "police_verified");
                        notif.put("title", "🚓 Police Verified: " + model.name);
                        notif.put("message", "Verified by " + stationName
                                + (firNumber.isEmpty() ? "" : " (FIR: " + firNumber + ")"));
                        notif.put("reportId", model.id);
                        notif.put("sentAt", new SimpleDateFormat("dd MMM yyyy, hh:mm a",
                                Locale.getDefault()).format(new Date()));
                        notif.put("isRead", false);
                        AppwriteHelper.createDocument(db, AppwriteService.DB_ID,
                                AppwriteService.COL_NOTIFICATIONS,
                                UUID.randomUUID().toString().replace("-", "").substring(0, 20),
                                notif);
                    } catch (Exception ignored) {}
                }

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    Toast.makeText(this, "Case verified & published", Toast.LENGTH_SHORT).show();
                    loadData();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) {
                        Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }

    private void confirmMarkFound(ReportModel model) {
        new AlertDialog.Builder(this)
                .setTitle("Mark Person Found")
                .setMessage("Confirm safe reunion for " + (model.name != null ? model.name : "this person") + "?")
                .setPositiveButton("Mark Found", (d, w) -> caseRepo.updateCaseStatus(
                        model.id, "found", new CaseRepository.Callback<Void>() {
                            @Override
                            public void onSuccess(Void unused) {
                                runOnUiThread(() -> {
                                    if (isDestroyed() || isFinishing()) return;
                                    Toast.makeText(PoliceDashboardActivity.this,
                                            "Marked as Found", Toast.LENGTH_SHORT).show();
                                    loadData();
                                });
                            }

                            @Override
                            public void onError(Exception error) {
                                runOnUiThread(() -> {
                                    if (!isDestroyed() && !isFinishing()) {
                                        Toast.makeText(PoliceDashboardActivity.this,
                                                "Update failed: " + error.getMessage(),
                                                Toast.LENGTH_SHORT).show();
                                    }
                                });
                            }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openOfficialUploadDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 24, 48, 12);

        EditText etFir = new EditText(this);
        etFir.setHint("FIR Number (e.g. FIR #204/2026)");
        box.addView(etFir);

        new AlertDialog.Builder(this)
                .setTitle("Upload Official Police Case")
                .setMessage("Reports uploaded by " + stationName + " are published immediately as active.")
                .setView(box)
                .setPositiveButton("Continue", (d, w) -> {
                    Intent i = new Intent(this, NewReportActivity.class);
                    i.putExtra(NewReportActivity.EXTRA_OFFICIAL_POLICE_MODE, true);
                    i.putExtra(NewReportActivity.EXTRA_POLICE_STATION, stationName);
                    i.putExtra(NewReportActivity.EXTRA_FIR_NUMBER, etFir.getText().toString().trim());
                    startActivity(i);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openCloudConfigDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 24, 48, 12);

        EditText etEndpoint = new EditText(this);
        etEndpoint.setHint("AWS API Gateway URL (leave blank for Appwrite)");
        etEndpoint.setText(CloudConfig.getAwsEndpoint(this));
        box.addView(etEndpoint);

        new AlertDialog.Builder(this)
                .setTitle("Cloud Backend Configuration")
                .setMessage("Current backend: " + (CloudConfig.isAwsEnabled(this) ? "AWS API Gateway" : "Appwrite Cloud"))
                .setView(box)
                .setPositiveButton("Use AWS API", (d, w) -> {
                    String url = etEndpoint.getText().toString().trim();
                    if (url.isEmpty()) {
                        Toast.makeText(this, "Enter an AWS API Gateway URL", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    CloudConfig.configureAws(this, url, true);
                    caseRepo = CaseRepositoryFactory.create(this);
                    String base = badgeId.isEmpty() ? stationName : stationName + " • Badge " + badgeId;
                    tvStationBadge.setText(base + " • AWS");
                    loadData();
                })
                .setNeutralButton("Use Appwrite", (d, w) -> {
                    CloudConfig.configureAws(this, etEndpoint.getText().toString().trim(), false);
                    caseRepo = CaseRepositoryFactory.create(this);
                    String base = badgeId.isEmpty() ? stationName : stationName + " • Badge " + badgeId;
                    tvStationBadge.setText(base + " • Appwrite");
                    loadData();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openSightingsAndCctvDialog() {
        Toast.makeText(this, "Loading sighting & CCTV leads…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                Databases db = AppwriteService.getDatabases();
                List<? extends io.appwrite.models.Document<?>> docs = AppwriteHelper.listDocuments(
                        db, AppwriteService.DB_ID, AppwriteService.COL_SIGHTINGS,
                        java.util.Arrays.asList(
                                Query.Companion.orderDesc("$createdAt"),
                                Query.Companion.limit(20)
                        )
                ).getDocuments();

                List<String> lines = new ArrayList<>();
                List<String> reportIds = new ArrayList<>();
                for (io.appwrite.models.Document<?> doc : docs) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> d = (Map<String, Object>) doc.getData();
                    String rName = d.get("reportName") != null ? d.get("reportName").toString() : "Unknown";
                    String loc = d.get("watcherLocation") != null ? d.get("watcherLocation").toString() : "Location N/A";
                    String who = d.get("watcherName") != null ? d.get("watcherName").toString() : "Watcher";
                    String st = d.get("status") != null ? d.get("status").toString() : "pending";
                    String rid = d.get("reportId") != null ? d.get("reportId").toString() : "";
                    lines.add("[" + st.toUpperCase(Locale.ROOT) + "] " + rName + " — " + loc + " (by " + who + ")");
                    reportIds.add(rid);
                }

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (lines.isEmpty()) {
                        new AlertDialog.Builder(this)
                                .setTitle("CCTV & Sighting Leads")
                                .setMessage("No sighting or CCTV leads recorded yet.")
                                .setPositiveButton("OK", null)
                                .show();
                        return;
                    }
                    new AlertDialog.Builder(this)
                            .setTitle("CCTV & Sighting Leads (" + lines.size() + ")")
                            .setItems(lines.toArray(new String[0]), (d, idx) -> {
                                String rid = reportIds.get(idx);
                                if (!rid.isEmpty()) {
                                    Intent i = new Intent(this, MissedPersonDetailActivity.class);
                                    i.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID, rid);
                                    i.putExtra(MissedPersonDetailActivity.EXTRA_IS_ADMIN, true);
                                    startActivity(i);
                                }
                            })
                            .setNegativeButton("Close", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) {
                        Toast.makeText(this, "Leads load failed: " + e.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }
}
