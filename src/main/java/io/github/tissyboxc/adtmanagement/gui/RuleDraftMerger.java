package io.github.tissyboxc.adtmanagement.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.tissyboxc.adtmanagement.template.EnvironmentRule;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Merges a GUI rule draft onto the rule that is already stored.
 *
 * <p>Every member that is absent from the draft keeps the base value. This is
 * what stops an older client (or a partial edit) from silently clearing
 * weather locks, categories or source flags just because the field was not
 * part of its form.</p>
 */
public final class RuleDraftMerger {
    private RuleDraftMerger() {
    }

    public static SpawnRule mergeSpawn(SpawnRule base, JsonObject draft) {
        SpawnRule source = base == null ? SpawnRule.unrestricted() : base;
        JsonObject data = draft == null ? new JsonObject() : draft;

        RuleMode mode = source.mode();
        if (has(data, "mode", "spawnMode")) {
            mode = mode(text(data, "mode", "spawnMode"));
        }
        List<String> entities = has(data, "entities", "spawnEntities")
                ? strings(data, "entities", "spawnEntities")
                : source.entities();
        List<String> categories = has(data, "categories", "spawnCategories")
                ? strings(data, "categories", "spawnCategories")
                : source.categories();
        int maxPerChunk = has(data, "maxPerChunk")
                ? integer(data, "maxPerChunk", source.maxPerChunk())
                : source.maxPerChunk();
        int maxTotal = has(data, "maxTotal")
                ? integer(data, "maxTotal", source.maxTotal())
                : source.maxTotal();
        boolean blockNatural = flag(data, "blockNatural", source.blockNatural());
        boolean blockSpawnEggs = flag(data, "blockSpawnEggs", source.blockSpawnEggs());
        boolean blockSpawners = flag(data, "blockSpawners", source.blockSpawners());
        boolean blockCommands = flag(data, "blockCommands", source.blockCommands());
        boolean purgeIllegalOnLoad = flag(data, "purgeIllegalOnLoad", source.purgeIllegalOnLoad());
        boolean forceSpawn = flag(data, "forceSpawn", source.forceSpawn());

        SpawnRule merged = new SpawnRule(
                true,
                mode,
                entities,
                categories,
                maxPerChunk,
                maxTotal,
                blockNatural,
                blockSpawnEggs,
                blockSpawners,
                blockCommands,
                purgeIllegalOnLoad,
                forceSpawn
        );
        // `enabled` is never trusted from the draft: the client echoes the value
        // it read back, which is always `true` because only enabled rules are
        // listed. Deriving it from the merged rule is what makes a fully cleared
        // editor actually un-register the dimension, while a rule that still has
        // a cap or flag stays enabled (otherwise the setting would be inert).
        boolean enabled = restricted(merged);
        return new SpawnRule(
                enabled,
                merged.mode(),
                merged.entities(),
                merged.categories(),
                merged.maxPerChunk(),
                merged.maxTotal(),
                merged.blockNatural(),
                merged.blockSpawnEggs(),
                merged.blockSpawners(),
                merged.blockCommands(),
                merged.purgeIllegalOnLoad(),
                merged.forceSpawn()
        );
    }

    public static EnvironmentRule mergeEnvironment(EnvironmentRule base, JsonObject draft) {
        EnvironmentRule source = base == null ? EnvironmentRule.natural() : base;
        JsonObject data = draft == null ? new JsonObject() : draft;
        return new EnvironmentRule(
                flag(data, "lockTime", source.lockTime()),
                has(data, "fixedTime") ? longValue(data, "fixedTime", source.fixedTime()) : source.fixedTime(),
                flag(data, "lockWeather", source.lockWeather()),
                flag(data, "raining", source.raining()),
                flag(data, "thundering", source.thundering())
        );
    }

    /**
     * A source flag or cap only has an effect while the rule is enabled. The
     * flag is therefore derived from the merged rule instead of trusted from
     * the draft, which also keeps a fully cleared rule from staying managed.
     */
    public static boolean restricted(SpawnRule rule) {
        return rule.mode() != RuleMode.ALL
                || rule.maxPerChunk() > 0
                || rule.maxTotal() > 0
                || rule.blockNatural()
                || rule.blockSpawnEggs()
                || rule.blockSpawners()
                || rule.blockCommands()
                || rule.purgeIllegalOnLoad()
                || rule.forceSpawn();
    }

    private static RuleMode mode(String raw) {
        if (raw == null || raw.isBlank()) {
            return RuleMode.ALL;
        }
        try {
            return RuleMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("invalid rule mode: " + raw, error);
        }
    }

    private static boolean has(JsonObject data, String primary, String alias) {
        return present(data, primary) || present(data, alias);
    }

    private static boolean has(JsonObject data, String key) {
        return present(data, key);
    }

    private static boolean present(JsonObject data, String key) {
        return data.has(key) && !data.get(key).isJsonNull();
    }

    private static String text(JsonObject data, String primary, String alias) {
        String key = present(data, primary) ? primary : alias;
        return data.get(key).getAsString();
    }

    private static List<String> strings(JsonObject data, String primary, String alias) {
        String key = present(data, primary) ? primary : alias;
        return strings(data.get(key));
    }

    private static List<String> strings(JsonElement element) {
        List<String> result = new ArrayList<>();
        if (element == null || element.isJsonNull()) {
            return List.of();
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement entry : array) {
                if (entry != null && !entry.isJsonNull()) {
                    add(result, entry.getAsString());
                }
            }
            return List.copyOf(result);
        }
        for (String part : element.getAsString().split(",")) {
            add(result, part);
        }
        return List.copyOf(result);
    }

    private static void add(List<String> values, String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (!trimmed.isEmpty() && !values.contains(trimmed)) {
            values.add(trimmed);
        }
    }

    private static boolean flag(JsonObject data, String key, boolean fallback) {
        if (!present(data, key)) {
            return fallback;
        }
        JsonElement value = data.get(key);
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }
        return Boolean.parseBoolean(value.getAsString());
    }

    private static int integer(JsonObject data, String key, int fallback) {
        try {
            return Math.max(0, data.get(key).getAsInt());
        } catch (RuntimeException error) {
            return Math.max(0, fallback);
        }
    }

    private static long longValue(JsonObject data, String key, long fallback) {
        try {
            return data.get(key).getAsLong();
        } catch (RuntimeException error) {
            return fallback;
        }
    }
}
