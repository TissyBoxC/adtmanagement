package io.github.tissyboxc.adtmanagement.command;

import io.github.tissyboxc.adtmanagement.scanner.ScanCategories;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

/**
 * Read-only view over the registries that are live in this server instance.
 * Commands intentionally enumerate registries instead of carrying a list of
 * known mod ids, so new datapack and mod registries appear automatically.
 */
final class RegistryCatalog {
    private RegistryCatalog() {
    }

    record Entry(
            String registryId,
            String category,
            String categoryLabel,
            String id,
            String namespace
    ) {
    }

    static List<Entry> snapshot(MinecraftServer server) {
        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<String, Registry<?>> registryEntry : registries(server).entrySet()) {
            String registryId = registryEntry.getKey();
            ScanCategories.Definition definition = ScanCategories.forRegistry(registryId);
            for (Map.Entry<?, ?> entry : registryEntry.getValue().entrySet()) {
                if (!(entry.getKey() instanceof net.minecraft.resources.ResourceKey<?> key)) {
                    continue;
                }
                ResourceLocation id = key.location();
                entries.add(new Entry(
                        registryId,
                        definition.category(),
                        definition.label(),
                        id.toString(),
                        id.getNamespace()
                ));
            }
        }
        entries.sort(Comparator.comparing(Entry::category).thenComparing(Entry::id));
        return List.copyOf(entries);
    }

    static Map<String, Registry<?>> registries(MinecraftServer server) {
        Map<String, Registry<?>> result = new TreeMap<>();
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            String id = registry.key().location().toString();
            if (!id.equals("minecraft:root")) {
                result.put(id, registry);
            }
        }
        server.registryAccess().registries().forEach(entry -> {
            String id = entry.key().location().toString();
            if (!id.equals("minecraft:root")) {
                result.put(id, entry.value());
            }
        });
        try {
            server.reloadableRegistries().get().registries().forEach(entry -> {
                String id = entry.key().location().toString();
                if (!id.equals("minecraft:root")) {
                    result.put(id, entry.value());
                }
            });
        } catch (Throwable ignored) {
            // Reloadable data registries are supplemental; keep the built-in view usable.
        }
        return result;
    }

    static List<String> registryIds(MinecraftServer server) {
        return List.copyOf(registries(server).keySet());
    }

    static List<String> categories(MinecraftServer server) {
        return registries(server).keySet().stream()
                .map(id -> ScanCategories.forRegistry(id).category())
                .distinct()
                .sorted()
                .toList();
    }

    static List<String> namespaces(MinecraftServer server) {
        Map<String, Boolean> namespaces = new TreeMap<>();
        namespaces.put("minecraft", Boolean.TRUE);
        for (Registry<?> registry : registries(server).values()) {
            registry.keySet().forEach(id -> namespaces.put(id.getNamespace(), Boolean.TRUE));
        }
        return List.copyOf(namespaces.keySet());
    }

    static Optional<Entry> find(MinecraftServer server, String id) {
        return snapshot(server).stream()
                .filter(entry -> entry.id().equals(id))
                .findFirst();
    }

    static List<Entry> findAll(MinecraftServer server, String id) {
        return snapshot(server).stream()
                .filter(entry -> entry.id().equals(id))
                .toList();
    }

    static Optional<String> modNamespace(MinecraftServer server, String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String value = id.trim();
        if (value.startsWith("mod:")) {
            return Optional.of(value.substring(4));
        }
        return Optional.empty();
    }

    static String translationKey(Entry entry) {
        String registry = entry.registryId();
        String namespace = entry.namespace();
        String path = entry.id().substring(entry.id().indexOf(':') + 1);
        return switch (registry) {
            case "minecraft:block" -> "block." + namespace + "." + path;
            case "minecraft:item" -> "item." + namespace + "." + path;
            case "minecraft:entity_type" -> "entity." + namespace + "." + path;
            case "minecraft:worldgen/biome" -> "biome." + namespace + "." + path;
            case "minecraft:mob_effect" -> "effect." + namespace + "." + path;
            case "minecraft:potion" -> "potion." + namespace + "." + path;
            case "minecraft:enchantment" -> "enchantment." + namespace + "." + path;
            default -> "";
        };
    }

    static String filterDescription(String filter) {
        if (filter == null || filter.isBlank()) {
            return "all";
        }
        return filter.trim().toLowerCase(Locale.ROOT);
    }

    static Map<String, Integer> namespaceCounts(MinecraftServer server) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Entry entry : snapshot(server)) {
            counts.merge(entry.namespace(), 1, Integer::sum);
        }
        return counts;
    }

    static Map<String, Integer> categoryCounts(MinecraftServer server) {
        Map<String, Integer> counts = new HashMap<>();
        for (Entry entry : snapshot(server)) {
            counts.merge(entry.category(), 1, Integer::sum);
        }
        return counts;
    }
}
