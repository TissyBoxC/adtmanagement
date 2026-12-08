package io.github.tissyboxc.adtmanagement.template;

import java.util.List;

public record DimensionTemplate(
        int schemaVersion,
        String id,
        String displayName,
        String description,
        String createdBy,
        String createdAt,
        String updatedAt,
        String dimensionType,
        long seed,
        GeneratorKind generatorType,
        String noiseSettings,
        BiomeMode biomeMode,
        List<String> biomes,
        StructureRule structures,
        SpawnRule spawn,
        EnvironmentRule environment,
        SpawnPoint spawnPoint,
        LayeredGeneration layered
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public DimensionTemplate {
        schemaVersion = schemaVersion <= 0 ? CURRENT_SCHEMA_VERSION : schemaVersion;
        id = id == null ? "" : id;
        displayName = displayName == null || displayName.isBlank() ? id : displayName;
        description = description == null ? "" : description;
        createdBy = createdBy == null ? "" : createdBy;
        createdAt = createdAt == null ? "" : createdAt;
        updatedAt = updatedAt == null ? "" : updatedAt;
        dimensionType = dimensionType == null || dimensionType.isBlank()
                ? "minecraft:overworld"
                : dimensionType;
        generatorType = generatorType == null ? GeneratorKind.NOISE : generatorType;
        noiseSettings = noiseSettings == null || noiseSettings.isBlank()
                ? "minecraft:overworld"
                : noiseSettings;
        biomeMode = biomeMode == null ? BiomeMode.FIXED : biomeMode;
        biomes = biomes == null ? List.of() : List.copyOf(biomes);
        structures = structures == null ? StructureRule.all() : structures;
        spawn = spawn == null ? SpawnRule.unrestricted() : spawn;
        environment = environment == null ? EnvironmentRule.natural() : environment;
        spawnPoint = spawnPoint == null ? SpawnPoint.automatic() : spawnPoint;
        layered = layered == null ? LayeredGeneration.defaults() : layered;
    }

    /**
     * Backwards-compatible constructor for templates written before the
     * layered generator existed. Gson and callers that only know the original
     * 17 components keep working; the layered settings receive safe defaults.
     */
    public DimensionTemplate(
            int schemaVersion,
            String id,
            String displayName,
            String description,
            String createdBy,
            String createdAt,
            String updatedAt,
            String dimensionType,
            long seed,
            GeneratorKind generatorType,
            String noiseSettings,
            BiomeMode biomeMode,
            List<String> biomes,
            StructureRule structures,
            SpawnRule spawn,
            EnvironmentRule environment,
            SpawnPoint spawnPoint
    ) {
        this(schemaVersion, id, displayName, description, createdBy, createdAt, updatedAt,
                dimensionType, seed, generatorType, noiseSettings, biomeMode, biomes,
                structures, spawn, environment, spawnPoint, LayeredGeneration.defaults());
    }

    public static DimensionTemplate blank(
            String id,
            String dimensionType,
            String biome,
            String noiseSettings,
            long seed
    ) {
        return new DimensionTemplate(
                CURRENT_SCHEMA_VERSION,
                id,
                id,
                "",
                "",
                "",
                "",
                dimensionType,
                seed,
                GeneratorKind.NOISE,
                noiseSettings,
                BiomeMode.FIXED,
                List.of(biome),
                StructureRule.all(),
                SpawnRule.unrestricted(),
                EnvironmentRule.natural(),
                SpawnPoint.automatic(),
                LayeredGeneration.defaults()
        );
    }

    /**
     * Creates a template preconfigured for the built-in layered generator.
     * Callers can still override every layer through {@link #withLayered}.
     */
    public static DimensionTemplate blankLayered(
            String id,
            String dimensionType,
            String biome,
            LayeredGeneration layered,
            long seed
    ) {
        return new DimensionTemplate(
                CURRENT_SCHEMA_VERSION,
                id,
                id,
                "",
                "",
                "",
                "",
                dimensionType,
                seed,
                GeneratorKind.LAYERED,
                "minecraft:overworld",
                BiomeMode.FIXED,
                List.of(biome == null || biome.isBlank() ? "minecraft:plains" : biome),
                StructureRule.all(),
                SpawnRule.unrestricted(),
                EnvironmentRule.natural(),
                SpawnPoint.automatic(),
                layered
        );
    }

    public DimensionTemplate withTimestamps(String createdBy, String createdAt, String updatedAt) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                generatorType,
                noiseSettings,
                biomeMode,
                biomes,
                structures,
                spawn,
                environment,
                spawnPoint,
                layered
        );
    }

    public DimensionTemplate withId(String newId) {
        return new DimensionTemplate(
                schemaVersion,
                newId,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                generatorType,
                noiseSettings,
                biomeMode,
                biomes,
                structures,
                spawn,
                environment,
                spawnPoint,
                layered
        );
    }

    public DimensionTemplate withGenerator(GeneratorKind kind, String newNoiseSettings) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                kind == null ? GeneratorKind.NOISE : kind,
                newNoiseSettings == null || newNoiseSettings.isBlank()
                        ? "minecraft:overworld"
                        : newNoiseSettings,
                biomeMode,
                biomes,
                structures,
                spawn,
                environment,
                spawnPoint,
                layered
        );
    }

    public DimensionTemplate withWorld(String newDimensionType, long newSeed, BiomeMode newBiomeMode) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                newDimensionType == null || newDimensionType.isBlank()
                        ? "minecraft:overworld"
                        : newDimensionType,
                newSeed,
                generatorType,
                noiseSettings,
                newBiomeMode == null ? BiomeMode.FIXED : newBiomeMode,
                biomes,
                structures,
                spawn,
                environment,
                spawnPoint,
                layered
        );
    }

    public DimensionTemplate withSpawn(SpawnRule newSpawn) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                generatorType,
                noiseSettings,
                biomeMode,
                biomes,
                structures,
                newSpawn,
                environment,
                spawnPoint,
                layered
        );
    }

    public DimensionTemplate withStructures(StructureRule newStructures) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                generatorType,
                noiseSettings,
                biomeMode,
                biomes,
                newStructures,
                spawn,
                environment,
                spawnPoint,
                layered
        );
    }

    public DimensionTemplate withEnvironment(EnvironmentRule newEnvironment) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                generatorType,
                noiseSettings,
                biomeMode,
                biomes,
                structures,
                spawn,
                newEnvironment,
                spawnPoint,
                layered
        );
    }

    public DimensionTemplate withSpawnPoint(SpawnPoint newSpawnPoint) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                generatorType,
                noiseSettings,
                biomeMode,
                biomes,
                structures,
                spawn,
                environment,
                newSpawnPoint,
                layered
        );
    }

    public DimensionTemplate withLayered(LayeredGeneration newLayered) {
        return new DimensionTemplate(
                schemaVersion,
                id,
                displayName,
                description,
                createdBy,
                createdAt,
                updatedAt,
                dimensionType,
                seed,
                generatorType,
                noiseSettings,
                biomeMode,
                biomes,
                structures,
                spawn,
                environment,
                spawnPoint,
                newLayered
        );
    }
}
