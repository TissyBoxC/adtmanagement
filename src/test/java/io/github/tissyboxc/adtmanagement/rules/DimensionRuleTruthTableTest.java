package io.github.tissyboxc.adtmanagement.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import org.junit.jupiter.api.Test;

/**
 * Truth table for {@link DimensionRuleEngine#evaluateRule}. Kept pure (no level)
 * so it can run as a plain unit test. The P1-2 regression surface lives here:
 * {@link RuleMode#ALL} must stay permissive for the entity list while still
 * honouring source flags and population caps.
 */
final class DimensionRuleTruthTableTest {
    private static final String ZOMBIE = "minecraft:zombie";
    private static final String COW = "minecraft:cow";
    private static final String MONSTER = "monster";
    private static final String CREATURE = "creature";

    @Test
    void missingDisabledOrAllRuleWithoutLimitsAllowsEverything() {
        SpawnRule disabledButFullyRestricted = new SpawnRule(
                false, RuleMode.ALLOW, List.of(), List.of(), 1, 1, true, true, true, true, false);

        assertEquals(SpawnDecision.ALLOW, evaluate(null, ZOMBIE, MONSTER, SpawnSource.NATURAL, 99, 99, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(disabledButFullyRestricted, ZOMBIE, MONSTER,
                SpawnSource.NATURAL, 99, 99, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(disabledButFullyRestricted, ZOMBIE, MONSTER,
                SpawnSource.SPAWN_EGG, 0, 0, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(SpawnRule.unrestricted(), ZOMBIE, MONSTER,
                SpawnSource.NATURAL, 99, 99, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(allMode(0, 0), ZOMBIE, MONSTER,
                SpawnSource.NATURAL, 99, 99, true));
    }

    @Test
    void allModeWithoutFlagsIgnoresEntityAndCategoryLists() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALL, List.of("minecraft:cow"), List.of("creature"),
                0, 0, false, false, false, false, false);

        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.COMMAND, 0, 0, true));
    }

    @Test
    void allModeStillBlocksBlockedSources() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(),
                0, 0, true, true, true, true, false);

        assertEquals(SpawnDecision.DENY_SOURCE, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.CHUNK_GENERATION,
                0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.SPAWNER, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.SPAWN_EGG, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.COMMAND, 0, 0, false));
        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.BREEDING, 0, 0, false));
        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.STRUCTURE, 0, 0, false));
    }

    @Test
    void allModeWithCapsEnforcesCaps() {
        SpawnRule rule = allMode(2, 5);

        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 1, 4, true));
        assertEquals(SpawnDecision.DENY_MAX_PER_CHUNK,
                evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 2, 0, true));
        assertEquals(SpawnDecision.DENY_MAX_TOTAL,
                evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 0, 5, true));
        assertEquals(SpawnDecision.DENY_MAX_TOTAL,
                evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 0, 6, true));
    }

    @Test
    void capsAreIgnoredWhenCountingIsDisabled() {
        SpawnRule rule = allMode(1, 1);

        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 99, 99, false));
    }

    @Test
    void perChunkCapWinsOverTotalCap() {
        SpawnRule rule = allMode(1, 1);

        assertEquals(SpawnDecision.DENY_MAX_PER_CHUNK,
                evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 1, 1, true));
    }

    @Test
    void sourceBlockingIsCheckedBeforeCaps() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(),
                1, 1, true, false, false, false, false);

        assertEquals(SpawnDecision.DENY_SOURCE,
                evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 99, 99, true));
    }

    @Test
    void allowModeWithEmptyListsDeniesEveryMob() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALLOW, List.of(), List.of(),
                0, 0, false, false, false, false, false);

        assertEquals(SpawnDecision.DENY_RULE, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.DENY_RULE, evaluate(rule, COW, CREATURE, SpawnSource.SPAWN_EGG, 0, 0, true));
    }

    @Test
    void allowModeMatchesEntityIdOrCategory() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALLOW, List.of(ZOMBIE), List.of(CREATURE),
                0, 0, false, false, false, false, false);

        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(rule, COW, CREATURE, SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.DENY_RULE, evaluate(rule, "minecraft:skeleton", MONSTER,
                SpawnSource.NATURAL, 0, 0, true));
    }

    @Test
    void denyModeDeniesOnlyListedEntityOrCategory() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.DENY, List.of("minecraft:creeper"), List.of("water_creature"),
                0, 0, false, false, false, false, false);

        assertEquals(SpawnDecision.DENY_RULE, evaluate(rule, "minecraft:creeper", MONSTER,
                SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.DENY_RULE, evaluate(rule, "minecraft:cod", "water_creature",
                SpawnSource.NATURAL, 0, 0, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(rule, COW, CREATURE, SpawnSource.NATURAL, 0, 0, true));
    }

    @Test
    void allowModeStillEnforcesCaps() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALLOW, List.of(ZOMBIE), List.of(),
                2, 10, false, false, false, false, false);

        assertEquals(SpawnDecision.DENY_MAX_PER_CHUNK,
                evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 2, 0, true));
        assertEquals(SpawnDecision.DENY_MAX_TOTAL,
                evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 0, 10, true));
        assertEquals(SpawnDecision.ALLOW, evaluate(rule, ZOMBIE, MONSTER, SpawnSource.NATURAL, 1, 9, true));
    }

    @Test
    void unlistedMobIsDeniedByRuleBeforeCapsAreConsidered() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALLOW, List.of(ZOMBIE), List.of(),
                1, 1, false, false, false, false, false);

        assertEquals(SpawnDecision.DENY_RULE, evaluate(rule, COW, CREATURE, SpawnSource.NATURAL, 99, 99, true));
    }

    @Test
    void forcedSourceIsNeverRejectedByBlockCommands() {
        SpawnRule rule = new SpawnRule(
                true, RuleMode.ALLOW, List.of(ZOMBIE), List.of(),
                0, 0, false, false, false, true, false);

        assertEquals(SpawnDecision.ALLOW, evaluate(
                rule, ZOMBIE, MONSTER, SpawnSource.FORCED, 0, 0, true));
        assertEquals(SpawnDecision.DENY_SOURCE, evaluate(
                rule, ZOMBIE, MONSTER, SpawnSource.COMMAND, 0, 0, true));
    }

    private static SpawnDecision evaluate(
            SpawnRule rule,
            String entityId,
            String category,
            SpawnSource source,
            int inChunk,
            int inLevel,
            boolean countCaps
    ) {
        return DimensionRuleEngine.evaluateRule(rule, entityId, category, source, inChunk, inLevel, countCaps);
    }

    private static SpawnRule allMode(int maxPerChunk, int maxTotal) {
        return new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(),
                maxPerChunk, maxTotal, false, false, false, false, false);
    }
}
