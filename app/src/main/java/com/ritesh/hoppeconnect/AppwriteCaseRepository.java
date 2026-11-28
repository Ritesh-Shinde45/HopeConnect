package com.ritesh.hoppeconnect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.appwrite.Query;
import io.appwrite.models.Document;
import io.appwrite.services.Databases;

/**
 * Appwrite-backed implementation of CaseRepository.
 */
public class AppwriteCaseRepository implements CaseRepository {

    @Override
    public void fetchCasesByStatus(String status, int limit, Callback<List<ReportModel>> callback) {
        new Thread(() -> {
            try {
                Databases db = AppwriteService.getDatabases();
                List<String> queries = new ArrayList<>();
                if (status != null && !status.isEmpty() && !"all".equalsIgnoreCase(status)) {
                    queries.add(Query.Companion.equal("status", status));
                }
                queries.add(Query.Companion.orderDesc("$createdAt"));
                queries.add(Query.Companion.limit(Math.max(1, limit)));

                List<? extends Document<?>> docs = AppwriteHelper.listDocuments(
                        db, AppwriteService.DB_ID, AppwriteService.COL_REPORTS, queries
                ).getDocuments();

                List<ReportModel> out = new ArrayList<>();
                for (Document<?> doc : docs) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> data = (Map<String, Object>) doc.getData();
                    out.add(MissedFragment.parseDocument(doc.getId(), data, doc.getCreatedAt()));
                }
                callback.onSuccess(out);
            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }

    @Override
    public void updateCaseStatus(String reportId, String newStatus, Callback<Void> callback) {
        new Thread(() -> {
            try {
                Databases db = AppwriteService.getDatabases();
                Map<String, Object> update = new HashMap<>();
                update.put("status", newStatus);
                AppwriteHelper.updateDocument(
                        db, AppwriteService.DB_ID, AppwriteService.COL_REPORTS, reportId, update
                );
                callback.onSuccess(null);
            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }

    @Override
    public void createReport(Map<String, Object> fields, Callback<String> callback) {
        new Thread(() -> {
            try {
                Databases db = AppwriteService.getDatabases();
                String id = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
                AppwriteHelper.createDocument(
                        db, AppwriteService.DB_ID, AppwriteService.COL_REPORTS, id, fields
                );
                callback.onSuccess(id);
            } catch (Exception e) {
                callback.onError(e);
            }
        }).start();
    }
}
