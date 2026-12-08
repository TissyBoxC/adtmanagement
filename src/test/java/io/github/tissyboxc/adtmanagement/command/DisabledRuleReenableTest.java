package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * A disabled rule is removed from the engine but still stored in the dimension
 * descriptor. Re-enabling must therefore start from the stored rule, otherwise
 * every entity, cap and source flag is silently wiped.
 */
final class DisabledRuleReenableTest {
    private static final Set<String> CATEGORIES = Set.of("monster", "creature", "ambient", "misc");

    private static final SpawnRule STORED_DISABLED = new SpawnRule(
            false,
            RuleMode.ALLOW,
            List.of("minecraft:zombie", "minecraft:skeleton"),
            List.of("monster"),
            2,
            40,
            true,
            true,
            true,
            true,
            true
    );

    @Test
    void enablePreservesEverythingStoredInTheDisabledRule() throws Exception {
        SpawnRule enabled = RuleOptions.parse("--enable", STORED_DISABLED, CATEGORIES::contains)
                .toSpawnRule();

        assertTrue(enabled.enabled());
        assertEquals(STORED_DISABLED.mode(), enabled.mode());
        assertEquals(new TreeSet<>(STORED_DISABLED.entities()), new TreeSet<>(enabled.entities()));
        assertEquals(STORED_DISABLED.categories(), enabled.categories());
        assertEquals(STORED_DISABLED.maxPerChunk(), enabled.maxPerChunk());
        assertEquals(STORED_DISABLED.maxTotal(), enabled.maxTotal());
        assertEquals(STORED_DISABLED.blockNatural(), enabled.blockNatural());
        assertEquals(STORED_DISABLED.blockSpawners(), enabled.blockSpawners());
        assertEquals(STORED_DISABLED.blockSpawnEggs(), enabled.blockSpawnEggs());
        assertEquals(STORED_DISABLED.blockCommands(), enabled.blockCommands());
        assertEquals(STORED_DISABLED.purgeIllegalOnLoad(), enabled.purgeIllegalOnLoad());
    }

    @Test
    void editingADisabledRuleKeepsItsStoredPayloadAndActivatesIt() throws Exception {
        // `rule set` is an explicit edit: it activates the rule so a new cap is not
        // inert. The stored entities/caps must survive that activation.
        SpawnRule edited = RuleOptions.parse("--max-per-chunk 5", STORED_DISABLED, CATEGORIES::contains)
                .toSpawnRule();

        assertTrue(edited.enabled());
        assertEquals(5, edited.maxPerChunk());
        assertEquals(STORED_DISABLED.maxTotal(), edited.maxTotal());
        assertEquals(new TreeSet<>(STORED_DISABLED.entities()), new TreeSet<>(edited.entities()));
        assertEquals(STORED_DISABLED.mode(), edited.mode());
    }

    @Test
    void editCanStayDisabledAndStillKeepsItsPayload() throws Exception {
        SpawnRule edited = RuleOptions.parse("--disable --max-total 10",
                STORED_DISABLED, CATEGORIES::contains).toSpawnRule();

        assertFalse(edited.enabled());
        assertEquals(10, edited.maxTotal());
        assertEquals(STORED_DISABLED.maxPerChunk(), edited.maxPerChunk());
        assertEquals(new TreeSet<>(STORED_DISABLED.entities()), new TreeSet<>(edited.entities()));
    }

    @Test
    void enableAfterResetStillProducesAnEnabledEmptyRule() throws Exception {
        SpawnRule reset = RuleOptions.parse("--reset", STORED_DISABLED, CATEGORIES::contains)
                .toSpawnRule();
        SpawnRule enabled = RuleOptions.parse("--enable", reset, CATEGORIES::contains)
                .toSpawnRule();

        assertTrue(enabled.enabled());
        assertEquals(RuleMode.ALL, enabled.mode());
        assertTrue(enabled.entities().isEmpty());
        assertTrue(enabled.categories().isEmpty());
    }
}
