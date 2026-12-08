package io.github.tissyboxc.adtmanagement.scanner;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;
import org.slf4j.Logger;

/**
 * Copies every registered built-in and dynamic registry entry into an
 * immutable snapshot. This class never touches client-only classes.
 */
public final class RegistryCollector {
    private final Logger logger;

    public RegistryCollector(Logger logger) {
        this.logger = logger;
    }

    public ScanSnapshot collect(MinecraftServer server, ScanFilter filter) {
        Instant started = Instant.now();
        String scanId = ScanWriter.newScanId(started);
        List<String> warnings = new ArrayList<>();

        List<ModDescriptor> mods = readMods(warnings);
        Map<String, Registry<?>> registries = new TreeMap<>();

        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            String registryId = registry.key().location().toString();
            if (isRootRegistry(registryId)) {
                continue;
            }
            registries.put(registryId, registry);
        }

        try {
            server.registryAccess().registries().forEach(entry -> {
                String registryId = entry.key().location().toString();
                if (!isRootRegistry(registryId)) {
                    registries.put(registryId, entry.value());
                }
            });
        } catch (Throwable error) {
            warnings.add("Could not enumerate dynamic registries: " + describe(error));
        }

        try {
            server.reloadableRegistries().get().registries().forEach(entry -> {
                String registryId = entry.key().location().toString();
                if (!isRootRegistry(registryId)) {
                    registries.put(registryId, entry.value());
                }
            });
        } catch (Throwable error) {
            warnings.add("Could not enumerate reloadable server data registries "
                    + "(loot tables / predicates / item modifiers): " + describe(error));
        }
        if (!registries.containsKey("minecraft:loot_table")) {
            warnings.add("Reloadable registry 'minecraft:loot_table' was not present; "
                    + "loot table coverage is incomplete.");
        }

        List<RegistryEntryData> entries = new ArrayList<>();
        for (Map.Entry<String, Registry<?>> registryEntry : registries.entrySet()) {
            String registryId = registryEntry.getKey();
            try {
                collectRegistry(registryId, registryEntry.getValue(), filter, entries, warnings);
            } catch (Throwable error) {
                warnings.add("Registry '" + registryId + "' failed: " + describe(error));
            }
        }
        collectRuntimeLevels(server, filter, entries);
        collectRecipes(server, filter, entries, warnings);
        collectAdvancements(server, filter, entries, warnings);

        entries.sort(Comparator.comparing(RegistryEntryData::sortKey));
        String neoForgeVersion = mods.stream()
                .filter(mod -> mod.id().equals("neoforge"))
                .map(ModDescriptor::version)
                .findFirst()
                .orElse("unknown");

        logger.info("Collected {} registry entries from {} registries (filter {})",
                entries.size(), registries.size(), filter.describe());

