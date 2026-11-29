package com.ritesh.hoppeconnect;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AchievementFragment extends Fragment implements SearchableFragment {

    private static final String TAG = "AchievementFragment";

    private RecyclerView recyclerView;
    private LinearLayout emptyLayout;
    private TextView tvEmptyAchievement;
    private TextView tvTotalHelps, tvAchievementSubtitle;
    private TextView tvStatSightings, tvStatResolved, tvStatHelpers;
    private ProgressBar progressBar;
    private HelpAdapter adapter;

    private final List<HelpModel> allItems      = new ArrayList<>();
    private final List<HelpModel> displayedList = new ArrayList<>();
    private String searchQuery = "";

    public AchievementFragment() {}

    public static AchievementFragment newInstance() {
        return new AchievementFragment();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_achievements, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view,
                              @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        recyclerView          = view.findViewById(R.id.rvAchievements);
        emptyLayout           = view.findViewById(R.id.layoutEmptyAchievement);
        tvEmptyAchievement    = view.findViewById(R.id.tvEmptyAchievement);
        tvTotalHelps          = view.findViewById(R.id.tvTotalHelps);
        tvAchievementSubtitle = view.findViewById(R.id.tvAchievementSubtitle);
        tvStatSightings       = view.findViewById(R.id.tvStatSightings);
        tvStatResolved        = view.findViewById(R.id.tvStatResolved);
        tvStatHelpers         = view.findViewById(R.id.tvStatHelpers);
        progressBar           = view.findViewById(R.id.progressAchievement);

        adapter = new HelpAdapter(displayedList);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        recyclerView.setAdapter(adapter);

        loadAllHelps();
    }


    private void loadAllHelps() {
        showLoading(true);

        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listHelps(null, null, null);

                List<HelpModel> list      = new ArrayList<>();
                Set<String>     helperIds = new HashSet<>();
                int             resolved  = 0;

                for (JsonObject doc : docs) {
                    HelpModel h = new HelpModel();
                    h.id            = AwsApiClient.str(doc, "helpId", "");
                    h.watcherUserId = AwsApiClient.str(doc, "watcherUserId", AwsApiClient.str(doc, "helperId", ""));
                    h.watcherName   = AwsApiClient.str(doc, "watcherName", AwsApiClient.str(doc, "helperName", ""));
                    h.reportName    = AwsApiClient.str(doc, "reportName", "");
                    h.reportId      = AwsApiClient.str(doc, "reportId", "");
                    h.resolvedAt    = AwsApiClient.str(doc, "resolvedAt", "");
                    h.message       = AwsApiClient.str(doc, "message", AwsApiClient.str(doc, "description", ""));
                    list.add(h);

                    if (!h.resolvedAt.isEmpty()) resolved++;

                    if (!h.watcherUserId.isEmpty()) helperIds.add(h.watcherUserId);
                }

                final int finalResolved = resolved;
                final int finalHelpers  = helperIds.size();
                // "Sightings" = total help records submitted (resolved or not)
                final int finalSightings = list.size();
                // "Total" in the hero = resolved cases only (the real impact number)
                final int finalTotal     = resolved;

                if (getActivity() == null) return;
                getActivity().runOnUiThread(() -> {
                    showLoading(false);
                    allItems.clear();
                    allItems.addAll(list);

                    if (tvTotalHelps != null)
                        tvTotalHelps.setText(String.valueOf(finalTotal));
                    if (tvAchievementSubtitle != null)
                        tvAchievementSubtitle.setText("missing persons helped find their families");

                    if (tvStatSightings != null)
                        tvStatSightings.setText(String.valueOf(finalSightings));
                    if (tvStatResolved  != null)
                        tvStatResolved.setText(String.valueOf(finalResolved));
                    if (tvStatHelpers   != null)
                        tvStatHelpers.setText(String.valueOf(finalHelpers));

                    applyFilter();
                });

            } catch (Exception e) {
                Log.e(TAG, "loadAllHelps: " + e.getMessage(), e);
                if (getActivity() != null)
                    getActivity().runOnUiThread(() ->
                            showEmpty("Could not load achievements"));
            }
        }).start();
    }

    private void applyFilter() {
        displayedList.clear();
        if (searchQuery.isEmpty()) {
            displayedList.addAll(allItems);
        } else {
            String q = searchQuery.toLowerCase();
            for (HelpModel h : allItems) {
                if ((h.reportName  != null && h.reportName.toLowerCase().contains(q)) ||
                        (h.watcherName != null && h.watcherName.toLowerCase().contains(q))) {
                    displayedList.add(h);
                }
            }
        }
        adapter.notifyDataSetChanged();

        boolean empty = displayedList.isEmpty();
        if (emptyLayout  != null) emptyLayout.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (recyclerView != null) recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void showLoading(boolean loading) {
        if (progressBar != null)
            progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void showEmpty(String msg) {
        showLoading(false);
        if (tvEmptyAchievement != null) tvEmptyAchievement.setText(msg);
        if (emptyLayout        != null) emptyLayout.setVisibility(View.VISIBLE);
        if (recyclerView       != null) recyclerView.setVisibility(View.GONE);
    }

    @Override
    public void onSearch(String query) {
        searchQuery = (query == null) ? "" : query.trim();
        applyFilter();
    }
}