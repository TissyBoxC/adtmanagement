package io.github.tissyboxc.adtmanagement.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tissyboxc.adtmanagement.net.GuiOption;
import io.github.tissyboxc.adtmanagement.net.GuiRow;
import io.github.tissyboxc.adtmanagement.net.PageResponsePayload;
import io.github.tissyboxc.adtmanagement.scanner.ScanCategories;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RegistryFacetOrderTest {
    @Test
    void pinsCreaturesStructuresBiomesAndTerrainFirst() {
        Map<String, Integer> categories = new LinkedHashMap<>();
        categories.put("items", 9);
        categories.put("recipes", 3);
        categories.put("blocks", 10);
        categories.put("biomes", 5);
        categories.put("entity_types", 7);
        categories.put("fluids", 2);
        categories.put("structures", 4);
        categories.put("noise_settings", 3);
        categories.put("dimension_types", 6);

        Map<String, Integer> mods = new LinkedHashMap<>();
        mods.put("alexscaves", 12);
        mods.put("minecraft", 40);
        mods.put("mowziesmobs", 8);

        Map<String, String> labels = Map.of(
                "alexscaves", "Alex's Caves",
                "minecraft", "Minecraft",
                "mowziesmobs", "Mowzie's Mobs"
        );

        List<GuiOption> options = GuiRegistryIndex.buildOptions(categories, mods, labels);

        assertEquals("cat:entity_types", options.get(0).value());
        assertEquals(7, options.get(0).count());
        assertEquals("cat:structures", options.get(1).value());
        assertEquals("cat:biomes", options.get(2).value());
        assertEquals("group:terrain", options.get(3).value());
        assertEquals(21, options.get(3).count());

        assertTrue(options.stream().noneMatch(option -> option.value().equals("cat:blocks")));
        assertTrue(options.stream().noneMatch(option -> option.value().equals("cat:fluids")));
        assertTrue(options.stream().noneMatch(option -> option.value().equals("cat:noise_settings")));
        assertTrue(options.stream().noneMatch(option -> option.value().equals("cat:dimension_types")));

        int items = indexOf(options, "cat:items");
        int recipes = indexOf(options, "cat:recipes");
        assertTrue(items > 3);
        assertTrue(items < recipes);

        List<GuiOption> modOptions = options.stream()
                .filter(option -> option.value().startsWith("mod:"))
                .toList();
        assertEquals(3, modOptions.size());
        assertEquals("mod:minecraft", modOptions.get(0).value());
        assertEquals("mod:alexscaves", modOptions.get(1).value());
        assertEquals("mod:mowziesmobs", modOptions.get(2).value());

        assertTrue(GuiRegistryIndex.isPinnedOption("cat:entity_types"));
        assertTrue(GuiRegistryIndex.isPinnedOption("group:terrain"));
        assertFalse(GuiRegistryIndex.isPinnedOption("cat:items"));
        assertFalse(GuiRegistryIndex.isPinnedOption("mod:minecraft"));
        assertTrue(GuiRegistryIndex.isModOption("mod:minecraft"));
    }

    @Test
    void terrainGroupAndRanksAreConsistent() {
        assertTrue(ScanCategories.groupCategories("terrain").contains("blocks"));
        assertTrue(ScanCategories.groupCategories("terrain").contains("fluids"));
        assertTrue(ScanCategories.groupCategories("terrain").contains("noise_settings"));
        assertTrue(ScanCategories.groupCategories("terrain").contains("dimension_types"));
        assertTrue(ScanCategories.groupCategories("unknown").isEmpty());

        assertTrue(ScanCategories.categoryRank("entity_types")
                < ScanCategories.categoryRank("structures"));
        assertTrue(ScanCategories.categoryRank("structures")
                < ScanCategories.categoryRank("biomes"));
        assertTrue(ScanCategories.categoryRank("biomes")
                < ScanCategories.categoryRank("blocks"));
        assertTrue(ScanCategories.categoryRank("blocks")
                < ScanCategories.categoryRank("items"));
    }

    @Test
    void optionPagingIsStableSortedAndBounded() {
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < 95; index++) {
            ids.add(String.format("test:%02d", index));
        }
        ids.add("test:00");

        OptionService.Page first = OptionService.filterAndPage(ids, "", 0);
        assertEquals(95, first.total());
        assertEquals(40, first.ids().size());
        assertEquals(0, first.page());
        assertEquals("test:00", first.ids().get(0));

        OptionService.Page last = OptionService.filterAndPage(ids, "", 2);
        assertEquals(95, last.total());
        assertEquals(15, last.ids().size());
        assertEquals("test:80", last.ids().get(0));

        OptionService.Page beyond = OptionService.filterAndPage(ids, "", 99);
        assertEquals(95, beyond.total());
        assertTrue(beyond.ids().isEmpty());

        OptionService.Page negative = OptionService.filterAndPage(ids, "TEST:1", -4);
        assertEquals(0, negative.page());
        assertEquals(10, negative.total());
        assertEquals("test:10", negative.ids().get(0));

        OptionService.Page none = OptionService.filterAndPage(ids, "no-such-entry", 0);
        assertEquals(0, none.total());
        assertTrue(none.ids().isEmpty());

        OptionService.Page nullQuery = OptionService.filterAndPage(null, null, 0);
        assertEquals(0, nullQuery.total());
        assertTrue(nullQuery.ids().isEmpty());
    }

    @Test
    void terrainGroupFilterMatchesOnlyTerrainCategories() {
        GuiRegistryIndex.FacetFilter terrain =
                GuiRegistryIndex.parseFacetFilter("group:terrain");
        assertTrue(GuiRegistryIndex.matches(terrain, "", row("blocks", "minecraft:stone")));
        assertTrue(GuiRegistryIndex.matches(terrain, "", row("fluids", "minecraft:water")));
        assertTrue(GuiRegistryIndex.matches(terrain, "", row("noise_settings", "minecraft:overworld")));
        assertTrue(GuiRegistryIndex.matches(terrain, "", row("dimension_types", "minecraft:overworld")));
        assertFalse(GuiRegistryIndex.matches(terrain, "", row("items", "minecraft:stone")));
        assertFalse(GuiRegistryIndex.matches(terrain, "", row("entity_types", "minecraft:pig")));

        GuiRegistryIndex.FacetFilter mod =
                GuiRegistryIndex.parseFacetFilter("mod:alexscaves");
        assertTrue(GuiRegistryIndex.matches(mod, "",
                row("blocks", "alexscaves:limestone")));
        assertFalse(GuiRegistryIndex.matches(mod, "",
                row("blocks", "minecraft:stone")));

        GuiRegistryIndex.FacetFilter combined =
                GuiRegistryIndex.parseFacetFilter("cat:blocks|mod:alexscaves");
        assertTrue(GuiRegistryIndex.matches(combined, "lime",
                row("blocks", "alexscaves:limestone")));
        assertFalse(GuiRegistryIndex.matches(combined, "lime",
                row("items", "alexscaves:limestone")));
    }

    @Test
    void largeModpackFacetsFitInOneOptionsPayload() {
        Map<String, Integer> categories = new LinkedHashMap<>();
        categories.put("items", 1);
        Map<String, Integer> mods = new LinkedHashMap<>();
        for (int index = 0; index < 1_000; index++) {
            mods.put("packmod" + index, index + 1);
        }

        List<GuiOption> options = GuiRegistryIndex.buildOptions(categories, mods, Map.of());

        assertEquals(mods.size() + 5, options.size());
        assertTrue(options.size() <= PageResponsePayload.MAX_OPTIONS);
        assertEquals("mod:packmod999", options.get(5).value());
    }

    private static GuiRow row(String category, String id) {
        return new GuiRow("minecraft:block|" + id, category, id, id, "ok", 0);
    }

    private static int indexOf(List<GuiOption> options, String value) {
        for (int index = 0; index < options.size(); index++) {
            if (value.equals(options.get(index).value())) {
                return index;
            }
        }
        return -1;
    }
}
