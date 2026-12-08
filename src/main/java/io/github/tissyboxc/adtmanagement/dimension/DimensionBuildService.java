package io.github.tissyboxc.adtmanagement.dimension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.tissyboxc.adtmanagement.template.BiomeMode;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.EnvironmentRule;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.TemplateValidator;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.CheckerboardColumnBiomeSource;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.data.worldgen.placement.MiscOverworldPlacements;
import net.minecraft.resources.ResourceLocation;

final class DimensionBuildService {
    private DimensionBuildService() {
    }

    static BuildResult create(MinecraftServer server, DynamicDimensionRecord record)
            throws DimensionBuildException {
        DimensionTemplate template = record.template();
        if (template == null) {
            throw new DimensionBuildException("template_missing", "Dimension template snapshot is missing");
        }
        ResourceKey<Level> levelKey = TemplateManagerSupport.levelKey(record.dimensionId());
        if (server.getLevel(levelKey) != null) {
            throw new DimensionBuildException("already_loaded", "Dimension is already loaded: " + record.dimensionId());
        }

        RegistryAccess access = server.registryAccess();
        Holder<DimensionType> dimensionType = access.registryOrThrow(Registries.DIMENSION_TYPE)
                .getHolder(TemplateValidator.dimensionTypeKey(template.dimensionType()))
                .orElseThrow(() -> new DimensionBuildException(
                        "dimension_type_missing",
                        "Unknown dimension type: " + template.dimensionType()
                ));

        List<Holder<Biome>> biomes = new ArrayList<>();
        for (String id : template.biomes()) {
            Holder<Biome> biome = access.registryOrThrow(Registries.BIOME)
                    .getHolder(TemplateValidator.biomeKey(id))
                    .orElseThrow(() -> new DimensionBuildException("biome_missing", "Unknown biome: " + id));
            biomes.add(biome);
        }
        if (biomes.isEmpty()) {
            throw new DimensionBuildException("biome_missing", "Template has no biomes");
        }

        var biomeSource = template.biomeMode() == BiomeMode.FIXED
                ? new FixedBiomeSource(biomes.getFirst())
                : new CheckerboardColumnBiomeSource(HolderSet.direct(biomes), 2);
        StructureFilter structureFilter = new StructureFilter(template.structures());

        var generator = switch (template.generatorType()) {
            case FLAT -> createFlatGenerator(access, biomes.getFirst(), structureFilter);
            case VOID -> new VoidChunkGenerator(
                    biomeSource, dimensionType.value().minY(), dimensionType.value().height());
            case NOISE -> createNoiseGenerator(access, template, biomeSource, structureFilter);
            case LAYERED -> new LayeredChunkGenerator(
                    biomeSource,
                    dimensionType.value().minY(),
                    dimensionType.value().height(),
                    template.layered()
            );
        };
        LevelStem stem = new LevelStem(dimensionType, generator);
        IsolatedLevelData levelData = new IsolatedLevelData(server.getWorldData());
        levelData.restoreRuntime(record.dayTime(), record.raining(), record.thundering());

        ServerLevel level;
        try {
            level = new ServerLevel(
                    server,
                    Util.backgroundExecutor(),
                    server.storageSource,
                    levelData,
                    levelKey,
                    stem,
                    new NoopProgressListener(),
                    false,
                    template.seed(),
                    List.of(),
                    true,
                    null
            );
        } catch (Throwable error) {
            throw new DimensionBuildException("level_creation_failed",
                    "Could not construct ServerLevel: " + error.getMessage(), error);
        }

        try {
            server.forgeGetWorldMap().put(levelKey, level);
            server.markWorldsDirty();
            server.getPlayerList().addWorldborderListener(level);
            applySpawnAndEnvironment(level, levelData, template);
        } catch (Throwable error) {
            server.forgeGetWorldMap().remove(levelKey);
            server.markWorldsDirty();
            try {
                level.close();
            } catch (Throwable ignored) {
            }
            throw new DimensionBuildException("level_registration_failed",
                    "Could not register ServerLevel: " + error.getMessage(), error);
        }
        return new BuildResult(level, levelData, stem);
    }

    private static net.minecraft.world.level.chunk.ChunkGenerator createNoiseGenerator(
            RegistryAccess access,
            DimensionTemplate template,
            net.minecraft.world.level.biome.BiomeSource biomeSource,
            StructureFilter filter
    ) throws DimensionBuildException {
        Holder<NoiseGeneratorSettings> settings = access.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolder(TemplateValidator.noiseSettingsKey(template.noiseSettings()))
                .orElseThrow(() -> new DimensionBuildException(
                        "noise_settings_missing",
                        "Unknown noise settings: " + template.noiseSettings()
                ));
        return new ControlledNoiseChunkGenerator(biomeSource, settings, filter);
    }

    private static net.minecraft.world.level.chunk.ChunkGenerator createFlatGenerator(
            RegistryAccess access,
            Holder<Biome> biome,
            StructureFilter filter
    ) {
        HolderGetter<StructureSet> structureSets = access.lookupOrThrow(Registries.STRUCTURE_SET);
        HolderGetter<PlacedFeature> placedFeatures = access.lookupOrThrow(Registries.PLACED_FEATURE);
        HolderGetter<Biome> biomeLookup = access.lookupOrThrow(Registries.BIOME);
        var defaultSettings = FlatLevelGeneratorSettings.getDefault(
                biomeLookup,
                structureSets,
                placedFeatures
        );
        var settings = defaultSettings.withBiomeAndLayers(
                defaultSettings.getLayersInfo(),
                Optional.empty(),
                biome
        );
        return new ControlledFlatLevelSource(settings, filter);
    }

    private static void applySpawnAndEnvironment(
            ServerLevel level,
            IsolatedLevelData data,
            DimensionTemplate template
    ) {
        var spawn = template.spawnPoint();
        if (spawn.enabled()) {
            level.setDefaultSpawnPos(new net.minecraft.core.BlockPos(spawn.x(), spawn.y(), spawn.z()), spawn.yaw());
        } else {
            // A layered dimension has a solid ceiling above the playable cavity.
            // The overworld spawn position inherited by IsolatedLevelData is at
            // y=64, which may be inside the ceiling or the floor. Start at the
            // generator's floor instead so beds/respawn logic uses a sane point.
            net.minecraft.core.BlockPos fallback = level.getSharedSpawnPos();
            if (level.getChunkSource().getGenerator() instanceof LayeredChunkGenerator layered) {
                fallback = new net.minecraft.core.BlockPos(
                        fallback.getX(), layered.getSpawnHeight(level), fallback.getZ());
            }
            level.setDefaultSpawnPos(fallback, level.getSharedSpawnAngle());
        }
        EnvironmentRule environment = template.environment();
        if (environment.lockTime()) {
            level.setDayTime(environment.fixedTime());
        }
        if (environment.lockWeather()) {
            level.setWeatherParameters(6000, 0, environment.raining(), environment.thundering());
        }
        data.setInitialized(true);
    }

    record BuildResult(ServerLevel level, IsolatedLevelData data, LevelStem stem) {
    }

    static final class DimensionBuildException extends Exception {
        private final String code;

        DimensionBuildException(String code, String message) {
            super(message);
            this.code = code;
        }

        DimensionBuildException(String code, String message, Throwable cause) {
            super(message, cause);
            this.code = code;
        }

        String code() {
            return code;
        }
    }

    private static final class TemplateManagerSupport {
        private TemplateManagerSupport() {
        }

        private static ResourceKey<Level> levelKey(String id) {
            return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id));
        }
    }
}
