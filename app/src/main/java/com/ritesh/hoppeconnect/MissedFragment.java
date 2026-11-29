package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;

import com.google.android.material.chip.Chip;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class MissedFragment extends Fragment implements SearchableFragment {

    private static final String TAG = "MissedFragment";

    private androidx.recyclerview.widget.RecyclerView recyclerView;
    private ProgressBar progressBar;
    private TextView    tvEmpty, tvResultCount;
    private ReportAdapter adapter;

    private final List<ReportModel> allReports     = new ArrayList<>();
    private final List<ReportModel> visibleReports = new ArrayList<>();

    private String searchQuery  = "";
    private String activeFilter = "all";

    private Chip chipAll, chipMissing, chipFound,
            chipChildren, chipAdults, chipElderly,
            chipMale, chipFemale;

    public MissedFragment() {}

    public static MissedFragment newInstance() {
        return new MissedFragment();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_missed, container, false);

        recyclerView  = v.findViewById(R.id.missedRecyclerView);
        progressBar   = v.findViewById(R.id.progressBar);
        tvEmpty       = v.findViewById(R.id.emptyText);
        tvResultCount = v.findViewById(R.id.tvResultCount);

        chipAll      = v.findViewById(R.id.chipAll);
        chipMissing  = v.findViewById(R.id.chipMissing);
        chipFound    = v.findViewById(R.id.chipFound);
        chipChildren = v.findViewById(R.id.chipChildren);
        chipAdults   = v.findViewById(R.id.chipAdults);
        chipElderly  = v.findViewById(R.id.chipElderly);
        chipMale     = v.findViewById(R.id.chipMale);
        chipFemale   = v.findViewById(R.id.chipFemale);


        int offsetDp = 100;
        int gapDp    = 0;

        float density = getResources().getDisplayMetrics().density;
        int offsetPx  = (int) (offsetDp * density);
        int gapPx     = (int) (gapDp    * density);

        StaggeredGridLayoutManager staggered =
                new StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL);
        staggered.setGapStrategy(
                StaggeredGridLayoutManager.GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS);
        recyclerView.setLayoutManager(staggered);
        recyclerView.addItemDecoration(
                new StaggeredOffsetItemDecoration(offsetPx, gapPx));

        adapter = new ReportAdapter(requireContext(), visibleReports, model -> {
            ReportModelCache.put(model);
            Intent intent = new Intent(requireContext(),
                    MissedPersonDetailActivity.class);
            intent.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID,
                    model.id);
            requireContext().startActivity(intent);
        });
        recyclerView.setAdapter(adapter);

        setupChipListeners();
        loadByFilter("all");

        return v;
    }

   
    private void setupChipListeners() {
        if (chipAll      != null) chipAll.setOnClickListener(x      -> loadByFilter("all"));
        if (chipMissing  != null) chipMissing.setOnClickListener(x  -> loadByFilter("missing"));
        if (chipFound    != null) chipFound.setOnClickListener(x    -> loadByFilter("found"));
        if (chipChildren != null) chipChildren.setOnClickListener(x -> loadByFilter("children"));
        if (chipAdults   != null) chipAdults.setOnClickListener(x   -> loadByFilter("adults"));
        if (chipElderly  != null) chipElderly.setOnClickListener(x  -> loadByFilter("elderly"));
        if (chipMale     != null) chipMale.setOnClickListener(x     -> loadByFilter("male"));
        if (chipFemale   != null) chipFemale.setOnClickListener(x   -> loadByFilter("female"));
    }

   
    private void loadByFilter(String filter) {
        activeFilter = filter;
        allReports.clear();
        visibleReports.clear();

        if (progressBar   != null) progressBar.setVisibility(View.VISIBLE);
        if (tvEmpty       != null) tvEmpty.setVisibility(View.GONE);
        if (tvResultCount != null) tvResultCount.setText("Loading...");
        if (adapter       != null) adapter.notifyDataSetChanged();

        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listCases("all", null, null, 150);
                final List<ReportModel> parsed = new ArrayList<>();

                for (JsonObject doc : docs) {
                    ReportModel rm = AwsApiClient.toReportModel(doc);
                    String st = rm.status != null ? rm.status.toLowerCase() : "";
                    if (!"active".equals(st) && !"found".equals(st)) {
                        continue;
                    }
                    switch (filter) {
                        case "missing":
                            if (!"active".equals(st)) continue;
                            break;
                        case "found":
                            if (!"found".equals(st)) continue;
                            break;
                        case "children":
                            if (!"active".equals(st) || rm.age > 17) continue;
                            break;
                        case "adults":
                            if (!"active".equals(st) || rm.age < 18 || rm.age > 59) continue;
                            break;
                        case "elderly":
                            if (!"active".equals(st) || rm.age < 60) continue;
                            break;
                        case "male":
                            if (!"active".equals(st) || !"Male".equalsIgnoreCase(rm.gender)) continue;
                            break;
                        case "female":
                            if (!"active".equals(st) || !"Female".equalsIgnoreCase(rm.gender)) continue;
                            break;
                        default:
                            break;
                    }
                    parsed.add(rm);
                }
                parsed.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));

                if (!isAdded() || getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    if (!isAdded() || getView() == null) return;
                    if (progressBar != null) progressBar.setVisibility(View.GONE);
                    allReports.clear();
                    allReports.addAll(parsed);
                    applySearch();
                });
            } catch (Exception e) {
                Log.e(TAG, "loadByFilter AWS error: " + e.getMessage(), e);
                if (isAdded() && getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        if (!isAdded() || getView() == null) return;
                        if (progressBar != null) progressBar.setVisibility(View.GONE);
                        if (tvEmpty != null) {
                            tvEmpty.setText("Error loading reports");
                            tvEmpty.setVisibility(View.VISIBLE);
                        }
                        if (tvResultCount != null) tvResultCount.setText("0 report(s) found");
                    });
                }
            }
        }).start();
    }

   
    private void applySearch() {
        visibleReports.clear();
        String q = searchQuery.trim().toLowerCase();

        for (ReportModel r : allReports) {
            if (q.isEmpty()) {
                visibleReports.add(r);
            } else {
                boolean match =
                        (r.name != null
                                && r.name.toLowerCase().contains(q)) ||
                                (r.description != null
                                        && r.description.toLowerCase().contains(q)) ||
                                (r.missingSince != null
                                        && r.missingSince.toLowerCase().contains(q));
                if (match) visibleReports.add(r);
            }
        }

        adapter.notifyDataSetChanged();

        boolean empty = visibleReports.isEmpty();
        if (tvEmpty != null) {
            tvEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
            if (empty) tvEmpty.setText("No reports found");
        }
        if (recyclerView != null)
            recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (tvResultCount != null)
            tvResultCount.setText(visibleReports.size() + " report(s) found");
    }

    @Override
    public void onSearch(String query) {
        searchQuery = query == null ? "" : query.trim();
        applySearch();
    }

   
    public static ReportModel parseDocument(String docId,
                                            Map<String, Object> data) {
        return parseDocument(docId, data, null);
    }

   
    public static ReportModel parseDocument(String docId,
                                            Map<String, Object> data,
                                            String createdAtIso) {
        ReportModel rm = new ReportModel();
        rm.id = docId;

        rm.name              = str(data, "name",              "Unknown");
        rm.gender            = str(data, "gender",            "");
        rm.missingSince      = str(data, "missingSince",      "");
        rm.contact           = str(data, "contact",           "");
        rm.emergencyContact1 = str(data, "emergencyContact1", "");
        rm.emergencyContact2 = str(data, "emergencyContact2", "");
        rm.emergencyContact3 = str(data, "emergencyContact3", "");
        rm.description       = str(data, "description",       "");
        rm.status            = str(data, "status",            "pending");
        rm.userId            = str(data, "userId",            "");
        rm.locationLat       = str(data, "locationLat",       "");
        rm.locationLng       = str(data, "locationLng",       "");
        rm.documentUrl       = str(data, "documentUrl",       "");

       
        Object ageObj = data.get("age");
        if (ageObj instanceof Number) {
            rm.age = ((Number) ageObj).intValue();
        } else if (ageObj != null) {
            try { rm.age = Integer.parseInt(ageObj.toString()); }
            catch (Exception ignored) {}
        }

       
        Object timeObj = data.get("createdAt");
        if (timeObj instanceof Number) {
            rm.createdAt = ((Number) timeObj).longValue();
        }

       
                                if (rm.createdAt == 0 && createdAtIso != null
                && !createdAtIso.isEmpty()) {
            rm.createdAt = DateUtils.parseIsoMillis(createdAtIso);
        }

       
        Object pf = data.get("photoUrls");
        if (pf instanceof List) {
            List<?> pL = (List<?>) pf;
            List<String> urls = new ArrayList<>();
            for (int i = 0; i < pL.size(); i++) {
                Object u = pL.get(i);
                if (u != null) {
                    urls.add(AwsApiClient.resolveMediaUrl(u.toString()));
                }
            }
            rm.photoUrls = urls;
        }

        return rm;
    }

    private static String str(Map<String, Object> data,
                              String key, String fallback) {
        Object v = data.get(key);
        return (v != null && !v.toString().isEmpty())
                ? v.toString() : fallback;
    }
}