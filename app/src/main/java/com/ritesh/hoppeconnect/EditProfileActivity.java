package com.ritesh.hoppeconnect;

import android.Manifest;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.ritesh.hoppeconnect.databinding.ActivityEditProfileBinding;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public class EditProfileActivity extends AppCompatActivity {

    private static final String TAG = "EditProfile";
    private static final String PREFS = "hoppe_prefs";

    private ActivityEditProfileBinding binding;
    private String currentUserId;

    private ActivityResultLauncher<String> galleryLauncher;
    private ActivityResultLauncher<Uri> cameraLauncher;

    private Uri cameraUri;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = ActivityEditProfileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        currentUserId = prefs.getString("logged_in_user_id", null);

        if (currentUserId == null) {
            Toast.makeText(this, "Not logged in", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        registerLaunchers();

        binding.ivBack.setOnClickListener(v -> finish());
        binding.btnSave.setOnClickListener(v -> saveProfile());

        binding.ivProfile.setOnClickListener(v -> pickImage());
        binding.btnChangePhoto.setOnClickListener(v -> pickImage());
        binding.changePhoto.setOnClickListener(v -> pickImage());

        loadProfile();
    }

    private void registerLaunchers() {

        galleryLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) uploadImage(uri);
                }
        );

        cameraLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                success -> {
                    if (success && cameraUri != null) uploadImage(cameraUri);
                }
        );
    }

    private void pickImage() {

        String[] options = {"Camera", "Gallery"};

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Profile Photo")
                .setItems(options, (d, i) -> {

                    if (i == 0) {

                        if (ContextCompat.checkSelfPermission(this,
                                Manifest.permission.CAMERA)
                                != PackageManager.PERMISSION_GRANTED) {

                            requestPermissions(
                                    new String[]{Manifest.permission.CAMERA}, 1);

                        } else {

                            ContentValues values = new ContentValues();
                            values.put(MediaStore.Images.Media.TITLE, "profile");

                            cameraUri = getContentResolver().insert(
                                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                    values);

                            cameraLauncher.launch(cameraUri);
                        }

                    } else {

                        galleryLauncher.launch("image/*");

                    }

                }).show();
    }

    private void uploadImage(Uri uri) {

        new Thread(() -> {

            try {

                byte[] bytes;
                try (InputStream is = getContentResolver().openInputStream(uri);
                     ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    if (is == null) throw new Exception("Cannot open selected image");
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        bos.write(buffer, 0, read);
                    }
                    bytes = bos.toByteArray();
                }

                AwsStorageHelper.UploadResult uploaded =
                        AwsStorageHelper.uploadBytes(bytes, "users", "image/jpeg");

                Map<String, Object> update = new HashMap<>();
                update.put("photoId", uploaded.s3Key);
                update.put("profilePhotoUrl", uploaded.viewUrl);

                AwsApiClient.updateUser(currentUserId, update);

                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;

                    Glide.with(this)
                            .load(uploaded.viewUrl)
                            .placeholder(R.drawable.ic_person)
                            .error(R.drawable.ic_person)
                            .circleCrop()
                            .into(binding.ivProfile);

                    Toast.makeText(this,
                            "Photo Updated", Toast.LENGTH_SHORT).show();
                });

            } catch (Exception e) {

                Log.e(TAG, "upload failed", e);

                runOnUiThread(() ->
                        Toast.makeText(this,
                                "Upload failed",
                                Toast.LENGTH_LONG).show());
            }

        }).start();
    }

    private void loadProfile() {
        new Thread(() -> {
            try {
                com.google.gson.JsonObject user = AwsApiClient.getUser(currentUserId);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;

                    binding.etFullName.setText(AwsApiClient.str(user, "name", ""));
                    binding.etEmail.setText(AwsApiClient.str(user, "email", ""));
                    binding.etPhone.setText(AwsApiClient.str(user, "mobile", AwsApiClient.str(user, "phone", "")));
                    binding.etLocation.setText(AwsApiClient.str(user, "address", AwsApiClient.str(user, "location", "")));
                    binding.etBio.setText(AwsApiClient.str(user, "bio", ""));

                    String photoUrl = AwsApiClient.resolveMediaUrl(
                            AwsApiClient.str(user, "profilePhotoUrl", AwsApiClient.str(user, "photoId", "")));

                    if (!photoUrl.isEmpty()) {
                        Glide.with(this)
                                .load(photoUrl)
                                .placeholder(R.drawable.ic_person)
                                .error(R.drawable.ic_person)
                                .circleCrop()
                                .into(binding.ivProfile);
                    }
                });
            } catch (Exception e) {
                Log.e(TAG, "load error", e);
                runOnUiThread(() ->
                        Toast.makeText(this, "Load failed", Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void saveProfile() {
        String name = binding.etFullName.getText().toString().trim();
        String email = binding.etEmail.getText().toString().trim();
        String phone = binding.etPhone.getText().toString().trim();
        String location = binding.etLocation.getText().toString().trim();
        String bio = binding.etBio.getText().toString().trim();

        Map<String, Object> update = new HashMap<>();
        update.put("name", name);
        update.put("email", email);
        update.put("mobile", phone);
        update.put("phone", phone);
        update.put("address", location);
        update.put("location", location);
        update.put("bio", bio);

        new Thread(() -> {
            try {
                AwsApiClient.updateUser(currentUserId, update);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Profile updated", Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() ->
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }
}