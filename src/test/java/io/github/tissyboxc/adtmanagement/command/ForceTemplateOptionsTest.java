package io.github.tissyboxc.adtmanagement.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.StructureRule;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Covers the command-side positive-content options added on top of the
 * existing layered generator flags.
 */
final class ForceTemplateOptionsTest {
    @Test
    void forceSpawnBuildsAWhitelistFromRepeatedEntityOptions() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--generator void --force-spawn"
                        + " --spawn minecraft:zombie --spawn minecraft:skeleton");

        SpawnRule rule = parsed.spawnRule();
        assertNotNull(rule);
        assertTrue(rule.enabled());
        assertEquals(RuleMode.ALLOW, rule.mode());
        assertEquals(List.of("minecraft:zombie", "minecraft:skeleton"), rule.entities());
        assertTrue(rule.forceSpawn());
    }

    @Test
    void forceStructuresBuildsAWhitelistFromRepeatedStructureOptions() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--force-structures --structure minecraft:village_plains");

        StructureRule rule = parsed.structureRule();
        assertNotNull(rule);
        assertEquals(RuleMode.ALLOW, rule.mode());
        assertEquals(List.of("minecraft:village_plains"), rule.structures());
        assertTrue(rule.forcePlacement());
    }

    @Test
    void noForceFlagsOverrideEarlierValues() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--force-spawn --no-force-spawn --force-structures --no-force-structures");

        assertEquals(false, parsed.forceSpawn);
        assertEquals(false, parsed.forceStructures);
        assertFalse(parsed.spawnRule().forceSpawn());
        assertFalse(parsed.structureRule().forcePlacement());
    }

    @Test
    void forceFlagsWithoutListsStillProduceExplicitRules() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--force-spawn --force-structures");

        assertEquals(RuleMode.ALL, parsed.spawnRule().mode());
        assertEquals(RuleMode.ALL, parsed.structureRule().mode());
        assertTrue(parsed.spawnRule().forceSpawn());
        assertTrue(parsed.structureRule().forcePlacement());
    }

    @Test
    void absentFlagsLeaveRulesNullSoTemplateDefaultsRemainUntouched() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--generator layered --layer-fill minecraft:stone 1 32");

        assertNull(parsed.spawnRule());
        assertNull(parsed.structureRule());
        assertEquals(GeneratorKind.LAYERED, parsed.generator);
        assertEquals(List.of("minecraft:stone@1..32"),
                parsed.layered().fillDescriptions());
    }

    @Test
    void invalidOrMissingContentIdsFail() {
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--force-spawn --spawn zombie"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--force-structures --structure village"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--force-spawn --spawn"));
        assertThrows(CommandSyntaxException.class, () ->
                TemplateCreateOptions.parse("--force-structures --structure"));
    }

    @Test
    void forceOptionsCoexistWithLayeredFillOptions() throws CommandSyntaxException {
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(
                "--generator layered --dimension-type adtmanagement:custom_hell"
                        + " --layer-fill minecraft:stone 1 32"
                        + " --force-spawn --spawn minecraft:zombie"
                        + " --force-structures --structure minecraft:village_plains");

        assertEquals(GeneratorKind.LAYERED, parsed.generator);
        assertEquals(List.of("minecraft:stone@1..32"), parsed.layered().fillDescriptions());
        assertTrue(parsed.spawnRule().forceSpawn());
        assertTrue(parsed.structureRule().forcePlacement());
    }
}
