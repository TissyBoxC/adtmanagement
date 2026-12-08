package io.github.tissyboxc.adtmanagement.command;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import io.github.tissyboxc.adtmanagement.dimension.DimensionSummary;
import io.github.tissyboxc.adtmanagement.dimension.DynamicDimensionService;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import io.github.tissyboxc.adtmanagement.template.TemplateSummary;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.fml.ModList;

/**
 * Completion sources are resolved from the running server, its registries and
 * the service state. No mod-specific ids are embedded here.
 */
final class CommandSuggestions {
    static final List<String> GUI_VIEWS = List.of(
            "dashboard", "registry", "templates", "dimensions", "rules", "audit", "scan"
    );

    private CommandSuggestions() {
    }

    static List<String> complete(String prefix, Collection<String> values) {
        String normalized = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        return values.stream()
                .filter(value -> value != null && value.toLowerCase(Locale.ROOT).startsWith(normalized))
                .distinct()
                .sorted()
                .toList();
    }

    static List<String> namespaces(MinecraftServer server) {
        Set<String> values = new TreeSet<>();
        values.add("minecraft");
        try {
            ModList.get().getMods().forEach(mod -> values.add(mod.getModId()));
        } catch (Throwable ignored) {
        }
        values.addAll(RegistryCatalog.namespaces(server));
        return List.copyOf(values);
    }

    static List<String> registryIds(MinecraftServer server) {
        return RegistryCatalog.registryIds(server);
    }

    static List<String> categories(MinecraftServer server) {
        return RegistryCatalog.categories(server);
    }

