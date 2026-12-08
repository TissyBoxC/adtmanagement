package io.github.tissyboxc.adtmanagement.dimension;

import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderOwner;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.StructureSet;

final class FilteredStructureLookup implements HolderLookup.RegistryLookup.Delegate<StructureSet> {
    private final HolderLookup.RegistryLookup<StructureSet> parent;
    private final StructureFilter filter;

    FilteredStructureLookup(HolderLookup.RegistryLookup<StructureSet> parent, StructureFilter filter) {
        this.parent = parent;
        this.filter = filter;
    }

    @Override
    public HolderLookup.RegistryLookup<StructureSet> parent() {
        return parent;
    }

    @Override
    public Optional<Holder.Reference<StructureSet>> get(ResourceKey<StructureSet> key) {
        return parent.get(key).flatMap(holder -> filtered(holder, key));
    }

    @Override
    public Stream<Holder.Reference<StructureSet>> listElements() {
        return parent.listElements()
                .map(holder -> filtered(holder, holder.key()).orElse(null))
                .filter(Objects::nonNull);
    }

    private Optional<Holder.Reference<StructureSet>> filtered(
            Holder.Reference<StructureSet> holder,
            ResourceKey<StructureSet> key
    ) {
        StructureSet filteredSet = filter.apply(key.location().toString(), holder.value());
        if (filteredSet == null) {
            return Optional.empty();
        }
        if (filteredSet == holder.value()) {
            return Optional.of(holder);
        }
        return Optional.of(new PublicReference(parent, key, filteredSet));
    }

    private static final class PublicReference extends Holder.Reference<StructureSet> {
        private PublicReference(
                HolderOwner<StructureSet> owner,
                ResourceKey<StructureSet> key,
                StructureSet value
        ) {
            super(Type.STAND_ALONE, owner, key, value);
        }
    }
}
