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
}
