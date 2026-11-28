package com.ritesh.hoppeconnect;

import android.content.Context;

/**
 * Privacy helper ensuring personal phone numbers remain masked on public views
 * ("Hidden phone numbers and moderated reports protect privacy").
 */
public final class PrivacyUtils {

    private static final String PREFS = "settings";
    private static final String KEY_MASK_PHONES = "mask_public_phones";

    private PrivacyUtils() {}

    public static boolean isPhoneMaskingEnabled(Context context) {
        if (context == null) return true;
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_MASK_PHONES, true);
    }

    public static void setPhoneMaskingEnabled(Context context, boolean enabled) {
        if (context == null) return;
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_MASK_PHONES, enabled)
                .apply();
    }

    /**
     * Masks all digits except the last 4 (e.g. "+919823012345" -> "•••••••••2345").
     * Preserves empty/non-phone placeholders like "Not provided".
     */
    public static String maskPhoneNumber(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "Not provided".equalsIgnoreCase(trimmed)) return trimmed;

        int digitCount = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isDigit(trimmed.charAt(i))) digitCount++;
        }
        if (digitCount <= 4) return trimmed;

        StringBuilder out = new StringBuilder(trimmed.length());
        int seenDigits = 0;
        int maskLimit = digitCount - 4;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isDigit(c)) {
                out.append(seenDigits < maskLimit ? '•' : c);
                seenDigits++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
