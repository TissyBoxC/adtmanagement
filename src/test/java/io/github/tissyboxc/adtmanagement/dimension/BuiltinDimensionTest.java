package io.github.tissyboxc.adtmanagement.dimension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/**
 * Built-in server levels (overworld, nether, end, modded levels) are visible in
 * dimension management but remain read-only for destructive actions.
 */
final class BuiltinDimensionTest {
    @Test
    void legacySummaryConstructorsDefaultToNotBuiltin() {
        DimensionSummary ten = new DimensionSummary(
                "adt:arena", "adt:template", "Arena", true,
                "NOISE", 1, false, 0, "hash", "/tmp/arena.json");
        DimensionSummary eleven = new DimensionSummary(
                "adt:arena", "adt:template", "Arena", true,
                "NOISE", 1, false, 0, "hash", "/tmp/arena.json", "");

        assertFalse(ten.builtin());
        assertFalse(ten.isBuiltin());
        assertFalse(eleven.builtin());
    }

    @Test
    void builtinSummaryCarriesTheFlag() {
        DimensionSummary overworld = builtin("minecraft:overworld");

        assertTrue(overworld.builtin());
        assertTrue(overworld.loaded());
        assertTrue(overworld.available());
        assertEquals("", overworld.templateId());
        assertEquals("", overworld.path());
    }

    @Test
    void mergeKeepsManagedRowsFirstAndDeduplicatesById() {
        DimensionSummary managed = dynamic("adt:arena");
        DimensionSummary overworld = builtin("minecraft:overworld");
        DimensionSummary nether = builtin("minecraft:the_nether");
        DimensionSummary duplicate = builtin("adt:arena");

        List<DimensionSummary> merged = DynamicDimensionService.mergeBuiltin(
                List.of(managed),
                List.of(overworld, duplicate, nether)
        );

        assertEquals(List.of("adt:arena", "minecraft:overworld", "minecraft:the_nether"),
                merged.stream().map(DimensionSummary::id).toList());
        assertFalse(merged.getFirst().builtin());
        assertTrue(merged.get(1).builtin());
    }

    @Test
    void mergeToleratesNullCollections() {
        List<DimensionSummary> merged = DynamicDimensionService.mergeBuiltin(null, null);

        assertTrue(merged.isEmpty());
    }

    @Test
    void builtinDimensionsAreNeverDeletable() {
        assertEquals("builtin_protected",
                DynamicDimensionService.deletionFailureCode(false, true));
        assertEquals("not_found",
                DynamicDimensionService.deletionFailureCode(false, false));
        assertEquals("",
                DynamicDimensionService.deletionFailureCode(true, false));
    }

    @Test
    void layeredSpawnUsesGeneratorHeightAndKeepsXZ() {
        BlockPos spawn = DynamicDimensionService.layeredSpawn(
                new BlockPos(120, 300, -45), 5, 0, 256);

        assertEquals(120, spawn.getX());
        assertEquals(5, spawn.getY());
        assertEquals(-45, spawn.getZ());
    }

    @Test
    void layeredSpawnClampsToBuildRange() {
        assertEquals(255, DynamicDimensionService.layeredSpawn(
                new BlockPos(0, 0, 0), 999, 0, 256).getY());
        assertEquals(0, DynamicDimensionService.layeredSpawn(
                new BlockPos(0, 0, 0), -999, 0, 256).getY());
        assertEquals(-64, DynamicDimensionService.layeredSpawn(
                new BlockPos(0, 0, 0), -999, -64, 320).getY());
    }

    @Test
    void voidSpawnHeightsAreSixtyFourAboveTheDimensionFloor() {
        assertEquals(0, DynamicDimensionService.layeredSpawn(
                new BlockPos(0, 0, 0), -64 + 64, -64, 320).getY());
        assertEquals(64, DynamicDimensionService.layeredSpawn(
                new BlockPos(0, 0, 0), 0 + 64, 0, 256).getY());
    }

    private static DimensionSummary builtin(String id) {
        return new DimensionSummary(
                id, "", id, true, "NoiseBasedChunkGenerator",
                64, false, 0, "", "", "", true);
    }

    private static DimensionSummary dynamic(String id) {
        return new DimensionSummary(
                id, "adt:template", id, true, "NOISE",
                1, false, 0, "hash", "/tmp/arena.json", "", false);
    }
}
