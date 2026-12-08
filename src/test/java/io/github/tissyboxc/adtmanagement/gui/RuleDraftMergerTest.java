package io.github.tissyboxc.adtmanagement.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.tissyboxc.adtmanagement.template.EnvironmentRule;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import java.util.List;
import org.junit.jupiter.api.Test;

final class RuleDraftMergerTest {
    private static final SpawnRule LOCKED_BASE = new SpawnRule(
            true,
            RuleMode.ALLOW,
            List.of("minecraft:zombie"),
            List.of("monster"),
            2,
            40,
            true,
            true,
            true,
            true,
            true
    );

    private static final EnvironmentRule LOCKED_ENVIRONMENT =
            new EnvironmentRule(true, 18000L, true, true, true);

    @Test
    void capOnlyDraftKeepsWeatherLocksAndCategories() {
        JsonObject draft = json("{\"maxPerChunk\": 8}");

        SpawnRule merged = RuleDraftMerger.mergeSpawn(LOCKED_BASE, draft);
        EnvironmentRule environment = RuleDraftMerger.mergeEnvironment(LOCKED_ENVIRONMENT, draft);

        assertEquals(8, merged.maxPerChunk());
        assertEquals(LOCKED_BASE.categories(), merged.categories());
        assertEquals(LOCKED_BASE.entities(), merged.entities());
        assertEquals(RuleMode.ALLOW, merged.mode());
        assertTrue(merged.enabled());
        assertEquals(40, merged.maxTotal());
        assertTrue(merged.blockNatural());
        assertTrue(merged.blockSpawnEggs());
        assertTrue(merged.blockSpawners());
        assertTrue(merged.blockCommands());
        assertTrue(merged.purgeIllegalOnLoad());
        assertEquals(LOCKED_ENVIRONMENT, environment);
        assertTrue(environment.lockWeather());
        assertTrue(environment.raining());
        assertTrue(environment.thundering());
        assertEquals(18000L, environment.fixedTime());
    }

    @Test
    void emptyDraftPreservesEveryField() {
        SpawnRule merged = RuleDraftMerger.mergeSpawn(LOCKED_BASE, new JsonObject());
        EnvironmentRule environment = RuleDraftMerger.mergeEnvironment(LOCKED_ENVIRONMENT, new JsonObject());

        assertEquals(LOCKED_BASE, merged);
        assertEquals(LOCKED_ENVIRONMENT, environment);
    }

    @Test
    void explicitFieldsOverrideBaseButOmittedOnesStay() {
        JsonObject draft = json("""
                {
                  "mode": "deny",
                  "categories": ["creature", "ambient"],
                  "blockCommands": false,
                  "lockWeather": false,
                  "raining": false
                }
                """);

        SpawnRule merged = RuleDraftMerger.mergeSpawn(LOCKED_BASE, draft);
        EnvironmentRule environment = RuleDraftMerger.mergeEnvironment(LOCKED_ENVIRONMENT, draft);

        assertEquals(RuleMode.DENY, merged.mode());
        assertEquals(List.of("creature", "ambient"), merged.categories());
        assertEquals(LOCKED_BASE.entities(), merged.entities());
        assertFalse(merged.blockCommands());
        assertTrue(merged.blockNatural());
        assertFalse(environment.lockWeather());
        assertFalse(environment.raining());
        assertTrue(environment.thundering());
        assertEquals(18000L, environment.fixedTime());
    }

    @Test
    void legacyDraftKeysStillMerge() {
        JsonObject draft = json("""
                {
                  "spawnMode": "ALLOW",
                  "spawnEntities": "minecraft:cow, minecraft:pig",
                  "spawnCategories": ["creature"],
                  "raining": true
                }
                """);

        SpawnRule merged = RuleDraftMerger.mergeSpawn(LOCKED_BASE, draft);
        EnvironmentRule environment = RuleDraftMerger.mergeEnvironment(LOCKED_ENVIRONMENT, draft);

        assertEquals(List.of("minecraft:cow", "minecraft:pig"), merged.entities());
        assertEquals(List.of("creature"), merged.categories());
        assertTrue(environment.raining());
    }

    @Test
    void clearedRuleIsNoLongerManaged() {
        JsonObject draft = json("""
                {
                  "mode": "ALL",
                  "entities": [],
                  "categories": [],
                  "maxPerChunk": 0,
                  "maxTotal": 0,
                  "blockNatural": false,
                  "blockSpawnEggs": false,
                  "blockSpawners": false,
                  "blockCommands": false,
                  "purgeIllegalOnLoad": false
                }
                """);

        SpawnRule merged = RuleDraftMerger.mergeSpawn(LOCKED_BASE, draft);

        assertFalse(merged.enabled());
        assertFalse(RuleDraftMerger.restricted(merged));
    }

