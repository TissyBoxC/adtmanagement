package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.StringReader;
import io.github.tissyboxc.adtmanagement.core.AdtServices;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;

/**
 * Literal command-tree parsing for the new layered template and rule aliases.
 * This catches a Brigadier tree regression even without a running server.
 */
final class CommandLayerParseTest {
    private static CommandDispatcher<CommandSourceStack> dispatcher() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        AdtCommands.register(dispatcher, new AdtServices());
        return dispatcher;
    }

    private static void parses(String input) {
        assertDoesNotThrow(() -> dispatcher().parse(new StringReader(input), null),
                () -> "command should parse: " + input);
    }

    @Test
    void layeredTemplateCreateParses() {
        parses("adt template create adt:hell minecraft:plains --generator layered"
                + " --layer-floor minecraft:stone --layer-ceiling minecraft:deepslate"
                + " --layer-border minecraft:bedrock --layer-fluid minecraft:lava"
                + " --layer-floor-y 32 --layer-ceiling-y 200 --layer-liquid-y 33"
                + " --layer-ore minecraft:diamond_ore 1 4 5 16");
        parses("adt template create adt:hell minecraft:plains --hell-preset");
        parses("adt template create adt:hell minecraft:plains --generator custom_hell");
    }

    @Test
    void ruleAliasCommandsParse() {
        parses("adt rule set adt:test --whitelist --entity minecraft:zombie");
        parses("adt rule set adt:test --blacklist --category monster");
        parses("adt rule template set adt:template --unrestricted");
        parses("adt rule set adt:test --mode whitelist --block-natural");
    }

    @Test
    void helpParses() {
        parses("adt help");
        parses("adt");
    }
}