        return new ScanSnapshot(
                ScanSnapshot.CURRENT_SCHEMA,
                scanId,
                started.toString(),
                Instant.now().toString(),
                server.getServerVersion(),
                neoForgeVersion,
                filter,
                mods,
                entries,
                warnings
        );
    }

    private <T> void collectRegistry(
            String registryId,
            Registry<T> registry,
            ScanFilter filter,
            List<RegistryEntryData> entries,
            List<String> warnings
    ) {
        ScanCategories.Definition definition = ScanCategories.forRegistry(registryId);
        Map<ResourceLocation, Set<String>> tagsByEntry = collectTags(registry, warnings);

        for (Map.Entry<net.minecraft.resources.ResourceKey<T>, T> entry : registry.entrySet()) {
            ResourceLocation id = entry.getKey().location();
            if (filter.namespace() != null && !filter.namespace().equals(id.getNamespace())) {
                continue;
            }
            if (filter.category() != null && !filter.category().equals(definition.category())) {
                continue;
            }
            try {
                T value = entry.getValue();
                entries.add(new RegistryEntryData(
                        registryId,
                        definition.category(),
                        definition.label(),
                        id.toString(),
                        id.getNamespace(),
                        id.getPath(),
                        translationKey(registryId, id),
                        List.copyOf(tagsByEntry.getOrDefault(id, Set.of())),
                        value == null ? "" : value.getClass().getName()
                ));
            } catch (Throwable error) {
                warnings.add("Entry '" + id + "' in '" + registryId + "' failed: " + describe(error));
            }
        }
    }

    /**
     * Recipes are not a Registry in 1.21.1; they live in the live
     * ReloadableServerResources RecipeManager.
     */
    private void collectRecipes(
            MinecraftServer server,
            ScanFilter filter,
            List<RegistryEntryData> entries,
            List<String> warnings
    ) {
        ScanCategories.Definition definition = ScanCategories.forRegistry("minecraft:recipe");
        if (filter.category() != null && !filter.category().equals(definition.category())) {
            return;
        }
        try {
            var recipes = server.getRecipeManager().getRecipes();
            if (recipes == null || recipes.isEmpty()) {
                warnings.add("Reloadable recipe manager returned no recipes; recipe coverage is incomplete.");
                return;
            }
            for (RecipeHolder<?> recipe : recipes) {
                ResourceLocation id = recipe.id();
                if (filter.namespace() != null && !filter.namespace().equals(id.getNamespace())) {
                    continue;
                }
                entries.add(new RegistryEntryData(
                        "minecraft:recipe",
                        definition.category(),
                        definition.label(),
                        id.toString(),
                        id.getNamespace(),
                        id.getPath(),
                        "",
                        List.of(),
                        recipe.value() == null ? "" : recipe.value().getClass().getName()
                ));
            }
        } catch (Throwable error) {
            warnings.add("Could not enumerate recipes from ReloadableServerResources: " + describe(error));
        }
    }

    /**
     * Advancements are not a Registry in 1.21.1; they live in the live
     * ReloadableServerResources ServerAdvancementManager.
     */
    private void collectAdvancements(
            MinecraftServer server,
            ScanFilter filter,
            List<RegistryEntryData> entries,
            List<String> warnings
    ) {
        ScanCategories.Definition definition = ScanCategories.forRegistry("minecraft:advancement");
        if (filter.category() != null && !filter.category().equals(definition.category())) {
            return;
        }
        try {
            var advancements = server.getAdvancements().getAllAdvancements();
            if (advancements == null || advancements.isEmpty()) {
                warnings.add("Reloadable advancement manager returned no advancements; "
                        + "advancement coverage is incomplete.");
                return;
            }
            for (AdvancementHolder advancement : advancements) {
                ResourceLocation id = advancement.id();
                if (filter.namespace() != null && !filter.namespace().equals(id.getNamespace())) {
                    continue;
                }
                entries.add(new RegistryEntryData(
                        "minecraft:advancement",
                        definition.category(),
                        definition.label(),
                        id.toString(),
                        id.getNamespace(),
                        id.getPath(),
                        "",
                        List.of(),
                        advancement.value() == null ? "" : advancement.value().getClass().getName()
                ));
            }
        } catch (Throwable error) {
            warnings.add("Could not enumerate advancements from ReloadableServerResources: " + describe(error));
        }
    }

    private <T> Map<ResourceLocation, Set<String>> collectTags(Registry<T> registry, List<String> warnings) {
        Map<ResourceLocation, Set<String>> tagsByEntry = new HashMap<>();
        try {
            registry.getTags().forEach(pair -> {
                TagKey<T> tag = pair.getFirst();
                String tagId = tag.location().toString();
                pair.getSecond().forEach(holder -> holder.unwrapKey().ifPresent(key ->
                        tagsByEntry.computeIfAbsent(key.location(), ignored -> new TreeSet<>()).add(tagId)));
            });
        } catch (Throwable error) {
            warnings.add("Tags for registry '" + registry.key().location() + "' failed: " + describe(error));
        }
        return tagsByEntry;
    }

    private void collectRuntimeLevels(
            MinecraftServer server,
            ScanFilter filter,
            List<RegistryEntryData> entries
    ) {
        ScanCategories.Definition definition = ScanCategories.forRegistry("adtmanagement:runtime_levels");
        if (filter.category() != null && !filter.category().equals(definition.category())) {
            return;
        }
        try {
            for (var key : server.levelKeys()) {
                ResourceLocation id = key.location();
                if (filter.namespace() != null && !filter.namespace().equals(id.getNamespace())) {
                    continue;
                }
                entries.add(new RegistryEntryData(
                        "adtmanagement:runtime_levels",
                        definition.category(),
                        definition.label(),
                        id.toString(),
                        id.getNamespace(),
                        id.getPath(),
                        "",
                        List.of("runtime-loaded"),
                        server.getLevel(key) == null ? "unloaded" : "net.minecraft.server.level.ServerLevel"
                ));
            }
        } catch (Throwable error) {
            // Runtime levels are supplemental; a failure here must not abort the registry scan.
            logger.debug("Could not collect runtime levels", error);
        }
    }

    private List<ModDescriptor> readMods(List<String> warnings) {
        List<ModDescriptor> mods = new ArrayList<>();
        try {
            for (IModInfo mod : ModList.get().getMods()) {
                mods.add(new ModDescriptor(
                        mod.getModId(),
                        mod.getDisplayName(),
                        mod.getVersion() == null ? "" : mod.getVersion().toString(),
                        "mod"
                ));
            }
        } catch (Throwable error) {
            warnings.add("Could not read loaded mod list: " + describe(error));
        }
        mods.sort(Comparator.comparing(ModDescriptor::id));
        return mods;
    }

    private static String translationKey(String registryId, ResourceLocation id) {
        String prefix = switch (registryId) {
            case "minecraft:block" -> "block";
            case "minecraft:item" -> "item";
            case "minecraft:entity_type" -> "entity";
            case "minecraft:mob_effect" -> "effect";
            case "minecraft:enchantment" -> "enchantment";
            case "minecraft:worldgen/biome" -> "biome";
            case "minecraft:potion" -> "potion";
            case "minecraft:painting_variant" -> "painting";
            case "minecraft:trim_material" -> "trim_material";
            case "minecraft:trim_pattern" -> "trim_pattern";
            default -> null;
        };
        return prefix == null ? "" : prefix + "." + id.getNamespace() + "." + id.getPath();
    }

    private static boolean isRootRegistry(String registryId) {
        return registryId.equals("minecraft:root");
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }
}
