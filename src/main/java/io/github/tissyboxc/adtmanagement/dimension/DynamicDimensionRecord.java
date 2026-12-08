package io.github.tissyboxc.adtmanagement.dimension;

import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;

public record DynamicDimensionRecord(
        int schemaVersion,
        String dimensionId,
        String templateId,
        String createdBy,
        String createdAt,
        DimensionTemplate template,
        String generatorHash,
        long dayTime,
        boolean raining,
        boolean thundering
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public DynamicDimensionRecord {
        schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA_VERSION : schemaVersion;
        dimensionId = dimensionId == null ? "" : dimensionId;
        templateId = templateId == null ? "" : templateId;
        createdBy = createdBy == null ? "" : createdBy;
        createdAt = createdAt == null ? "" : createdAt;
        generatorHash = generatorHash == null ? "" : generatorHash;
    }

    public DynamicDimensionRecord withRuntime(long newDayTime, boolean newRaining, boolean newThundering) {
        return new DynamicDimensionRecord(
                schemaVersion,
                dimensionId,
                templateId,
                createdBy,
                createdAt,
                template,
                generatorHash,
                newDayTime,
                newRaining,
                newThundering
        );
    }

    public DynamicDimensionRecord withTemplate(DimensionTemplate newTemplate) {
        return new DynamicDimensionRecord(
                schemaVersion,
                dimensionId,
                templateId,
                createdBy,
                createdAt,
                newTemplate,
                generatorHash,
                dayTime,
                raining,
                thundering
        );
    }
}
