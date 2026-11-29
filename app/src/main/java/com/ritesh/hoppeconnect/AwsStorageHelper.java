package com.ritesh.hoppeconnect;

import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Direct-to-S3 media upload helper backed by /media/presign on AWS API Gateway.
 */
public final class AwsStorageHelper {

    public static final class UploadResult {
        public final String s3Key;
        public final String viewUrl;

        public UploadResult(String s3Key, String viewUrl) {
            this.s3Key = s3Key;
            this.viewUrl = viewUrl;
        }
    }

    private AwsStorageHelper() {}

    public static UploadResult uploadBytes(byte[] bytes, String folder, String contentType) throws Exception {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Cannot upload empty file");
        }
        String ct = (contentType == null || contentType.isEmpty()) ? "image/jpeg" : contentType;

        Map<String, Object> presignReq = new HashMap<>();
        presignReq.put("folder", folder != null ? folder : "reports");
        presignReq.put("contentType", ct);

        JsonObject presign = AwsApiClient.post("/media/presign", presignReq);
        String uploadUrl = AwsApiClient.str(presign, "uploadUrl", "");
        String viewUrl = AwsApiClient.str(presign, "viewUrl", "");
        String s3Key = AwsApiClient.str(presign, "key", "");
        if (uploadUrl.isEmpty()) {
            throw new Exception("AWS presign did not return an uploadUrl");
        }

        Request putReq = new Request.Builder()
                .url(uploadUrl)
                .put(RequestBody.create(bytes, MediaType.parse(ct)))
                .addHeader("Content-Type", ct)
                .build();

        try (Response putRes = AwsApiClient.getHttpClient().newCall(putReq).execute()) {
            if (!putRes.isSuccessful()) {
                throw new Exception("S3 upload failed HTTP " + putRes.code());
            }
        }
        return new UploadResult(s3Key, viewUrl);
    }
}
