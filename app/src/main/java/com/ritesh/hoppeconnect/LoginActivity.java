package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.gson.JsonObject;
import com.ritesh.hoppeconnect.databinding.LoginPageBinding;

import java.util.HashMap;
import java.util.Map;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG   = "LoginActivity";
    private static final String PREFS = "hoppe_prefs";
    private static final String KEY_UID  = "logged_in_user_id";
    private static final String KEY_NAME = "logged_in_name";
    private static final String KEY_ROLE = "logged_in_role";

    private LoginPageBinding   binding;
    private GoogleSignInClient googleSignInClient;

   
    private final ActivityResultLauncher<Intent> googleSignInLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        try {
                            GoogleSignInAccount account =
                                    GoogleSignIn.getSignedInAccountFromIntent(result.getData())
                                            .getResult(ApiException.class);
                            handleGoogleLogin(account);
                        } catch (ApiException e) {
                            Log.e(TAG, "Google login failed code=" + e.getStatusCode(), e);
                            String msg = e.getStatusCode() == 10
                                    ? "Google Sign-In error (code 10). Add SHA-1 + Web Client ID."
                                    : "Google Sign-In failed (" + e.getStatusCode() + ")";
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        }
                    });

   
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = LoginPageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        boolean explicitOpen = getIntent().getBooleanExtra("explicit_login", false);
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        if (!explicitOpen && prefs.contains(KEY_UID)) {
            Log.d(TAG, "Session found in prefs — auto-navigating");
            navigateTo(prefs.getString(KEY_ROLE, "user"));
            return;
        }

        setupGoogleSignIn();
        setupClickListeners();
    }

   
    private void setupGoogleSignIn() {
        GoogleSignInOptions gso = new GoogleSignInOptions
                .Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id))
                .requestEmail()
                .requestProfile()
                .build();
        googleSignInClient = GoogleSignIn.getClient(this, gso);
    }

    private void setupClickListeners() {
        binding.btnLogin.setOnClickListener(v -> attemptLogin());

        binding.btnGoogleAuth.setOnClickListener(v ->
                googleSignInClient.signOut().addOnCompleteListener(t ->
                        googleSignInLauncher.launch(googleSignInClient.getSignInIntent())));



        binding.tvSignUp.setOnClickListener(v -> {
            Intent i = new Intent(this, RegisterActivity.class);
            i.putExtra("explicit_login", true);
            startActivity(i);
        });
    }

   
    private void attemptLogin() {
        String identifier = binding.etLoginUsername.getText().toString().trim();
        String password   = binding.etLoginPassword.getText().toString();

        if (identifier.isEmpty()) { binding.etLoginUsername.setError("Required"); return; }
        if (password.isEmpty())   { binding.etLoginPassword.setError("Required"); return; }

        setLoading(true);
        Log.d(TAG, "attemptLogin — identifier=" + identifier);

        new Thread(() -> {
            try {
                Map<String, Object> body = new HashMap<>();
                body.put("identifier", identifier);
                body.put("password", password);
                if (CloudConfig.isAdminEmail(identifier)) {
                    body.put("role", "admin");
                }

                JsonObject res = AwsApiClient.post("/auth/login", body);
                JsonObject user = AwsApiClient.obj(res, "user");

                String uid  = AwsApiClient.str(user, "userId", "");
                String name = AwsApiClient.str(user, "name", "User");
                String emailInDoc = AwsApiClient.str(user, "email", identifier);
                String role = CloudConfig.isAdminEmail(emailInDoc)
                        ? "admin"
                        : AwsApiClient.str(user, "role", "user");

                saveSession(uid, name, role);
                Log.d(TAG, "AWS login success — uid=" + uid + "  name=" + name + "  role=" + role);

                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this,
                            "Welcome back, " + name + "!", Toast.LENGTH_SHORT).show();
                    navigateTo(role);
                });

            } catch (Exception e) {
                Log.e(TAG, "Login error", e);
                runOnUiThread(() -> {
                    setLoading(false);
                    String msg = e.getMessage() != null ? e.getMessage() : "Login failed";
                    if (msg.toLowerCase().contains("invalid")) {
                        binding.etLoginPassword.setError("Incorrect username/email or password");
                    } else {
                        Toast.makeText(this, "Error: " + msg, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private void handleGoogleLogin(GoogleSignInAccount account) {
        if (account.getEmail() == null) return;
        setLoading(true);

        String email       = account.getEmail();
        String displayName = account.getDisplayName() != null
                ? account.getDisplayName() : "User";
        boolean isAdmin    = CloudConfig.isAdminEmail(email);

        Log.d(TAG, "handleGoogleLogin — email=" + email + "  isAdmin=" + isAdmin);
        googleSignInClient.signOut();

        new Thread(() -> {
            try {
                JsonObject existing = AwsApiClient.findUserByEmail(email);
                if (existing == null) {
                    runOnUiThread(() -> {
                        setLoading(false);
                        Intent i = new Intent(this, RegisterActivity.class);
                        i.putExtra("google_email", email);
                        i.putExtra("google_name", displayName);
                        startActivity(i);
                    });
                    return;
                }

                if (AwsApiClient.boolVal(existing, "isBlocked") || AwsApiClient.boolVal(existing, "blocked")) {
                    runOnUiThread(() -> {
                        setLoading(false);
                        Toast.makeText(this, "Your account is blocked.", Toast.LENGTH_LONG).show();
                    });
                    return;
                }

                String uid  = AwsApiClient.str(existing, "userId", "");
                String name = AwsApiClient.str(existing, "name", displayName);
                String role = isAdmin ? "admin" : AwsApiClient.str(existing, "role", "user");

                saveSession(uid, name, role);
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this, "Welcome, " + name + "!", Toast.LENGTH_SHORT).show();
                    navigateTo(role);
                });
            } catch (Exception e) {
                Log.e(TAG, "Google user login error", e);
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this,
                            "Google login error: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void navigateTo(String role) {
        Intent i = "admin".equals(role)
                ? new Intent(this, AdminDashboardActivity.class)
                : new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void saveSession(String uid, String name, String role) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_UID,  uid)
                .putString(KEY_NAME, name)
                .putString(KEY_ROLE, role)
                .apply();
    }

    private void setLoading(boolean loading) {
        runOnUiThread(() -> {
            binding.btnLogin.setEnabled(!loading);
            binding.btnLogin.setText(loading ? "Logging in..." : "LOGIN");
        });
    }
}