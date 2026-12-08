package io.github.tissyboxc.adtmanagement.gui;

import io.github.tissyboxc.adtmanagement.net.GuiRow;
import io.github.tissyboxc.adtmanagement.net.GuiOption;
import io.github.tissyboxc.adtmanagement.scanner.ScanCategories;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

/**
 * Paginated view over every live built-in and dynamic registry. This is
 * deliberately independent from a completed disk scan so the GUI remains
 * useful while a scan is still running.
 */
final class GuiRegistryIndex {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final char KEY_SEPARATOR = '|';

    private volatile Map<String, GuiRow> byId = Map.of();
    private volatile Map<String, String> registryByEntry = Map.of();
    private volatile Map<String, Integer> categoryCounts = Map.of();
    private volatile Map<String, Integer> namespaceCounts = Map.of();
    private volatile Map<String, String> namespaceLabels = Map.of();
    private volatile List<GuiRow> rows = List.of();

    synchronized void build(MinecraftServer server) {
        Map<String, Registry<?>> registries = new TreeMap<>();
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            String id = registry.key().location().toString();
            if (!id.equals("minecraft:root")) {
                registries.put(id, registry);
            }
        }
        server.registryAccess().registries().forEach(entry -> {
            String id = entry.key().location().toString();
            if (!id.equals("minecraft:root")) {
                registries.put(id, entry.value());
            }
        });
        try {
            server.reloadableRegistries().get().registries().forEach(entry -> {
                String id = entry.key().location().toString();
                if (!id.equals("minecraft:root")) {
                    registries.put(id, entry.value());
                }
            });
        } catch (Throwable error) {
            LOGGER.warn("Could not index reloadable server data registries for the GUI", error);
        }

        Map<String, String> modNames = new HashMap<>();
        ModList.get().getMods().forEach(mod -> modNames.put(mod.getModId(), mod.getDisplayName()));

