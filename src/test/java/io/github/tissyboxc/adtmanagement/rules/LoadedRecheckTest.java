package io.github.tissyboxc.adtmanagement.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import org.junit.jupiter.api.Test;

/**
 * Regression guard for P1-2(a): the "mob loaded from disk" path must never deny a
 * pre-existing mob unless the rule actually restricts something.
 */
final class LoadedRecheckTest {
    @Test
    void unrestrictedRulesNeverRequireARecheck() {
        assertFalse(DimensionRuleEngine.needsLoadedRecheck(null));
        assertFalse(DimensionRuleEngine.needsLoadedRecheck(SpawnRule.unrestricted()));
        assertFalse(DimensionRuleEngine.needsLoadedRecheck(new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(), 0, 0,
                false, false, false, false, false)));
    }

    @Test
    void disabledRuleNeverRequiresARecheckEvenWhenRestrictive() {
        SpawnRule disabled = new SpawnRule(
                false, RuleMode.ALLOW, List.of(), List.of(), 5, 5,
                true, true, true, true, true);

        assertFalse(DimensionRuleEngine.needsLoadedRecheck(disabled));
    }

    @Test
    void capOnlyRuleDoesNotRecheckBecauseCapsAreNotAppliedToExistingMobs() {
        SpawnRule capOnly = new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(), 8, 64,
                false, false, false, false, false);

        assertFalse(DimensionRuleEngine.needsLoadedRecheck(capOnly));
        // Even if it were evaluated, countCaps=false makes a cap-only rule allow.
        assertEquals(SpawnDecision.ALLOW, DimensionRuleEngine.evaluateRule(
                capOnly, "minecraft:zombie", "monster", SpawnSource.OTHER, 999, 999, false));
    }

    @Test
    void listModesRequireARecheck() {
        assertTrue(DimensionRuleEngine.needsLoadedRecheck(new SpawnRule(
                true, RuleMode.ALLOW, List.of("minecraft:cow"), List.of(), 0, 0,
                false, false, false, false, false)));
        assertTrue(DimensionRuleEngine.needsLoadedRecheck(new SpawnRule(
                true, RuleMode.DENY, List.of("minecraft:creeper"), List.of(), 0, 0,
                false, false, false, false, false)));
    }

    @Test
    void anySourceFlagRequiresARecheck() {
        assertTrue(DimensionRuleEngine.needsLoadedRecheck(flagRule(true, false, false, false)));
        assertTrue(DimensionRuleEngine.needsLoadedRecheck(flagRule(false, true, false, false)));
        assertTrue(DimensionRuleEngine.needsLoadedRecheck(flagRule(false, false, true, false)));
        assertTrue(DimensionRuleEngine.needsLoadedRecheck(flagRule(false, false, false, true)));
    }

    @Test
    void purgeFlagAloneDoesNotTriggerTheRecheckPath() {
        SpawnRule purgeOnly = new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(), 0, 0,
                false, false, false, false, true);

        assertFalse(DimensionRuleEngine.needsLoadedRecheck(purgeOnly));
    }

    @Test
    void naturalSourceFlagDeniesExistingNaturalMobsButNotOthers() {
        SpawnRule rule = flagRule(true, false, false, false);

        assertEquals(SpawnDecision.DENY_SOURCE, DimensionRuleEngine.evaluateRule(
                rule, "minecraft:zombie", "monster", SpawnSource.NATURAL, 0, 0, false));
        assertEquals(SpawnDecision.DENY_SOURCE, DimensionRuleEngine.evaluateRule(
                rule, "minecraft:zombie", "monster", SpawnSource.CHUNK_GENERATION, 0, 0, false));
        assertEquals(SpawnDecision.ALLOW, DimensionRuleEngine.evaluateRule(
                rule, "minecraft:zombie", "monster", SpawnSource.BREEDING, 0, 0, false));
        assertEquals(SpawnDecision.ALLOW, DimensionRuleEngine.evaluateRule(
                rule, "minecraft:zombie", "monster", SpawnSource.OTHER, 0, 0, false));
    }

    private static SpawnRule flagRule(
            boolean natural,
            boolean spawners,
            boolean eggs,
            boolean commands
    ) {
        return new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(), 0, 0,
                natural, spawners, eggs, commands, false);
    }
}
