package io.github.tissyboxc.adtmanagement.dimension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.StructureRule;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.level.levelgen.structure.StructureSet;

public final class StructureFilter {
    private final RuleMode mode;
    private final Set<String> structures;
    private final Set<String> structureSets;

    public StructureFilter(StructureRule rule) {
        this.mode = rule == null ? RuleMode.ALL : rule.mode();
        this.structures = Set.copyOf(rule == null ? List.of() : rule.structures());
        this.structureSets = Set.copyOf(rule == null ? List.of() : rule.structureSets());
    }

    public boolean isIdentity() {
        return mode == RuleMode.ALL;
    }

    public StructureSet apply(String setKey, StructureSet set) {
        if (mode == RuleMode.ALL) {
            return set;
        }
        List<StructureSet.StructureSelectionEntry> entries = new ArrayList<>();
        for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            String structureKey = entry.structure().unwrapKey()
                    .map(key -> key.location().toString())
                    .orElse("");
            if (allows(setKey, structureKey)) {
                entries.add(entry);
            }
        }
        if (entries.isEmpty()) {
            return null;
        }
        return new StructureSet(List.copyOf(entries), set.placement());
    }

    public boolean allows(String setKey, String structureKey) {
        if (mode == RuleMode.ALL) {
            return true;
        }
        boolean found = structureSets.contains(setKey) || structures.contains(structureKey);
        return mode == RuleMode.ALLOW ? found : !found;
    }

    public HolderLookup.RegistryLookup<StructureSet> wrap(
            HolderLookup.RegistryLookup<StructureSet> parent
    ) {
        if (isIdentity()) {
            return parent;
        }
        return new FilteredStructureLookup(parent, this);
    }
}
