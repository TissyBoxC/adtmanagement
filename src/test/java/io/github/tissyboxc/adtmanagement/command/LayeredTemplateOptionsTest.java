package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.template.BiomeMode;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Exercises the real greedy-option parser used by
 * {@code /adt template create ... <options>}. No server or registry is needed:
 * holder existence is intentionally validated later by TemplateValidator.
 */
final class LayeredTemplateOptionsTest {
    @Test
    void legacyOptionsAreUnchanged() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--generator void --dimension-type minecraft:the_end"
                        + " --seed 42 --biome-mode checkerboard");

        assertEquals(GeneratorKind.VOID, parsed.generator);
        assertEquals("minecraft:the_end", parsed.dimensionType);
        assertEquals(42L, parsed.seed);
        assertEquals(BiomeMode.CHECKERBOARD, parsed.biomeMode);
        assertFalse(parsed.anyLayerOption);
    }

    @Test
    void layeredOptionsParseWithAutoAndNoLiquid() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--generator layered --layer-floor minecraft:granite"
                        + " --layer-ceiling minecraft:blackstone"
                        + " --layer-border minecraft:barrier"
                        + " --layer-fluid minecraft:water"
                        + " --layer-floor-y auto --layer-ceiling-y 200"
                        + " --layer-liquid-y none"
                        + " --layer-ore minecraft:diamond_ore 3 5 10 40");

        assertEquals(GeneratorKind.LAYERED, parsed.generator);
        assertTrue(parsed.anyLayerOption);
        LayeredGeneration layers = parsed.layered();
        assertEquals("minecraft:granite", layers.floorBlock());
        assertEquals("minecraft:blackstone", layers.ceilingBlock());
        assertEquals("minecraft:barrier", layers.borderBlock());
        assertEquals("minecraft:water", layers.fluid());
        assertEquals(LayeredGeneration.AUTO, layers.floorY());
        assertEquals(200, layers.ceilingY());
        assertFalse(layers.liquidEnabled());
        assertEquals(1, layers.ores().size());
        assertEquals("minecraft:diamond_ore", layers.ores().getFirst().block());
        assertEquals(3, layers.ores().getFirst().veinsPerChunk());
        assertEquals(5, layers.ores().getFirst().veinSize());
    }

    @Test
    void hellPresetFillsEverything() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse("--hell-preset");

        assertEquals(GeneratorKind.LAYERED, parsed.generator);
        assertEquals("adtmanagement:custom_hell", parsed.dimensionType);
        LayeredGeneration layers = parsed.layered();
        assertEquals("minecraft:stone", layers.floorBlock());
        assertEquals("minecraft:deepslate", layers.ceilingBlock());
        assertEquals("minecraft:bedrock", layers.borderBlock());
        assertEquals("minecraft:lava", layers.fluid());
        assertEquals(32, layers.floorY());
        assertEquals(200, layers.ceilingY());
        assertEquals(33, layers.liquidY());
        assertEquals(5, layers.ores().size());
        assertTrue(layers.ores().stream().allMatch(ore -> ore.maxY() < layers.floorY()));
        assertEquals(List.of(
                "minecraft:stone@1..32",
                "minecraft:lava@33..33",
                "minecraft:deepslate@200..254"
        ), layers.fillDescriptions());
    }

    @Test
    void explicitLayerFlagsOverridePreset() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--hell-preset --layer-floor minecraft:blackstone"
                        + " --layer-liquid-y 20"
                        + " --layer-ore minecraft:emerald_ore 2 4 6 30");

        LayeredGeneration layers = parsed.layered();
        assertEquals("minecraft:blackstone", layers.floorBlock());
        assertEquals(20, layers.liquidY());
        // The first explicit ore replaces the preset list, so this is not an
        // ever-growing union the operator cannot narrow.
        assertEquals(List.of("minecraft:emerald_ore"),
                layers.ores().stream().map(LayeredGeneration.OreLayer::block).toList());
    }

    @Test
    void layeredOptionsWithoutLayeredGeneratorFail() {
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator noise --layer-floor minecraft:stone"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--layer-liquid-y 20"));
    }

    @Test
    void layerFillParsesRepeatedRangesAndClear() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--generator layered --layer-fill minecraft:stone 1 32"
                        + " --layer-fill minecraft:lava 33 33"
                        + " --layer-fill-clear"
                        + " --layer-fill minecraft:deepslate 200 254");

        assertEquals(List.of("minecraft:deepslate@200..254"),
                parsed.layered().fillDescriptions());
    }

    @Test
    void explicitLayerFillReplacesHellPresetFills() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--hell-preset --layer-fill minecraft:obsidian 40 60");

        assertEquals(List.of("minecraft:obsidian@40..60"),
                parsed.layered().fillDescriptions());
        assertEquals(32, parsed.layered().floorY());
        assertEquals(200, parsed.layered().ceilingY());
    }

    @Test
    void invalidLayerValuesFail() {
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-floor stone"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-floor-y nope"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-ore minecraft:iron_ore 65 4 0 20"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-ore minecraft:iron_ore 1 4 30 10"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-ore iron_ore 1 4 0 10"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-floor"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-fill stone 1 2"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-fill minecraft:stone 1 5000"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --layer-fill minecraft:stone 1"));
    }

    @Test
    void unknownOptionStillFails() {
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--generator layered --nope"));
    }
}
