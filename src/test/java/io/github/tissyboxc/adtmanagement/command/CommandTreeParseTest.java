package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import io.github.tissyboxc.adtmanagement.core.AdtServices;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;

/**
 * Parses the real command tree without executing it. Brigadier only considers a
 * path usable when every intermediate node is executable, so this locks in the
 * `/adt scan --mod x` regression where flags were only accepted as a complete
 * set and every partial combination failed with "Unknown command".
 */
final class CommandTreeParseTest {
    private static CommandDispatcher<CommandSourceStack> dispatcher() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        AdtCommands.register(dispatcher, new AdtServices());
        return dispatcher;
    }

    private static void parses(String input) {
        // The source is never touched: Brigadier's parser only reads the tree.
        assertDoesNotThrow(() -> dispatcher().parse(new StringReader(input), null),
                () -> "command should parse: " + input);
    }

    @Test
    void scanFlagsParseAtEveryPrefix() {
        parses("adt scan");
        parses("adt scan list");
        parses("adt scan --mod minecraft");
        parses("adt scan --json");
        parses("adt scan --category entity_types");
        parses("adt scan --mod minecraft --json");
        parses("adt scan --json --mod minecraft");
        parses("adt scan --mod minecraft --category entity_types");
        parses("adt scan --category entity_types --mod minecraft");
        parses("adt scan --mod minecraft --category entity_types --json");
    }

    @Test
    void ruleAndDimensionCommandsParse() {
        parses("adt dimension create adt:test from adt:template");
        parses("adt dimension tp adt:test");
        parses("adt dimension delete adt:test --data");
        parses("adt rule set adt:test --mode ALLOW --entity minecraft:zombie --max-per-chunk 3");
        parses("adt rule template set adt:template --mode DENY --category monster --reset");
        parses("adt template create adt:template minecraft:plains");
        parses("adt registry list minecraft 2");
        parses("adt audit tail 100");
    }
}
