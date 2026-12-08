package io.github.tissyboxc.adtmanagement.dimension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.neoforged.fml.loading.LoadingModList;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class LayeredChunkGeneratorTest {
    private static final LevelHeightAccessor LEVEL = LevelHeightAccessor.create(0, 256);

    @BeforeAll
    static void bootstrapRegistries() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void fillsOverrideEarlierLayersInApplicationOrder() {
        LayeredGeneration layers = LayeredGeneration.defaults().withFills(List.of(
                new LayeredGeneration.FillLayer("minecraft:stone", 1, 20),
                new LayeredGeneration.FillLayer("minecraft:gold_block", 5, 6),
                new LayeredGeneration.FillLayer("minecraft:lava", 10, 10)
        ));

        NoiseColumn column = generator(layers).getBaseColumn(0, 0, LEVEL, null);

        assertEquals(Blocks.BEDROCK.defaultBlockState(), column.getBlock(0));
        assertEquals(Blocks.STONE.defaultBlockState(), column.getBlock(1));
        assertEquals(Blocks.GOLD_BLOCK.defaultBlockState(), column.getBlock(5));
        assertEquals(Blocks.GOLD_BLOCK.defaultBlockState(), column.getBlock(6));
        assertEquals(Blocks.LAVA.defaultBlockState(), column.getBlock(10));
        assertEquals(Blocks.STONE.defaultBlockState(), column.getBlock(11));
        assertEquals(Blocks.STONE.defaultBlockState(), column.getBlock(20));
        assertEquals(Blocks.AIR.defaultBlockState(), column.getBlock(21));
        assertEquals(Blocks.BEDROCK.defaultBlockState(), column.getBlock(255));
    }

    @Test
    void fillSpawnClearsFluidAndStaysBelowTheCeiling() {
        LayeredGeneration layers = LayeredGeneration.defaults().withFills(List.of(
                new LayeredGeneration.FillLayer("minecraft:stone", 1, 32),
                new LayeredGeneration.FillLayer("minecraft:lava", 33, 33),
                new LayeredGeneration.FillLayer("minecraft:deepslate", 200, 254)
        ));
        LayeredChunkGenerator generator = generator(layers);

        assertEquals(34, generator.getSpawnHeight(LEVEL));
        assertEquals(34, generator.getBaseHeight(
                0, 0, Heightmap.Types.WORLD_SURFACE, LEVEL, null));
        assertTrue(generator.getSpawnHeight(LEVEL) < 200);
    }

    @Test
    void fillSpawnFallsBackToTheMiddleWithoutAnAirPocket() {
        LayeredGeneration layers = LayeredGeneration.defaults().withFills(List.of(
                new LayeredGeneration.FillLayer("minecraft:stone", 1, 254)
        ));

        assertEquals(128, generator(layers).getSpawnHeight(LEVEL));
    }

    @Test
    void fillModeOresReplaceAnySolidNonFluidBlock() {
        LayeredChunkGenerator fills = generator(LayeredGeneration.defaults().withFills(List.of(
                new LayeredGeneration.FillLayer("minecraft:tuff", 1, 20)
        )));
        LayeredChunkGenerator legacy = generator(LayeredGeneration.defaults());

        assertTrue(fills.oreReplaces(Blocks.TUFF.defaultBlockState()));
        assertTrue(fills.oreReplaces(Blocks.DEEPSLATE.defaultBlockState()));
        assertFalse(fills.oreReplaces(Blocks.AIR.defaultBlockState()));
        assertFalse(fills.oreReplaces(Blocks.LAVA.defaultBlockState()));

        assertFalse(legacy.oreReplaces(Blocks.TUFF.defaultBlockState()));
        assertTrue(legacy.oreReplaces(Blocks.STONE.defaultBlockState()));
        assertTrue(legacy.oreReplaces(Blocks.DEEPSLATE.defaultBlockState()));
    }

    private static LayeredChunkGenerator generator(LayeredGeneration layers) {
        return new LayeredChunkGenerator(null, 0, 256, layers);
    }
}
