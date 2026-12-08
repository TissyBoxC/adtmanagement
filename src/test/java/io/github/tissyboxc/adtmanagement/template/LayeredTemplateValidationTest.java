package io.github.tissyboxc.adtmanagement.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

final class LayeredTemplateValidationTest {
    @Test
    void legacyConstructorStillDefaultsLayeredSettings() {
        DimensionTemplate template = new DimensionTemplate(
                DimensionTemplate.CURRENT_SCHEMA_VERSION,
                "test:legacy",
                "Legacy",
                "",
                "tester",
                "",
                "",
                "minecraft:overworld",
                1L,
                GeneratorKind.NOISE,
                "minecraft:overworld",
                BiomeMode.FIXED,
                List.of("minecraft:plains"),
                StructureRule.all(),
                SpawnRule.unrestricted(),
                EnvironmentRule.natural(),
                SpawnPoint.automatic()
        );

        assertEquals(LayeredGeneration.defaults(), template.layered());
        assertEquals(GeneratorKind.NOISE, template.generatorType());
    }

    @Test
    void blankLayeredUsesLayeredGeneratorAndTheChosenDimensions() {
        DimensionTemplate template = DimensionTemplate.blankLayered(
                "test:layered",
                "adtmanagement:custom_hell",
                "minecraft:nether_wastes",
                LayeredGeneration.defaults()
                        .withBlocks("minecraft:blackstone", "minecraft:basalt",
                                "minecraft:bedrock", "minecraft:water")
                        .withLayers(8, 240, 40),
                99L
        );

        assertEquals(GeneratorKind.LAYERED, template.generatorType());
        assertEquals("adtmanagement:custom_hell", template.dimensionType());
        assertEquals("minecraft:blackstone", template.layered().floorBlock());
        assertEquals(99L, template.seed());
        assertTrue(TemplateValidator.validate(template, null).isValid());
    }

