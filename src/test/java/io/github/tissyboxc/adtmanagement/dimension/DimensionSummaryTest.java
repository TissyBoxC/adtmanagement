package io.github.tissyboxc.adtmanagement.dimension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

/**
 * P2-4: a descriptor that exists on disk but failed to restore must be
 * distinguishable from a healthy one.
 */
final class DimensionSummaryTest {
    @Test
    void legacyConstructorProducesAHealthySummary() {
        DimensionSummary summary = new DimensionSummary(
                "adt:arena", "adt:template", "Arena", false,
                "NOISE", 2, true, 0, "hash", "/tmp/arena.json");

        assertEquals("", summary.loadError());
        assertFalse(summary.loadFailed());
        assertFalse(summary.available());
    }

    @Test
    void nullLoadErrorIsNormalisedToEmpty() {
        DimensionSummary summary = new DimensionSummary(
                "adt:arena", "adt:template", "Arena", true,
                "NOISE", 2, true, 1, "hash", "/tmp/arena.json", null);

        assertEquals("", summary.loadError());
        assertFalse(summary.loadFailed());
        assertTrue(summary.available());
    }

    @Test
    void blankLoadErrorCountsAsHealthy() {
        DimensionSummary summary = summaryWithError("   ");

        assertFalse(summary.loadFailed());
        assertFalse(summary.available());
    }

    @Test
    void loadFailureIsReportedAndMakesTheDimensionUnavailable() {
        DimensionSummary summary = summaryWithError("biome_missing: minecraft:nowhere");

        assertTrue(summary.loadFailed());
        assertEquals("biome_missing: minecraft:nowhere", summary.loadError());
        assertFalse(summary.available());
    }

    @Test
    void loadedSummaryIsAvailable() {
        DimensionSummary summary = new DimensionSummary(
                "adt:arena", "adt:template", "Arena", true,
                "NOISE", 2, true, 3, "hash", "/tmp/arena.json", "");

        assertTrue(summary.available());
        assertFalse(summary.loadFailed());
    }

    @Test
    void jsonRoundTripKeepsTheLoadError() {
        DimensionSummary summary = summaryWithError("level_creation_failed: boom");
        Gson gson = new Gson();

        DimensionSummary decoded = gson.fromJson(gson.toJson(summary), DimensionSummary.class);

        assertEquals(summary, decoded);
        assertEquals("level_creation_failed: boom", decoded.loadError());
    }

    private static DimensionSummary summaryWithError(String error) {
        return new DimensionSummary(
                "adt:arena", "adt:template", "Arena", false,
                "NOISE", 2, true, 0, "hash", "/tmp/arena.json", error);
    }
}
