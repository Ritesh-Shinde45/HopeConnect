package com.ritesh.hoppeconnect;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Phase 3: AWS API Gateway + Lambda + DynamoDB implementation of CaseRepository.
 */
public class AwsCaseRepository implements CaseRepository {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final Gson GSON = new Gson();

    private final String baseUrl;
    private final OkHttpClient client;

    public AwsCaseRepository(String baseUrl) {
        this.baseUrl = CloudConfig.normalizeEndpoint(baseUrl);
        this.client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build();
    }

    @Override
    public void fetchCasesByStatus(String status, int limit, Callback<List<ReportModel>> callback) {
        new Thread(() -> {
            try {
                String st = (status == null || status.isEmpty()) ? "all" : status;
                String url = baseUrl + "/cases?status=" + st + "&limit=" + Math.max(1, limit);
                Request req = new Request.Builder().url(url).get().build();
                try (Response res = client.newCall(req).execute()) {
                    String body = res.body() != null ? res.body().string() : "";
                    if (!res.isSuccessful()) {
                        throw new Exception("AWS HTTP " + res.code() + ": " + body);
                    }
                    callback.onSuccess(parseCasesJson(body));
                }
            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }

    @Override
    public void updateCaseStatus(String reportId, String newStatus, Callback<Void> callback) {
        new Thread(() -> {
            try {
                Map<String, String> payload = new HashMap<>();
                payload.put("status", newStatus);
                Request req = new Request.Builder()
                        .url(baseUrl + "/cases/" + reportId + "/status")
                        .patch(RequestBody.create(GSON.toJson(payload), JSON))
                        .build();
                try (Response res = client.newCall(req).execute()) {
                    if (!res.isSuccessful()) {
                        String body = res.body() != null ? res.body().string() : "";
                        throw new Exception("AWS HTTP " + res.code() + ": " + body);
                    }
                    callback.onSuccess(null);
                }
            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }

    @Override
    public void createReport(Map<String, Object> fields, Callback<String> callback) {
        new Thread(() -> {
            try {
                Request req = new Request.Builder()
                        .url(baseUrl + "/cases")
                        .post(RequestBody.create(GSON.toJson(fields), JSON))
                        .build();
                try (Response res = client.newCall(req).execute()) {
                    String body = res.body() != null ? res.body().string() : "{}";
                    if (!res.isSuccessful()) {
                        throw new Exception("AWS HTTP " + res.code() + ": " + body);
                    }
                    JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
                    callback.onSuccess(str(obj, "reportId", ""));
                }
            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }

    public static List<ReportModel> parseCasesJson(String json) {
        List<ReportModel> list = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return list;

        JsonElement parsed = JsonParser.parseString(json);
        if (!parsed.isJsonObject()) return list;
        JsonObject root = parsed.getAsJsonObject();
        if (!root.has("cases") || !root.get("cases").isJsonArray()) return list;

        JsonArray arr = root.getAsJsonArray("cases");
        for (JsonElement elem : arr) {
            if (!elem.isJsonObject()) continue;
            JsonObject obj = elem.getAsJsonObject();
            ReportModel m = new ReportModel();
            String id = str(obj, "reportId", "");
            m.id                = !id.isEmpty() ? id : str(obj, "id", "");
            m.name              = str(obj, "name", "Unknown");
            m.age               = intVal(obj, "age");
            m.gender            = str(obj, "gender", "");
            m.missingSince      = str(obj, "missingSince", "");
            m.contact           = str(obj, "contact", "");
            m.emergencyContact1 = str(obj, "emergencyContact1", "");
            m.description       = str(obj, "description", "");
            m.status            = str(obj, "status", "pending");
            m.userId            = str(obj, "userId", "");
            m.locationLat       = str(obj, "locationLat", "");
            m.locationLng       = str(obj, "locationLng", "");
            m.createdAt         = longVal(obj, "createdAt");

            List<String> urls = new ArrayList<>();
            if (obj.has("photoUrls") && obj.get("photoUrls").isJsonArray()) {
                for (JsonElement u : obj.getAsJsonArray("photoUrls")) {
                    if (u != null && u.isJsonPrimitive()) {
                        String val = u.getAsString();
                        if (!val.isEmpty()) urls.add(val);
                    }
                }
            }
            m.photoUrls = urls;
            list.add(m);
        }
        return list;
    }

    private static String str(JsonObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        return obj.get(key).getAsString();
    }

    private static int intVal(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return 0;
        try { return obj.get(key).getAsInt(); } catch (Exception e) { return 0; }
    }

    private static long longVal(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) return 0L;
        try { return obj.get(key).getAsLong(); } catch (Exception e) { return 0L; }
    }
}
