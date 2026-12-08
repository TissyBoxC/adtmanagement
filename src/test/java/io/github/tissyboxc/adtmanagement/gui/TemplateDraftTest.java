package io.github.tissyboxc.adtmanagement.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import org.junit.jupiter.api.Test;

final class TemplateDraftTest {
    private static final Gson GSON = new Gson();

    @Test
    void modeAliasesMapToTheStableWireEnum() {
        assertEquals("ALLOW", TemplateDraft.normalizeMode("whitelist"));
        assertEquals("ALLOW", TemplateDraft.normalizeMode("allowlist"));
        assertEquals("DENY", TemplateDraft.normalizeMode("blacklist"));
        assertEquals("DENY", TemplateDraft.normalizeMode("denylist"));
        assertEquals("ALL", TemplateDraft.normalizeMode("unrestricted"));
        assertEquals("ALL", TemplateDraft.normalizeMode(""));
    }

    @Test
    void modeTranslationKeysStayInSyncWithTheLangFiles() {
        assertEquals("gui.adtmanagement.mode.allow", TemplateDraft.modeTranslationKey("ALLOW"));
        assertEquals("gui.adtmanagement.mode.deny", TemplateDraft.modeTranslationKey("DENY"));
        assertEquals("gui.adtmanagement.mode.all", TemplateDraft.modeTranslationKey("ALL"));
    }

    @Test
    void gsonReadsNestedLayeredConfiguration() {
        String json = """
                {
                  "id": "adt:hell",
                  "generator": "LAYERED",
                  "dimensionType": "adtmanagement:custom_hell",
                  "spawnMode": "whitelist",
                  "layered": {
                    "floorBlock": "minecraft:stone",
                    "ceilingBlock": "minecraft:deepslate",
                    "borderBlock": "minecraft:bedrock",
                    "fluid": "minecraft:lava",
                    "floorY": 32,
                    "ceilingY": 200,
                    "liquidY": 33,
                    "ores": [
                      {"block": "minecraft:iron_ore", "veinsPerChunk": 8,
                       "veinSize": 9, "minY": 5, "maxY": 31}
                    ]
                  }
                }
                """;
        TemplateDraft draft = GSON.fromJson(json, TemplateDraft.class);
        assertNotNull(draft);
        assertEquals("LAYERED", draft.generator());
        assertEquals("allow".toUpperCase(java.util.Locale.ROOT), draft.spawnMode());
        assertEquals("adtmanagement:custom_hell", draft.dimensionType());
        assertEquals(32, draft.layered().floorY());
        assertEquals(33, draft.layered().liquidY());
        assertEquals(1, draft.layered().ores().size());
        assertEquals("minecraft:iron_ore", draft.layered().ores().getFirst().block());
    }

    @Test
    void oldDraftsWithoutLayeredStillGetDefaults() {
        TemplateDraft draft = GSON.fromJson("{\"id\":\"adt:old\",\"generator\":\"VOID\"}",
                TemplateDraft.class);
        assertNotNull(draft);
        assertEquals("VOID", draft.generator());
        assertEquals(LayeredGeneration.AUTO, draft.layered().floorY());
        assertEquals(LayeredGeneration.NO_LIQUID, draft.layered().liquidY());
        assertTrue(draft.layered().ores().isEmpty());
        assertFalse(draft.forceSpawn());
        assertFalse(draft.forceStructures());
    }

    @Test
    void forceFlagsRoundTripThroughGson() {
        TemplateDraft draft = GSON.fromJson(
                "{\"id\":\"adt:forced\",\"forceSpawn\":true,\"forceStructures\":true}",
                TemplateDraft.class);

        assertNotNull(draft);
        assertTrue(draft.forceSpawn());
        assertTrue(draft.forceStructures());
    }
}