        List<GuiRow> built = new ArrayList<>();
        Map<String, GuiRow> nextById = new HashMap<>();
        Map<String, String> nextRegistryByEntry = new HashMap<>();
        Map<String, Integer> nextCategoryCounts = new TreeMap<>();
        Map<String, Integer> nextNamespaceCounts = new TreeMap<>();
        for (Map.Entry<String, Registry<?>> registryEntry : registries.entrySet()) {
            String registryId = registryEntry.getKey();
            ScanCategories.Definition definition = ScanCategories.forRegistry(registryId);
            try {
                for (Map.Entry<?, ?> entry : registryEntry.getValue().entrySet()) {
                    if (!(entry.getKey() instanceof ResourceKey<?> key)) {
                        continue;
                    }
                    ResourceLocation id = key.location();
                    String namespace = id.getNamespace();
                    String modName = modNames.getOrDefault(namespace, namespace);
                    String rowId = registryId + KEY_SEPARATOR + id;
                    GuiRow row = new GuiRow(
                            rowId,
                            definition.category(),
                            id.getPath(),
                            definition.label() + " · " + modName,
                            registryId,
                            0
                    );
                    built.add(row);
                    nextById.put(rowId, row);
                    nextRegistryByEntry.put(rowId, registryId);
                    nextCategoryCounts.merge(definition.category(), 1, Integer::sum);
                    nextNamespaceCounts.merge(namespace, 1, Integer::sum);
                }
            } catch (Throwable error) {
                LOGGER.warn("Could not index registry {} for the GUI", registryId, error);
            }
        }
        built.sort(Comparator
                .comparing(GuiRow::category)
                .thenComparing(GuiRow::id));
        this.byId = Map.copyOf(nextById);
        this.registryByEntry = Map.copyOf(nextRegistryByEntry);
        this.categoryCounts = Map.copyOf(nextCategoryCounts);
        this.namespaceCounts = Map.copyOf(nextNamespaceCounts);
        Map<String, String> labels = new HashMap<>();
        nextNamespaceCounts.keySet().forEach(namespace ->
                labels.put(namespace, modNames.getOrDefault(namespace, namespace)));
        this.namespaceLabels = Map.copyOf(labels);
        this.rows = List.copyOf(built);
    }

    List<GuiRow> filter(String filter, String query) {
        String search = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        FacetFilter facet = parseFacetFilter(filter);
        return rows.stream()
                .filter(row -> matches(facet, search, row))
                .toList();
    }

    /**
     * Parses the {@code mod:}/{@code cat:}/{@code group:} filter syntax once per
     * page request. Exposed to tests so group semantics cannot silently drift.
     */
    static FacetFilter parseFacetFilter(String filter) {
        String raw = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        String namespace = null;
        String category = null;
        Set<String> categoryGroup = null;
        for (String part : raw.split("\\|")) {
            String token = part.trim();
            if (token.isEmpty() || token.equals("all")) {
                continue;
            }
            if (token.startsWith("mod:")) {
                namespace = token.substring(4);
            } else if (token.startsWith("cat:")) {
                category = token.substring(4);
            } else if (token.startsWith("group:")) {
                categoryGroup = Set.copyOf(ScanCategories.groupCategories(token.substring(6)));
            } else {
                // Legacy bare category form.
                category = token;
            }
        }
        return new FacetFilter(namespace, category, categoryGroup);
    }

    static boolean matches(FacetFilter facet, String search, GuiRow row) {
        String normalizedSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        return (facet.namespace() == null
                || entryId(row.id()).startsWith(facet.namespace() + ":"))
                && (facet.category() == null || facet.category().equals(row.category()))
                && (facet.group() == null || facet.group().contains(row.category()))
                && (normalizedSearch.isEmpty()
                || row.id().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                || row.title().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                || row.subtitle().toLowerCase(Locale.ROOT).contains(normalizedSearch));
    }

    /**
     * Filter facets for the GUI: every scan category and every namespace/mod that
     * currently owns at least one entry. Values use the same {@code cat:}/{@code mod:}
     * syntax accepted by {@link #filter(String, String)}.
     */
    List<GuiOption> options() {
        return buildOptions(categoryCounts, namespaceCounts, namespaceLabels);
    }

    /**
     * Pure, registry-free facet builder. The first four values are always the
     * pinned "Creatures / Structures / Biomes / Terrain" chips; the remaining
     * categories and every mod are intended for a dropdown instead of a paged
     * chip row.
     */
    static List<GuiOption> buildOptions(
            Map<String, Integer> categories,
            Map<String, Integer> namespaces,
            Map<String, String> labels
    ) {
        Map<String, Integer> counts = categories == null ? Map.of() : categories;
        Map<String, Integer> mods = namespaces == null ? Map.of() : namespaces;
        Map<String, String> modLabels = labels == null ? Map.of() : labels;
        List<GuiOption> options = new ArrayList<>();

        for (String category : ScanCategories.PINNED_CATEGORIES) {
            options.add(new GuiOption(
                    "cat:" + category,
                    ScanCategories.pinnedLabel(category),
                    counts.getOrDefault(category, 0)
            ));
        }
        int terrainCount = ScanCategories.groupCategories(ScanCategories.TERRAIN_GROUP).stream()
                .mapToInt(category -> counts.getOrDefault(category, 0))
                .sum();
        options.add(new GuiOption(
                "group:" + ScanCategories.TERRAIN_GROUP,
                "Terrain",
                terrainCount
        ));

        counts.keySet().stream()
                .filter(category -> !ScanCategories.isPinnedCategory(category))
                .filter(category -> !ScanCategories.isTerrainCategory(category))
                .sorted(Comparator
                        .comparingInt(ScanCategories::categoryRank)
                        .thenComparing(String::compareTo))
                .forEach(category -> options.add(new GuiOption(
                        "cat:" + category,
                        category,
                        counts.getOrDefault(category, 0)
                )));

        mods.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> options.add(new GuiOption(
                        "mod:" + entry.getKey(),
                        modLabels.getOrDefault(entry.getKey(), entry.getKey()),
                        entry.getValue()
                )));
        return options;
    }

    static boolean isPinnedOption(String value) {
        if (value == null) {
            return false;
        }
        if (value.equals("group:" + ScanCategories.TERRAIN_GROUP)) {
            return true;
        }
        if (!value.startsWith("cat:")) {
            return false;
        }
        return ScanCategories.isPinnedCategory(value.substring(4));
    }

    static boolean isModOption(String value) {
        return value != null && value.startsWith("mod:");
    }

    GuiRow row(String id) {
        return byId.get(id);
    }

    String registryId(String id) {
        return registryByEntry.getOrDefault(id, "");
    }

    static String entryId(String rowId) {
        if (rowId == null) {
            return "";
        }
        int split = rowId.indexOf(KEY_SEPARATOR);
        return split < 0 ? rowId : rowId.substring(split + 1);
    }

    Map<String, Integer> categoryCounts() {
        return Map.copyOf(categoryCounts);
    }

    Map<String, Integer> namespaceCounts() {
        return Map.copyOf(namespaceCounts);
    }

    List<String> categories() {
        return categoryCounts.keySet().stream()
                .sorted(Comparator
                        .comparingInt(ScanCategories::categoryRank)
                        .thenComparing(String::compareTo))
                .toList();
    }

    int size() {
        return rows.size();
    }

    record FacetFilter(String namespace, String category, Set<String> group) {
    }
}
