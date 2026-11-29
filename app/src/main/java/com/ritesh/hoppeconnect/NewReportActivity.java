package com.ritesh.hoppeconnect;

import android.Manifest;
import android.app.DatePickerDialog;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.View;
import android.view.WindowInsetsController;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.ritesh.hoppeconnect.BuildConfig;


import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class NewReportActivity extends AppCompatActivity {

    private static final String TAG           = "NewReportActivity";
    private static final int    MAX_REPORTS   = 5;

    public static final String EXTRA_OFFICIAL_POLICE_MODE = "official_police_mode";
    public static final String EXTRA_POLICE_STATION       = "police_station";
    public static final String EXTRA_FIR_NUMBER           = "fir_number";

    private boolean officialPoliceMode = false;
    private String  policeStationName  = "";
    private String  firNumber          = "";

   
    private TextInputEditText etName, etAge, etMissingSince, etContact,
            etEmergencyContact1, etEmergencyContact2, etEmergencyContact3, etDescription;
    private AutoCompleteTextView etGender;
    private MaterialButton btnSubmit;
    private ImageButton btnBack;
    private TextView tvLocationStatus, tvDocumentName;

   
    private final List<ImageView>    photoImageViews    = new ArrayList<>();
    private final List<LinearLayout> photoPlaceholders  = new ArrayList<>();
    private final List<ImageButton>  photoRemoveButtons = new ArrayList<>();
    private final List<View>         photoCards         = new ArrayList<>();
    private final List<Uri>          photoUris          =
            new ArrayList<>(Arrays.asList(null, null, null, null, null));
    private int currentPhotoIndex = 0;

   
    private Uri documentUri = null;

   
    private String locationLat = "";
    private String locationLng = "";
    private FusedLocationProviderClient fusedLocation;

   
    private ActivityResultLauncher<String>   pickImageLauncher;
    private ActivityResultLauncher<Uri>      takePhotoLauncher;
    private ActivityResultLauncher<String>   requestPermLauncher;
    private ActivityResultLauncher<String>   requestCameraPermLauncher;
    private ActivityResultLauncher<String>   pickDocLauncher;
    private ActivityResultLauncher<String[]> locationPermLauncher;
    private Uri pendingCameraUri = null;

   
    private Calendar calendar;
    private SimpleDateFormat dateFormat;

   

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.new_report);
        ThemeHelper.applyStatusBarAppearance(this, true);

        fusedLocation = LocationServices.getFusedLocationProviderClient(this);
        calendar      = Calendar.getInstance();
        dateFormat    = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault());

        officialPoliceMode = getIntent().getBooleanExtra(EXTRA_OFFICIAL_POLICE_MODE, false);
        policeStationName  = getIntent().getStringExtra(EXTRA_POLICE_STATION);
        firNumber          = getIntent().getStringExtra(EXTRA_FIR_NUMBER);
        if (policeStationName == null) policeStationName = "";
        if (firNumber == null) firNumber = "";

        initViews();
        setupGenderDropdown();
        setupDatePicker();
        setupPhotoUpload();
        setupDocumentUpload();
        setupLocationButton();
        setupBackButton();
        setupSubmitButton();
    }

   

    private void initViews() {
        etName              = findViewById(R.id.etName);
        etAge               = findViewById(R.id.etAge);
        etGender            = findViewById(R.id.etGender);
        etMissingSince      = findViewById(R.id.etMissingSince);
        etContact           = findViewById(R.id.etContact);
        etEmergencyContact1 = findViewById(R.id.etEmergencyContact1);
        etEmergencyContact2 = findViewById(R.id.etEmergencyContact2);
        etEmergencyContact3 = findViewById(R.id.etEmergencyContact3);
        etDescription       = findViewById(R.id.etDescription);
        btnSubmit           = findViewById(R.id.btnSubmit);
        btnBack             = findViewById(R.id.btnBack);
        tvLocationStatus    = findViewById(R.id.tvLocationStatus);
        tvDocumentName      = findViewById(R.id.tvDocumentName);

        for (int i = 1; i <= 5; i++) {
            int imgId    = getResId("imgPhoto"          + i);
            int phId     = getResId("uploadPlaceholder" + i);
            int removeId = getResId("btnRemovePhoto"    + i);
            int cardId   = getResId("photoCard"         + i);

            photoImageViews.add(imgId    != 0 ? (ImageView)    findViewById(imgId)    : null);
            View ph = phId != 0 ? findViewById(phId) : null;
            photoPlaceholders.add(ph instanceof LinearLayout ? (LinearLayout) ph : null);
            photoRemoveButtons.add(removeId != 0 ? (ImageButton) findViewById(removeId) : null);
            photoCards.add(cardId != 0 ? findViewById(cardId) : null);
        }
    }

    private int getResId(String name) {
        return getResources().getIdentifier(name, "id", getPackageName());
    }

   

    private void setupGenderDropdown() {
        etGender.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line,
                new String[]{"Male", "Female", "Other"}));
    }

   

    private void setupDatePicker() {
        etMissingSince.setOnClickListener(v -> {
            DatePickerDialog d = new DatePickerDialog(this,
                    (view, y, m, day) -> {
                        calendar.set(y, m, day);
                        etMissingSince.setText(dateFormat.format(calendar.getTime()));
                    },
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH));
            d.getDatePicker().setMaxDate(System.currentTimeMillis());
            d.show();
        });
    }

   

    private void setupPhotoUpload() {
        pickImageLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> { if (uri != null) setPhotoUri(currentPhotoIndex, uri); });

        takePhotoLauncher = registerForActivityResult(
                new ActivityResultContracts.TakePicture(),
                success -> {
                    if (success && pendingCameraUri != null) {
                        setPhotoUri(currentPhotoIndex, pendingCameraUri);
                    }
                });

        requestPermLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        pickImageLauncher.launch("image/*");
                    } else {
                        Toast.makeText(this,
                                "Please allow Photos & Media permission to select images",
                                Toast.LENGTH_LONG).show();
                    }
                });

        requestCameraPermLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        openCameraCapture();
                    } else {
                        Toast.makeText(this, "Camera permission denied", Toast.LENGTH_SHORT).show();
                    }
                });

        for (int i = 0; i < photoCards.size(); i++) {
            final int idx = i;
            View card = photoCards.get(idx);
            View ph   = photoPlaceholders.get(idx);
            View.OnClickListener openSlot = v -> {
                if (photoUris.get(idx) == null) {
                    currentPhotoIndex = idx;
                    launchImagePicker();
                }
            };
            if (card != null) card.setOnClickListener(openSlot);
            if (ph   != null) ph.setOnClickListener(openSlot);

            ImageButton remove = photoRemoveButtons.get(idx);
            if (remove != null) remove.setOnClickListener(v -> removePhoto(idx));
        }
    }

    private void launchImagePicker() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Add Photo")
                .setItems(new String[]{"Choose from Gallery / Photos", "Take Photo with Camera"}, (d, which) -> {
                    if (which == 0) {
                        String perm = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                                ? Manifest.permission.READ_MEDIA_IMAGES
                                : Manifest.permission.READ_EXTERNAL_STORAGE;
                        if (ContextCompat.checkSelfPermission(this, perm)
                                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            pickImageLauncher.launch("image/*");
                        } else {
                            requestPermLauncher.launch(perm);
                        }
                    } else {
                        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            openCameraCapture();
                        } else {
                            requestCameraPermLauncher.launch(Manifest.permission.CAMERA);
                        }
                    }
                })
                .show();
    }

    private void openCameraCapture() {
        try {
            android.content.ContentValues values = new android.content.ContentValues();
            values.put(android.provider.MediaStore.Images.Media.TITLE,
                    "hopeconnect_" + System.currentTimeMillis());
            pendingCameraUri = getContentResolver().insert(
                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (pendingCameraUri != null) {
                takePhotoLauncher.launch(pendingCameraUri);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open camera: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void setPhotoUri(int index, Uri uri) {
        photoUris.set(index, uri);
        ImageView img    = photoImageViews.get(index);
        LinearLayout ph  = photoPlaceholders.get(index);
        ImageButton rem  = photoRemoveButtons.get(index);
        if (img != null) { img.setImageURI(uri); img.setVisibility(View.VISIBLE); }
        if (ph  != null) ph.setVisibility(View.GONE);
        if (rem != null) rem.setVisibility(View.VISIBLE);
    }

    private void removePhoto(int index) {
        photoUris.set(index, null);
        ImageView img    = photoImageViews.get(index);
        LinearLayout ph  = photoPlaceholders.get(index);
        ImageButton rem  = photoRemoveButtons.get(index);
        if (img != null) { img.setImageURI(null); img.setVisibility(View.GONE); }
        if (ph  != null) ph.setVisibility(View.VISIBLE);
        if (rem != null) rem.setVisibility(View.GONE);
    }

   

    private void setupDocumentUpload() {
        pickDocLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null) {
                        documentUri = uri;
                        String name = getFileName(uri);
                        if (tvDocumentName != null) {
                            tvDocumentName.setText("📄 " + name);
                            tvDocumentName.setVisibility(View.VISIBLE);
                        }
                    }
                });

        View btnDoc = findViewById(R.id.btnPickDocument);
        if (btnDoc != null) btnDoc.setOnClickListener(v ->
                pickDocLauncher.launch("application/pdf"));
    }

   

    private void setupLocationButton() {
        locationPermLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                grants -> {
                    if (Boolean.TRUE.equals(grants.get(Manifest.permission.ACCESS_FINE_LOCATION))) {
                        fetchGps();
                    } else {
                        Toast.makeText(this, "Location permission denied",
                                Toast.LENGTH_SHORT).show();
                    }
                });

        View btnLoc = findViewById(R.id.btnGetLocation);
        if (btnLoc != null) {
            btnLoc.setOnClickListener(v -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    fetchGps();
                } else {
                    locationPermLauncher.launch(new String[]{
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION});
                }
            });
        }
    }

    private void fetchGps() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        fusedLocation.getLastLocation().addOnSuccessListener(loc -> {
            if (loc != null) {
                locationLat = String.valueOf(loc.getLatitude());
                locationLng = String.valueOf(loc.getLongitude());
                if (tvLocationStatus != null) {
                    tvLocationStatus.setText("📍 " + locationLat + ", " + locationLng);
                    tvLocationStatus.setVisibility(View.VISIBLE);
                }
                Toast.makeText(this, "Location captured!", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Could not get location. Try again.",
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

   

    private void setupBackButton() {
        if (btnBack != null) btnBack.setOnClickListener(v -> finish());
    }

   

    private void setupSubmitButton() {
        btnSubmit.setOnClickListener(v -> {
            if (!validateForm()) return;
            btnSubmit.setEnabled(false);

            android.content.SharedPreferences prefs =
                    getSharedPreferences("hoppe_prefs", MODE_PRIVATE);
            String userId = prefs.getString("logged_in_user_id", null);

            if (userId != null && !userId.isEmpty() && !officialPoliceMode) {
                checkLimitThenUpload(userId);
            } else {
                uploadAndSave(userId);
            }
        });
    }

    private boolean validateForm() {
        boolean ok = true;
        if (safeText(etName).isEmpty())        { etName.setError("Required");        ok = false; }
        String ageStr = safeText(etAge);
        if (ageStr.isEmpty()) {
            etAge.setError("Required"); ok = false;
        } else {
            try {
                int a = Integer.parseInt(ageStr);
                if (a < 0 || a > 120) { etAge.setError("Invalid age"); ok = false; }
            } catch (NumberFormatException e) { etAge.setError("Invalid age"); ok = false; }
        }
        if (safeText(etGender).isEmpty())       { etGender.setError("Required");      ok = false; }
        if (safeText(etMissingSince).isEmpty()) { etMissingSince.setError("Required"); ok = false; }
        if (safeText(etDescription).isEmpty())  { etDescription.setError("Required"); ok = false; }
        if (safeText(etEmergencyContact1).isEmpty()
                && safeText(etEmergencyContact2).isEmpty()
                && safeText(etEmergencyContact3).isEmpty()) {
            Toast.makeText(this, "At least one emergency contact required",
                    Toast.LENGTH_SHORT).show();
            ok = false;
        }
        boolean hasPhoto = false;
        for (Uri u : photoUris) if (u != null) { hasPhoto = true; break; }
        if (!hasPhoto) {
            Toast.makeText(this, "At least one photo required", Toast.LENGTH_SHORT).show();
            ok = false;
        }
        return ok;
    }

   

    private void checkLimitThenUpload(String userId) {
        new Thread(() -> {
            try {
                if (userId != null && !userId.isEmpty() && !officialPoliceMode) {
                    List<com.google.gson.JsonObject> active =
                            AwsApiClient.listCases("active", userId, null, MAX_REPORTS + 1);
                    if (active.size() >= MAX_REPORTS) {
                        runOnUiThread(() -> {
                            if (isDestroyed() || isFinishing()) return;
                            Toast.makeText(this,
                                    "You already have " + MAX_REPORTS + " active reports.",
                                    Toast.LENGTH_LONG).show();
                            btnSubmit.setEnabled(true);
                        });
                        return;
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "listCases check error: " + e.getMessage());
            }
            uploadAndSave(userId);
        }).start();
    }

    private void uploadAndSave(String userId) {
        List<Uri> toUpload = new ArrayList<>();
        for (Uri u : photoUris) if (u != null) toUpload.add(u);

        if (toUpload.isEmpty()) {
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                Toast.makeText(this, "No photos to upload", Toast.LENGTH_SHORT).show();
                btnSubmit.setEnabled(true);
            });
            return;
        }

        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) {
                Toast.makeText(this,
                        "Uploading " + toUpload.size() + " photo(s) to AWS S3…", Toast.LENGTH_SHORT).show();
            }
        });

        final AtomicInteger remaining = new AtomicInteger(toUpload.size());
        final CopyOnWriteArrayList<String> uploadedUrls = new CopyOnWriteArrayList<>();
        final CopyOnWriteArrayList<String> uploadedKeys = new CopyOnWriteArrayList<>();

        for (int i = 0; i < toUpload.size(); i++) {
            final int idx = i;
            final Uri uri = toUpload.get(i);
            new Thread(() -> {
                try {
                    byte[] bytes = readBytes(uri);
                    AwsStorageHelper.UploadResult uploaded =
                            AwsStorageHelper.uploadBytes(bytes, "reports", "image/jpeg");
                    uploadedUrls.add(uploaded.viewUrl);
                    uploadedKeys.add(uploaded.s3Key);
                    Log.d(TAG, "Photo [" + idx + "] → " + uploaded.viewUrl);
                } catch (Exception e) {
                    Log.e(TAG, "Photo upload error [" + idx + "]: " + e.getMessage(), e);
                    runOnUiThread(() -> {
                        if (!isDestroyed() && !isFinishing()) {
                            Toast.makeText(this,
                                    "Photo " + (idx + 1) + " failed: " + e.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                } finally {
                    if (remaining.decrementAndGet() == 0) {
                        if (!uploadedUrls.isEmpty()) {
                            String firstKey = uploadedKeys.isEmpty() ? "" : uploadedKeys.get(0);
                            uploadDocThenSave(userId, new ArrayList<>(uploadedUrls), firstKey);
                        } else {
                            runOnUiThread(() -> {
                                if (!isDestroyed() && !isFinishing()) btnSubmit.setEnabled(true);
                            });
                        }
                    }
                }
            }).start();
        }
    }

    private void uploadDocThenSave(String userId, List<String> photoUrls, String firstPhotoS3Key) {
        if (documentUri == null) {
            saveToDb(userId, photoUrls, "", firstPhotoS3Key);
            return;
        }
        new Thread(() -> {
            String docUrl = "";
            try {
                byte[] bytes = readBytes(documentUri);
                AwsStorageHelper.UploadResult uploaded =
                        AwsStorageHelper.uploadBytes(bytes, "documents", "application/pdf");
                docUrl = uploaded.viewUrl;
            } catch (Exception e) {
                Log.e(TAG, "Document upload error: " + e.getMessage(), e);
                runOnUiThread(() -> Toast.makeText(this,
                        "Document upload failed, saving report without it.",
                        Toast.LENGTH_SHORT).show());
            }
            saveToDb(userId, photoUrls, docUrl, firstPhotoS3Key);
        }).start();
    }

    private void saveToDb(String userId, List<String> photoUrls, String documentUrl, String firstPhotoS3Key) {
        android.content.SharedPreferences prefs =
                getSharedPreferences("hoppe_prefs", MODE_PRIVATE);
        String reporterName = officialPoliceMode
                ? ("Police • " + (policeStationName.isEmpty() ? "Station" : policeStationName))
                : prefs.getString("logged_in_name", "");
        String finalDesc = officialPoliceMode
                ? PoliceUtils.formatOfficialFirDescription(
                        policeStationName, firNumber, safeText(etDescription))
                : safeText(etDescription);

        Map<String, Object> data = new HashMap<>();
        data.put("name",              safeText(etName));
        data.put("age",               Integer.parseInt(safeText(etAge)));
        data.put("gender",            safeText(etGender));
        data.put("missingSince",      safeText(etMissingSince));
        data.put("contact",           safeText(etContact));
        data.put("emergencyContact1", safeText(etEmergencyContact1));
        data.put("emergencyContact2", safeText(etEmergencyContact2));
        data.put("emergencyContact3", safeText(etEmergencyContact3));
        data.put("description",       finalDesc);
        data.put("photoUrls",         photoUrls);
        data.put("userId",            userId != null ? userId : "");
        data.put("reportedBy",        userId != null ? userId : "");
        data.put("reporterName",      reporterName);
        data.put("firNumber",         firNumber);
        data.put("policeStation",     policeStationName);
        data.put("caseSource",        officialPoliceMode ? "police_app" : "citizen_app");
        data.put("status",            officialPoliceMode ? "active" : "pending");
        data.put("locationLat",       locationLat);
        data.put("locationLng",       locationLng);
        if (documentUrl != null && documentUrl.startsWith("http")) {
            data.put("documentUrl", documentUrl);
        }

        new Thread(() -> {
            try {
                com.google.gson.JsonObject created = AwsApiClient.createCase(data);
                String reportId = AwsApiClient.str(created, "reportId", "");
                if (!reportId.isEmpty() && firstPhotoS3Key != null && !firstPhotoS3Key.isEmpty()) {
                    try {
                        AwsApiClient.indexFace(reportId, firstPhotoS3Key);
                    } catch (Exception indexEx) {
                        Log.w(TAG, "Rekognition face index skipped: " + indexEx.getMessage());
                    }
                }
                runOnUiThread(() -> {
                    btnSubmit.setEnabled(true);
                    Toast.makeText(this,
                            officialPoliceMode
                                    ? "✅ Official police case published to AWS!"
                                    : "✅ Report submitted to AWS! Waiting for admin approval.",
                            Toast.LENGTH_LONG).show();
                    finish();
                });
            } catch (Exception e) {
                Log.e(TAG, "AWS createCase error: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    btnSubmit.setEnabled(true);
                    Toast.makeText(this, "Save failed: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

   

    private String safeText(android.widget.TextView t) {
        if (t == null) return "";
        CharSequence cs = t.getText();
        return cs == null ? "" : cs.toString().trim();
    }

    private byte[] readBytes(Uri uri) throws Exception {
        try (InputStream is = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            if (is == null) throw new Exception("Cannot open URI");
            byte[] buf = new byte[8192];
            int len;
            while ((len = is.read(buf)) != -1) bos.write(buf, 0, len);
            return bos.toByteArray();
        }
    }

    private String getFileName(Uri uri) {
        String result = null;
        if ("content".equals(uri.getScheme())) {
            try (android.database.Cursor c = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME},
                    null, null, null)) {
                if (c != null && c.moveToFirst()) result = c.getString(0);
            } catch (Exception ignored) {}
        }
        if (result == null) {
            String path = uri.getPath();
            if (path == null) return "file";
            int idx = path.lastIndexOf('/');
            result = idx >= 0 ? path.substring(idx + 1) : path;
        }
        return result;
    }
}