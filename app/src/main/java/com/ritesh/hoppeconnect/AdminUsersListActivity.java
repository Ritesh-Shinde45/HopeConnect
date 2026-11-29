package com.ritesh.hoppeconnect;

import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AdminUsersListActivity extends AppCompatActivity {

    private static final String TAG = "AdminUsersListAct";

    private RecyclerView rv;
    private SwipeRefreshLayout swipeRefresh;
    private TextView txtCount, txtTitle;
    private EditText etSearch;

    private AdminUserAdapter adapter;
    private final List<UserModel> allUsers  = new ArrayList<>();
    private final List<UserModel> displayed = new ArrayList<>();

    private String filterMode  = "all";
    private String searchQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_users_list);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().getDecorView()
                    .setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }

        filterMode = getIntent().getStringExtra("filter");
        if (filterMode == null) filterMode = "all";

        txtTitle    = findViewById(R.id.tv_users_list_title);
        txtCount    = findViewById(R.id.tv_users_list_count);
        etSearch    = findViewById(R.id.et_search_users_list);
        rv          = findViewById(R.id.rv_users_list);
        swipeRefresh = findViewById(R.id.swipe_refresh_users_list);

        txtTitle.setText("suspended".equals(filterMode) ? "Blocked Users" : "All Users");

        findViewById(R.id.btn_back_users).setOnClickListener(v -> finish());

        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AdminUserAdapter(displayed, new AdminUserAdapter.Listener() {
            @Override public void onSuspend(UserModel u, int pos)  { setStatus(u, "suspended"); }
            @Override public void onActivate(UserModel u, int pos) { setStatus(u, "active");    }
            @Override public void onManageUser(UserModel u, int pos) {
                String[] actions = {"Promote to Police", "Promote to Admin", "Set as User", "Mark Email Verified"};
                new androidx.appcompat.app.AlertDialog.Builder(AdminUsersListActivity.this)
                        .setTitle("Manage: " + u.name)
                        .setItems(actions, (d, which) -> new Thread(() -> {
                            try {
                                Map<String, Object> up = new HashMap<>();
                                if (which == 0) { up.put("role", "police"); u.role = "police"; }
                                else if (which == 1) { up.put("role", "admin"); u.role = "admin"; }
                                else if (which == 2) { up.put("role", "user"); u.role = "user"; }
                                else { up.put("emailVerified", true); u.emailVerified = true; }
                                AwsApiClient.updateUser(u.id, up);
                                runOnUiThread(() -> {
                                    applyFilter();
                                    Toast.makeText(AdminUsersListActivity.this, "Updated " + u.name, Toast.LENGTH_SHORT).show();
                                });
                            } catch (Exception e) {
                                runOnUiThread(() -> Toast.makeText(AdminUsersListActivity.this, e.getMessage(), Toast.LENGTH_SHORT).show());
                            }
                        }).start())
                        .show();
            }
        });
        rv.setAdapter(adapter);

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                searchQuery = s.toString().trim().toLowerCase();
                applyFilter();
            }
            @Override public void afterTextChanged(Editable e) {}
        });

        swipeRefresh.setOnRefreshListener(this::load);
        load();
    }

    private void load() {
        swipeRefresh.setRefreshing(true);
        new Thread(() -> {
            try {
                List<JsonObject> userDocs = AwsApiClient.listUsers("", "");
                List<JsonObject> reportDocs = AwsApiClient.listCases("all", null, null, 200);

                Map<String, Integer> reportCount = new HashMap<>();
                for (JsonObject rdoc : reportDocs) {
                    String uid = AwsApiClient.str(rdoc, "userId", AwsApiClient.str(rdoc, "reportedBy", ""));
                    if (!uid.isEmpty()) reportCount.put(uid, reportCount.getOrDefault(uid, 0) + 1);
                }

                List<UserModel> list = new ArrayList<>();
                for (JsonObject doc : userDocs) {
                    UserModel u = AwsApiClient.toUserModel(doc);
                    u.reportCount = reportCount.getOrDefault(u.id, 0);
                    list.add(u);
                }

                runOnUiThread(() -> {
                    swipeRefresh.setRefreshing(false);
                    allUsers.clear();
                    allUsers.addAll(list);
                    applyFilter();
                });
            } catch (Exception e) {
                Log.e(TAG, "load error", e);
                runOnUiThread(() -> swipeRefresh.setRefreshing(false));
            }
        }).start();
    }

    private void applyFilter() {
        displayed.clear();
        for (UserModel u : allUsers) {
            boolean statusOk = "all".equals(filterMode) || u.status.equals(filterMode);
            boolean searchOk = searchQuery.isEmpty()
                    || u.name.toLowerCase().contains(searchQuery)
                    || u.email.toLowerCase().contains(searchQuery);
            if (statusOk && searchOk) displayed.add(u);
        }
        adapter.notifyDataSetChanged();
        txtCount.setText(displayed.size() + " user(s)");
    }

    private void setStatus(UserModel u, String newStatus) {
        new Thread(() -> {
            try {
                Map<String, Object> update = new HashMap<>();
                update.put("status", newStatus);
                boolean susp = "suspended".equalsIgnoreCase(newStatus) || "blocked".equalsIgnoreCase(newStatus);
                update.put("isBlocked", susp);
                update.put("blocked", susp);
                AwsApiClient.updateUser(u.id, update);
                u.status = newStatus;
                runOnUiThread(() -> {
                    applyFilter();
                    Toast.makeText(this, u.name + " is now " + newStatus, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                Log.e(TAG, "setStatus error", e);
                runOnUiThread(() ->
                        Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }
}