package com.ritesh.hoppeconnect;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Local SQLite cache of MobileFaceNet facial embeddings and report metadata.
 * Enables offline on-device face matching when network connectivity is unavailable
 * and accelerates online scans by skipping already-indexed reports.
 */
public class FaceEmbeddingCache extends SQLiteOpenHelper {

    private static final String DB_NAME    = "hoppe_face_cache.db";
    private static final int    DB_VERSION = 1;
    private static final String TABLE      = "face_embeddings";

    public static class CachedEntry {
        public final ReportModel report;
        public final float[]     embedding;

        public CachedEntry(ReportModel report, float[] embedding) {
            this.report    = report;
            this.embedding = embedding;
        }
    }

    private static volatile FaceEmbeddingCache instance;

    public static FaceEmbeddingCache getInstance(Context context) {
        if (instance == null) {
            synchronized (FaceEmbeddingCache.class) {
                if (instance == null) {
                    instance = new FaceEmbeddingCache(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private FaceEmbeddingCache(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                + "report_id TEXT PRIMARY KEY,"
                + "name TEXT,"
                + "age INTEGER,"
                + "gender TEXT,"
                + "status TEXT,"
                + "city TEXT,"
                + "description TEXT,"
                + "missing_since TEXT,"
                + "contact TEXT,"
                + "emergency_contact1 TEXT,"
                + "photo_url TEXT,"
                + "location_lat TEXT,"
                + "location_lng TEXT,"
                + "created_at INTEGER,"
                + "embedding BLOB,"
                + "updated_at INTEGER"
                + ")");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("DROP TABLE IF EXISTS " + TABLE);
        onCreate(db);
    }

    public synchronized void upsert(ReportModel report, String city, float[] embedding) {
        if (report == null || report.id == null || embedding == null || embedding.length == 0) {
            return;
        }
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("report_id", report.id);
        cv.put("name", nz(report.name));
        cv.put("age", report.age);
        cv.put("gender", nz(report.gender));
        cv.put("status", nz(report.status));
        cv.put("city", nz(city));
        cv.put("description", nz(report.description));
        cv.put("missing_since", nz(report.missingSince));
        cv.put("contact", nz(report.contact));
        cv.put("emergency_contact1", nz(report.emergencyContact1));
        cv.put("photo_url", (report.photoUrls != null && !report.photoUrls.isEmpty())
                ? report.photoUrls.get(0) : "");
        cv.put("location_lat", nz(report.locationLat));
        cv.put("location_lng", nz(report.locationLng));
        cv.put("created_at", report.createdAt);
        cv.put("embedding", floatsToBytes(embedding));
        cv.put("updated_at", System.currentTimeMillis());

        db.insertWithOnConflict(TABLE, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized float[] getEmbedding(String reportId) {
        if (reportId == null || reportId.isEmpty()) return null;
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(TABLE, new String[]{"embedding"},
                "report_id = ?", new String[]{reportId}, null, null, null)) {
            if (c.moveToFirst()) {
                return bytesToFloats(c.getBlob(0));
            }
        }
        return null;
    }

    public synchronized List<CachedEntry> getCachedEntries(
            String ageFilter, String genderFilter, String cityFilter) {
        List<CachedEntry> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String cityLower = cityFilter != null ? cityFilter.trim().toLowerCase() : "";

        try (Cursor c = db.query(TABLE, null, null, null, null, null, "updated_at DESC")) {
            while (c.moveToNext()) {
                String status = c.getString(c.getColumnIndexOrThrow("status"));
                if (!"active".equalsIgnoreCase(status) && !"found".equalsIgnoreCase(status)) {
                    continue;
                }

                int age = c.getInt(c.getColumnIndexOrThrow("age"));
                if ("Child".equals(ageFilter) && age >= 18) continue;
                if ("Adult".equals(ageFilter) && (age < 18 || age > 60)) continue;
                if ("Elderly".equals(ageFilter) && age <= 60) continue;

                String gender = c.getString(c.getColumnIndexOrThrow("gender"));
                if (!"Any".equals(genderFilter) && gender != null
                        && !gender.equalsIgnoreCase(genderFilter)) {
                    continue;
                }

                String city = c.getString(c.getColumnIndexOrThrow("city"));
                if (!cityLower.isEmpty() && (city == null
                        || !city.toLowerCase().contains(cityLower))) {
                    continue;
                }

                float[] emb = bytesToFloats(c.getBlob(c.getColumnIndexOrThrow("embedding")));
                if (emb == null || emb.length == 0) continue;

                ReportModel m = new ReportModel();
                m.id                = c.getString(c.getColumnIndexOrThrow("report_id"));
                m.name              = c.getString(c.getColumnIndexOrThrow("name"));
                m.age               = age;
                m.gender            = gender;
                m.status            = status;
                m.description       = c.getString(c.getColumnIndexOrThrow("description"));
                m.missingSince      = c.getString(c.getColumnIndexOrThrow("missing_since"));
                m.contact           = c.getString(c.getColumnIndexOrThrow("contact"));
                m.emergencyContact1 = c.getString(c.getColumnIndexOrThrow("emergency_contact1"));
                m.locationLat       = c.getString(c.getColumnIndexOrThrow("location_lat"));
                m.locationLng       = c.getString(c.getColumnIndexOrThrow("location_lng"));
                m.createdAt         = c.getLong(c.getColumnIndexOrThrow("created_at"));
                String photoUrl     = c.getString(c.getColumnIndexOrThrow("photo_url"));
                m.photoUrls         = (photoUrl != null && !photoUrl.isEmpty())
                        ? Collections.singletonList(photoUrl)
                        : Collections.emptyList();

                out.add(new CachedEntry(m, emb));
            }
        }
        return out;
    }

    public synchronized int count() {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + TABLE, null)) {
            if (c.moveToFirst()) return c.getInt(0);
        }
        return 0;
    }

    public static byte[] floatsToBytes(float[] values) {
        if (values == null) return new byte[0];
        ByteBuffer buf = ByteBuffer.allocate(values.length * 4).order(ByteOrder.BIG_ENDIAN);
        for (float v : values) buf.putFloat(v);
        return buf.array();
    }

    public static float[] bytesToFloats(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length % 4 != 0) return null;
        int n = bytes.length / 4;
        float[] out = new float[n];
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        for (int i = 0; i < n; i++) out[i] = buf.getFloat();
        return out;
    }

    private static String nz(String s) {
        return s != null ? s : "";
    }
}
