package com.ritesh.hoppeconnect;

import android.content.Context;

/**
 * Centralised backend configuration backed by BuildConfig (populated from local.properties).
 */
public final class CloudConfig {

    public static final String BACKEND_AWS = "aws";

    private CloudConfig() {}

    public static String getBackendProvider(Context context) {
        return BACKEND_AWS;
    }

    public static String getAwsEndpoint(Context context) {
        return normalizeEndpoint(BuildConfig.AWS_API_ENDPOINT);
    }

    public static boolean isAwsEnabled(Context context) {
        return !getAwsEndpoint(context).isEmpty();
    }

    public static boolean isAdminEmail(String email) {
        return email != null && !BuildConfig.ADMIN_EMAIL.isEmpty()
                && BuildConfig.ADMIN_EMAIL.equalsIgnoreCase(email.trim());
    }

    public static String normalizeEndpoint(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }
}
