package com.ritesh.hoppeconnect;

import java.util.Comparator;
import java.util.List;

/**
 * Pure helper functions for Phase 2 Police Portal triage, FIR formatting, and sorting.
 */
public final class PoliceUtils {

    private PoliceUtils() {}

    public static boolean isValidStationInfo(String stationName, String badgeId) {
        return stationName != null && stationName.trim().length() >= 3
                && badgeId != null && badgeId.trim().length() >= 3;
    }

    public static String formatOfficialFirDescription(
            String stationName, String firNumber, String description) {
        String st = stationName != null ? stationName.trim() : "";
        String fir = firNumber != null ? firNumber.trim() : "";
        String desc = description != null ? description.trim() : "";

        StringBuilder prefix = new StringBuilder();
        if (!st.isEmpty() || !fir.isEmpty()) {
            prefix.append("[POLICE VERIFIED");
            if (!st.isEmpty()) prefix.append(" • ").append(st);
            if (!fir.isEmpty()) prefix.append(" • FIR: ").append(fir);
            prefix.append("]");
        }
        if (prefix.length() == 0) return desc;
        if (desc.isEmpty()) return prefix.toString();
        if (desc.startsWith("[POLICE VERIFIED")) return desc;
        return prefix + "\n" + desc;
    }

    /**
     * Sorts cases by urgency: pending/active within 72h critical window first,
     * then newest createdAt descending.
     */
    public static void sortByTriagePriority(List<ReportModel> cases, long nowMs) {
        if (cases == null) return;
        cases.sort(new Comparator<ReportModel>() {
            @Override
            public int compare(ReportModel a, ReportModel b) {
                boolean aUrgent = isUrgentActive(a, nowMs);
                boolean bUrgent = isUrgentActive(b, nowMs);
                if (aUrgent != bUrgent) return aUrgent ? -1 : 1;
                return Long.compare(b.createdAt, a.createdAt);
            }
        });
    }

    private static boolean isUrgentActive(ReportModel m, long nowMs) {
        if (m == null) return false;
        boolean active = "active".equalsIgnoreCase(m.status) || "pending".equalsIgnoreCase(m.status);
        return active && DateUtils.isWithinCritical72Hours(m.createdAt, nowMs);
    }
}
