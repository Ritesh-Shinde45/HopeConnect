package com.ritesh.hoppeconnect;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.imageview.ShapeableImageView;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final String TAG   = "MainActivity";
    private static final String PREFS = "hoppe_prefs";
    private static final String KEY_UID  = "logged_in_user_id";
    private static final String KEY_ROLE = "logged_in_role";

    private ActivityResultLauncher<String[]> permissionLauncher;

   
    private MaterialButton btnAllCases, btnMissing, btnFound,
            btnChildren, btnAdults, btnElderly;
    private MaterialButton selectedFilterButton;

   
    private BottomNavigationView bottomNav;
    private EditText   searchBar;
    private Button     btnReadMore;
    private TextView   txtMissingCases;
    private ShapeableImageView profileImage;
    private TextView   userName;
    private ImageButton btnNotification;
    private ImageView homeProgressBar;

   
    private TextView tvStatActive, tvStatFound, tvStatHelps;

   
    private TextView tvTotalHelps, tvAchievementSubtitle;

   
    private Button btnShareApp;

   
    private RecyclerView casesRecyclerView;
    private ReportAdapter caseAdapter;
    private final List<ReportModel> caseList = new ArrayList<>();

    private String storagePermission;
    private long backPressedTime = 0;

   
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        storagePermission = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String uid  = prefs.getString(KEY_UID, null);
        String role = prefs.getString(KEY_ROLE, "user");

        if (uid == null) {
            Intent i = new Intent(this, LoginActivity.class);
            i.putExtra("explicit_login", true);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
            return;
        }

        if ("admin".equals(role)) {
            Intent i = new Intent(this, AdminDashboardActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
            return;
        }

        proceedToInitUI();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bottomNav != null) bottomNav.setSelectedItemId(R.id.nav_home);
        loadUserProfile();
        SystemNotificationHelper.syncAndNotifyAsync(this);
    }


   
    private void proceedToInitUI() {
        checkIfUserIsBlocked();
        setContentView(R.layout.activity_main);
        ThemeHelper.applyStatusBarAppearance(this, true);
        registerPermissionLauncher();
        SystemNotificationHelper.ensureChannels(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !SystemNotificationHelper.hasPostPermission(this)
                && permissionLauncher != null) {
            permissionLauncher.launch(new String[]{Manifest.permission.POST_NOTIFICATIONS});
        }
        NotificationSyncJobService.schedulePeriodic(this);
        initializeViews();
        setupCasesRecyclerView();
        setupFilterButtons();
        setupBottomNavigation();
        setupSearchBar();
        setupPromoCard();
        setupBackPress();
        setupShareButton();
        loadUserProfile();
        loadApprovedCases("all", null);
        loadHomeStats();          
        cleanupOldFoundReports();
    }

    private void initializeViews() {
        btnAllCases = findViewById(R.id.btnAllCases);
        btnMissing  = findViewById(R.id.btnMissing);
        btnFound    = findViewById(R.id.btnFound);
        btnChildren = findViewById(R.id.btnChildren);
        btnAdults   = findViewById(R.id.btnAdults);
        btnElderly  = findViewById(R.id.btnElderly);

        bottomNav         = findViewById(R.id.bottomNav);
        searchBar         = findViewById(R.id.searchBar);
        btnReadMore       = findViewById(R.id.btnReadMore);
        txtMissingCases   = findViewById(R.id.txtMissingCases);
        profileImage      = findViewById(R.id.profileImage);
        userName          = findViewById(R.id.userName);
        btnNotification   = findViewById(R.id.btnNotification);
        homeProgressBar   = findViewById(R.id.homeProgressBar);
        casesRecyclerView = findViewById(R.id.casesRecyclerView);

       
        tvStatActive = findViewById(R.id.tvStatActive);
        tvStatFound  = findViewById(R.id.tvStatFound);
        tvStatHelps  = findViewById(R.id.tvStatHelps);

       
        tvTotalHelps          = findViewById(R.id.tvTotalHelps);
        tvAchievementSubtitle = findViewById(R.id.tvAchievementSubtitle);

       
        btnShareApp = findViewById(R.id.btnShareApp);

        selectedFilterButton = btnAllCases;

        TextView txtSeeAll      = findViewById(R.id.txtSeeAll);
        TextView txtSeeAllCases = findViewById(R.id.txtSeeAllCases);
        if (profileImage != null) {
            profileImage.setOnClickListener(v -> startActivity(new Intent(this, ProfileActivity.class)));
        }
        if (txtSeeAll      != null) txtSeeAll.setOnClickListener(v -> openExplore());
        if (txtSeeAllCases != null) txtSeeAllCases.setOnClickListener(v -> openExplore());

        if (btnNotification != null)
            btnNotification.setOnClickListener(v ->
                    startActivity(new Intent(this, NotificationActivity.class)));
    }



   
    private void setupShareButton() {
        if (btnShareApp == null) return;
        btnShareApp.setOnClickListener(v -> {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_SUBJECT, "HopeConnect – Help find missing people");
            share.putExtra(Intent.EXTRA_TEXT,
                    "I'm using HopeConnect to help reunite missing persons with their families. "
                            + "Join me and make a difference!\n\n"
                            + "https://github.com/Ritesh-Shinde45/HopeConnect-App/releases/download/v1.0.0/HopeConnect.apk");
            startActivity(Intent.createChooser(share, "Share HopeConnect via"));
        });
    }


    private void loadHomeStats() {
        new Thread(() -> {
            try {
                List<JsonObject> allCases = AwsApiClient.listCases("all", null, null, 200);
                int activeCount = 0;
                int foundCount = 0;
                for (JsonObject c : allCases) {
                    String st = AwsApiClient.str(c, "status", "").toLowerCase();
                    if ("active".equals(st)) activeCount++;
                    else if ("found".equals(st) || "resolved".equals(st)) foundCount++;
                }
                final int fa = activeCount;
                final int ff = foundCount;
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (tvStatActive != null) tvStatActive.setText(String.valueOf(fa));
                    if (tvStatFound != null) tvStatFound.setText(String.valueOf(ff));
                });
            } catch (Exception e) {
                Log.w(TAG, "stats cases: " + e.getMessage());
            }
        }).start();

        new Thread(() -> {
            try {
                long count = AwsApiClient.listHelps(null, null, null).size();
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (tvStatHelps  != null) tvStatHelps.setText(String.valueOf(count));
                    if (tvTotalHelps != null) tvTotalHelps.setText(String.valueOf(count));
                    if (tvAchievementSubtitle != null)
                        tvAchievementSubtitle.setText(getString(R.string.home_missing_persons_helped));
                });
            } catch (Exception e) {
                Log.w(TAG, "stats helps: " + e.getMessage());
            }
        }).start();
    }

   
    private void setupCasesRecyclerView() {
        if (casesRecyclerView == null) return;
        casesRecyclerView.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        caseAdapter = new ReportAdapter(this, caseList, model -> {
            ReportModelCache.put(model);
            Intent intent = new Intent(this, MissedPersonDetailActivity.class);
            intent.putExtra(MissedPersonDetailActivity.EXTRA_REPORT_ID, model.id);
            startActivity(intent);
        });
        casesRecyclerView.setAdapter(caseAdapter);
    }

    private void openExplore() {
        Intent i = new Intent(this, ExploreActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        startActivity(i);
    }

   
    private void setupBackPress() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                long now = System.currentTimeMillis();
                if (now - backPressedTime < 2000) {
                    finishAffinity();
                } else {
                    backPressedTime = now;
                    Toast.makeText(MainActivity.this,
                            "Press back again to exit", Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void registerPermissionLauncher() {
        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> Log.d(TAG, "permissions: " + result));
    }

   
    private void loadUserProfile() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String userId = prefs.getString(KEY_UID, null);

        String cached = prefs.getString("user_display_name", "");
        if (!cached.isEmpty() && userName != null)
            userName.setText(getString(R.string.home_hi_user, cached));

        if (userId == null) return;

        new Thread(() -> {
            try {
                JsonObject user = AwsApiClient.getUser(userId);
                String name = AwsApiClient.str(user, "name", "User");
                if (name.isEmpty()) name = "User";
                prefs.edit().putString("user_display_name", name).apply();

                final String finalName = name;
                final String url = AwsApiClient.resolveMediaUrl(
                        AwsApiClient.str(user, "profilePhotoUrl", AwsApiClient.str(user, "photoId", "")));

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (userName != null) userName.setText(getString(R.string.home_hi_user, finalName));

                    if (!url.isEmpty() && profileImage != null) {
                        Glide.with(MainActivity.this)
                                .load(url)
                                .circleCrop()
                                .placeholder(R.drawable.person_placeholder)
                                .error(R.drawable.person_placeholder)
                                .into(profileImage);
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "loadUserProfile: " + e.getMessage(), e);
            }
        }).start();
    }

   
    private void cleanupOldFoundReports() {
        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listCases("found", null, null, 100);
                long sevenDaysMs = 7L * 24 * 60 * 60 * 1000;
                long now         = System.currentTimeMillis();

                for (JsonObject doc : docs) {
                    String id = AwsApiClient.str(doc, "reportId", "");
                    long createdMs = AwsApiClient.longVal(doc, "createdAt");
                    if (id.isEmpty() || createdMs <= 0) continue;
                    if (now - createdMs >= sevenDaysMs) {
                        try {
                            AwsApiClient.deleteCase(id);
                            Log.d("Cleanup", "Deleted found report: " + id);
                        } catch (Exception docEx) {
                            Log.w("Cleanup", "Skip doc " + id + ": " + docEx.getMessage());
                        }
                    }
                }
            } catch (Exception e) {
                Log.w("Cleanup", "cleanupOldFoundReports: " + e.getMessage());
            }
        }).start();
    }

    private void loadApprovedCases(String filterType, String filterValue) {
        if (homeProgressBar != null) {
            Glide.with(this)
                    .asGif()
                    .load(R.raw.loading)
                    .into(homeProgressBar);
        }
        new Thread(() -> {
            try {
                List<JsonObject> raw = AwsApiClient.listCases("all", null, null, 100);
                List<ReportModel> fresh = new ArrayList<>();
                for (JsonObject doc : raw) {
                    ReportModel m = AwsApiClient.toReportModel(doc);
                    String st = m.status != null ? m.status.toLowerCase() : "";
                    if (!"active".equals(st) && !"found".equals(st)) continue;

                    if ("missing".equals(filterType)) {
                        if (!"active".equals(st)) continue;
                    } else if ("found".equals(filterType)) {
                        if (!"found".equals(st)) continue;
                    } else if ("ageGroup".equals(filterType) && filterValue != null) {
                        if (!"active".equals(st)) continue;
                        if ("Children".equals(filterValue) && m.age > 17) continue;
                        if ("Adults".equals(filterValue) && (m.age < 18 || m.age > 59)) continue;
                        if ("Elderly".equals(filterValue) && m.age < 60) continue;
                    }
                    fresh.add(m);
                }
                fresh.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    if (homeProgressBar != null) homeProgressBar.setVisibility(View.GONE);
                    caseList.clear();
                    caseList.addAll(fresh);
                    if (caseAdapter != null) caseAdapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                Log.e(TAG, "loadApprovedCases exception: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    if (homeProgressBar != null) homeProgressBar.setVisibility(View.GONE);
                });
            }
        }).start();
    }




    private void setupSearchBar() {
        if (searchBar == null) return;

        // Search on keyboard Search/Done button press
        searchBar.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                    || (event != null
                    && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                    && event.getAction() == android.view.KeyEvent.ACTION_DOWN)) {

                String q = searchBar.getText().toString().trim();

                // Hide keyboard after search
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager)
                                getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(searchBar.getWindowToken(), 0);

                if (q.isEmpty()) {
                    loadApprovedCases("all", null);
                } else {
                    searchApprovedCases(q);
                }
                return true;
            }
            return false;
        });

        // Clear search when text is deleted back to empty
        searchBar.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (s.toString().trim().isEmpty()) {
                    loadApprovedCases("all", null);
                }
            }
        });
    }

    private void searchApprovedCases(String query) {
        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listCases("all", null, query, 40);
                List<ReportModel> found = new ArrayList<>();
                for (JsonObject doc : docs) {
                    ReportModel m = AwsApiClient.toReportModel(doc);
                    if ("active".equalsIgnoreCase(m.status) || "found".equalsIgnoreCase(m.status)) {
                        found.add(m);
                    }
                }
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    caseList.clear();
                    caseList.addAll(found);
                    if (caseAdapter != null) caseAdapter.notifyDataSetChanged();
                });
            } catch (Exception e) {
                Log.e(TAG, "searchApprovedCases: " + e.getMessage(), e);
            }
        }).start();
    }

   
    private void setupFilterButtons() {
        List<MaterialButton> all = new ArrayList<>();
        all.add(btnAllCases); all.add(btnMissing); all.add(btnFound);
        all.add(btnChildren); all.add(btnAdults);  all.add(btnElderly);

        btnAllCases.setOnClickListener(v -> {
            selectFilter(btnAllCases, all);
            if (txtMissingCases != null) txtMissingCases.setText(getString(R.string.home_approved_cases));
            loadApprovedCases("all", null);
        });
        btnMissing.setOnClickListener(v -> {
            selectFilter(btnMissing, all);
            if (txtMissingCases != null) txtMissingCases.setText(getString(R.string.home_active_missing_cases));
            loadApprovedCases("missing", null);
        });
        btnFound.setOnClickListener(v -> {
            selectFilter(btnFound, all);
            if (txtMissingCases != null) txtMissingCases.setText(getString(R.string.home_found_cases));
            loadApprovedCases("found", null);
        });
        btnChildren.setOnClickListener(v -> {
            selectFilter(btnChildren, all);
            if (txtMissingCases != null) txtMissingCases.setText(getString(R.string.home_children_cases));
            loadApprovedCases("ageGroup", "Children");
        });
        btnAdults.setOnClickListener(v -> {
            selectFilter(btnAdults, all);
            if (txtMissingCases != null) txtMissingCases.setText(getString(R.string.home_adults_cases));
            loadApprovedCases("ageGroup", "Adults");
        });
        btnElderly.setOnClickListener(v -> {
            selectFilter(btnElderly, all);
            if (txtMissingCases != null) txtMissingCases.setText(getString(R.string.home_elderly_cases));
            loadApprovedCases("ageGroup", "Elderly");
        });
    }

    private void selectFilter(MaterialButton selected, List<MaterialButton> all) {
        int unselectedBg = ContextCompat.getColor(this, R.color.white);
        for (MaterialButton b : all) {
            if (b == null) continue;
            b.setBackgroundColor(unselectedBg);
            b.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            b.setStrokeColor(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.filter_border)));
            b.setIconTint(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.text_secondary)));
        }
        if (selected == null) return;
        selected.setBackgroundColor(ContextCompat.getColor(this, R.color.filter_bg_selected));
        selected.setTextColor(ContextCompat.getColor(this, R.color.filter_text_selected));
        selected.setStrokeColor(ColorStateList.valueOf(Color.TRANSPARENT));
        selected.setIconTint(ColorStateList.valueOf(
                selected.getId() == R.id.btnAllCases
                        ? ContextCompat.getColor(this,  R.color.fire_orange)
                        : ContextCompat.getColor(this, R.color.filter_icon_selected)));
        selectedFilterButton = selected;
    }

   
    private void setupBottomNavigation() {
        if (bottomNav == null) return;
        bottomNav.setSelectedItemId(R.id.nav_home);
        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) return true;

            Intent i = null;
            if      (id == R.id.nav_explore)   i = new Intent(this, ExploreActivity.class);
            else if (id == R.id.nav_chat)       i = new Intent(this, ChatsActivity.class);
            else if (id == R.id.nav_profile)    i = new Intent(this, ProfileActivity.class);
            else if (id == R.id.nav_new_report) {
                startActivity(new Intent(this, NewReportActivity.class));
                return true;
            }

            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                startActivity(i);
            }
            return true;
        });
    }

   
    private void checkIfUserIsBlocked() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String userId = prefs.getString(KEY_UID, null);
        if (userId == null) return;

        new Thread(() -> {
            try {
                JsonObject user = AwsApiClient.getUser(userId);
                String status = AwsApiClient.str(user, "status", "active");
                boolean blocked = AwsApiClient.boolVal(user, "isBlocked") || AwsApiClient.boolVal(user, "blocked");

                if ("suspended".equalsIgnoreCase(status) || blocked) {
                    runOnUiThread(this::forceLogoutBlocked);
                }
            } catch (Exception e) {
                Log.w(TAG, "checkIfUserIsBlocked: " + e.getMessage());
            }
        }).start();
    }

    private void forceLogoutBlocked() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        prefs.edit().clear().apply();

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Account Suspended")
                .setMessage("Your account has been suspended by an administrator. "
                        + "You no longer have access to HopeConnect.")
                .setCancelable(false)
                .setPositiveButton("OK", (d, w) -> {
                    Intent i = new Intent(this, LoginActivity.class);
                    i.putExtra("explicit_login", true);
                    i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                    finish();
                })
                .show();
    }

   
    private void setupPromoCard() {
        if (btnReadMore != null)
            btnReadMore.setOnClickListener(v ->
                    startActivity(new Intent(this, TechnologyWithHumanityActivity.class)));
    }
}