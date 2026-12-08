package io.github.tissyboxc.adtmanagement.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

final class ScanFilterTest {
    private static final RegistryEntryData ENTRY = new RegistryEntryData(
            "minecraft:worldgen/biome",
            "biomes",
            "Biomes / terrain",
            "alexscaves:primordial_caves",
            "alexscaves",
            "primordial_caves",
            "biome.alexscaves.primordial_caves",
            List.of(),
            "net.minecraft.world.level.biome.Biome"
    );

    @Test
    void emptyFilterMatchesEverything() {
        assertFalse(ScanFilter.ALL.isFiltered());
        assertTrue(ScanFilter.ALL.matches(ENTRY));
    }

    @Test
    void matchesNamespaceAndCategory() {
        assertTrue(new ScanFilter("alexscaves", "biomes").matches(ENTRY));
        assertFalse(new ScanFilter("mowziesmobs", null).matches(ENTRY));
        assertFalse(new ScanFilter(null, "structures").matches(ENTRY));
    }

    @Test
    void rejectsUnsafeFilters() {
        assertThrows(IllegalArgumentException.class, () -> new ScanFilter("../evil", null));
        assertThrows(IllegalArgumentException.class, () -> new ScanFilter(null, "bad/category"));
    }

    @Test
    void describesItselfForReports() {
        assertEquals("none (full scan)", ScanFilter.ALL.describe());
        assertTrue(new ScanFilter("alexscaves", null).describe().contains("alexscaves"));
    }
}
