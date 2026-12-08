package io.github.tissyboxc.adtmanagement.gui;

import io.github.tissyboxc.adtmanagement.net.GuiOption;
import io.github.tissyboxc.adtmanagement.net.OptionKind;
import io.github.tissyboxc.adtmanagement.net.OptionRequestPayload;
import io.github.tissyboxc.adtmanagement.net.OptionResponsePayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

/**
 * Server-side catalogue for the template editor dropdowns. It only ever sends
 * ids and counts; localization happens on the client, so a dedicated server
 * with English (or no) language data still produces a usable dropdown.
 */
public final class OptionService {
    public static final int PAGE_SIZE = OptionResponsePayload.MAX_OPTIONS;
    private static final Logger LOGGER = LogUtils.getLogger();

    private final MinecraftServer server;

    public OptionService(MinecraftServer server) {
        this.server = server;
    }

    public OptionResponsePayload query(OptionRequestPayload request) {
        OptionKind kind = OptionKind.parse(request.kind()).orElse(null);
        if (kind == null) {
            return new OptionResponsePayload(request.requestId(), request.kind(), 0, 0,
                    "unknown_kind: " + request.kind(), List.of());
        }
        List<String> ids;
        try {
            ids = idsFor(kind);
        } catch (Throwable error) {
            LOGGER.warn("Could not query option catalogue {}", kind, error);
            return new OptionResponsePayload(request.requestId(), kind.name(), 0, 0,
                    "registry_unavailable", List.of());
        }
        Page page = filterAndPage(ids, request.query(), request.page());
        List<GuiOption> options = page.ids().stream()
                .map(id -> new GuiOption(id, id, 1))
                .toList();
        return new OptionResponsePayload(request.requestId(), kind.name(),
                page.page(), page.total(), "", options);
    }

    private List<String> idsFor(OptionKind kind) {
        RegistryAccess access = server.registryAccess();
        return switch (kind) {
            case BIOME -> ids(access.registryOrThrow(Registries.BIOME));
            case ENTITY_TYPE -> ids(BuiltInRegistries.ENTITY_TYPE);
            case DIMENSION_TYPE -> ids(access.registryOrThrow(Registries.DIMENSION_TYPE));
            case NOISE_SETTINGS -> ids(access.registryOrThrow(Registries.NOISE_SETTINGS));
            case STRUCTURE -> ids(access.registryOrThrow(Registries.STRUCTURE));
            case STRUCTURE_SET -> ids(access.registryOrThrow(Registries.STRUCTURE_SET));
            case BLOCK -> ids(BuiltInRegistries.BLOCK);
            case FLUID -> ids(BuiltInRegistries.FLUID);
            case MOB_CATEGORY -> {
                List<String> values = new ArrayList<>();
                for (MobCategory category : MobCategory.values()) {
                    values.add(category.getName());
                }
                yield values;
            }
            case DIMENSION -> {
                LinkedHashSet<String> values = new LinkedHashSet<>();
                for (ServerLevel level : server.getAllLevels()) {
                    values.add(level.dimension().location().toString());
                }
                yield new ArrayList<>(values);
            }
        };
    }

    private static <T> List<String> ids(Registry<T> registry) {
        List<String> values = new ArrayList<>();
        for (var entry : registry.entrySet()) {
            if (entry.getKey() instanceof net.minecraft.resources.ResourceKey<?> key) {
                values.add(key.location().toString());
            }
        }
        return values;
    }

    /**
     * Pure filter/page routine so the paging contract is testable without a
     * running Minecraft server or a registry.
     */
    static Page filterAndPage(List<String> ids, String query, int requestedPage) {
        String search = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<String> filtered = (ids == null ? List.<String>of() : ids).stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .distinct()
                .sorted(Comparator.naturalOrder())
                .filter(value -> search.isEmpty()
                        || value.toLowerCase(Locale.ROOT).contains(search))
                .toList();
        int page = Math.max(0, Math.min(requestedPage, 100_000));
        int start = page * PAGE_SIZE;
        if (start >= filtered.size()) {
            return new Page(List.of(), filtered.size(), page);
        }
        int end = Math.min(filtered.size(), start + PAGE_SIZE);
        return new Page(List.copyOf(filtered.subList(start, end)), filtered.size(), page);
    }

    record Page(List<String> ids, int total, int page) {
    }
}
