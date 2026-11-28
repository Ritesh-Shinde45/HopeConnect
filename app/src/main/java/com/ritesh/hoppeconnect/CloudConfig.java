package com.ritesh.hoppeconnect;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Runtime configuration and feature-flag switch between Appwrite (Phase 0-2)
 * and AWS API Gateway (Phase 3).
 */
public final class CloudConfig {

    public static final String PREFS_CLOUD       = "cloud_config";
    public static final String KEY_BACKEND       = "backend_provider";
    public static final String KEY_AWS_ENDPOINT  = "aws_api_endpoint";

    public static final String BACKEND_APPWRITE  = "appwrite";
    public static final String BACKEND_AWS       = "aws";

    private CloudConfig() {}

    public static String getBackendProvider(Context context) {
        if (context == null) return BACKEND_APPWRITE;
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_CLOUD, Context.MODE_PRIVATE);
        return prefs.getString(KEY_BACKEND, BACKEND_APPWRITE);
    }

    public static String getAwsEndpoint(Context context) {
        if (context == null) return "";
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_CLOUD, Context.MODE_PRIVATE);
        return normalizeEndpoint(prefs.getString(KEY_AWS_ENDPOINT, ""));
    }

    public static boolean isAwsEnabled(Context context) {
        return BACKEND_AWS.equalsIgnoreCase(getBackendProvider(context))
                && !getAwsEndpoint(context).isEmpty();
    }

    public static void configureAws(Context context, String apiEndpoint, boolean enableAws) {
        if (context == null) return;
        String clean = normalizeEndpoint(apiEndpoint);
        context.getApplicationContext()
                .getSharedPreferences(PREFS_CLOUD, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_AWS_ENDPOINT, clean)
                .putString(KEY_BACKEND, (enableAws && !clean.isEmpty())
                        ? BACKEND_AWS : BACKEND_APPWRITE)
                .apply();
    }

    public static String normalizeEndpoint(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
