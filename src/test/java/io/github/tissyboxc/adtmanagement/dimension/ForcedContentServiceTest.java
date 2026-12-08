package io.github.tissyboxc.adtmanagement.dimension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.StructureRule;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

final class ForcedContentServiceTest {
    private static final Gson GSON = new Gson();

    @Test
    void spawnRequiresForceFlagAllowModeAndANonEmptyWhitelist() {
        assertTrue(ForcedContentService.shouldForceSpawn(rule(true, RuleMode.ALLOW, List.of("minecraft:zombie"))));
        assertFalse(ForcedContentService.shouldForceSpawn(rule(false, RuleMode.ALLOW, List.of("minecraft:zombie"))));
        assertFalse(ForcedContentService.shouldForceSpawn(rule(true, RuleMode.ALL, List.of("minecraft:zombie"))));
        assertFalse(ForcedContentService.shouldForceSpawn(rule(true, RuleMode.DENY, List.of("minecraft:zombie"))));
        assertFalse(ForcedContentService.shouldForceSpawn(rule(true, RuleMode.ALLOW, List.of())));
        assertFalse(ForcedContentService.shouldForceSpawn(null));
    }

    @Test
    void structureRequiresForceFlagAllowModeAndANonEmptyStructureList() {
        assertTrue(ForcedContentService.shouldForceStructures(
                new StructureRule(RuleMode.ALLOW, List.of("minecraft:village_plains"), List.of(), true)));
        assertFalse(ForcedContentService.shouldForceStructures(
                new StructureRule(RuleMode.DENY, List.of("minecraft:village_plains"), List.of(), true)));
        assertFalse(ForcedContentService.shouldForceStructures(
                new StructureRule(RuleMode.ALL, List.of("minecraft:village_plains"), List.of(), true)));
        assertFalse(ForcedContentService.shouldForceStructures(
                new StructureRule(RuleMode.ALLOW, List.of("minecraft:village_plains"), List.of(), false)));
        assertFalse(ForcedContentService.shouldForceStructures(
                new StructureRule(RuleMode.ALLOW, List.of(), List.of(), true)));
        assertFalse(ForcedContentService.shouldForceStructures(null));
    }

    @Test
    void dueUsesTheConfiguredIntervalAndAllowsTheFirstRun() {
        assertTrue(ForcedContentService.due(0L, Long.MIN_VALUE, 100));
        assertTrue(ForcedContentService.due(200L, 100L, 100));
        assertFalse(ForcedContentService.due(199L, 100L, 100));
        assertFalse(ForcedContentService.due(100L, 100L, 100));
    }

    @Test
    void placementKeysRoundTripThePosition() {
        String key = ForcedContentService.placedKey("minecraft:village_plains", 12, -34);

        assertEquals("minecraft:village_plains@12,-34", key);
        assertEquals("12,-34", ForcedContentService.positionFromKey(key));
        assertEquals("12,-34", ForcedContentService.positionKey(12, -34));
    }

    @Test
    void forcedStateRoundTripsAsJson() {
        String json = GSON.toJson(new ForcedContentService.ForcedState(
                ForcedContentService.FORCED_SCHEMA_VERSION,
                List.of("minecraft:village_plains@12,-34")
        ));
        ForcedContentService.ForcedState state =
                GSON.fromJson(json, ForcedContentService.ForcedState.class);

        assertNotNull(state);
        assertEquals(ForcedContentService.FORCED_SCHEMA_VERSION, state.schemaVersion());
        assertEquals(List.of("minecraft:village_plains@12,-34"), state.placed());
    }

    @Test
    void forcedPathMirrorsTheDescriptorLayout() {
        Path root = Path.of("world", "adtmanagement", "dimensions");
        Path path = ForcedContentService.forcedPath(root, "adt:foo/bar");

        assertNotNull(path);
        assertEquals(
                root.resolve("adt").resolve("foo").resolve("bar-forced.json").normalize(),
                path
        );
    }

    @Test
    void unsafeDimensionIdsDoNotResolveAPath() {
        Path root = Path.of("world", "adtmanagement", "dimensions");

        assertNull(ForcedContentService.forcedPath(root, "adt:../escape"));
        assertNull(ForcedContentService.forcedPath(root, "adt:"));
        assertNull(ForcedContentService.forcedPath(null, "adt:ok"));
    }

    @Test
    void voidSurfacesFallBackToThePlayersSafeHeight() {
        assertEquals(64,
                ForcedContentService.chooseSpawnY(0, 0, 255, 64, false));
        assertEquals(64,
                ForcedContentService.chooseSpawnY(0, 0, 255, 0, false));
        assertEquals(64,
                ForcedContentService.chooseSpawnY(0, 0, 255, 1, false));
        assertEquals(33,
                ForcedContentService.chooseSpawnY(33, 0, 255, 33, true));
        assertEquals(-40,
                ForcedContentService.chooseSpawnY(-64, -64, 319, -40, false));
        assertEquals(318,
                ForcedContentService.chooseSpawnY(-64, -64, 319, 9999, false));
    }

    @Test
    void structureBoundingBoxesExpandBeyondTheOldCenterRadius() {
        int[] wide = ForcedContentService.boundedChunkRange(0, -500, 500, 12);
        assertEquals(-12, wide[0]);
        assertEquals(12, wide[1]);

        int[] offset = ForcedContentService.boundedChunkRange(10, 80, 112, 4);
        assertEquals(6, offset[0]);
        assertEquals(7, offset[1]);
    }

    private static SpawnRule rule(boolean forceSpawn, RuleMode mode, List<String> entities) {
        return new SpawnRule(
                true, mode, entities, List.of(),
                0, 0, false, false, false, false, false, forceSpawn);
    }
}
