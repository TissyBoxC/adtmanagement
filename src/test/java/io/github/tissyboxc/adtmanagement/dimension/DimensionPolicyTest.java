package io.github.tissyboxc.adtmanagement.dimension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.google.gson.Gson;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.rules.SpawnDecision;
import io.github.tissyboxc.adtmanagement.rules.SpawnSource;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.StructureRule;
import org.junit.jupiter.api.Test;

final class DimensionPolicyTest {
    @Test
    void structureAllowListMatchesEitherAStructureOrItsSet() {
        StructureFilter filter = new StructureFilter(new StructureRule(
                RuleMode.ALLOW,
                List.of("minecraft:village_plains"),
                List.of("mymod:custom_sets")
        ));

        assertTrue(filter.allows("minecraft:villages", "minecraft:village_plains"));
        assertTrue(filter.allows("mymod:custom_sets", "mymod:anything"));
        assertFalse(filter.allows("minecraft:villages", "minecraft:ruined_portal"));
    }

    @Test
    void structureDenyListBlocksEitherAStructureOrItsSet() {
        StructureFilter filter = new StructureFilter(new StructureRule(
                RuleMode.DENY,
                List.of("minecraft:ruined_portal"),
                List.of("mymod:custom_sets")
        ));

        assertFalse(filter.allows("minecraft:villages", "minecraft:ruined_portal"));
        assertFalse(filter.allows("mymod:custom_sets", "mymod:anything"));
        assertTrue(filter.allows("minecraft:villages", "minecraft:village_plains"));
    }

    @Test
    void allStructureModeIsIdentity() {
        StructureFilter filter = new StructureFilter(StructureRule.all());

        assertTrue(filter.isIdentity());
        assertTrue(filter.allows("anything", "anything"));
    }

