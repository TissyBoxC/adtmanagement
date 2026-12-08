package io.github.tissyboxc.adtmanagement.dimension;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.StructureSet;

public final class ControlledFlatLevelSource extends net.minecraft.world.level.levelgen.FlatLevelSource {
    private final StructureFilter filter;

    public ControlledFlatLevelSource(FlatLevelGeneratorSettings settings, StructureFilter filter) {
        super(settings);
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
        return ChunkGeneratorStructureState.createForFlat(
                random,
                seed,
                this.biomeSource,
                filter.wrap(registryLookup).listElements().map(holder -> (Holder<StructureSet>) holder)
        );
    }
}
