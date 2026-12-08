package io.github.tissyboxc.adtmanagement.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

final class TemplateValidatorTest {
    @Test
    void acceptsAValidTemplateWithoutAnAttachedRegistry() {
        TemplateValidationReport report = TemplateValidator.validate(valid(), null);

        assertTrue(report.isValid());
        assertTrue(report.warnings().stream().anyMatch(value -> value.contains("no server registry")));
    }

    @Test
    void requiresExactlyOneBiomeInFixedMode() {
        DimensionTemplate template = copy(
                valid(),
                BiomeMode.FIXED,
                List.of("minecraft:plains", "minecraft:desert")
        );

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("exactly one biome")));
    }

    @Test
    void flatGeneratorRequiresFixedBiomes() {
        DimensionTemplate base = valid();
        DimensionTemplate template = new DimensionTemplate(
                base.schemaVersion(),
                base.id(),
                base.displayName(),
                base.description(),
                base.createdBy(),
                base.createdAt(),
                base.updatedAt(),
                base.dimensionType(),
                base.seed(),
                GeneratorKind.FLAT,
                base.noiseSettings(),
                BiomeMode.CHECKERBOARD,
                base.biomes(),
                base.structures(),
                base.spawn(),
                base.environment(),
                base.spawnPoint()
        );

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("FLAT generator")));
    }

    @Test
    void rejectsMalformedResourceIdsAndEmptyBiomes() {
        DimensionTemplate base = valid();
        DimensionTemplate template = new DimensionTemplate(
                base.schemaVersion(),
                "Bad ID",
                base.displayName(),
                base.description(),
                base.createdBy(),
                base.createdAt(),
                base.updatedAt(),
                "Not a resource id",
                base.seed(),
                base.generatorType(),
                "also invalid",
                BiomeMode.CHECKERBOARD,
                List.of(),
                base.structures(),
                base.spawn(),
                base.environment(),
                base.spawnPoint()
        );

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("id must be namespace:path")));
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("dimensionType")));
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("noiseSettings")));
        assertTrue(report.errors().stream().anyMatch(value -> value.contains("at least one biome")));
    }

    @Test
    void warnsAboutAllowListWithoutEntries() {
        DimensionTemplate base = valid();
        SpawnRule emptyAllow = new SpawnRule(
                true,
                RuleMode.ALLOW,
                List.of(),
                List.of(),
                0,
                0,
                false,
                false,
                false,
                false,
                false
        );
        DimensionTemplate template = base.withSpawn(emptyAllow);

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertTrue(report.isValid());
        assertTrue(report.warnings().stream().anyMatch(value -> value.contains("blocks every mob")));
    }

    @Test
    void rejectsSpawnPointBelowSupportedWorldRange() {
        DimensionTemplate base = valid();
        DimensionTemplate template = base.withSpawnPoint(new SpawnPoint(true, 0, -2049, 0, 0.0F));

        TemplateValidationReport report = TemplateValidator.validate(template, null);

        assertFalse(report.isValid());
        assertEquals(1, report.errors().size());
        assertTrue(report.errors().getFirst().contains("spawnPoint.y"));
    }

    private static DimensionTemplate valid() {
        return new DimensionTemplate(
                DimensionTemplate.CURRENT_SCHEMA_VERSION,
                "test:valid",
                "Valid",
                "",
                "tester",
                "",
                "",
                "minecraft:overworld",
                42L,
                GeneratorKind.NOISE,
                "minecraft:overworld",
                BiomeMode.CHECKERBOARD,
                List.of("minecraft:plains", "minecraft:desert"),
                StructureRule.all(),
                SpawnRule.unrestricted(),
                EnvironmentRule.natural(),
                SpawnPoint.automatic()
        );
    }

    private static DimensionTemplate copy(
            DimensionTemplate base,
            BiomeMode mode,
            List<String> biomes
    ) {
        return new DimensionTemplate(
                base.schemaVersion(),
                base.id(),
                base.displayName(),
                base.description(),
                base.createdBy(),
                base.createdAt(),
                base.updatedAt(),
                base.dimensionType(),
                base.seed(),
                base.generatorType(),
                base.noiseSettings(),
                mode,
                biomes,
                base.structures(),
                base.spawn(),
                base.environment(),
                base.spawnPoint()
        );
    }
}
