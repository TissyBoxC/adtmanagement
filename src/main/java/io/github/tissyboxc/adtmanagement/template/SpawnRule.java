package io.github.tissyboxc.adtmanagement.template;

import java.util.List;

public record SpawnRule(
        boolean enabled,
        RuleMode mode,
        List<String> entities,
        List<String> categories,
        int maxPerChunk,
        int maxTotal,
        boolean blockNatural,
        boolean blockSpawnEggs,
        boolean blockSpawners,
        boolean blockCommands,
        boolean purgeIllegalOnLoad,
        boolean forceSpawn
) {
    public SpawnRule {
        mode = mode == null ? RuleMode.ALL : mode;
        entities = entities == null ? List.of() : List.copyOf(entities);
        categories = categories == null ? List.of() : List.copyOf(categories);
        maxPerChunk = Math.max(0, maxPerChunk);
        maxTotal = Math.max(0, maxTotal);
    }

    /**
     * Backwards-compatible constructor for stored rules and callers that predate
     * the forced-spawn flag. Gson also uses the canonical constructor, so a
     * missing {@code forceSpawn} member reads as {@code false}.
     */
    public SpawnRule(
            boolean enabled,
            RuleMode mode,
            List<String> entities,
            List<String> categories,
            int maxPerChunk,
            int maxTotal,
            boolean blockNatural,
            boolean blockSpawnEggs,
            boolean blockSpawners,
            boolean blockCommands,
            boolean purgeIllegalOnLoad
    ) {
        this(enabled, mode, entities, categories, maxPerChunk, maxTotal,
                blockNatural, blockSpawnEggs, blockSpawners, blockCommands,
                purgeIllegalOnLoad, false);
    }

    public static SpawnRule unrestricted() {
        return new SpawnRule(
                false,
                RuleMode.ALL,
                List.of(),
                List.of(),
                0,
                0,
                false,
                false,
                false,
                false,
                false
        );
    }

    public static SpawnRule allowOnly(List<String> entities) {
        return new SpawnRule(
                true,
                RuleMode.ALLOW,
                entities,
                List.of(),
                0,
                0,
                false,
                false,
                false,
                false,
                false
        );
    }
}
