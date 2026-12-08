package io.github.tissyboxc.adtmanagement.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

final class TemplateModelTest {
    @Test
    void environmentRuleNormalisesTimeToADay() {
        assertEquals(23999L, new EnvironmentRule(true, -1L, false, false, false).fixedTime());
        assertEquals(6000L, new EnvironmentRule(false, 30000L, false, false, false).fixedTime());
        assertEquals(13000L, new EnvironmentRule(true, 13000L, false, false, false).fixedTime());
    }

    @Test
    void spawnRuleClampsCapsAndDefensivelyCopiesLists() {
        List<String> entities = new ArrayList<>(List.of("minecraft:zombie"));
        SpawnRule rule = new SpawnRule(
                true,
                RuleMode.ALLOW,
                entities,
                null,
                -5,
                -10,
                false,
                false,
                false,
                false,
                false
        );
        entities.add("minecraft:creeper");

        assertEquals(List.of("minecraft:zombie"), rule.entities());
        assertEquals(List.of(), rule.categories());
        assertEquals(0, rule.maxPerChunk());
        assertEquals(0, rule.maxTotal());
        assertNotSame(entities, rule.entities());
    }

    @Test
    void unrestrictedAndAllowOnlyFactoriesExpressTheExpectedPolicy() {
        SpawnRule unrestricted = SpawnRule.unrestricted();
        SpawnRule allow = SpawnRule.allowOnly(List.of("minecraft:cow"));

        assertFalse(unrestricted.enabled());
        assertEquals(RuleMode.ALL, unrestricted.mode());
        assertTrue(allow.enabled());
        assertEquals(RuleMode.ALLOW, allow.mode());
        assertEquals(List.of("minecraft:cow"), allow.entities());
    }

    @Test
    void legacyRuleConstructorsDefaultTheForceFlagsToFalse() {
        SpawnRule spawn = new SpawnRule(
                true, RuleMode.ALLOW, List.of("minecraft:zombie"), List.of(),
                0, 0, false, false, false, false, false);
        StructureRule structures = new StructureRule(
                RuleMode.ALLOW, List.of("minecraft:village_plains"), List.of());

        assertFalse(spawn.forceSpawn());
        assertFalse(structures.forcePlacement());
    }

    @Test
    void dimensionTemplateWithMethodsPreserveUnrelatedFields() {
        DimensionTemplate original = DimensionTemplate.blank(
                "test:base",
                "minecraft:the_nether",
                "minecraft:nether_wastes",
                "minecraft:nether",
                7L
        );
        SpawnRule spawn = SpawnRule.allowOnly(List.of("minecraft:piglin"));
        EnvironmentRule environment = new EnvironmentRule(true, 18000L, true, true, true);
        SpawnPoint point = new SpawnPoint(true, 1, 70, 2, 45.0F);

        DimensionTemplate changed = original
                .withSpawn(spawn)
                .withEnvironment(environment)
                .withSpawnPoint(point)
                .withId("test:changed");

        assertEquals("test:changed", changed.id());
        assertEquals(original.dimensionType(), changed.dimensionType());
        assertEquals(original.biomes(), changed.biomes());
        assertEquals(spawn, changed.spawn());
        assertEquals(environment, changed.environment());
        assertEquals(point, changed.spawnPoint());
    }

    @Test
    void withWorldOverridesDimensionTypeSeedAndBiomeMode() {
        DimensionTemplate original = DimensionTemplate.blank(
                "test:world",
                "minecraft:overworld",
                "minecraft:plains",
                "minecraft:overworld",
                0L
        );

        DimensionTemplate changed = original.withWorld("minecraft:the_end", 42L, BiomeMode.CHECKERBOARD);

        assertEquals("minecraft:the_end", changed.dimensionType());
        assertEquals(42L, changed.seed());
        assertEquals(BiomeMode.CHECKERBOARD, changed.biomeMode());
        assertEquals(original.biomes(), changed.biomes());
        assertEquals(original.generatorType(), changed.generatorType());
    }

    @Test
    void withStructuresReplacesOnlyTheStructureRule() {
        DimensionTemplate original = DimensionTemplate.blank(
                "test:structures",
                "minecraft:overworld",
                "minecraft:plains",
                "minecraft:overworld",
                11L
        ).withSpawn(SpawnRule.allowOnly(List.of("minecraft:cow")));
        StructureRule forced = new StructureRule(
                RuleMode.ALLOW,
                List.of("minecraft:village_plains"),
                List.of("minecraft:pillager_outpost"),
                true
        );

        DimensionTemplate changed = original.withStructures(forced);

        assertEquals(forced, changed.structures());
        assertEquals(original.id(), changed.id());
        assertEquals(original.dimensionType(), changed.dimensionType());
        assertEquals(original.seed(), changed.seed());
        assertEquals(original.biomes(), changed.biomes());
        assertEquals(original.spawn(), changed.spawn());
        assertEquals(original.environment(), changed.environment());
        assertEquals(original.layered(), changed.layered());
    }
}
