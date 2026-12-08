package io.github.tissyboxc.adtmanagement.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.tissyboxc.adtmanagement.core.AdtResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

final class TemplateManagerTest {
    @TempDir
    Path temporary;

    private TemplateManager manager() {
        return new TemplateManager(temporary.resolve("templates"), LoggerFactory.getLogger("template-test"));
    }

    @Test
    void savesListsReadsAndDeletesTemplates() {
        TemplateManager manager = manager();
        DimensionTemplate template = sample("test:first");

        AdtResult<DimensionTemplate> saved = manager.save(template, false);
        assertTrue(saved.isSuccess());
        assertEquals("test:first", saved.value().id());
        assertFalse(saved.value().createdAt().isBlank());
        assertFalse(saved.value().updatedAt().isBlank());

        List<TemplateSummary> listed = manager.list();
        assertEquals(1, listed.size());
        assertEquals("test:first", listed.getFirst().id());
        assertTrue(listed.getFirst().path().endsWith("test" + java.io.File.separator + "first.json"));
        assertEquals(template.biomes().size(), listed.getFirst().biomeCount());

        DimensionTemplate loaded = manager.get("test:first").orElseThrow();
        assertEquals(template.displayName(), loaded.displayName());
        assertEquals(template.dimensionType(), loaded.dimensionType());
        assertEquals(template.biomes(), loaded.biomes());
        assertEquals(template.structures(), loaded.structures());
        assertEquals(template.spawn(), loaded.spawn());
        assertEquals(template.environment(), loaded.environment());
        assertEquals(template.spawnPoint(), loaded.spawnPoint());

        AdtResult<String> deleted = manager.delete("test:first");
        assertTrue(deleted.isSuccess());
        assertTrue(manager.get("test:first").isEmpty());
        assertFalse(Files.exists(temporary.resolve("templates/test/first.json")));
    }

    @Test
    void importsJsonAndCanReplaceTheTemplateId() {
        TemplateManager manager = manager();
        String json = manager.toJson(sample("test:origin"));

        AdtResult<DimensionTemplate> imported = manager.importJson("test:imported", json);
        assertTrue(imported.isSuccess());
        assertEquals("test:imported", imported.value().id());
        assertTrue(manager.get("test:origin").isEmpty());
        assertEquals("test:imported", manager.list().getFirst().id());
    }

    @Test
    void rejectsUnsafeIdsBeforeTouchingTheFilesystem() {
        TemplateManager manager = manager();

        AdtResult<DimensionTemplate> traversal = manager.save(sample("test:../escape"), false);
        assertTrue(traversal.isFailure());
        assertEquals("invalid_id", traversal.errorCode());

        AdtResult<DimensionTemplate> uppercase = manager.save(sample("Test:path"), false);
        assertTrue(uppercase.isFailure());
        assertEquals("invalid_id", uppercase.errorCode());
        assertFalse(Files.exists(temporary.resolve("escape.json")));
    }

    @Test
    void validationModeRejectsStructurallyInvalidTemplates() {
        TemplateManager manager = manager();
        DimensionTemplate invalid = DimensionTemplate.blank(
                "test:invalid",
                "minecraft:overworld",
                "minecraft:plains",
                "minecraft:overworld",
                1L
        ).withSpawn(new SpawnRule(
                true,
                RuleMode.ALLOW,
                List.of("not a valid id"),
                List.of(),
                0,
                0,
                false,
                false,
                false,
                false,
                false
        ));
        invalid = new DimensionTemplate(
                invalid.schemaVersion(),
                invalid.id(),
                invalid.displayName(),
                invalid.description(),
                invalid.createdBy(),
                invalid.createdAt(),
                invalid.updatedAt(),
                invalid.dimensionType(),
                invalid.seed(),
                invalid.generatorType(),
                invalid.noiseSettings(),
                invalid.biomeMode(),
                List.of(),
                invalid.structures(),
                invalid.spawn(),
                invalid.environment(),
                invalid.spawnPoint()
        );

        AdtResult<DimensionTemplate> result = manager.save(invalid, true);
        assertTrue(result.isFailure());
        assertEquals("invalid_template", result.errorCode());
        assertTrue(result.errorMessage().contains("at least one biome")
                || result.errorMessage().contains("entityType"));
    }

    @Test
    void deleteReportsMissingTemplates() {
        AdtResult<String> result = manager().delete("test:missing");
        assertTrue(result.isFailure());
        assertEquals("not_found", result.errorCode());
    }

    @Test
    void blankTemplateUsesSafeDefaults() {
        DimensionTemplate template = manager().blank("test:blank", "");

        assertEquals("minecraft:overworld", template.dimensionType());
        assertEquals("minecraft:overworld", template.noiseSettings());
        assertEquals(List.of("minecraft:plains"), template.biomes());
        assertEquals(BiomeMode.FIXED, template.biomeMode());
        assertEquals(GeneratorKind.NOISE, template.generatorType());
        assertEquals(RuleMode.ALL, template.structures().mode());
        assertEquals(RuleMode.ALL, template.spawn().mode());
        assertFalse(template.spawn().enabled());
        assertFalse(template.spawnPoint().enabled());
    }

    /**
     * A dimension copies {@code template.spawn()} when it is built, so editing the
     * template rule is the only way to have a cap in force for the very first chunk
     * the new dimension generates. This guards the persistence half of
     * {@code /adt rule template set}.
     */
    @Test
    void templateSpawnRulePersistsBeforeAnyDimensionExists() {
        TemplateManager manager = manager();
        DimensionTemplate blank = manager.blank("test:capped", "minecraft:plains");
        assertFalse(blank.spawn().enabled());
        assertEquals(0, blank.spawn().maxPerChunk());

        SpawnRule capped = new SpawnRule(
                true,
                RuleMode.ALL,
                List.of(),
                List.of(),
                1,
                0,
                false,
                false,
                false,
                false,
                false
        );
        assertTrue(manager.save(blank.withSpawn(capped), true).isSuccess());

        SpawnRule reloaded = manager.get("test:capped").orElseThrow().spawn();
        assertTrue(reloaded.enabled());
        assertEquals(RuleMode.ALL, reloaded.mode());
        assertEquals(1, reloaded.maxPerChunk());
        assertEquals(0, reloaded.maxTotal());
    }

    private static DimensionTemplate sample(String id) {
        return new DimensionTemplate(
                DimensionTemplate.CURRENT_SCHEMA_VERSION,
                id,
                "Sample Dimension",
                "Integration sample",
                "tester",
                "",
                "",
                "minecraft:overworld",
                8675309L,
                GeneratorKind.NOISE,
                "minecraft:overworld",
                BiomeMode.CHECKERBOARD,
                List.of("minecraft:plains", "minecraft:desert"),
                new StructureRule(
                        RuleMode.ALLOW,
                        List.of("minecraft:village_plains"),
                        List.of("minecraft:villages")
                ),
                new SpawnRule(
                        true,
                        RuleMode.ALLOW,
                        List.of("minecraft:zombie", "minecraft:cow"),
                        List.of("monster"),
                        4,
                        64,
                        true,
                        true,
                        true,
                        false,
                        false
                ),
                new EnvironmentRule(true, 13000L, true, true, false),
                new SpawnPoint(true, 32, 96, -48, 90.0F)
        );
    }
}
