package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.Log;
import android.util.Patterns;
import android.view.View;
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
import com.ritesh.hoppeconnect.databinding.RegisterPageBinding;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class RegisterActivity extends AppCompatActivity {

    private static final String TAG   = "RegisterActivity";
    private static final String PREFS = "hoppe_prefs";
    private static final String KEY_UID  = "logged_in_user_id";
    private static final String KEY_NAME = "logged_in_name";
    private static final String KEY_ROLE = "logged_in_role";

    private RegisterPageBinding binding;
    private GoogleSignInClient  googleSignInClient;

   
   
   
    private boolean googleAuthCompleted = false;

   
    private final ActivityResultLauncher<Intent> googleSignInLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        try {
                            GoogleSignInAccount account =
                                    GoogleSignIn.getSignedInAccountFromIntent(result.getData())
                                            .getResult(ApiException.class);
                            handleGoogleResult(account);
                        } catch (ApiException e) {
                            Log.e(TAG, "Google sign-in failed: " + e.getStatusCode(), e);
                            showGoogleError(e.getStatusCode());
                        }
                    });

   
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = RegisterPageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupGoogleSignIn();
        setupPasswordStrengthWatcher();
        setupClickListeners();
        prefillFromIntent();
        applyGoogleGate(); 
    }

   
    
    private void applyGoogleGate() {
        if (!googleAuthCompleted) {
           
            binding.btnSignUp.setEnabled(false);
            binding.btnSignUp.setAlpha(0.5f);
            binding.btnSignUp.setText("Sign in with Google first");

           
            binding.etEmail.setFocusable(false);
            binding.etEmail.setFocusableInTouchMode(false);
            binding.etEmail.setClickable(false);
            binding.etEmail.setHint("Filled automatically after Google sign-in");
            binding.etEmail.setAlpha(0.6f);

        } else {
           
            binding.btnSignUp.setEnabled(true);
            binding.btnSignUp.setAlpha(1.0f);
            binding.btnSignUp.setText("SIGNUP");

           
            binding.etEmail.setFocusable(false);
            binding.etEmail.setFocusableInTouchMode(false);
            binding.etEmail.setClickable(false);
            binding.etEmail.setAlpha(0.85f);
        }
    }

   
    private void prefillFromIntent() {
        String googleEmail = getIntent().getStringExtra("google_email");
        String googleName  = getIntent().getStringExtra("google_name");
        if (googleEmail != null) {
            binding.etEmail.setText(googleEmail);
            binding.etName.setText(googleName != null ? googleName : "");
            if (googleName != null) {
                binding.etUsername.setText(
                        googleName.toLowerCase(Locale.ROOT)
                                .replace(" ", "_")
                                .replaceAll("[^a-z0-9_]", ""));
            }
           
            googleAuthCompleted = true;
            applyGoogleGate();
        }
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

    private void handleGoogleResult(GoogleSignInAccount account) {
        if (account.getEmail() == null) return;
        String email       = account.getEmail();
        String displayName = account.getDisplayName() != null ? account.getDisplayName() : "";
        boolean isAdmin    = CloudConfig.isAdminEmail(email);

        Log.d(TAG, "handleGoogleResult — email=" + email + "  isAdmin=" + isAdmin);
        setLoading(true);

        new Thread(() -> {
            try {
                JsonObject existing = AwsApiClient.findUserByEmail(email);

                if (existing != null) {
                    String uid  = AwsApiClient.str(existing, "userId", "");
                    String name = AwsApiClient.str(existing, "name", displayName);
                    String role = isAdmin ? "admin" : AwsApiClient.str(existing, "role", "user");

                    Log.d(TAG, "Google user already registered — uid=" + uid + "  role=" + role);
                    saveSession(uid, name, role);
                    googleSignInClient.signOut();

                    runOnUiThread(() -> {
                        setLoading(false);
                        Toast.makeText(this,
                                "Welcome back, " + name + "!", Toast.LENGTH_SHORT).show();
                        navigateTo(role);
                    });

                } else {
                    Log.d(TAG, "Google user not found in DB — pre-filling registration form");
                    googleSignInClient.signOut();

                    runOnUiThread(() -> {
                        setLoading(false);

                        binding.etEmail.setText(email);
                        binding.etName.setText(displayName);
                        binding.etUsername.setText(
                                displayName.toLowerCase(Locale.ROOT)
                                        .replace(" ", "_")
                                        .replaceAll("[^a-z0-9_]", ""));

                        googleAuthCompleted = true;
                        applyGoogleGate();

                        Toast.makeText(this,
                                "Google verified ✓  Set a password & address to complete sign-up.",
                                Toast.LENGTH_LONG).show();
                    });
                }
            } catch (Exception e) {
                Log.e(TAG, "Google handleResult error", e);
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this,
                            "Google sign-in error: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void showGoogleError(int code) {
        String msg = code == 10
                ? "Google Sign-In error (code 10). Add SHA-1 + Web Client ID."
                : "Google Sign-In failed (code " + code + ")";
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

   
    private void setupPasswordStrengthWatcher() {
        binding.etPass.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override
            public void afterTextChanged(Editable s) {
                String pwd = s.toString();
                if (pwd.isEmpty()) {
                    binding.tvPasswordStrength.setVisibility(View.GONE);
                    return;
                }
                binding.tvPasswordStrength.setVisibility(View.VISIBLE);
                switch (getPasswordScore(pwd)) {
                    case 0: case 1:
                        binding.tvPasswordStrength.setText("Weak");
                        binding.tvPasswordStrength.setTextColor(Color.RED);
                        break;
                    case 2: case 3:
                        binding.tvPasswordStrength.setText("Moderate");
                        binding.tvPasswordStrength.setTextColor(Color.parseColor("#FFA500"));
                        break;
                    case 4:
                        binding.tvPasswordStrength.setText("Strong");
                        binding.tvPasswordStrength.setTextColor(Color.parseColor("#4CAF50"));
                        break;
                    default:
                        binding.tvPasswordStrength.setText("Very Strong");
                        binding.tvPasswordStrength.setTextColor(Color.parseColor("#1B5E20"));
                        break;
                }
            }
        });
    }

    private int getPasswordScore(String pwd) {
        int s = 0;
        if (pwd.length() >= 8)                                           s++;
        if (pwd.chars().anyMatch(Character::isUpperCase))                s++;
        if (pwd.chars().anyMatch(Character::isLowerCase))                s++;
        if (pwd.chars().anyMatch(Character::isDigit))                    s++;
        if (pwd.matches(".*[!@#$%^&*()_+\\-=\\[\\]{}|;':\",./<>?].*"))  s++;
        return s;
    }

    private boolean isPasswordStrong(String pwd) { return getPasswordScore(pwd) >= 5; }

   
    private void setupClickListeners() {
        binding.btnGoogleAuth.setOnClickListener(v ->
                googleSignInClient.signOut().addOnCompleteListener(t ->
                        googleSignInLauncher.launch(googleSignInClient.getSignInIntent())));

        binding.btnSignUp.setOnClickListener(v -> {
           
            if (!googleAuthCompleted) {
                Toast.makeText(this,
                        "Please sign in with Google first to verify your identity.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            attemptRegistration();
        });

        binding.tvSignIn.setOnClickListener(v -> {
            Intent i = new Intent(this, LoginActivity.class);
            i.putExtra("explicit_login", true);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
        });
    }

   
    private void attemptRegistration() {
        String name     = binding.etName.getText().toString().trim();
        String username = binding.etUsername.getText().toString().trim();
        String mobile   = binding.etMobile.getText().toString().trim();
        String email    = binding.etEmail.getText().toString().trim();
        String password = binding.etPass.getText().toString();
        String address  = binding.etAddress.getText().toString().trim();

       
        if (name.isEmpty())     { binding.etName.setError("Required");     return; }
        if (username.isEmpty()) { binding.etUsername.setError("Required"); return; }
       
        if (!mobile.isEmpty() && !mobile.matches("\\d{10}")) {
            binding.etMobile.setError("Enter a valid 10-digit number"); return;
        }
       
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this,
                    "Email is missing. Please sign in with Google again.",
                    Toast.LENGTH_LONG).show();
            googleAuthCompleted = false;
            applyGoogleGate();
            return;
        }
        if (!isPasswordStrong(password)) {
            binding.etPass.setError(
                    "Min 8 chars, uppercase, lowercase, digit & special char"); return;
        }
        if (address.isEmpty()) { binding.etAddress.setError("Required"); return; }

        boolean isAdmin      = CloudConfig.isAdminEmail(email);
        final String fMobile = mobile;

        Log.d(TAG, "attemptRegistration — email=" + email + "  isAdmin=" + isAdmin);
        setLoading(true);

        new Thread(() -> {
            try {
                JsonObject existing = AwsApiClient.findUserByEmail(email);
                if (existing != null) {
                    String uid  = AwsApiClient.str(existing, "userId", "");
                    String nm   = AwsApiClient.str(existing, "name", name);
                    String role = isAdmin ? "admin" : AwsApiClient.str(existing, "role", "user");

                    saveSession(uid, nm, role);
                    runOnUiThread(() -> {
                        setLoading(false);
                        Toast.makeText(this,
                                "Already registered! Logging you in as " + nm,
                                Toast.LENGTH_SHORT).show();
                        navigateTo(role);
                    });
                    return;
                }

                Map<String, Object> data = new HashMap<>();
                data.put("name",     name);
                data.put("username", username);
                data.put("mobile",   fMobile);
                data.put("phone",    fMobile);
                data.put("email",    email);
                data.put("password", password);
                data.put("address",  address);
                data.put("location", address);
                data.put("role",     isAdmin ? "admin" : "user");

                JsonObject res = AwsApiClient.register(data);
                JsonObject createdUser = AwsApiClient.obj(res, "user");
                String userId = AwsApiClient.str(createdUser, "userId", "");

                if (isAdmin) {
                    saveSession(userId, name, "admin");
                    runOnUiThread(() -> {
                        setLoading(false);
                        Toast.makeText(this,
                                "Admin account created! Welcome, " + name + "!",
                                Toast.LENGTH_SHORT).show();
                        navigateTo("admin");
                    });
                } else {
                    saveSession(userId, name, "user");
                    runOnUiThread(() -> {
                        setLoading(false);
                        Toast.makeText(this,
                                "Account created! Welcome, " + name + "!",
                                Toast.LENGTH_SHORT).show();
                        navigateTo("user");
                    });
                }

            } catch (Exception e) {
                Log.e(TAG, "Registration failed", e);
                runOnUiThread(() -> {
                    setLoading(false);
                    String msg = e.getMessage() != null ? e.getMessage() : "Unknown error";
                    if (msg.toLowerCase().contains("username")) {
                        binding.etUsername.setError(msg);
                    } else {
                        Toast.makeText(this, "Failed: " + msg, Toast.LENGTH_LONG).show();
                    }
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
            binding.btnSignUp.setEnabled(!loading && googleAuthCompleted);
            binding.btnSignUp.setText(loading ? "Registering..." : "SIGNUP");
            binding.progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        });
    }
}