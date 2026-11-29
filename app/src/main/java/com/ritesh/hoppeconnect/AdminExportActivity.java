package com.ritesh.hoppeconnect;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileWriter;
import com.google.gson.JsonObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AdminExportActivity extends AppCompatActivity {

    private static final String TAG = "AdminExportAct";

    private ProgressBar progress;
    private TextView tvStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_export);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().getDecorView()
                    .setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }

        progress = findViewById(R.id.progress_export);
        tvStatus = findViewById(R.id.tv_export_status);

        findViewById(R.id.btn_back_export).setOnClickListener(v -> finish());

        Button btnUsersCSV    = findViewById(R.id.btn_export_users_csv);
        Button btnReportsJSON = findViewById(R.id.btn_export_reports_json);
        Button btnFakeCSV     = findViewById(R.id.btn_export_fake_reports);

        btnUsersCSV.setOnClickListener(v    -> exportUsersCSV());
        btnReportsJSON.setOnClickListener(v -> exportReportsJSON());
        btnFakeCSV.setOnClickListener(v     -> exportFakeReportsCSV());
    }

    private void setLoading(boolean loading) {
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        tvStatus.setVisibility(View.GONE);
    }

    private void showStatus(String msg) {
        tvStatus.setText(msg);
        tvStatus.setVisibility(View.VISIBLE);
    }

    private void exportUsersCSV() {
        setLoading(true);
        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listUsers("", "");
                SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);

                StringBuilder csv = new StringBuilder("Name,Email,Username,Status,Joined\n");
                for (JsonObject d : docs) {
                    long created = AwsApiClient.longVal(d, "createdAt");
                    String joined = created > 0 ? fmt.format(new Date(created)) : "";
                    csv.append(csvSafe(AwsApiClient.str(d, "name", ""))).append(",")
                            .append(csvSafe(AwsApiClient.str(d, "email", ""))).append(",")
                            .append(csvSafe(AwsApiClient.str(d, "username", ""))).append(",")
                            .append(csvSafe(AwsApiClient.str(d, "status", "active"))).append(",")
                            .append(joined).append("\n");
                }
                shareFile("users_export.csv", csv.toString(), "text/csv");
            } catch (Exception e) {
                Log.e(TAG, "exportUsersCSV error", e);
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void exportReportsJSON() {
        setLoading(true);
        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listCases("all", null, null, 200);

                StringBuilder json = new StringBuilder("[\n");
                for (int i = 0; i < docs.size(); i++) {
                    JsonObject d = docs.get(i);
                    json.append("  {")
                            .append("\"id\":\"").append(AwsApiClient.str(d, "reportId", "")).append("\",")
                            .append("\"name\":\"").append(csvSafe(AwsApiClient.str(d, "name", ""))).append("\",")
                            .append("\"status\":\"").append(csvSafe(AwsApiClient.str(d, "status", ""))).append("\",")
                            .append("\"location\":\"").append(csvSafe(AwsApiClient.str(d, "lastSeenLocation", AwsApiClient.str(d, "location", "")))).append("\",")
                            .append("\"createdAt\":\"").append(AwsApiClient.longVal(d, "createdAt"))
                            .append("\"}")
                            .append(i < docs.size() - 1 ? "," : "").append("\n");
                }
                json.append("]");
                shareFile("reports_export.json", json.toString(), "application/json");
            } catch (Exception e) {
                Log.e(TAG, "exportReportsJSON error", e);
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void exportFakeReportsCSV() {
        setLoading(true);
        new Thread(() -> {
            try {
                List<JsonObject> docs = AwsApiClient.listCases("fake", null, null, 200);
                SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);

                StringBuilder csv = new StringBuilder("Name,Location,Status,Date\n");
                for (JsonObject d : docs) {
                    long created = AwsApiClient.longVal(d, "createdAt");
                    String date = created > 0 ? fmt.format(new Date(created)) : "";
                    csv.append(csvSafe(AwsApiClient.str(d, "name", ""))).append(",")
                            .append(csvSafe(AwsApiClient.str(d, "lastSeenLocation", AwsApiClient.str(d, "location", "")))).append(",")
                            .append(csvSafe(AwsApiClient.str(d, "status", ""))).append(",")
                            .append(date).append("\n");
                }
                shareFile("fake_reports.csv", csv.toString(), "text/csv");
            } catch (Exception e) {
                Log.e(TAG, "exportFakeCSV error", e);
                runOnUiThread(() -> {
                    setLoading(false);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private String csvSafe(String val) {
        return val == null ? "" : val.replace("\"", "'").replace(",", " ");
    }

    private void shareFile(String fileName, String content, String mimeType) throws Exception {
        File dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (dir != null && !dir.exists()) dir.mkdirs();
        File file = new File(dir, fileName);
        FileWriter fw = new FileWriter(file);
        fw.write(content);
        fw.close();

        Uri uri = FileProvider.getUriForFile(this,
                getPackageName() + ".fileprovider", file);

        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType(mimeType);
        shareIntent.putExtra(Intent.EXTRA_STREAM, uri);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        runOnUiThread(() -> {
            setLoading(false);
            showStatus("File ready: " + fileName);
            startActivity(Intent.createChooser(shareIntent, "Share " + fileName));
        });
    }
}