    @Test
    void spawnAllowListPermitsIdsAndCategories() {
        SpawnRule rule = rule(RuleMode.ALLOW, List.of("minecraft:zombie"), List.of("monster"), 0, 0);

        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:skeleton", "monster",
                        SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.DENY_RULE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:cow", "creature",
                        SpawnSource.NATURAL, 0, 0, true));
    }

    @Test
    void spawnDenyListRejectsIdsAndCategoriesButAllowsOthers() {
        SpawnRule rule = rule(RuleMode.DENY, List.of("minecraft:creeper"), List.of("water_creature"), 0, 0);

        assertEquals(SpawnDecision.DENY_RULE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:creeper", "monster",
                        SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.DENY_RULE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:cod", "water_creature",
                        SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:cow", "creature",
                        SpawnSource.NATURAL, 0, 0, true));
    }

    @Test
    void sourceFlagsBlockOnlyTheirOwnSpawnPaths() {
        SpawnRule rule = new SpawnRule(
                true,
                RuleMode.ALLOW,
                List.of("minecraft:zombie"),
                List.of("monster"),
                0,
                0,
                true,
                true,
                true,
                true,
                false
        );

        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.NATURAL, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.SPAWNER, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.SPAWN_EGG, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.COMMAND, 0, 0, false));
        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.BREEDING, 0, 0, false));
    }

    @Test
    void perChunkAndTotalCapsAreEnforcedIndependently() {
        SpawnRule rule = rule(RuleMode.ALLOW, List.of(), List.of("creature"), 3, 10);

        assertEquals(SpawnDecision.DENY_MAX_PER_CHUNK,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:cow", "creature",
                        SpawnSource.NATURAL, 3, 4, true));
        assertEquals(SpawnDecision.DENY_MAX_TOTAL,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:cow", "creature",
                        SpawnSource.NATURAL, 2, 10, true));
        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:cow", "creature",
                        SpawnSource.NATURAL, 99, 99, false));
    }

    @Test
    void disabledAndAllRulesAreUnrestricted() {
        SpawnRule disabled = new SpawnRule(
                false,
                RuleMode.ALLOW,
                List.of("minecraft:cow"),
                List.of(),
                1,
                1,
                true,
                true,
                true,
                true,
                false
        );

        assertEquals(SpawnDecision.ALLOW, DimensionRuleEngine.evaluateRule(
                null, "minecraft:zombie", "monster", SpawnSource.NATURAL, 99, 99, true));
        assertEquals(SpawnDecision.ALLOW, DimensionRuleEngine.evaluateRule(
                disabled, "minecraft:zombie", "monster", SpawnSource.NATURAL, 99, 99, true));
        // P1-1: RuleMode.ALL no longer disables caps, so an ALL rule without caps is
        // unrestricted ...
        assertEquals(SpawnDecision.ALLOW, DimensionRuleEngine.evaluateRule(
                rule(RuleMode.ALL, List.of(), List.of(), 0, 0),
                "minecraft:zombie", "monster", SpawnSource.NATURAL, 99, 99, true));
        // ... while an ALL rule that only sets a cap still enforces that cap.
        assertEquals(SpawnDecision.DENY_MAX_PER_CHUNK, DimensionRuleEngine.evaluateRule(
                rule(RuleMode.ALL, List.of(), List.of(), 1, 1),
                "minecraft:zombie", "monster", SpawnSource.NATURAL, 99, 99, true));
    }

    @Test
    void allModeStillHonoursSourceFlagsWhenEnabled() {
        SpawnRule rule = new SpawnRule(
                true,
                RuleMode.ALL,
                List.of(),
                List.of(),
                0,
                0,
                true,
                true,
                true,
                true,
                false
        );

        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.NATURAL, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.SPAWNER, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.SPAWN_EGG, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.COMMAND, 0, 0, false));
        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(rule, "minecraft:zombie", "monster",
                        SpawnSource.BREEDING, 0, 0, false));
    }

    @Test
    void disabledRuleIgnoresSourceFlagsRegardlessOfMode() {
        SpawnRule disabled = new SpawnRule(
                false,
                RuleMode.ALLOW,
                List.of(),
                List.of(),
                0,
                0,
                true,
                true,
                true,
                true,
                false
        );

        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(disabled, "minecraft:zombie", "monster",
                        SpawnSource.NATURAL, 0, 0, false));
        assertEquals(SpawnDecision.ALLOW,
                DimensionRuleEngine.evaluateRule(disabled, "minecraft:zombie", "monster",
                        SpawnSource.COMMAND, 0, 0, false));
    }

    @Test
    void timeLockPreservesAbsoluteDay() {
        assertEquals(6_000L, DynamicDimensionService.lockedDayTime(12_000L, 6_000L));
        assertEquals(30_000L, DynamicDimensionService.lockedDayTime(31_000L, 6_000L));
        assertEquals(54_000L, DynamicDimensionService.lockedDayTime(56_000L, 6_000L));
        assertEquals(54_000L, DynamicDimensionService.lockedDayTime(54_000L, 6_000L));
    }

    @Test
    void dimensionRecordPreservesSnapshotAcrossRuntimeAndTemplateUpdates() {
        DimensionTemplate template = DimensionTemplate.blank(
                "test:template",
                "minecraft:overworld",
                "minecraft:plains",
                "minecraft:overworld",
                123L
        );
        DynamicDimensionRecord record = new DynamicDimensionRecord(
                1,
                "test:dimension",
                "test:template",
                "tester",
                "2026-01-01T00:00:00Z",
                template,
                "abc123",
                6000L,
                true,
                false
        );

        DynamicDimensionRecord runtime = record.withRuntime(18000L, false, true);
        DynamicDimensionRecord changed = runtime.withTemplate(template.withSpawn(SpawnRule.allowOnly(
                List.of("minecraft:cow")
        )));

        assertEquals(record.dimensionId(), changed.dimensionId());
        assertEquals(record.generatorHash(), changed.generatorHash());
        assertEquals(18000L, changed.dayTime());
        assertFalse(changed.raining());
        assertTrue(changed.thundering());
        assertEquals(List.of("minecraft:cow"), changed.template().spawn().entities());

        DynamicDimensionRecord decoded = new Gson().fromJson(new Gson().toJson(changed),
                DynamicDimensionRecord.class);
        assertEquals(changed.dimensionId(), decoded.dimensionId());
        assertEquals(changed.template().id(), decoded.template().id());
        assertEquals(changed.template().spawn(), decoded.template().spawn());
    }

    private static SpawnRule rule(
            RuleMode mode,
            List<String> entities,
            List<String> categories,
            int maxPerChunk,
            int maxTotal
    ) {
        return new SpawnRule(
                true,
                mode,
                entities,
                categories,
                maxPerChunk,
                maxTotal,
                false,
                false,
                false,
                false,
                false
        );
    }
}