    @Test
    void invalidModeIsRejectedInsteadOfSilentlyIgnored() {
        JsonObject draft = json("{\"mode\": \"NOPE\"}");

        assertThrows(IllegalArgumentException.class, () -> RuleDraftMerger.mergeSpawn(LOCKED_BASE, draft));
    }

    @Test
    void explicitDisableCannotTurnARestrictedRuleInert() {
        SpawnRule merged = RuleDraftMerger.mergeSpawn(LOCKED_BASE, json("{\"enabled\": false}"));

        assertTrue(merged.enabled());
    }

    /**
     * The real client always sends {@code "enabled": true} (it echoes the value
     * read back from a rule that was listed because it was enabled). Clearing
     * every restriction must still un-manage the dimension, so the echo must be
     * ignored and {@code enabled} derived from the merged rule only.
     */
    @Test
    void clearedRuleStaysUnmanagedEvenWithTheClientEnabledEcho() {
        JsonObject draft = json("""
                {
                  "enabled": true,
                  "mode": "ALL",
                  "entities": [],
                  "categories": [],
                  "maxPerChunk": 0,
                  "maxTotal": 0,
                  "blockNatural": false,
                  "blockSpawnEggs": false,
                  "blockSpawners": false,
                  "blockCommands": false,
                  "purgeIllegalOnLoad": false
                }
                """);

        SpawnRule merged = RuleDraftMerger.mergeSpawn(LOCKED_BASE, draft);

        assertFalse(merged.enabled(), "a cleared rule must not stay enabled because of the echoed field");
        assertFalse(RuleDraftMerger.restricted(merged));
    }

    @Test
    void anyRemainingRestrictionKeepsTheRuleEnabled() {
        assertTrue(RuleDraftMerger.mergeSpawn(LOCKED_BASE, json("{\"maxTotal\": 3}")).enabled());
        assertTrue(RuleDraftMerger.mergeSpawn(LOCKED_BASE, json("{\"blockNatural\": true}")).enabled());
        assertTrue(RuleDraftMerger.mergeSpawn(LOCKED_BASE, json("{\"mode\": \"DENY\"}")).enabled());
        assertTrue(RuleDraftMerger.mergeSpawn(
                LOCKED_BASE, json("{\"entities\": [\"minecraft:pig\"]}")).enabled());
    }

    @Test
    void forceSpawnIsPreservedWhenOmittedAndUpdatedWhenPresent() {
        SpawnRule forcedBase = new SpawnRule(
                true, RuleMode.ALLOW, List.of("minecraft:zombie"), List.of(),
                0, 0, false, false, false, false, false, true);

        assertTrue(RuleDraftMerger.mergeSpawn(forcedBase, new JsonObject()).forceSpawn());
        assertFalse(RuleDraftMerger.mergeSpawn(
                forcedBase, json("{\"forceSpawn\": false}")).forceSpawn());
        assertTrue(RuleDraftMerger.mergeSpawn(
                LOCKED_BASE, json("{\"forceSpawn\": true}")).forceSpawn());
    }

    @Test
    void forceSpawnAloneKeepsTheRuleEnabled() {
        SpawnRule forceOnly = new SpawnRule(
                true, RuleMode.ALL, List.of(), List.of(),
                0, 0, false, false, false, false, false, true);
        SpawnRule merged = RuleDraftMerger.mergeSpawn(forceOnly, new JsonObject());

        assertTrue(merged.forceSpawn());
        assertTrue(RuleDraftMerger.restricted(merged));
        assertTrue(merged.enabled());
    }

    /**
     * Lists are inert under {@link RuleMode#ALL} (the engine ignores them), so a
     * rule left with stale list entries but no cap/flag is unrestricted and must
     * not keep the dimension "managed" — that was the source of the validator
     * warning "mode=ALL has no filtering effect".
     */
    @Test
    void listsAreInertUnderAllMode() {
        SpawnRule staleLists = new SpawnRule(true, RuleMode.ALL,
                List.of("minecraft:pig"), List.of("creature"),
                0, 0, false, false, false, false, false);

        assertFalse(RuleDraftMerger.restricted(staleLists));
        assertFalse(RuleDraftMerger.mergeSpawn(staleLists, new JsonObject()).enabled());
    }

    private static JsonObject json(String raw) {
        return JsonParser.parseString(raw).getAsJsonObject();
    }
}
