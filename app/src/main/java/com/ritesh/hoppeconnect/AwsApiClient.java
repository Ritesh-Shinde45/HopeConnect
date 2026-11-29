package com.ritesh.hoppeconnect;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Shared HTTP client for the HopeConnect AWS API Gateway + Lambda + DynamoDB + S3 + Rekognition backend.
 */
public final class AwsApiClient {

    public static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final Gson GSON = new Gson();
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build();

    private AwsApiClient() {}

    public static OkHttpClient getHttpClient() {
        return CLIENT;
    }

    public static String getBaseUrl() {
        return CloudConfig.normalizeEndpoint(BuildConfig.AWS_API_ENDPOINT);
    }

    public static String enc(String val) {
        if (val == null) return "";
        try {
            return URLEncoder.encode(val, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return val;
        }
    }

    public static JsonObject get(String path) throws Exception {
        Request req = new Request.Builder()
                .url(getBaseUrl() + path)
                .get()
                .build();
        return executeJson(req);
    }

    public static JsonObject post(String path, Map<String, ?> payload) throws Exception {
        RequestBody body = RequestBody.create(GSON.toJson(payload != null ? payload : new HashMap<>()), JSON);
        Request req = new Request.Builder()
                .url(getBaseUrl() + path)
                .post(body)
                .build();
        return executeJson(req);
    }

    public static JsonObject patch(String path, Map<String, ?> payload) throws Exception {
        RequestBody body = RequestBody.create(GSON.toJson(payload != null ? payload : new HashMap<>()), JSON);
        Request req = new Request.Builder()
                .url(getBaseUrl() + path)
                .patch(body)
                .build();
        return executeJson(req);
    }

    public static JsonObject delete(String path) throws Exception {
        Request req = new Request.Builder()
                .url(getBaseUrl() + path)
                .delete()
                .build();
        return executeJson(req);
    }

    private static JsonObject executeJson(Request req) throws Exception {
        String base = getBaseUrl();
        if (base.isEmpty()) {
            throw new IllegalStateException("AWS_API_ENDPOINT is not configured in local.properties.");
        }
        try (Response res = CLIENT.newCall(req).execute()) {
            String raw = res.body() != null ? res.body().string() : "{}";
            JsonObject obj;
            try {
                JsonElement el = JsonParser.parseString(raw);
                obj = el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
            } catch (Exception parseEx) {
                obj = new JsonObject();
            }
            if (!res.isSuccessful()) {
                String msg = str(obj, "error", "HTTP " + res.code());
                throw new Exception(msg);
            }
            return obj;
        }
    }

    // ── Auth & Users ────────────────────────────────────────────────────────

    public static JsonObject login(String identifier, String password, boolean isPhone, String role) throws Exception {
        Map<String, Object> body = new HashMap<>();
        if (isPhone) body.put("phone", identifier);
        else body.put("email", identifier);
        body.put("password", password);
        if (role != null && !role.isEmpty()) body.put("role", role);
        return post("/auth/login", body);
    }

    public static JsonObject register(Map<String, Object> fields) throws Exception {
        return post("/auth/register", fields);
    }

    public static JsonObject googleAuth(String email, String name, String photoUrl) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("name", name != null ? name : "HopeConnect User");
        if (photoUrl != null) body.put("profilePhotoUrl", photoUrl);
        return post("/auth/google", body);
    }

