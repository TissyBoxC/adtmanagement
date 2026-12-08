package io.github.tissyboxc.adtmanagement.template;

import java.util.List;

public record StructureRule(
        RuleMode mode,
        List<String> structures,
        List<String> structureSets,
        boolean forcePlacement
) {
    public StructureRule {
        mode = mode == null ? RuleMode.ALL : mode;
        structures = structures == null ? List.of() : List.copyOf(structures);
        structureSets = structureSets == null ? List.of() : List.copyOf(structureSets);
    }

    /**
     * Backwards-compatible constructor for stored rules and callers that predate
     * forced placement. A missing {@code forcePlacement} member reads as
     * {@code false} when Gson builds the canonical record.
     */
    public StructureRule(
            RuleMode mode,
            List<String> structures,
            List<String> structureSets
    ) {
        this(mode, structures, structureSets, false);
    }

    public static StructureRule all() {
        return new StructureRule(RuleMode.ALL, List.of(), List.of());
    }
}
