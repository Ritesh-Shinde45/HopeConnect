package com.ritesh.hoppeconnect;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.ImageView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.switchmaterial.SwitchMaterial;

public class NotificationsActivity extends AppCompatActivity {

    private ImageView ivBack;
    private SwitchMaterial switchAllNotifications, switchNewPosts, switchComments,
            switchEvents, switchEmailDigest, switchPromotional;

    private SharedPreferences preferences;
    private static final String PREFS_NAME = "NotificationPrefs";
    private boolean suppressListeners = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notifications);

        initializeViews();
        loadNotificationSettings();
        setupClickListeners();
    }

    private void initializeViews() {
        ivBack = findViewById(R.id.ivBack);
        switchAllNotifications = findViewById(R.id.switchAllNotifications);
        switchNewPosts = findViewById(R.id.switchNewPosts);
        switchComments = findViewById(R.id.switchComments);
        switchEvents = findViewById(R.id.switchEvents);
        switchEmailDigest = findViewById(R.id.switchEmailDigest);
        switchPromotional = findViewById(R.id.switchPromotional);

        preferences = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }

    private void loadNotificationSettings() {
        suppressListeners = true;
        boolean allEnabled = preferences.getBoolean("all_notifications", true);
        switchAllNotifications.setChecked(allEnabled);
        switchNewPosts.setChecked(preferences.getBoolean("new_posts", true));
        switchComments.setChecked(preferences.getBoolean("comments", true));
        switchEvents.setChecked(preferences.getBoolean("events", true));
        switchEmailDigest.setChecked(preferences.getBoolean("email_digest", false));
        switchPromotional.setChecked(preferences.getBoolean("promotional", false));
        switchNewPosts.setEnabled(allEnabled);
        switchComments.setEnabled(allEnabled);
        switchEvents.setEnabled(allEnabled);
        suppressListeners = false;
    }

    private void setupClickListeners() {
        ivBack.setOnClickListener(v -> onBackPressed());

       
        switchAllNotifications.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressListeners) return;
            suppressListeners = true;
            savePreference("all_notifications", isChecked);

           
            if (!isChecked) {
                switchNewPosts.setChecked(false);
                switchComments.setChecked(false);
                switchEvents.setChecked(false);
                savePreference("new_posts", false);
                savePreference("comments", false);
                savePreference("events", false);
            }

           
            switchNewPosts.setEnabled(isChecked);
            switchComments.setEnabled(isChecked);
            switchEvents.setEnabled(isChecked);
            suppressListeners = false;
        });

       
        switchNewPosts.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressListeners) return;
            savePreference("new_posts", isChecked);
            updateMasterSwitch();
        });

       
        switchComments.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressListeners) return;
            savePreference("comments", isChecked);
            updateMasterSwitch();
        });

       
        switchEvents.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressListeners) return;
            savePreference("events", isChecked);
            updateMasterSwitch();
        });

       
        switchEmailDigest.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressListeners) return;
            savePreference("email_digest", isChecked);
        });

       
        switchPromotional.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (suppressListeners) return;
            savePreference("promotional", isChecked);
        });
    }

    private void updateMasterSwitch() {
        suppressListeners = true;
        boolean anyEnabled = switchNewPosts.isChecked() ||
                switchComments.isChecked() ||
                switchEvents.isChecked();

        if (!anyEnabled && switchAllNotifications.isChecked()) {
            switchAllNotifications.setChecked(false);
            savePreference("all_notifications", false);
            switchNewPosts.setEnabled(false);
            switchComments.setEnabled(false);
            switchEvents.setEnabled(false);
        } else if (anyEnabled && !switchAllNotifications.isChecked()) {
            switchAllNotifications.setChecked(true);
            savePreference("all_notifications", true);
        }
        suppressListeners = false;
    }

    private void savePreference(String key, boolean value) {
        SharedPreferences.Editor editor = preferences.edit();
        editor.putBoolean(key, value);
        editor.apply();

       
       
       
    }

   
    private void syncNotificationSettings(String key, boolean value) {
       
       
        
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        finish();
    }
}