    static List<String> biomes(MinecraftServer server) {
        return server.registryAccess().registryOrThrow(Registries.BIOME)
                .keySet().stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    static List<String> dimensionTypes(MinecraftServer server) {
        if (server == null) {
            return List.of();
        }
        return server.registryAccess().registryOrThrow(Registries.DIMENSION_TYPE)
                .keySet().stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    static List<String> noiseSettings(MinecraftServer server) {
        if (server == null) {
            return List.of();
        }
        return server.registryAccess().registryOrThrow(Registries.NOISE_SETTINGS)
                .keySet().stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    static List<String> blocks() {
        return BuiltInRegistries.BLOCK.keySet().stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    static List<String> fluids() {
        return BuiltInRegistries.FLUID.keySet().stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    static List<String> entityTypes(MinecraftServer server) {
        return BuiltInRegistries.ENTITY_TYPE.keySet().stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    static List<String> mobCategories(MinecraftServer server) {
        return BuiltInRegistries.ENTITY_TYPE.stream()
                .map(EntityType::getCategory)
                .map(MobCategory::getName)
                .distinct()
                .sorted()
                .toList();
    }

    static List<String> templateIds() {
        return ADTManagement.services().get(TemplateManager.class)
                .map(manager -> manager.list().stream().map(TemplateSummary::id).sorted().toList())
                .orElseGet(List::of);
    }

    static List<String> dimensionIds(CommandSourceStack source) {
        Set<String> values = new TreeSet<>();
        ADTManagement.services().get(DynamicDimensionService.class)
                .ifPresent(service -> service.listAll().stream()
                        .map(DimensionSummary::id)
                        .forEach(values::add));
        ADTManagement.services().get(DimensionRuleEngine.class)
                .ifPresent(engine -> engine.managedDimensions().stream()
                        .map(key -> key.location().toString())
                        .forEach(values::add));
        if (source != null && source.getServer() != null) {
            source.getServer().levelKeys().stream()
                    .map(key -> key.location().toString())
                    .forEach(values::add);
        }
        return List.copyOf(values);
    }

    /**
     * All dimensions an operator can inspect or teleport to, including
     * built-in levels. Kept separate from {@link #managedDimensionIds()} so
     * destructive commands still only suggest ADT-managed dimensions.
     */
    static List<String> allDimensionIds(CommandSourceStack source) {
        return dimensionIds(source);
    }

    static List<String> managedDimensionIds() {
        Set<String> values = new TreeSet<>();
        ADTManagement.services().get(DynamicDimensionService.class)
                .ifPresent(service -> service.list().stream()
                        .filter(DimensionSummary::loaded)
                        .map(DimensionSummary::id)
                        .forEach(values::add));
        ADTManagement.services().get(DimensionRuleEngine.class)
                .ifPresent(engine -> engine.managedDimensions().stream()
                        .map(key -> key.location().toString())
                        .forEach(values::add));
        return List.copyOf(values);
    }

    static List<String> registryEntryIds(MinecraftServer server) {
        return RegistryCatalog.snapshot(server).stream()
                .map(RegistryCatalog.Entry::id)
                .distinct()
                .sorted()
                .toList();
    }

    static List<String> registryFilters(MinecraftServer server) {
        Set<String> values = new LinkedHashSet<>();
        values.add("all");
        values.addAll(RegistryCatalog.categories(server));
        RegistryCatalog.namespaces(server).forEach(namespace -> values.add("mod:" + namespace));
        return List.copyOf(values);
    }

    static List<String> ruleOptionCompletions(CommandSourceStack source, String input) {
        String remaining = input == null ? "" : input;
        boolean trailingSpace = remaining.endsWith(" ");
        String trimmed = remaining.trim();
        String[] tokens = trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
        String token;
        String previous;
        String prefix;
        if (trailingSpace) {
            token = "";
            previous = tokens.length == 0 ? null : tokens[tokens.length - 1];
            prefix = remaining;
        } else {
            token = tokens.length == 0 ? "" : tokens[tokens.length - 1];
            previous = tokens.length < 2 ? null : tokens[tokens.length - 2];
            prefix = token.isEmpty() ? remaining : remaining.substring(0, remaining.lastIndexOf(token));
        }
        List<String> values;
        if (previous != null && (token.isBlank() || !token.startsWith("--"))) {
            values = switch (previous) {
                case "--mode" -> List.of(
                        "ALLOW", "whitelist", "DENY", "blacklist", "ALL", "off");
                case "--entity", "--remove-entity" -> entityTypes(source.getServer());
                case "--category", "--remove-category" -> mobCategories(source.getServer());
                case "--max-per-chunk", "--max-total" -> List.of("1", "4", "8", "16", "32", "64");
                default -> ruleFlags();
            };
        } else {
            values = ruleFlags();
        }
        String search = token;
        List<String> completed = new ArrayList<>();
        for (String value : complete(search, values)) {
            completed.add(prefix + value);
        }
        return completed;
    }

    static List<String> ruleFlags() {
        return List.of(
                "--mode",
                "--whitelist",
                "--blacklist",
                "--unrestricted",
                "--entity",
                "--category",
                "--remove-entity",
                "--remove-category",
                "--max-per-chunk",
                "--max-total",
                "--block-natural",
                "--block-spawners",
                "--block-spawn-eggs",
                "--block-commands",
                "--purge-on-load",
                "--unblock-natural",
                "--unblock-spawners",
                "--unblock-spawn-eggs",
                "--unblock-commands",
                "--no-purge",
                "--enable",
                "--disable",
                "--clear-entities",
                "--clear-categories",
                "--reset"
        );
    }

    /**
     * Context-sensitive completion for the greedy template-create option tail.
     * The command itself still accepts arbitrary tokens so a datapack or a
     * future option does not require a client update, but the common choices
     * are discoverable here.
     */
    static List<String> templateOptionCompletions(CommandSourceStack source, String input) {
        String remaining = input == null ? "" : input;
        boolean trailingSpace = remaining.endsWith(" ");
        String trimmed = remaining.trim();
        String[] tokens = trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
        String token;
        String previous;
        String prefix;
        if (trailingSpace) {
            token = "";
            previous = tokens.length == 0 ? null : tokens[tokens.length - 1];
            prefix = remaining;
        } else {
            token = tokens.length == 0 ? "" : tokens[tokens.length - 1];
            previous = tokens.length < 2 ? null : tokens[tokens.length - 2];
            prefix = token.isEmpty() ? remaining : remaining.substring(0, remaining.lastIndexOf(token));
        }
        MinecraftServer server = source == null ? null : source.getServer();
        List<String> values;
        if (previous != null && (token.isBlank() || !token.startsWith("--"))) {
            values = switch (previous) {
                case "--generator" -> List.of(
                        "noise", "flat", "void", "layered", "custom_hell");
                case "--biome-mode" -> List.of("fixed", "checkerboard");
                case "--dimension-type" -> dimensionTypes(server);
                case "--noise-settings" -> noiseSettings(server);
                case "--layer-floor", "--layer-ceiling", "--layer-border", "--layer-ore" -> blocks();
                case "--layer-fluid" -> fluids();
                case "--layer-floor-y", "--layer-ceiling-y" -> List.of("auto");
                case "--layer-liquid-y" -> List.of("none", "32", "64", "128");
                default -> templateFlags();
            };
        } else {
            values = templateFlags();
        }
        List<String> completed = new ArrayList<>();
        for (String value : complete(token, values)) {
            completed.add(prefix + value);
        }
        return completed;
    }

    static List<String> templateFlags() {
        return List.of(
                "--generator",
                "--noise-settings",
                "--dimension-type",
                "--seed",
                "--biome-mode",
                "--hell-preset",
                "--layer-floor",
                "--layer-ceiling",
                "--layer-border",
                "--layer-fluid",
                "--layer-floor-y",
                "--layer-ceiling-y",
                "--layer-liquid-y",
                "--layer-ore",
                "--layer-ore-clear"
        );
    }

}
