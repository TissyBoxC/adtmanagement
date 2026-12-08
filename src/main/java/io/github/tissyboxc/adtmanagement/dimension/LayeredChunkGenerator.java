package io.github.tissyboxc.adtmanagement.dimension;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

/**
 * Built-in layered generator for "Nether-shaped but not the Nether" dimensions.
 *
 * <p>Every chunk contains a bedrock border at the bottom and top, a solid floor,
 * an optional liquid layer, an air cavity and a solid ceiling. Ore veins are
 * placed deterministically from the template seed. No noise, surface builder,
 * carver, feature or structure pass is run, so the user's block and fluid
 * choices are the only terrain that exists. Nether behaviour (bed explosions,
 * water evaporation, respawn anchors) is deliberately not implemented here; it
 * is controlled entirely by the selected {@code dimension_type} JSON.</p>
 */
public final class LayeredChunkGenerator extends ChunkGenerator {
    public static final MapCodec<LayeredChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source")
                            .forGetter(LayeredChunkGenerator::getBiomeSource),
                    com.mojang.serialization.Codec.INT.optionalFieldOf("min_y", 0)
                            .forGetter(LayeredChunkGenerator::getMinY),
                    com.mojang.serialization.Codec.INT.optionalFieldOf("height", 256)
                            .forGetter(LayeredChunkGenerator::getHeight),
                    LayeredGeneration.CODEC.optionalFieldOf("layers", LayeredGeneration.defaults())
                            .forGetter(LayeredChunkGenerator::layers)
            ).apply(instance, LayeredChunkGenerator::new)
    );

    private final int minY;
    private final int height;
    private final LayeredGeneration layers;
    private final Block floorBlock;
    private final Block ceilingBlock;
    private final Block borderBlock;
    private final BlockState floorState;
    private final BlockState ceilingState;
    private final BlockState borderState;
    private final BlockState liquidState;
    private final boolean customFills;
    private final List<FillPlacement> fillPlacements;

    public LayeredChunkGenerator(
            BiomeSource biomeSource,
            int minY,
            int height,
            LayeredGeneration layers
    ) {
        super(biomeSource);
        this.minY = minY;
        this.height = Math.max(16, height);
        this.layers = layers == null ? LayeredGeneration.defaults() : layers;
        this.floorBlock = blockOr(this.layers.floorBlock(), Blocks.STONE);
        this.ceilingBlock = blockOr(this.layers.ceilingBlock(), Blocks.DEEPSLATE);
        this.borderBlock = blockOr(this.layers.borderBlock(), Blocks.BEDROCK);
        this.floorState = floorBlock.defaultBlockState();
        this.ceilingState = ceilingBlock.defaultBlockState();
        this.borderState = borderBlock.defaultBlockState();
        this.liquidState = liquidState(this.layers.fluid());
        this.customFills = this.layers.hasCustomFills();
        List<FillPlacement> placements = new ArrayList<>(this.layers.fills().size());
        for (LayeredGeneration.FillLayer fill : this.layers.fills()) {
            Block block = blockOr(fill.block(), Blocks.STONE);
            placements.add(new FillPlacement(
                    block.defaultBlockState(),
                    fill.fromY(),
                    fill.toY()
            ));
        }
        this.fillPlacements = List.copyOf(placements);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public LayeredGeneration layers() {
        return layers;
    }

    private record FillPlacement(BlockState state, int fromY, int toY) {
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(
            Blender blender,
            RandomState random,
            StructureManager structureManager,
            ChunkAccess chunk
    ) {
        int minBuildY = chunk.getMinBuildHeight();
        int maxBuildY = chunk.getMaxBuildHeight() - 1;
        if (customFills) {
            fillCustomLayers(chunk, minBuildY, maxBuildY);
            placeOres(chunk, 0, 0);
            return CompletableFuture.completedFuture(chunk);
        }
        int floorY = resolveFloorY(minBuildY, maxBuildY);
        int ceilingY = resolveCeilingY(minBuildY, maxBuildY);
        int liquidY = resolveLiquidY(minBuildY, maxBuildY, floorY, ceilingY);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                set(chunk, cursor.set(x, minBuildY, z), borderState);
                for (int y = minBuildY + 1; y <= floorY; y++) {
                    set(chunk, cursor.set(x, y, z), floorState);
                }
                if (liquidY >= floorY + 1) {
                    for (int y = floorY + 1; y <= liquidY; y++) {
                        set(chunk, cursor.set(x, y, z), liquidState);
                    }
                }
                for (int y = ceilingY; y < maxBuildY; y++) {
                    set(chunk, cursor.set(x, y, z), ceilingState);
                }
                set(chunk, cursor.set(x, maxBuildY, z), borderState);
            }
        }
        placeOres(chunk, floorY, ceilingY);
        return CompletableFuture.completedFuture(chunk);
    }

    private void fillCustomLayers(ChunkAccess chunk, int minBuildY, int maxBuildY) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                set(chunk, cursor.set(x, minBuildY, z), borderState);
                for (int y = minBuildY + 1; y < maxBuildY; y++) {
                    set(chunk, cursor.set(x, y, z), air);
                }
                for (FillPlacement fill : fillPlacements) {
                    int low = clamp(fill.fromY(), minBuildY + 1, Math.max(minBuildY + 1, maxBuildY - 1));
                    int high = clamp(fill.toY(), low, Math.max(low, maxBuildY - 1));
                    for (int y = low; y <= high; y++) {
                        set(chunk, cursor.set(x, y, z), fill.state());
                    }
                }
                set(chunk, cursor.set(x, maxBuildY, z), borderState);
            }
        }
    }

    private static void set(ChunkAccess chunk, BlockPos pos, BlockState state) {
        chunk.setBlockState(pos, state, false);
    }

    private void placeOres(ChunkAccess chunk, int floorY, int ceilingY) {
        if (layers.ores().isEmpty()) {
            return;
        }
        int chunkX = chunk.getPos().x;
        int chunkZ = chunk.getPos().z;
        int minBuildY = chunk.getMinBuildHeight();
        int maxBuildY = chunk.getMaxBuildHeight() - 1;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int oreIndex = 0; oreIndex < layers.ores().size(); oreIndex++) {
            LayeredGeneration.OreLayer ore = layers.ores().get(oreIndex);
            if (ore.veinsPerChunk() <= 0) {
                continue;
            }
            Block oreBlock = blockOr(ore.block(), Blocks.STONE);
            BlockState oreState = oreBlock.defaultBlockState();
            long seed = 0x9E3779B97F4A7C15L
                    * (chunkX + 31L)
                    ^ 0xC2B2AE3D27D4EB4FL * (chunkZ + 17L)
                    ^ 0x165667B19E3779F9L * (oreIndex + 1L);
            RandomSource random = RandomSource.create(seed);
            int low = clamp(ore.minY(), minBuildY + 1, maxBuildY - 1);
            int high = clamp(ore.maxY(), low, maxBuildY - 1);

            for (int vein = 0; vein < ore.veinsPerChunk(); vein++) {
                int x = random.nextInt(16);
                int y = low + random.nextInt(Math.max(1, high - low + 1));
                int z = random.nextInt(16);
                for (int step = 0; step < ore.veinSize(); step++) {
                    if (y > minBuildY && y < maxBuildY) {
                        BlockState existing = chunk.getBlockState(cursor.set(x, y, z));
                        if (oreReplaces(existing)) {
                            chunk.setBlockState(cursor, oreState, false);
                        }
                    }
                    x = clamp(x + random.nextInt(3) - 1, 0, 15);
                    z = clamp(z + random.nextInt(3) - 1, 0, 15);
                    y += random.nextInt(3) - 1;
                    if (y <= minBuildY || y >= maxBuildY) {
                        break;
                    }
                }
            }
        }
    }

    boolean oreReplaces(BlockState existing) {
        if (customFills) {
            return !existing.isAir() && existing.getFluidState().isEmpty();
        }
        return existing.is(floorBlock) || existing.is(ceilingBlock);
    }

    @Override
    public void buildSurface(
            WorldGenRegion region,
            StructureManager structureManager,
            RandomState random,
            ChunkAccess chunk
    ) {
    }

    @Override
    public void applyCarvers(
            WorldGenRegion region,
            long seed,
            RandomState random,
            BiomeManager biomeManager,
            StructureManager structureManager,
            ChunkAccess chunk,
            GenerationStep.Carving step
    ) {
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
    }

    @Override
    public void createStructures(
            RegistryAccess registryAccess,
            ChunkGeneratorStructureState structureState,
            StructureManager structureManager,
            ChunkAccess chunk,
            StructureTemplateManager templateManager
    ) {
    }

    @Override
    public void createReferences(WorldGenLevel level, StructureManager structureManager, ChunkAccess chunk) {
    }

    @Override
    public int getGenDepth() {
        return height;
    }

    public int getHeight() {
        return height;
    }

    @Override
    public int getMinY() {
        return minY;
    }

    @Override
    public int getSeaLevel() {
        if (customFills) {
            return fillSpawnY(minY, minY + height - 1, height);
        }
        return layers.resolvedSpawnY(minY, height);
    }

    @Override
    public int getSpawnHeight(LevelHeightAccessor level) {
        if (customFills) {
            return fillSpawnY(
                    level.getMinBuildHeight(),
                    level.getMaxBuildHeight() - 1,
                    level.getHeight()
            );
        }
        return layers.resolvedSpawnY(level.getMinBuildHeight(), level.getHeight());
    }

    @Override
    public int getBaseHeight(
            int x,
            int z,
            Heightmap.Types type,
            LevelHeightAccessor level,
            RandomState random
    ) {
        if (customFills) {
            return fillSpawnY(
                    level.getMinBuildHeight(),
                    level.getMaxBuildHeight() - 1,
                    level.getHeight()
            );
        }
        return layers.resolvedSpawnY(level.getMinBuildHeight(), level.getHeight());
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        int minBuildY = level.getMinBuildHeight();
        int maxBuildY = level.getMaxBuildHeight() - 1;
        if (customFills) {
            return new NoiseColumn(minBuildY, customColumn(minBuildY, maxBuildY, level.getHeight()));
        }
        int floorY = resolveFloorY(minBuildY, maxBuildY);
        int ceilingY = resolveCeilingY(minBuildY, maxBuildY);
        int liquidY = resolveLiquidY(minBuildY, maxBuildY, floorY, ceilingY);
        BlockState[] states = new BlockState[level.getHeight()];
        for (int index = 0; index < states.length; index++) {
            int y = minBuildY + index;
            if (y == minBuildY || y == maxBuildY) {
                states[index] = borderState;
            } else if (y <= floorY) {
                states[index] = floorState;
            } else if (liquidY >= floorY + 1 && y <= liquidY) {
                states[index] = liquidState;
            } else if (y >= ceilingY) {
                states[index] = ceilingState;
            } else {
                states[index] = Blocks.AIR.defaultBlockState();
            }
        }
        return new NoiseColumn(minBuildY, states);
    }

    private BlockState[] customColumn(int minBuildY, int maxBuildY, int height) {
        int size = Math.max(1, height);
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState[] states = new BlockState[size];
        for (int index = 0; index < size; index++) {
            states[index] = air;
        }
        for (FillPlacement fill : fillPlacements) {
            int low = clamp(fill.fromY(), minBuildY + 1, Math.max(minBuildY + 1, maxBuildY - 1));
            int high = clamp(fill.toY(), low, Math.max(low, maxBuildY - 1));
            for (int y = low; y <= high; y++) {
                int index = y - minBuildY;
                if (index > 0 && index < size - 1) {
                    states[index] = fill.state();
                }
            }
        }
        states[0] = borderState;
        states[size - 1] = borderState;
        return states;
    }

    private int fillSpawnY(int minBuildY, int maxBuildY, int height) {
        BlockState[] states = customColumn(minBuildY, maxBuildY, height);
        boolean seenSolid = false;
        for (int y = minBuildY + 1; y < maxBuildY; y++) {
            int index = y - minBuildY;
            if (index < 0 || index >= states.length) {
                break;
            }
            BlockState state = states[index];
            boolean solid = !state.isAir() && state.getFluidState().isEmpty();
            if (solid) {
                seenSolid = true;
            } else if (seenSolid && state.isAir()) {
                return y;
            }
        }
        return minBuildY + Math.max(1, height) / 2;
    }

    @Override
    public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos pos) {
        lines.add("ADT layered generator");
        lines.add("floor=" + layers.floorBlock() + " ceiling=" + layers.ceilingBlock()
                + " fluid=" + layers.fluid() + " ores=" + layers.ores().size()
                + " fills=" + layers.fills().size());
    }

    int resolveFloorY(int minBuildY, int maxBuildY) {
        int resolved = layers.resolvedFloorY(minBuildY, height);
        return clamp(resolved, minBuildY + 1, Math.max(minBuildY + 1, maxBuildY - 2));
    }

    int resolveCeilingY(int minBuildY, int maxBuildY) {
        int floor = resolveFloorY(minBuildY, maxBuildY);
        int resolved = layers.resolvedCeilingY(minBuildY, height);
        return clamp(resolved, floor + 1, Math.max(floor + 1, maxBuildY - 1));
    }

    int resolveLiquidY(int minBuildY, int maxBuildY, int floorY, int ceilingY) {
        if (!layers.liquidEnabled()) {
            return LayeredGeneration.NO_LIQUID;
        }
        return clamp(layers.liquidY(), floorY + 1, Math.max(floorY + 1, ceilingY - 1));
    }

    private static Block blockOr(String id, Block fallback) {
        ResourceLocation key = id == null ? null : ResourceLocation.tryParse(id);
        if (key == null) {
            return fallback;
        }
        Block block = BuiltInRegistries.BLOCK.get(key);
        return block == null ? fallback : block;
    }

    private static BlockState liquidState(String id) {
        ResourceLocation key = id == null ? null : ResourceLocation.tryParse(id);
        if (key != null) {
            Fluid fluid = BuiltInRegistries.FLUID.get(key);
            if (fluid != null) {
                FluidState state = fluid.defaultFluidState();
                BlockState legacy = state.createLegacyBlock();
                if (!legacy.isAir()) {
                    return legacy;
                }
            }
        }
        return Blocks.LAVA.defaultBlockState();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