    public static JsonObject changePassword(String userId, String oldPassword, String newPassword) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("userId", userId);
        body.put("oldPassword", oldPassword);
        body.put("newPassword", newPassword);
        return post("/auth/change-password", body);
    }

    public static JsonObject sendEmailOtp(String email, String name) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        if (name != null && !name.isEmpty()) body.put("name", name);
        return post("/auth/send-otp", body);
    }

    public static JsonObject verifyEmailOtp(String email, String code, String newPassword) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("code", code);
        if (newPassword != null && !newPassword.isEmpty()) body.put("newPassword", newPassword);
        return post("/auth/verify-otp", body);
    }

    public static List<JsonObject> listAlerts(int limit) throws Exception {
        return toObjectList(get("/alerts?limit=" + Math.max(1, limit)), "alerts");
    }

    public static JsonObject updateAlertStatus(String alertId, String status) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("status", status);
        return patch("/alerts/" + enc(alertId), body);
    }

    public static JsonObject getUser(String userId) throws Exception {
        JsonObject res = get("/users/" + enc(userId));
        return obj(res, "user");
    }

    public static List<JsonObject> listUsers(String roleFilter, String query) throws Exception {
        StringBuilder path = new StringBuilder("/users?limit=250");
        if (roleFilter != null && !roleFilter.isEmpty()) path.append("&role=").append(enc(roleFilter));
        if (query != null && !query.isEmpty()) path.append("&q=").append(enc(query));
        return toObjectList(get(path.toString()), "users");
    }

    public static JsonObject findUserByEmail(String email) throws Exception {
        List<JsonObject> list = toObjectList(get("/users?email=" + enc(email)), "users");
        return list.isEmpty() ? null : list.get(0);
    }

    public static JsonObject findUserByPhone(String phone) throws Exception {
        List<JsonObject> list = toObjectList(get("/users?phone=" + enc(phone)), "users");
        return list.isEmpty() ? null : list.get(0);
    }

    public static JsonObject updateUser(String userId, Map<String, Object> updates) throws Exception {
        return patch("/users/" + enc(userId), updates);
    }

    // ── Cases / Reports ─────────────────────────────────────────────────────

    public static List<JsonObject> listCases(String status, String userId, String q, int limit) throws Exception {
        String st = (status == null || status.isEmpty()) ? "all" : status;
        StringBuilder path = new StringBuilder("/cases?status=").append(enc(st)).append("&limit=").append(Math.max(1, limit));
        if (userId != null && !userId.isEmpty()) path.append("&userId=").append(enc(userId));
        if (q != null && !q.isEmpty()) path.append("&q=").append(enc(q));
        return toObjectList(get(path.toString()), "cases");
    }

    public static JsonObject getCase(String reportId) throws Exception {
        JsonObject res = get("/cases/" + enc(reportId));
        return obj(res, "case");
    }

    public static JsonObject createCase(Map<String, Object> fields) throws Exception {
        return post("/cases", fields);
    }

    public static JsonObject updateCase(String reportId, Map<String, Object> updates) throws Exception {
        return patch("/cases/" + enc(reportId), updates);
    }

    public static JsonObject deleteCase(String reportId) throws Exception {
        return delete("/cases/" + enc(reportId));
    }

    // ── Community: Sightings, Notifications, Helps, Announcements, Chats ────

    public static List<JsonObject> listSightings(String reportId, String userId) throws Exception {
        StringBuilder path = new StringBuilder("/sightings?");
        if (reportId != null && !reportId.isEmpty()) path.append("reportId=").append(enc(reportId)).append("&");
        if (userId != null && !userId.isEmpty()) path.append("userId=").append(enc(userId));
        return toObjectList(get(path.toString()), "sightings");
    }

    public static JsonObject createSighting(Map<String, Object> fields) throws Exception {
        return post("/sightings", fields);
    }

    public static List<JsonObject> listNotifications(String userId, String type, int limit) throws Exception {
        StringBuilder path = new StringBuilder("/notifications?limit=").append(Math.max(1, limit));
        if (userId != null && !userId.isEmpty()) path.append("&userId=").append(enc(userId));
        if (type != null && !type.isEmpty()) path.append("&type=").append(enc(type));
        return toObjectList(get(path.toString()), "notifications");
    }

    public static JsonObject createNotification(Map<String, Object> fields) throws Exception {
        return post("/notifications", fields);
    }

    public static JsonObject updateNotification(String notificationId, Map<String, Object> fields) throws Exception {
        return patch("/notifications/" + enc(notificationId), fields);
    }

    public static List<JsonObject> listHelps(String helperId, String reporterId, String reportId) throws Exception {
        StringBuilder path = new StringBuilder("/helps?");
        if (helperId != null && !helperId.isEmpty()) path.append("helperId=").append(enc(helperId)).append("&");
        if (reporterId != null && !reporterId.isEmpty()) path.append("reporterId=").append(enc(reporterId)).append("&");
        if (reportId != null && !reportId.isEmpty()) path.append("reportId=").append(enc(reportId));
        return toObjectList(get(path.toString()), "helps");
    }

    public static JsonObject createHelp(Map<String, Object> fields) throws Exception {
        return post("/helps", fields);
    }

    public static List<JsonObject> listAnnouncements() throws Exception {
        return toObjectList(get("/announcements"), "announcements");
    }

    public static JsonObject createAnnouncement(Map<String, Object> fields) throws Exception {
        return post("/announcements", fields);
    }

    public static JsonObject deleteAnnouncement(String id) throws Exception {
        return delete("/announcements/" + enc(id));
    }

    public static List<JsonObject> listChats(String userId) throws Exception {
        return toObjectList(get("/chats?userId=" + enc(userId)), "chats");
    }

    public static JsonObject createOrGetChat(Map<String, Object> fields) throws Exception {
        return post("/chats", fields);
    }

    public static JsonObject updateChat(String chatId, Map<String, Object> fields) throws Exception {
        return patch("/chats/" + enc(chatId), fields);
    }

    public static List<JsonObject> listMessages(String chatId) throws Exception {
        return toObjectList(get("/chats/" + enc(chatId) + "/messages"), "messages");
    }

    public static JsonObject sendMessage(String chatId, Map<String, Object> fields) throws Exception {
        return post("/chats/" + enc(chatId) + "/messages", fields);
    }

    public static JsonObject updateMessage(String messageId, String text) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("text", text);
        return patch("/messages/" + enc(messageId), body);
    }

    public static JsonObject deleteMessage(String messageId) throws Exception {
        return delete("/messages/" + enc(messageId));
    }

    // ── Rekognition Face Indexing & Matching ────────────────────────────────

    public static JsonObject indexFace(String reportId, String s3Key) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("reportId", reportId);
        body.put("s3Key", s3Key);
        return post("/ai/index", body);
    }

    public static JsonObject matchFaceBase64(String imageBase64, double threshold, String source) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("imageBase64", imageBase64);
        body.put("threshold", threshold);
        body.put("source", source != null ? source : "Android Volunteer Match Scan");
        return post("/ai/match", body);
    }

    // ── Conversion Helpers ──────────────────────────────────────────────────

    public static ReportModel toReportModel(JsonObject obj) {
        ReportModel m = new ReportModel();
        if (obj == null) return m;
        String id = str(obj, "reportId", "");
        m.id                = !id.isEmpty() ? id : str(obj, "id", "");
        m.name              = str(obj, "name", "Unknown");
        m.age               = intVal(obj, "age");
        m.gender            = str(obj, "gender", "");
        m.missingSince      = str(obj, "missingSince", str(obj, "lastSeen", ""));
        m.contact           = str(obj, "contact", "");
        m.emergencyContact1 = str(obj, "emergencyContact1", "");
        m.emergencyContact2 = str(obj, "emergencyContact2", "");
        m.emergencyContact3 = str(obj, "emergencyContact3", "");
        m.description       = str(obj, "description", "");
        m.status            = str(obj, "status", "pending");
        m.userId            = str(obj, "userId", "");
        m.locationLat       = str(obj, "locationLat", "");
        m.locationLng       = str(obj, "locationLng", "");
        m.documentUrl       = resolveMediaUrl(str(obj, "documentUrl", ""));
        m.createdAt         = longVal(obj, "createdAt");

        List<String> urls = strList(obj, "photoUrls");
        if (urls.isEmpty()) {
            urls = strList(obj, "photoIds");
        }
        String singleUrl = resolveMediaUrl(str(obj, "photoUrl", ""));
        if (urls.isEmpty() && !singleUrl.isEmpty()) {
            urls.add(singleUrl);
        }
        m.photoUrls = urls;
        return m;
    }

    public static AdminReportModel toAdminReportModel(JsonObject obj) {
        String id = str(obj, "reportId", str(obj, "id", ""));
        String photo = resolveMediaUrl(str(obj, "photoUrl", ""));
        if (photo.isEmpty()) {
            List<String> urls = strList(obj, "photoUrls");
            if (!urls.isEmpty()) photo = urls.get(0);
        }
        long createdAtMs = longVal(obj, "createdAt");
        String date = createdAtMs > 0
                ? new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(createdAtMs))
                : "—";
        return new AdminReportModel(
                id,
                str(obj, "name", "Unknown"),
                String.valueOf(intVal(obj, "age")),
                str(obj, "gender", "—"),
                str(obj, "lastSeenLocation", str(obj, "location", "—")),
                str(obj, "status", "pending"),
                str(obj, "userId", ""),
                str(obj, "reporterName", "Citizen"),
                str(obj, "emergencyContact1", str(obj, "contact", "—")),
                photo,
                str(obj, "description", ""),
                date
        );
    }

    public static UserModel toUserModel(JsonObject obj) {
        long createdAtMs = longVal(obj, "createdAt");
        String date = createdAtMs > 0
                ? new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(createdAtMs))
                : "—";
        boolean blocked = boolVal(obj, "isBlocked") || boolVal(obj, "blocked");
        String status = blocked ? "blocked" : str(obj, "status", "active");
        UserModel model = new UserModel(
                str(obj, "userId", str(obj, "id", "")),
                str(obj, "name", "Unknown"),
                str(obj, "email", ""),
                str(obj, "username", str(obj, "phone", "")),
                status,
                date,
                intVal(obj, "reportsCount")
        );
        model.role = str(obj, "role", "user");
        model.phone = str(obj, "mobile", str(obj, "phone", ""));
        model.location = str(obj, "address", str(obj, "location", ""));
        model.emailVerified = boolVal(obj, "emailVerified");
        return model;
    }

    public static String resolveMediaUrl(String value) {
        if (value == null) return "";
        String s = value.trim();
        if (s.isEmpty() || s.startsWith("http://") || s.startsWith("https://")) {
            return s;
        }
        String base = getBaseUrl();
        if (base.isEmpty()) return s;
        return base + "/media/view?key=" + enc(s);
    }

    public static List<JsonObject> toObjectList(JsonObject root, String arrayKey) {
        List<JsonObject> out = new ArrayList<>();
        if (root == null || !root.has(arrayKey) || !root.get(arrayKey).isJsonArray()) return out;
        for (JsonElement el : root.getAsJsonArray(arrayKey)) {
            if (el != null && el.isJsonObject()) {
                out.add(el.getAsJsonObject());
            }
        }
        return out;
    }

    public static JsonObject obj(JsonObject root, String key) {
        if (root == null || !root.has(key) || !root.get(key).isJsonObject()) return new JsonObject();
        return root.getAsJsonObject(key);
    }

    public static String str(JsonObject obj, String key, String fallback) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        try {
            return obj.get(key).getAsString();
        } catch (Exception e) {
            return fallback;
        }
    }

    public static boolean boolVal(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return false;
        try {
            return obj.get(key).getAsBoolean();
        } catch (Exception e) {
            return "true".equalsIgnoreCase(str(obj, key, "false"));
        }
    }

    public static int intVal(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return 0;
        try {
            return obj.get(key).getAsInt();
        } catch (Exception e) {
            return 0;
        }
    }

    public static long longVal(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return 0L;
        try {
            return obj.get(key).getAsLong();
        } catch (Exception e) {
            return 0L;
        }
    }

    public static double doubleVal(JsonObject obj, String key, double fallback) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return fallback;
        try {
            return obj.get(key).getAsDouble();
        } catch (Exception e) {
            return fallback;
        }
    }

    public static List<String> strList(JsonObject obj, String key) {
        List<String> out = new ArrayList<>();
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) return out;
        JsonArray arr = obj.getAsJsonArray(key);
        for (JsonElement el : arr) {
            if (el != null && el.isJsonPrimitive()) {
                String v = resolveMediaUrl(el.getAsString());
                if (!v.isEmpty()) out.add(v);
            }
        }
        return out;
    }
}
