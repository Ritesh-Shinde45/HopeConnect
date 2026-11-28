package com.ritesh.hoppeconnect;

import java.util.List;
import java.util.Map;

/**
 * Backend abstraction decoupling UI from the underlying cloud provider.
 * Currently backed by AppwriteCaseRepository (Phase 2); designed for seamless
 * swap to AwsCaseRepository (DynamoDB + S3 + API Gateway) in Phase 3.
 */
public interface CaseRepository {

    interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    void fetchCasesByStatus(String status, int limit, Callback<List<ReportModel>> callback);

    void updateCaseStatus(String reportId, String newStatus, Callback<Void> callback);

    void createReport(Map<String, Object> fields, Callback<String> callback);
}
