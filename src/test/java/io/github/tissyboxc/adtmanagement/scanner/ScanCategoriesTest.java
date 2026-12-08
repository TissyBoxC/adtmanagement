package io.github.tissyboxc.adtmanagement.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class ScanCategoriesTest {
    @Test
    void mapsKnownRegistriesToStableReadableCategories() {
        assertEquals("biomes", ScanCategories.forRegistry("minecraft:worldgen/biome").category());
        assertEquals("structures", ScanCategories.forRegistry("minecraft:worldgen/structure").category());
        assertEquals("entity_types", ScanCategories.forRegistry("minecraft:entity_type").category());
        assertEquals("world_presets", ScanCategories.forRegistry("minecraft:worldgen/world_preset").category());
        assertEquals("damage_types", ScanCategories.forRegistry("minecraft:damage_type").category());
        assertEquals("instruments", ScanCategories.forRegistry("minecraft:instrument").category());
    }

    @Test
    void preservesUnknownRegistriesInsteadOfDroppingThem() {
        ScanCategories.Definition definition = ScanCategories.forRegistry("alexscaves:custom_registry");
        assertEquals("other_alexscaves_custom_registry", definition.category());
        assertTrue(definition.label().contains("alexscaves:custom_registry"));
    }

    @Test
    void sanitizesUnsafeFileSegments() {
        assertEquals("a_b_c", ScanCategories.safeFileSegment("A B/C"));
        assertEquals("unknown", ScanCategories.safeFileSegment("   "));
        assertFalse(ScanCategories.safeFileSegment("../../evil").contains(".."));
        assertFalse(ScanCategories.safeFileSegment("a\\b").contains("\\"));
    }
}
