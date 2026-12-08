package io.github.tissyboxc.adtmanagement.template;

import java.util.ArrayList;
import java.util.List;

import io.github.tissyboxc.adtmanagement.util.Ids;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.material.Fluid;

public final class TemplateValidator {
    private TemplateValidator() {
    }

    public static TemplateValidationReport validate(DimensionTemplate template, RegistryAccess access) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (template.schemaVersion() > DimensionTemplate.CURRENT_SCHEMA_VERSION) {
            errors.add("template schema " + template.schemaVersion()
                    + " is newer than supported " + DimensionTemplate.CURRENT_SCHEMA_VERSION);
        }
        Ids.validate(template.id()).ifPresent(errors::add);
        validateId(template.dimensionType(), "dimensionType", errors);
        if (template.generatorType() == GeneratorKind.NOISE) {
            validateId(template.noiseSettings(), "noiseSettings", errors);
        }
        template.biomes().forEach(value -> validateId(value, "biome", errors));

        if (template.biomes().isEmpty()) {
            errors.add("template must contain at least one biome");
        }
        if (template.biomeMode() == BiomeMode.FIXED && template.biomes().size() != 1) {
            errors.add("FIXED biome mode requires exactly one biome");
        }
        if (template.generatorType() == GeneratorKind.FLAT && template.biomeMode() != BiomeMode.FIXED) {
            errors.add("FLAT generator supports only FIXED biome mode");
        }
        if (template.generatorType() == GeneratorKind.FLAT && template.structures().mode() != RuleMode.ALL) {
            warnings.add("FLAT generator structure rules are applied after the flat preset");
        }
        if (template.generatorType() == GeneratorKind.VOID && hasStructureSelection(template.structures())) {
            if (template.structures().forcePlacement()) {
                warnings.add("VOID generator does not generate structures naturally; "
                        + "forcePlacement will place the selected structures directly");
            } else {
                warnings.add("VOID generator never creates structures; structure rules are ignored");
            }
        }
        if (template.generatorType() == GeneratorKind.LAYERED) {
            if (hasStructureSelection(template.structures())) {
                if (template.structures().forcePlacement()) {
                    warnings.add("LAYERED generator does not generate structures naturally; "
                            + "forcePlacement will place the selected structures directly");
                } else {
                    warnings.add("LAYERED generator never creates structures; structure rules are ignored");
                }
            }
            validateLayered(template, errors, warnings);
        }

        validateStructureRule(template.structures(), errors);
        validateSpawnRule(template.spawn(), errors, warnings);
        if (template.environment().lockTime() && template.environment().fixedTime() < 0) {
            errors.add("fixedTime must be >= 0");
        }
        if (template.spawnPoint().enabled()
                && (template.spawnPoint().y() < -2048 || template.spawnPoint().y() > 4096)) {
            errors.add("spawnPoint.y is outside the supported world range");
        }

        if (access == null) {
            warnings.add("reference validation skipped because no server registry is attached");
            return new TemplateValidationReport(errors, warnings);
        }

        validateRef(access.registryOrThrow(Registries.DIMENSION_TYPE), template.dimensionType(),
                "dimensionType", errors);
        validateRef(access.registryOrThrow(Registries.BIOME), template.biomes(), "biome", errors);
        if (template.generatorType() == GeneratorKind.NOISE) {
            validateRef(access.registryOrThrow(Registries.NOISE_SETTINGS), template.noiseSettings(),
                    "noiseSettings", errors);
        }
        validateRef(access.registryOrThrow(Registries.STRUCTURE), template.structures().structures(),
                "structure", errors);
        validateRef(access.registryOrThrow(Registries.STRUCTURE_SET),
                template.structures().structureSets(), "structureSet", errors);
        if (template.generatorType() == GeneratorKind.LAYERED) {
            validateLayeredRefs(template.layered(), access, errors);
        }
        validateRef(BuiltInRegistries.ENTITY_TYPE,
                template.spawn().entities(), "entityType", errors);
        template.spawn().categories().forEach(category -> {
            if (java.util.Arrays.stream(MobCategory.values()).noneMatch(value -> value.getName().equals(category))) {
                errors.add("unknown mob category: " + category);
            }
        });
        if (Ids.isValid(template.dimensionType())) {
            try {
                var dimensionTypeHolder = access.registryOrThrow(Registries.DIMENSION_TYPE)
                        .getHolder(dimensionTypeKey(template.dimensionType()));
                dimensionTypeHolder.ifPresent(dimensionType -> {
                    int minY = dimensionType.value().minY();
                    int maxY = minY + dimensionType.value().height() - 1;
                    if (template.spawnPoint().enabled()) {
                        int y = template.spawnPoint().y();
                        if (y < minY || y > maxY) {
                            errors.add("spawnPoint.y must be between " + minY + " and " + maxY
                                    + " for " + template.dimensionType());
                        }
                    }
                    if (template.generatorType() == GeneratorKind.LAYERED) {
                        validateLayeredBounds(template.layered(), minY, maxY, errors);
                    }
                });
                if (template.generatorType() == GeneratorKind.NOISE
                        && Ids.isValid(template.noiseSettings())) {
                    access.registryOrThrow(Registries.NOISE_SETTINGS)
                            .getHolder(noiseSettingsKey(template.noiseSettings()))
                            .ifPresent(noiseSettings -> {
                                if (dimensionTypeHolder.isEmpty()) {
                                    return;
                                }
                                DimensionType type = dimensionTypeHolder.get().value();
                                var noise = noiseSettings.value().noiseSettings();
                                if (type.minY() != noise.minY()
                                        || type.height() != noise.height()) {
                                    errors.add("noiseSettings " + template.noiseSettings()
                                            + " uses minY=" + noise.minY()
                                            + ", height=" + noise.height()
                                            + " but dimensionType " + template.dimensionType()
                                            + " uses minY=" + type.minY()
                                            + ", height=" + type.height()
                                            + "; NOISE dimensions require identical height ranges");
                                }
                            });
                }
            } catch (RuntimeException error) {
                errors.add("dimensionType cannot be parsed: " + template.dimensionType());
            }
        }

