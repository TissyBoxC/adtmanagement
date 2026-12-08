package io.github.tissyboxc.adtmanagement.template;

public record TemplateSummary(
        String id,
        String displayName,
        String dimensionType,
        String biomeMode,
        String generatorType,
        int biomeCount,
        int structureCount,
        boolean spawnFilterEnabled,
        String updatedAt,
        String path
) {
}
