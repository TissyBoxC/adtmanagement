package io.github.tissyboxc.adtmanagement.dimension;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;

public final class ControlledNoiseChunkGenerator extends NoiseBasedChunkGenerator {
    private final StructureFilter filter;

    public ControlledNoiseChunkGenerator(
            BiomeSource biomeSource,
            Holder<NoiseGeneratorSettings> settings,
            StructureFilter filter
    ) {
        super(biomeSource, settings);
        this.filter = filter;
    }

    @Override
    public ChunkGeneratorStructureState createState(
            HolderLookup<StructureSet> lookup,
            RandomState random,
            long seed
    ) {
        if (filter.isIdentity() || !(lookup instanceof HolderLookup.RegistryLookup<StructureSet> registryLookup)) {
            return super.createState(lookup, random, seed);
        }
        return super.createState(filter.wrap(registryLookup), random, seed);
    }
}
