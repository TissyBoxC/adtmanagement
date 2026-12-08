package io.github.tissyboxc.adtmanagement.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.List;

import org.junit.jupiter.api.Test;

class LayeredGenerationTest {
    @Test
    void defaultsUseSafeBlocksAndAutomaticLayerCoordinates() {
        LayeredGeneration value = LayeredGeneration.defaults();

        assertEquals("minecraft:stone", value.floorBlock());
        assertEquals("minecraft:deepslate", value.ceilingBlock());
        assertEquals("minecraft:bedrock", value.borderBlock());
        assertEquals("minecraft:lava", value.fluid());
        assertTrue(value.floorAutomatic());
        assertTrue(value.ceilingAutomatic());
        assertFalse(value.liquidEnabled());
        assertEquals(List.of(), value.ores());
        assertEquals(List.of(), value.fills());
        assertFalse(value.hasCustomFills());
    }

    @Test
    void nullFieldsFallBackInsteadOfThrowing() {
        LayeredGeneration value = new LayeredGeneration(
                null, "  ", null, null,
                LayeredGeneration.AUTO,
                LayeredGeneration.AUTO,
                LayeredGeneration.NO_LIQUID,
                null
        );

        assertEquals(LayeredGeneration.defaults(), value);
    }

    @Test
    void oreValuesAreClampedAndDeduplicated() {
        LayeredGeneration value = LayeredGeneration.defaults().withOres(List.of(
                new LayeredGeneration.OreLayer("minecraft:iron_ore", 999, 999, 40, 10),
                new LayeredGeneration.OreLayer("minecraft:iron_ore", 3, 4, 10, 40),
                new LayeredGeneration.OreLayer("minecraft:gold_ore", -1, 0, 5, 5),
                new LayeredGeneration.OreLayer("  ", 1, 1, 0, 1)
        ));

        assertEquals(2, value.ores().size());
        LayeredGeneration.OreLayer iron = value.ores().getFirst();
        assertEquals("minecraft:iron_ore", iron.block());
        assertEquals(64, iron.veinsPerChunk());
        assertEquals(64, iron.veinSize());
        assertEquals(10, iron.minY());
        assertEquals(40, iron.maxY());

        LayeredGeneration.OreLayer gold = value.ores().get(1);
        assertEquals(0, gold.veinsPerChunk());
        assertEquals(1, gold.veinSize());
    }

    @Test
    void automaticCoordinatesTrackTheDimensionHeight() {
        LayeredGeneration value = LayeredGeneration.defaults();

        assertEquals(4, value.resolvedFloorY(0, 256));
        assertEquals(251, value.resolvedCeilingY(0, 256));
        assertEquals(-60, value.resolvedFloorY(-64, 384));
        assertEquals(315, value.resolvedCeilingY(-64, 384));
        assertEquals(5, value.resolvedSpawnY(0, 256));
        assertEquals(-59, value.resolvedSpawnY(-64, 384));
    }

    @Test
    void spawnHeightClearsTheFloorAndLiquidLayer() {
        assertEquals(33, LayeredGeneration.defaults()
                .withLayers(32, 200, LayeredGeneration.NO_LIQUID)
                .resolvedSpawnY(0, 256));
        assertEquals(34, LayeredGeneration.defaults()
                .withLayers(32, 200, 33)
                .resolvedSpawnY(0, 256));
        assertEquals(34, LayeredGeneration.defaults()
                .withLayers(32, 200, 32)
                .resolvedSpawnY(0, 256));
    }

    @Test
    void explicitCoordinatesAndLiquidSurviveCopyMethods() {
        LayeredGeneration value = LayeredGeneration.defaults()
                .withBlocks("minecraft:tuff", "minecraft:calcite",
                        "minecraft:obsidian", "minecraft:water")
                .withLayers(20, 200, 80);

        assertEquals("minecraft:tuff", value.floorBlock());
        assertEquals("minecraft:calcite", value.ceilingBlock());
        assertEquals("minecraft:obsidian", value.borderBlock());
        assertEquals("minecraft:water", value.fluid());
        assertEquals(20, value.floorY());
        assertEquals(200, value.ceilingY());
        assertEquals(80, value.liquidY());
        assertTrue(value.liquidEnabled());
    }

    @Test
    void oreDescriptionsAreStableAndReadable() {
        LayeredGeneration value = LayeredGeneration.defaults().withOres(List.of(
                new LayeredGeneration.OreLayer("minecraft:diamond_ore", 2, 4, 1, 60)
        ));

        assertEquals(List.of("minecraft:diamond_ore:2x4@1..60"), value.oreDescriptions());
    }

    @Test
    void fillLayersNormalizeIdsSwapCoordinatesAndClampTheWorldRange() {
        LayeredGeneration value = LayeredGeneration.defaults().withFills(List.of(
                new LayeredGeneration.FillLayer(" MineCraft:STONE ", 5000, -5000),
                new LayeredGeneration.FillLayer("minecraft:lava", 33, 33)
        ));

        assertTrue(value.hasCustomFills());
        assertEquals(List.of(
                "minecraft:stone@-2048..4096",
                "minecraft:lava@33..33"
        ), value.fillDescriptions());
    }

    @Test
    void fillCodecUsesSnakeCaseCoordinatesAndKeepsApplicationOrder() {
        DataResult<LayeredGeneration.FillLayer> parsed = LayeredGeneration.FillLayer.CODEC.parse(
                JsonOps.INSTANCE,
                JsonParser.parseString("""
                        {"block":"MineCraft:Stone","from_y":9,"to_y":3}
                        """)
        );

        LayeredGeneration.FillLayer fill = parsed.result().orElseThrow();
        assertEquals("minecraft:stone", fill.block());
        assertEquals(3, fill.fromY());
        assertEquals(9, fill.toY());
    }

    @Test
    void copyHelpersPreserveFills() {
        LayeredGeneration value = LayeredGeneration.defaults()
                .withFills(List.of(new LayeredGeneration.FillLayer("minecraft:stone", 1, 10)))
                .withBlocks("minecraft:tuff", "minecraft:calcite",
                        "minecraft:obsidian", "minecraft:water")
                .withLayers(20, 200, 80)
                .withOres(List.of(new LayeredGeneration.OreLayer(
                        "minecraft:gold_ore", 2, 4, 1, 5)));

        assertEquals(List.of("minecraft:stone@1..10"), value.fillDescriptions());
    }
}
