package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Exercises the real option parser instead of a single helper. Every case goes
 * through {@link RuleOptions#parse(String, SpawnRule, java.util.function.Predicate)},
 * so a regression in token handling, list edits or flag negation fails here.
 */
final class RuleOptionsTest {
    private static final Set<String> CATEGORIES = Set.of("monster", "creature", "ambient", "misc");

    /** {@code rule set} on a dimension that has no stored rule passes a null base. */
    private static final SpawnRule NO_RULE = null;

    private static final SpawnRule LOCKED = new SpawnRule(
            true,
            RuleMode.ALLOW,
            List.of("minecraft:zombie", "minecraft:skeleton"),
            List.of("monster"),
            5,
            50,
            true,
            true,
            true,
            true,
            true
    );

    private static RuleOptions parse(String input, SpawnRule base) throws CommandSyntaxException {
        return RuleOptions.parse(input, base, CATEGORIES::contains);
    }

    @Test
    void capOnlyKeepsUnrestrictedMode() throws CommandSyntaxException {
        RuleOptions parsed = parse("--max-per-chunk 8", NO_RULE);

        assertEquals(RuleMode.ALL, parsed.mode());
        assertEquals(List.of(), parsed.entities());
        assertEquals(8, parsed.maxPerChunk());
        assertTrue(parsed.toSpawnRule().enabled(), "a cap-only edit must still manage the dimension");
    }

    @Test
    void flagOnlyKeepsUnrestrictedMode() throws CommandSyntaxException {
        RuleOptions parsed = parse("--block-natural", NO_RULE);

        assertEquals(RuleMode.ALL, parsed.mode());
        assertEquals(List.of(), parsed.entities());
        assertTrue(parsed.blockNatural());
        assertTrue(parsed.toSpawnRule().enabled());
    }

    @Test
    void listWithoutModeImpliesAllowOnly() throws CommandSyntaxException {
        RuleOptions parsed = parse("--entity minecraft:zombie", NO_RULE);

        assertEquals(RuleMode.ALLOW, parsed.mode());
        assertEquals(List.of("minecraft:zombie"), parsed.entities());
    }

    @Test
    void explicitModeAllIsAccepted() throws CommandSyntaxException {
        RuleOptions parsed = parse("--mode ALL", LOCKED);

        assertEquals(RuleMode.ALL, parsed.mode());
        // --mode only changes list semantics; the lists stay until cleared.
        assertEquals(new TreeSet<>(LOCKED.entities()), new TreeSet<>(parsed.entities()));
        assertEquals(LOCKED.categories(), parsed.categories());
    }

    @Test
    void explicitDenyIsAccepted() throws CommandSyntaxException {
        assertEquals(RuleMode.DENY, parse("--mode deny", NO_RULE).mode());
    }

    @Test
    void removingEntitiesAndCategoriesShrinksTheLists() throws CommandSyntaxException {
        RuleOptions parsed = parse(
                "--remove-entity minecraft:zombie --remove-category monster", LOCKED);

        assertEquals(List.of("minecraft:skeleton"), parsed.entities());
        assertEquals(List.of(), parsed.categories());
        // A removal must not be mistaken for "allow only these".
        assertEquals(RuleMode.ALLOW, parsed.mode());
    }

    @Test
    void removingAMissingEntryIsANoOp() throws CommandSyntaxException {
        RuleOptions parsed = parse("--remove-entity minecraft:cow --remove-category ambient", LOCKED);

        assertEquals(new TreeSet<>(LOCKED.entities()), new TreeSet<>(parsed.entities()));
        // The category was not in the rule, so the stored list is untouched.
        assertEquals(LOCKED.categories(), parsed.categories());
    }

    @Test
    void negationFlagsClearSourceBlocks() throws CommandSyntaxException {
        RuleOptions parsed = parse(
                "--unblock-natural --unblock-spawners --unblock-spawn-eggs "
                        + "--unblock-commands --no-purge", LOCKED);

        assertFalse(parsed.blockNatural());
        assertFalse(parsed.blockSpawners());
        assertFalse(parsed.blockSpawnEggs());
        assertFalse(parsed.blockCommands());
        assertFalse(parsed.purgeIllegalOnLoad());
    }

    @Test
    void disableAndEnableToggleTheStoredFlag() throws CommandSyntaxException {
        RuleOptions disabled = parse("--disable", LOCKED);
        assertFalse(disabled.toSpawnRule().enabled());
        assertEquals(RuleMode.ALLOW, disabled.mode(), "disabling keeps the restriction payload");

        RuleOptions reEnabled = parse("--enable", disabled.toSpawnRule());
        assertTrue(reEnabled.toSpawnRule().enabled());
    }

    @Test
    void resetClearsEveryRestriction() throws CommandSyntaxException {
        RuleOptions parsed = parse("--reset", LOCKED);
        SpawnRule rule = parsed.toSpawnRule();

        assertFalse(rule.enabled());
        assertEquals(RuleMode.ALL, rule.mode());
        assertEquals(List.of(), rule.entities());
        assertEquals(List.of(), rule.categories());
        assertEquals(0, rule.maxPerChunk());
        assertEquals(0, rule.maxTotal());
        assertFalse(rule.blockNatural());
        assertFalse(rule.blockSpawners());
        assertFalse(rule.blockSpawnEggs());
        assertFalse(rule.blockCommands());
        assertFalse(rule.purgeIllegalOnLoad());
    }

    @Test
    void forceSpawnFlagIsParsedAndReset() throws CommandSyntaxException {
        RuleOptions parsed = parse("--force-spawn", NO_RULE);

        assertTrue(parsed.forceSpawn());
        assertTrue(parsed.toSpawnRule().forceSpawn());
        assertFalse(parse("--reset --force-spawn", LOCKED).toSpawnRule().forceSpawn());
        assertFalse(parse("--no-force-spawn", parse("--force-spawn", NO_RULE).toSpawnRule())
                .toSpawnRule().forceSpawn());
    }

    @Test
    void resetWinsRegardlessOfOptionOrder() throws CommandSyntaxException {
        SpawnRule before = parse("--reset --block-natural --max-per-chunk 4", LOCKED).toSpawnRule();
        SpawnRule after = parse("--block-natural --max-per-chunk 4 --reset", LOCKED).toSpawnRule();

        assertEquals(SpawnRule.unrestricted(), before);
        assertEquals(SpawnRule.unrestricted(), after);
    }

    @Test
    void clearingBothListsWithoutModeLeavesAll() throws CommandSyntaxException {
        RuleOptions parsed = parse("--clear-entities --clear-categories", LOCKED);

        assertEquals(List.of(), parsed.entities());
        assertEquals(List.of(), parsed.categories());
        assertEquals(RuleMode.ALLOW, parsed.mode());
    }

    @Test
    void unknownOptionIsRejected() {
        assertThrows(CommandSyntaxException.class, () -> parse("--nope", LOCKED));
    }

    @Test
    void unknownModeIsRejected() {
        assertThrows(CommandSyntaxException.class, () -> parse("--mode SOMETIMES", LOCKED));
    }

    @Test
    void missingValueIsRejected() {
        assertThrows(CommandSyntaxException.class, () -> parse("--max-per-chunk", LOCKED));
        assertThrows(CommandSyntaxException.class, () -> parse("--max-per-chunk --block-natural", LOCKED));
    }

    @Test
    void invalidEntityIdSyntaxIsRejected() {
        assertThrows(CommandSyntaxException.class, () -> parse("--entity Zombie", LOCKED));
        assertThrows(CommandSyntaxException.class, () -> parse("--entity minecraft:", LOCKED));
    }

    @Test
    void emptyInputIsRejected() {
        assertThrows(CommandSyntaxException.class, () -> parse("   ", LOCKED));
    }

    @Test
    void limitsAcceptZeroAndRejectOutOfRange() throws CommandSyntaxException {
        assertEquals(0, parse("--max-total 0", LOCKED).maxTotal());
        assertThrows(CommandSyntaxException.class, () -> parse("--max-total -1", LOCKED));
        assertThrows(CommandSyntaxException.class, () -> parse("--max-total 1000001", LOCKED));
        assertThrows(CommandSyntaxException.class, () -> parse("--max-total abc", LOCKED));
    }

    @Test
    void resolveModeKeepsUnrestrictedForNonListEdits() {
        assertEquals(RuleMode.ALL, RuleOptions.resolveMode(RuleMode.ALL, false, false));
        assertEquals(RuleMode.ALLOW, RuleOptions.resolveMode(RuleMode.ALL, false, true));
        assertEquals(RuleMode.ALL, RuleOptions.resolveMode(RuleMode.ALL, true, true));
        assertEquals(RuleMode.DENY, RuleOptions.resolveMode(RuleMode.DENY, false, false));
    }
}
