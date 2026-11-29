package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

public class MyReportsActivity extends AppCompatActivity {

    private static final String TAG = "MyReportsActivity";

    private RecyclerView recyclerView;
    private ProgressBar progressBar;
    private TextView tvEmpty;
    private ImageView ivBack;

    private ReportAdapter adapter;
    private final List<ReportModel> reports = new ArrayList<>();

    private String currentUserId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_reports);

        SharedPreferences prefs = getSharedPreferences("hoppe_prefs", MODE_PRIVATE);
        currentUserId = prefs.getString("logged_in_user_id", null);

        ivBack       = findViewById(R.id.ivBack);
        recyclerView = findViewById(R.id.myReportsRecyclerView);
        progressBar  = findViewById(R.id.progressBar);
        tvEmpty      = findViewById(R.id.emptyText);

        ivBack.setOnClickListener(v -> finish());

        StaggeredGridLayoutManager lm =
                new StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL);
        recyclerView.setLayoutManager(lm);

        adapter = new ReportAdapter(this, reports, model -> {
            ReportModelCache.put(model);
            Intent intent = new Intent(this, MissedPersonDetailActivity.class);
            intent.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID, model.id);
            startActivity(intent);
        });
        recyclerView.setAdapter(adapter);

        if (currentUserId == null) {
            tvEmpty.setVisibility(View.VISIBLE);
            tvEmpty.setText("Please log in to see your reports.");
            return;
        }

        loadMyReports();
    }

    private void loadMyReports() {
        progressBar.setVisibility(View.VISIBLE);

        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listCases("all", currentUserId, null, 100);
                List<ReportModel> loaded = new ArrayList<>();
                for (JsonObject doc : docs) {
                    loaded.add(AwsApiClient.toReportModel(doc));
                }

                runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    reports.clear();
                    reports.addAll(loaded);
                    adapter.notifyDataSetChanged();
                    tvEmpty.setVisibility(reports.isEmpty() ? View.VISIBLE : View.GONE);
                    if (reports.isEmpty()) {
                        tvEmpty.setText("You haven't submitted any reports yet.");
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "exception: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    tvEmpty.setVisibility(View.VISIBLE);
                    tvEmpty.setText("Failed to load reports.");
                    Toast.makeText(this, "Error loading reports", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }
}
