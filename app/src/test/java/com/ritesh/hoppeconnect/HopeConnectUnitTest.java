package com.ritesh.hoppeconnect;

import org.junit.Test;

import static org.junit.Assert.*;

public class HopeConnectUnitTest {

    @Test
    public void dateUtils_parsesAppwriteIsoFormats() {
        long msMicro = DateUtils.parseIsoMillis("2026-06-23T01:27:48.123456+00:00");
        long msZ     = DateUtils.parseIsoMillis("2026-06-23T01:27:48.123Z");
        long msDate  = DateUtils.parseIsoMillis("2026-06-23");

        assertTrue(msMicro > 0);
        assertEquals(msMicro, msZ);
        assertTrue(msDate > 0);
        assertEquals(0L, DateUtils.parseIsoMillis(""));
        assertEquals(0L, DateUtils.parseIsoMillis(null));
    }

    @Test
    public void dateUtils_critical72HourWindow() {
        long now = 1_780_000_000_000L;
        long fiveHoursAgo = now - 5L * 3600 * 1000;
        long fortyHoursAgo = now - 40L * 3600 * 1000;
        long eightyHoursAgo = now - 80L * 3600 * 1000;

        assertTrue(DateUtils.isWithinCritical72Hours(fiveHoursAgo, now));
        assertTrue(DateUtils.isWithinCritical72Hours(fortyHoursAgo, now));
        assertFalse(DateUtils.isWithinCritical72Hours(eightyHoursAgo, now));

        assertTrue(DateUtils.formatCriticalWindowBadge(fiveHoursAgo, now).contains("CRITICAL"));
        assertTrue(DateUtils.formatCriticalWindowBadge(fortyHoursAgo, now).contains("72h Window"));
        assertEquals("3d open", DateUtils.formatCriticalWindowBadge(eightyHoursAgo, now));
    }

    @Test
    public void faceEmbeddingCache_roundtrips192DFloatVector() {
        float[] vec = new float[192];
        for (int i = 0; i < vec.length; i++) {
            vec[i] = (i - 96) / 100.0f;
        }
        byte[] bytes = FaceEmbeddingCache.floatsToBytes(vec);
        assertEquals(192 * 4, bytes.length);

        float[] restored = FaceEmbeddingCache.bytesToFloats(bytes);
        assertNotNull(restored);
        assertArrayEquals(vec, restored, 1e-6f);

        assertNull(FaceEmbeddingCache.bytesToFloats(new byte[3]));
        assertNull(FaceEmbeddingCache.bytesToFloats(null));
    }

    @Test
    public void policeUtils_validatesStationAndFormatsFirAndSortsTriage() {
        assertFalse(PoliceUtils.isValidStationInfo("PS", "123"));
        assertFalse(PoliceUtils.isValidStationInfo("Pune PS", "12"));
        assertTrue(PoliceUtils.isValidStationInfo("Pune Shivajinagar PS", "MH-204"));

        String formatted = PoliceUtils.formatOfficialFirDescription(
                "Pune PS", "204/2026", "Last seen near gate 2");
        assertTrue(formatted.startsWith("[POLICE VERIFIED • Pune PS • FIR: 204/2026]"));
        assertTrue(formatted.contains("Last seen near gate 2"));
        assertEquals(formatted, PoliceUtils.formatOfficialFirDescription("Pune PS", "204/2026", formatted));

        long now = 1_780_000_000_000L;
        ReportModel oldFound = new ReportModel();
        oldFound.id = "1";
        oldFound.status = "found";
        oldFound.createdAt = now - 10L * 3600 * 1000;

        ReportModel criticalActive = new ReportModel();
        criticalActive.id = "2";
        criticalActive.status = "active";
        criticalActive.createdAt = now - 20L * 3600 * 1000;

        java.util.List<ReportModel> list = new java.util.ArrayList<>();
        list.add(oldFound);
        list.add(criticalActive);
        PoliceUtils.sortByTriagePriority(list, now);
        assertEquals("2", list.get(0).id);
    }

    @Test
    public void cloudConfig_normalizesEndpointsAndParsesAwsCasesJson() throws Exception {
        assertEquals("https://api.example.com", CloudConfig.normalizeEndpoint(" https://api.example.com/// "));
        assertEquals("", CloudConfig.normalizeEndpoint(null));

        String json = "{\"cases\":[{\"reportId\":\"aws-1\",\"name\":\"Riya\",\"age\":14,"
                + "\"gender\":\"Female\",\"status\":\"active\",\"createdAt\":1780000000000,"
                + "\"photoUrls\":[\"https://s3.example.com/1.jpg\"]}]}";
        java.util.List<ReportModel> parsed = AwsCaseRepository.parseCasesJson(json);
        assertEquals(1, parsed.size());
        assertEquals("aws-1", parsed.get(0).id);
        assertEquals("Riya", parsed.get(0).name);
        assertEquals(14, parsed.get(0).age);
        assertEquals(1, parsed.get(0).photoUrls.size());
    }

    @Test
    public void privacyUtils_masksPhoneNumbersSafely() {
        assertEquals("", PrivacyUtils.maskPhoneNumber(null));
        assertEquals("Not provided", PrivacyUtils.maskPhoneNumber("Not provided"));
        assertEquals("1234", PrivacyUtils.maskPhoneNumber("1234"));
        assertEquals("+•• ••••••2345", PrivacyUtils.maskPhoneNumber("+91 9823012345"));
    }
}
