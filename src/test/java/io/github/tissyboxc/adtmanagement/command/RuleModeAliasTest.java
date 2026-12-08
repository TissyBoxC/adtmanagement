package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The GUI and commands now expose whitelist/blacklist wording while the stored
 * model keeps using {@link RuleMode}. These tests lock the translation table.
 */
final class RuleModeAliasTest {
    private static RuleOptions parse(String input) throws CommandSyntaxException {
        return RuleOptions.parse(input, null, category -> true);
    }

    @Test
    void whitelistAliasesMapToAllow() throws CommandSyntaxException {
        for (String alias : List.of("allow", "ALLOW", "whitelist", "WHITE", "White")) {
            assertEquals(RuleMode.ALLOW, parse("--mode " + alias).mode(), alias);
        }
        assertEquals(RuleMode.ALLOW, parse("--whitelist").mode());
    }

    @Test
    void blacklistAliasesMapToDeny() throws CommandSyntaxException {
        for (String alias : List.of("deny", "DENY", "blacklist", "BLACK", "Black")) {
            assertEquals(RuleMode.DENY, parse("--mode " + alias).mode(), alias);
        }
        assertEquals(RuleMode.DENY, parse("--blacklist").mode());
    }

    @Test
    void unrestrictedAliasesMapToAll() throws CommandSyntaxException {
        for (String alias : List.of("all", "ALL", "off", "none", "unrestricted")) {
            assertEquals(RuleMode.ALL, parse("--mode " + alias).mode(), alias);
        }
        assertEquals(RuleMode.ALL, parse("--unrestricted").mode());
    }

    @Test
    void invalidModeStillFailsWithLocalizedError() {
        assertThrows(CommandSyntaxException.class, () -> parse("--mode sometimes"));
        assertThrows(CommandSyntaxException.class, () -> parse("--mode"));
    }

    @Test
    void aliasDoesNotClearExistingLists() throws CommandSyntaxException {
        SpawnRule base = new SpawnRule(
                true,
                RuleMode.ALLOW,
                List.of("minecraft:zombie"),
                List.of("monster"),
                0,
                0,
                false,
                false,
                false,
                false,
                false
        );
        RuleOptions parsed = RuleOptions.parse("--blacklist", base, category -> true);

        assertEquals(RuleMode.DENY, parsed.mode());
        assertEquals(List.of("minecraft:zombie"), parsed.entities());
        assertEquals(List.of("monster"), parsed.categories());
    }
}
