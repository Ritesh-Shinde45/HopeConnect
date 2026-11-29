package com.ritesh.hoppeconnect;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.ritesh.hoppeconnect.databinding.ActivityChangePasswordBinding;

public class ChangePasswordActivity extends AppCompatActivity {

    private static final String TAG   = "ChangePassword";
    private static final String PREFS = "hoppe_prefs";

    private ActivityChangePasswordBinding binding;
    private String currentUserId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChangePasswordBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        currentUserId = prefs.getString("logged_in_user_id", null);
        if (currentUserId == null) {
            Toast.makeText(this, "Not logged in", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        binding.ivBack.setOnClickListener(v -> finish());
        binding.btnUpdatePassword.setOnClickListener(v -> attemptChangePassword());
    }

    private void attemptChangePassword() {
        String curPwd  = binding.etCurrentPassword.getText().toString();
        String newPwd  = binding.etNewPassword.getText().toString();
        String confPwd = binding.etConfirmPassword.getText().toString();

        if (curPwd.isEmpty())  { binding.etCurrentPassword.setError("Required"); return; }
        if (newPwd.isEmpty())  { binding.etNewPassword.setError("Required");     return; }
        if (confPwd.isEmpty()) { binding.etConfirmPassword.setError("Required"); return; }

        if (!newPwd.equals(confPwd)) {
            binding.etConfirmPassword.setError("Passwords do not match"); return;
        }
        if (!isPasswordStrong(newPwd)) {
            binding.etNewPassword.setError(
                    "Min 8 chars: uppercase, lowercase, digit & special char"); return;
        }
        if (newPwd.equals(curPwd)) {
            binding.etNewPassword.setError("New password must differ from current"); return;
        }

        setLoading(true);

        new Thread(() -> {
            try {
                AwsApiClient.changePassword(currentUserId, curPwd, newPwd);

                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this, "Password changed!", Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    setLoading(false);
                    Log.e(TAG, "Error", e);
                    String msg = e.getMessage() != null ? e.getMessage() : "Error";
                    if (msg.toLowerCase().contains("incorrect")) {
                        binding.etCurrentPassword.setError(msg);
                    } else {
                        Toast.makeText(this, "Failed: " + msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private int getPasswordScore(String pwd) {
        int s = 0;
        if (pwd.length() >= 8)                                          s++;
        if (pwd.chars().anyMatch(Character::isUpperCase))               s++;
        if (pwd.chars().anyMatch(Character::isLowerCase))               s++;
        if (pwd.chars().anyMatch(Character::isDigit))                   s++;
        if (pwd.matches(".*[!@#$%^&*()_+\\-=\\[\\]{}|;':\",./<>?].*")) s++;
        return s;
    }
    private boolean isPasswordStrong(String pwd) { return getPasswordScore(pwd) >= 5; }

    private void setLoading(boolean loading) {
        runOnUiThread(() -> {
            binding.btnUpdatePassword.setEnabled(!loading);
            binding.btnUpdatePassword.setText(loading ? "Updating..." : "Update Password");
        });
    }
}