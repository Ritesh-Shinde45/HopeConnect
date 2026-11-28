package com.ritesh.hoppeconnect;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Shared timestamp parsing and 72-hour critical window utilities.
 */
public final class DateUtils {

    public static final long CRITICAL_WINDOW_MS = 72L * 60 * 60 * 1000;
    public static final long URGENT_WINDOW_MS   = 24L * 60 * 60 * 1000;

    private DateUtils() {}

    /**
     * Parses Appwrite ISO-8601 timestamps (with Z, +00:00, microseconds, or plain date)
     * as well as display timestamps into epoch milliseconds. Returns 0 if unparseable.
     */
    public static long parseIsoMillis(String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0L;
        String s = raw.trim();

        // Normalise ISO timezone suffixes & fractional precision to 3-digit millis
        String iso = s;
        if (iso.endsWith("Z")) {
            iso = iso.substring(0, iso.length() - 1);
        } else if (iso.length() > 6 && (iso.charAt(iso.length() - 6) == '+' || iso.charAt(iso.length() - 6) == '-')
                && iso.charAt(iso.length() - 3) == ':') {
            iso = iso.substring(0, iso.length() - 6);
        }
        int dotIdx = iso.indexOf('.');
        if (dotIdx > 0 && iso.length() - dotIdx - 1 > 3) {
            iso = iso.substring(0, dotIdx + 4);
        }

        String[] utcFormats = {
                "yyyy-MM-dd'T'HH:mm:ss.SSS",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd"
        };
        for (String fmt : utcFormats) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.US);
                sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date d = sdf.parse(iso);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {}
        }

        String[] localFormats = {
                "dd MMM yyyy, hh:mm a",
                "dd MMM, hh:mm a",
                "dd MMM yyyy",
                "yyyy-MM-dd HH:mm",
                "dd/MM/yyyy"
        };
        for (String fmt : localFormats) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.getDefault());
                Date d = sdf.parse(s);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {}
        }
        return 0L;
    }

    public static boolean isWithinCritical72Hours(long createdAtMs, long nowMs) {
        if (createdAtMs <= 0 || nowMs < createdAtMs) return false;
        return (nowMs - createdAtMs) <= CRITICAL_WINDOW_MS;
    }

    /**
     * Human-readable remaining/elapsed label for the critical 72-hour response window.
     */
    public static String formatCriticalWindowBadge(long createdAtMs, long nowMs) {
        if (createdAtMs <= 0 || nowMs < createdAtMs) return "";
        long elapsedMs = nowMs - createdAtMs;
        if (elapsedMs > CRITICAL_WINDOW_MS) {
            long days = elapsedMs / (24L * 60 * 60 * 1000);
            return days + "d open";
        }
        long remainingHrs = Math.max(1L, (CRITICAL_WINDOW_MS - elapsedMs) / (60L * 60 * 1000));
        if (elapsedMs <= URGENT_WINDOW_MS) {
            return "🚨 CRITICAL • " + remainingHrs + "h left in 72h";
        }
        return "⏱ 72h Window • " + remainingHrs + "h left";
    }
}
