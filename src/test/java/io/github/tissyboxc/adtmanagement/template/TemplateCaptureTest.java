package io.github.tissyboxc.adtmanagement.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

final class TemplateCaptureTest {
    @Test
    void biomeSnapshotUsesCheckerboardAndAlwaysIncludesCurrentBiome() {
        TemplateManager.BiomeCapture capture = TemplateManager.selectBiomes(
                Set.of("minecraft:desert", "minecraft:plains"),
                "minecraft:plains"
        );

        assertEquals(BiomeMode.CHECKERBOARD, capture.mode());
        assertEquals(List.of("minecraft:desert", "minecraft:plains"), capture.biomes());
    }

    @Test
    void biomeSnapshotUsesFixedForASingleBiome() {
        TemplateManager.BiomeCapture capture = TemplateManager.selectBiomes(
                Set.of(),
                "minecraft:plains"
        );

        assertEquals(BiomeMode.FIXED, capture.mode());
        assertEquals(List.of("minecraft:plains"), capture.biomes());
    }

    @Test
    void structureSnapshotAllowListsSetsAndTheirStructures() {
        StructureRule rule = TemplateManager.captureStructures(
                Set.of("minecraft:villages", "minecraft:ocean_monuments"),
                Set.of("minecraft:village_plains", "minecraft:monument")
        );

        assertEquals(RuleMode.ALLOW, rule.mode());
        assertEquals(
                List.of("minecraft:monument", "minecraft:village_plains"),
                rule.structures()
        );
        assertEquals(
                List.of("minecraft:ocean_monuments", "minecraft:villages"),
                rule.structureSets()
        );
    }

    @Test
    void structureSnapshotFallsBackToAllWhenNothingIsPossible() {
        StructureRule rule = TemplateManager.captureStructures(Set.of(), Set.of());

        assertEquals(RuleMode.ALL, rule.mode());
        assertTrue(rule.structures().isEmpty());
        assertTrue(rule.structureSets().isEmpty());
    }

    @Test
    void spawnSnapshotAllowListsEveryBiomeSpawnEntity() {
        SpawnRule rule = TemplateManager.captureSpawnRule(
                List.of("minecraft:zombie", "minecraft:cow", "minecraft:cow")
        );

        assertTrue(rule.enabled());
        assertEquals(RuleMode.ALLOW, rule.mode());
        assertEquals(List.of("minecraft:cow", "minecraft:zombie"), rule.entities());
    }

    @Test
    void spawnSnapshotFallsBackToUnrestrictedWhenTheBiomeHasNoSpawns() {
        SpawnRule rule = TemplateManager.captureSpawnRule(Set.of());

        assertFalse(rule.enabled());
        assertEquals(RuleMode.ALL, rule.mode());
        assertTrue(rule.entities().isEmpty());
    }
}
