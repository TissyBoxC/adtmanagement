package io.github.tissyboxc.adtmanagement.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ScanGroupingTest {
    private static final List<RegistryEntryData> ENTRIES = List.of(
            entry("minecraft:worldgen/biome", "biomes", "minecraft:plains", "minecraft"),
            entry("minecraft:worldgen/biome", "biomes", "alexscaves:primordial_caves", "alexscaves"),
            entry("minecraft:worldgen/structure", "structures", "alexscaves:underground_cabin", "alexscaves"),
            entry("minecraft:entity_type", "entity_types", "alexscaves:relicheirus", "alexscaves"),
            entry("minecraft:item", "items", "mowziesmobs:ice_crystal", "mowziesmobs")
    );

    @Test
    void groupsByNamespaceThenCategoryAndSortsEntries() {
        Map<String, Map<String, List<RegistryEntryData>>> grouped =
                ScanGrouping.byNamespaceThenCategory(ENTRIES);

        assertEquals(List.of("alexscaves", "minecraft", "mowziesmobs"), List.copyOf(grouped.keySet()));
        assertEquals(1, grouped.get("alexscaves").get("biomes").size());
        assertEquals("alexscaves:primordial_caves",
                grouped.get("alexscaves").get("biomes").getFirst().id());
        assertEquals(1, grouped.get("minecraft").get("biomes").size());
    }

    @Test
    void computesStableCounts() {
        assertEquals(Map.of(
                "alexscaves", 3,
                "minecraft", 1,
                "mowziesmobs", 1
        ), ScanGrouping.namespaceCounts(ENTRIES));
        assertEquals(Map.of(
                "biomes", 2,
                "entity_types", 1,
                "items", 1,
                "structures", 1
        ), ScanGrouping.categoryCounts(ENTRIES));
        assertEquals(5, ScanGrouping.categoryCounts(ENTRIES).values().stream().mapToInt(Integer::intValue).sum());
        assertTrue(ScanGrouping.registryCounts(ENTRIES).containsKey("minecraft:worldgen/biome"));
    }

    @Test
    void attributesNamespacesToModsInsteadOfCountingNamespaces() {
        NamespaceOwnership ownership = NamespaceOwnership.fromMods(List.of(
                new ModDescriptor("minecraft", "Minecraft", "1.21.1", "mod"),
                new ModDescriptor("alexscaves", "Alex's Caves", "2.0.0", "mod"),
                new ModDescriptor("mowziesmobs", "Mowzie's Mobs", "1.6.0", "mod")
        ));

        assertEquals(Map.of(
                "alexscaves", 3,
                "minecraft", 1,
                "mowziesmobs", 1
        ), ScanGrouping.modCounts(ENTRIES, ownership));
        assertEquals("alexscaves", ownership.ownerOf("alexscaves").orElseThrow().id());
        assertTrue(ownership.ownerOf("minecraft").isPresent());
        assertEquals(3, ownership.modCounts(ENTRIES).size());
        assertEquals(0, ownership.unattributedEntryCount(ENTRIES));
        assertTrue(ownership.unattributedNamespaceCounts(ENTRIES).isEmpty());
    }

    @Test
    void mapsPlatformNamespacesAndBucketsUnknownNamespaces() {
        List<RegistryEntryData> entries = List.of(
                entry("minecraft:command_argument_type", "command_argument_types", "brigadier:bool", "brigadier"),
                entry("minecraft:worldgen/biome", "biomes", "minecraft:plains", "minecraft"),
                entry("minecraft:worldgen/biome", "biomes", "adtdemo:demo_biome", "adtdemo"),
                entry("minecraft:worldgen/biome", "biomes", "datapack_only:custom_biome", "datapack_only")
        );
        NamespaceOwnership ownership = NamespaceOwnership.fromMods(List.of(
                new ModDescriptor("minecraft", "Minecraft", "1.21.1", "mod"),
                new ModDescriptor("adtdemo", "ADT Demo", "1.0.0", "mod")
        ));

        assertEquals("brigadier", ownership.ownerOf("brigadier").orElseThrow().id());
        assertEquals("platform", ownership.ownerOf("brigadier").orElseThrow().source());
        assertTrue(ownership.ownerOf("adtdemo").isPresent());
        assertFalse(ownership.ownerOf("datapack_only").isPresent());
        assertEquals(Map.of("brigadier", 1, "minecraft", 1, "adtdemo", 1),
                ScanGrouping.modCounts(entries, ownership));
        assertEquals(Map.of("datapack_only", 1), ownership.unattributedNamespaceCounts(entries));
        assertEquals(1, ownership.unattributedEntryCount(entries));

        Map<String, Map<String, List<RegistryEntryData>>> byMod =
                ScanGrouping.byModThenCategory(entries, ownership);
        assertTrue(byMod.containsKey("adtdemo"));
        assertTrue(byMod.containsKey(NamespaceOwnership.UNATTRIBUTED));
        assertEquals("datapack_only:custom_biome",
                byMod.get(NamespaceOwnership.UNATTRIBUTED).get("biomes").getFirst().id());
    }

    private static RegistryEntryData entry(String registry, String category, String id, String namespace) {
        String path = id.substring(id.indexOf(':') + 1);
        return new RegistryEntryData(
                registry,
                category,
                category,
                id,
                namespace,
                path,
                "",
                List.of(),
                ""
        );
    }
}