        return new TemplateValidationReport(errors, warnings);
    }

    private static void validateStructureRule(StructureRule rule, List<String> errors) {
        rule.structures().forEach(value -> validateId(value, "structure", errors));
        rule.structureSets().forEach(value -> validateId(value, "structureSet", errors));
    }

    private static boolean hasStructureSelection(StructureRule rule) {
        return rule.mode() != RuleMode.ALL
                || !rule.structures().isEmpty()
                || !rule.structureSets().isEmpty();
    }

    private static void validateSpawnRule(SpawnRule rule, List<String> errors, List<String> warnings) {
        rule.entities().forEach(value -> validateId(value, "entityType", errors));
        if (rule.enabled() && rule.mode() == RuleMode.ALL) {
            warnings.add("spawn rule is enabled but mode=ALL has no filtering effect");
        }
        if (rule.enabled() && rule.mode() == RuleMode.ALLOW
                && rule.entities().isEmpty() && rule.categories().isEmpty()) {
            warnings.add("ALLOW spawn rule with empty id/category lists blocks every mob");
        }
        if (rule.purgeIllegalOnLoad()) {
            warnings.add("purgeIllegalOnLoad removes existing non-allowlisted mobs when the rule is applied");
        }
    }

    /**
     * Registry-free layered checks. These run even when no server is attached,
     * so tests and template import can reject obviously broken layer geometry.
     */
    private static void validateLayered(
            DimensionTemplate template,
            List<String> errors,
            List<String> warnings
    ) {
        LayeredGeneration layers = template.layered();
        validateId(layers.floorBlock(), "layered.floorBlock", errors);
        validateId(layers.ceilingBlock(), "layered.ceilingBlock", errors);
        validateId(layers.borderBlock(), "layered.borderBlock", errors);
        validateId(layers.fluid(), "layered.fluid", errors);
        for (int index = 0; index < layers.fills().size(); index++) {
            LayeredGeneration.FillLayer fill = layers.fills().get(index);
            validateId(fill.block(), "layered.fills[" + index + "].block", errors);
            if (fill.fromY() < LayeredGeneration.MIN_WORLD_Y
                    || fill.toY() > LayeredGeneration.MAX_WORLD_Y) {
                errors.add("layered.fills[" + index + "] y range is outside the supported world range");
            }
        }
        if (layers.hasCustomFills()) {
            warnings.add("layered.fills is set; legacy floor/ceiling/liquid geometry is ignored");
            boolean overlaps = false;
            for (int first = 0; first < layers.fills().size() && !overlaps; first++) {
                LayeredGeneration.FillLayer left = layers.fills().get(first);
                for (int second = first + 1; second < layers.fills().size(); second++) {
                    LayeredGeneration.FillLayer right = layers.fills().get(second);
                    if (left.fromY() <= right.toY() && right.fromY() <= left.toY()) {
                        overlaps = true;
                        break;
                    }
                }
            }
            if (overlaps) {
                warnings.add("layered.fills contains overlapping ranges; later layers overwrite earlier ones");
            }
        } else {
            if (!layers.floorAutomatic() && !layers.ceilingAutomatic()
                    && layers.floorY() >= layers.ceilingY()) {
                errors.add("layered.floorY must be less than layered.ceilingY");
            }
            if (layers.liquidEnabled() && !layers.floorAutomatic() && !layers.ceilingAutomatic()
                    && (layers.liquidY() <= layers.floorY() || layers.liquidY() >= layers.ceilingY())) {
                errors.add("layered.liquidY must be between floorY and ceilingY (exclusive)");
            }
        }
        for (int index = 0; index < layers.ores().size(); index++) {
            LayeredGeneration.OreLayer ore = layers.ores().get(index);
            validateId(ore.block(), "layered.ores[" + index + "].block", errors);
            if (ore.veinsPerChunk() <= 0) {
                warnings.add("layered.ores[" + index + "] has zero veins per chunk and will not generate");
            }
            if (ore.minY() < -2048 || ore.maxY() > 4096) {
                errors.add("layered.ores[" + index + "] y range is outside the supported world range");
            }
        }
    }

    static void validateLayeredBounds(
            LayeredGeneration layers,
            int minY,
            int maxY,
            List<String> errors
    ) {
        if (layers.hasCustomFills()) {
            boolean coversInterior = false;
            for (LayeredGeneration.FillLayer fill : layers.fills()) {
                if (fill.fromY() <= maxY - 1 && fill.toY() >= minY + 1) {
                    coversInterior = true;
                    break;
                }
            }
            if (!coversInterior) {
                errors.add("layered.fills must cover at least part of " + (minY + 1) + ".." + (maxY - 1)
                        + " for this dimension type");
            }
            return;
        }
        int floor = layers.resolvedFloorY(minY, maxY - minY + 1);
        int ceiling = layers.resolvedCeilingY(minY, maxY - minY + 1);
        if (floor <= minY || floor >= maxY - 1) {
            errors.add("layered floor resolves outside " + (minY + 1) + ".." + (maxY - 2)
                    + " for this dimension type");
        }
        if (ceiling <= floor || ceiling > maxY - 1) {
            errors.add("layered ceiling resolves outside the air cavity for this dimension type");
        }
        if (layers.liquidEnabled()
                && (layers.liquidY() <= floor || layers.liquidY() >= ceiling)) {
            errors.add("layered liquid layer must stay inside the air cavity");
        }
    }

    private static void validateLayeredRefs(
            LayeredGeneration layers,
            RegistryAccess access,
            List<String> errors
    ) {
        Registry<Block> blocks = access.registryOrThrow(Registries.BLOCK);
        validateRef(blocks, layers.floorBlock(), "layered.floorBlock", errors);
        validateRef(blocks, layers.ceilingBlock(), "layered.ceilingBlock", errors);
        validateRef(blocks, layers.borderBlock(), "layered.borderBlock", errors);
        List<String> oreBlocks = layers.ores().stream()
                .map(LayeredGeneration.OreLayer::block)
                .toList();
        validateRef(blocks, oreBlocks, "layered.oreBlock", errors);
        List<String> fillBlocks = layers.fills().stream()
                .map(LayeredGeneration.FillLayer::block)
                .toList();
        validateRef(blocks, fillBlocks, "layered.fillBlock", errors);
        validateRef(access.registryOrThrow(Registries.FLUID), layers.fluid(),
                "layered.fluid", errors);
    }

    private static void validateId(String id, String type, List<String> errors) {
        Ids.validate(id).ifPresent(message -> errors.add(type + ": " + message));
    }

    private static <T> void validateRef(Registry<T> registry, String id, String type, List<String> errors) {
        validateRef(registry, List.of(id), type, errors);
    }

    private static <T> void validateRef(Registry<T> registry, List<String> ids, String type, List<String> errors) {
        for (String id : ids) {
            if (!Ids.isValid(id)) {
                continue;
            }
            ResourceKey<T> key = key(registry, id);
            if (registry.getHolder(key).isEmpty()) {
                errors.add("unknown " + type + ": " + id);
            }
        }
    }

    private static <T> ResourceKey<T> key(Registry<T> registry, String id) {
        return ResourceKey.create(registry.key(), ResourceLocation.parse(id));
    }

    public static ResourceKey<Structure> structureKey(String id) {
        return ResourceKey.create(Registries.STRUCTURE, ResourceLocation.parse(id));
    }

    public static ResourceKey<StructureSet> structureSetKey(String id) {
        return ResourceKey.create(Registries.STRUCTURE_SET, ResourceLocation.parse(id));
    }

    public static ResourceKey<Biome> biomeKey(String id) {
        return ResourceKey.create(Registries.BIOME, ResourceLocation.parse(id));
    }

    public static ResourceKey<DimensionType> dimensionTypeKey(String id) {
        return ResourceKey.create(Registries.DIMENSION_TYPE, ResourceLocation.parse(id));
    }

    public static ResourceKey<NoiseGeneratorSettings> noiseSettingsKey(String id) {
        return ResourceKey.create(Registries.NOISE_SETTINGS, ResourceLocation.parse(id));
    }

    public static ResourceKey<EntityType<?>> entityTypeKey(String id) {
        return ResourceKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse(id));
    }
}