    @Test
    void rejectsInvertedLayerCoordinates() {
        DimensionTemplate template = DimensionTemplate.blankLayered(
                "test:inverted",
                "adtmanagement:custom_hell",
                "minecraft:plains",
                LayeredGeneration.defaults().withLayers(40, 20, 30),
                0L
        );

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("floorY")));
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("liquidY")));
    }

    @Test
    void rejectsMalformedBlockFluidAndOreIdsWithoutARegistry() {
        DimensionTemplate template = DimensionTemplate.blankLayered(
                "test:badids",
                "adtmanagement:custom_hell",
                "minecraft:plains",
                LayeredGeneration.defaults()
                        .withBlocks("Not a block", "also invalid", "bad id", "bad fluid")
                        .withOres(List.of(new LayeredGeneration.OreLayer(
                                "not an ore", 2, 4, 1, 20))),
                0L
        );

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("layered.floorBlock")));
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("layered.fluid")));
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("layered.ores[0].block")));
    }

    @Test
    void layeredDoesNotRequireNoiseSettingsAndStillValidatesBiomes() {
        DimensionTemplate template = DimensionTemplate.blankLayered(
                "test:nonnoise",
                "adtmanagement:custom_hell",
                "minecraft:plains",
                LayeredGeneration.defaults(),
                0L
        ).withGenerator(GeneratorKind.LAYERED, "not a noise setting");

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertTrue(report.isValid());
        assertTrue(report.warnings().stream().anyMatch(value -> value.contains("no server registry")));
    }

    @Test
    void noisGeneratorStillRequiresAValidNoiseSettingsId() {
        DimensionTemplate template = DimensionTemplate.blank(
                "test:noise",
                "minecraft:overworld",
                "minecraft:plains",
                "not valid",
                0L
        ).withGenerator(GeneratorKind.NOISE, "not valid");

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("noiseSettings")));
    }

    @Test
    void legacyJsonWithoutALayeredMemberLoadsWithDefaults() {
        String json = """
                {
                  "schemaVersion": 1,
                  "id": "test:legacyjson",
                  "displayName": "Legacy JSON",
                  "description": "",
                  "createdBy": "tester",
                  "createdAt": "",
                  "updatedAt": "",
                  "dimensionType": "minecraft:overworld",
                  "seed": 5,
                  "generatorType": "NOISE",
                  "noiseSettings": "minecraft:overworld",
                  "biomeMode": "FIXED",
                  "biomes": ["minecraft:plains"],
                  "structures": {"mode": "ALL", "structures": [], "structureSets": []},
                  "spawn": {
                    "enabled": false, "mode": "ALL", "entities": [], "categories": [],
                    "maxPerChunk": 0, "maxTotal": 0, "blockNatural": false,
                    "blockSpawnEggs": false, "blockSpawners": false,
                    "blockCommands": false, "purgeIllegalOnLoad": false
                  },
                  "environment": {
                    "lockTime": false, "fixedTime": 6000, "lockWeather": false,
                    "raining": false, "thundering": false
                  },
                  "spawnPoint": {"enabled": false, "x": 0, "y": 100, "z": 0, "yaw": 0.0}
                }
                """;

        DimensionTemplate template = new Gson().fromJson(json, DimensionTemplate.class);

        assertEquals("test:legacyjson", template.id());
        assertEquals(LayeredGeneration.defaults(), template.layered());
    }

    @Test
    void layeredJsonRoundTripsThroughGson() {
        DimensionTemplate template = DimensionTemplate.blankLayered(
                "test:roundtrip",
                "adtmanagement:custom_hell",
                "minecraft:plains",
                LayeredGeneration.defaults()
                        .withBlocks("minecraft:tuff", "minecraft:basalt",
                                "minecraft:bedrock", "minecraft:water")
                        .withLayers(12, 200, 60)
                        .withOres(List.of(new LayeredGeneration.OreLayer(
                                "minecraft:diamond_ore", 3, 5, 20, 80))),
                123L
        );

        Gson gson = new Gson();
        DimensionTemplate parsed = gson.fromJson(gson.toJson(template), DimensionTemplate.class);

        assertEquals(template.layered(), parsed.layered());
        assertEquals(GeneratorKind.LAYERED, parsed.generatorType());
        assertEquals("minecraft:water", parsed.layered().fluid());
    }

    @Test
    void oldLayeredJsonWithoutFillsStillLoadsWithLegacyLayout() {
        LayeredGeneration legacy = new LayeredGeneration(
                "minecraft:tuff", "minecraft:basalt", "minecraft:bedrock",
                "minecraft:lava", 12, 200, 40, List.of()
        );
        JsonObject json = new Gson().toJsonTree(legacy).getAsJsonObject();
        json.remove("fills");

        LayeredGeneration parsed = new Gson().fromJson(json, LayeredGeneration.class);

        assertEquals(legacy, parsed);
        assertFalse(parsed.hasCustomFills());
        assertEquals(List.of(), parsed.fills());
    }

    @Test
    void nonEmptyFillsSkipLegacyGeometryErrorsAndWarnAboutOverlap() {
        DimensionTemplate template = DimensionTemplate.blankLayered(
                "test:fillsoverlap",
                "adtmanagement:custom_hell",
                "minecraft:plains",
                LayeredGeneration.defaults()
                        .withLayers(40, 20, 30)
                        .withFills(List.of(
                                new LayeredGeneration.FillLayer("minecraft:stone", 1, 20),
                                new LayeredGeneration.FillLayer("minecraft:gold_block", 10, 30))),
                0L
        );

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertTrue(report.isValid());
        assertTrue(report.warnings().stream()
                .anyMatch(value -> value.contains("legacy floor/ceiling/liquid geometry is ignored")));
        assertTrue(report.warnings().stream()
                .anyMatch(value -> value.contains("overlapping ranges")));
    }

    @Test
    void rejectsMalformedFillBlockIds() {
        DimensionTemplate template = DimensionTemplate.blankLayered(
                "test:badfill",
                "adtmanagement:custom_hell",
                "minecraft:plains",
                LayeredGeneration.defaults().withFills(List.of(
                        new LayeredGeneration.FillLayer("not a block", 1, 5)
                )),
                0L
        );

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertTrue(report.errors().stream()
                .anyMatch(value -> value.contains("layered.fills[0].block")));
    }

    @Test
    void rejectsFillsThatDoNotIntersectTheDimensionInterior() {
        LayeredGeneration layers = LayeredGeneration.defaults().withFills(List.of(
                new LayeredGeneration.FillLayer("minecraft:stone", 5000, 6000)
        ));
        List<String> errors = new ArrayList<>();

        TemplateValidator.validateLayeredBounds(layers, 0, 255, errors);

        assertFalse(errors.isEmpty());
        assertTrue(errors.getFirst().contains("layered.fills must cover at least part of 1..254"));
    }

    @Test
    void structureSelectionOnVoidAndLayeredGeneratorsIsWarned() {
        StructureRule selected = new StructureRule(
                RuleMode.ALLOW, List.of("minecraft:village_plains"), List.of());

        TemplateValidationReport layered = TemplateValidator.validate(
                templateWith(GeneratorKind.LAYERED, selected), null);
        assertTrue(layered.isValid());
        assertTrue(layered.warnings().stream()
                .anyMatch(value -> value.contains("LAYERED generator never creates structures")));

        TemplateValidationReport empty = TemplateValidator.validate(
                templateWith(GeneratorKind.VOID, selected), null);
        assertTrue(empty.isValid());
        assertTrue(empty.warnings().stream()
                .anyMatch(value -> value.contains("VOID generator never creates structures")));
    }

    @Test
    void forcedPlacementReplacesTheIgnoredStructuresWarning() {
        StructureRule forced = new StructureRule(
                RuleMode.ALLOW,
                List.of("minecraft:village_plains"),
                List.of(),
                true
        );

        TemplateValidationReport report = TemplateValidator.validate(
                templateWith(GeneratorKind.LAYERED, forced), null);

        assertTrue(report.isValid());
        assertTrue(report.warnings().stream()
                .anyMatch(value -> value.contains("forcePlacement will place")));
        assertFalse(report.warnings().stream()
                .anyMatch(value -> value.contains("structure rules are ignored")));
    }

    private static DimensionTemplate templateWith(GeneratorKind kind, StructureRule structures) {
        return new DimensionTemplate(
                DimensionTemplate.CURRENT_SCHEMA_VERSION,
                "test:" + kind.name().toLowerCase(java.util.Locale.ROOT),
                "Test",
                "",
                "tester",
                "",
                "",
                "minecraft:overworld",
                1L,
                kind,
                "minecraft:overworld",
                BiomeMode.FIXED,
                List.of("minecraft:plains"),
                structures,
                SpawnRule.unrestricted(),
                EnvironmentRule.natural(),
                SpawnPoint.automatic(),
                LayeredGeneration.defaults()
        );
    }
}
