package io.github.tissyboxc.adtmanagement.gui;

import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import java.util.List;

/**
 * Small, data-only form payload accepted from the GUI. It is parsed with Gson
 * after the server has checked the action and permission and is then converted
 * into the authoritative DimensionTemplate model.
 */
public record TemplateDraft(
        String id,
        String displayName,
        String description,
        String dimensionType,
        long seed,
        String generator,
        String noiseSettings,
        String biomeMode,
        List<String> biomes,
        String structureMode,
        List<String> structures,
        List<String> structureSets,
        String spawnMode,
        List<String> spawnEntities,
        List<String> spawnCategories,
        int maxPerChunk,
        int maxTotal,
        boolean blockNatural,
        boolean blockSpawnEggs,
        boolean blockSpawners,
        boolean blockCommands,
        boolean purgeIllegalOnLoad,
        boolean lockTime,
        long fixedTime,
        boolean lockWeather,
        boolean raining,
        boolean thundering,
        boolean customSpawn,
        int spawnX,
        int spawnY,
        int spawnZ,
        float spawnYaw,
        LayeredGeneration layered,
        boolean forceSpawn,
        boolean forceStructures
) {
    public TemplateDraft {
        id = id == null ? "" : id.trim();
        displayName = displayName == null ? "" : displayName.trim();
        description = description == null ? "" : description.trim();
        dimensionType = dimensionType == null || dimensionType.isBlank()
                ? "minecraft:overworld" : dimensionType.trim();
        generator = generator == null ? "NOISE" : generator.trim().toUpperCase(java.util.Locale.ROOT);
        noiseSettings = noiseSettings == null || noiseSettings.isBlank()
                ? "minecraft:overworld" : noiseSettings.trim();
        biomeMode = biomeMode == null ? "FIXED" : biomeMode.trim().toUpperCase(java.util.Locale.ROOT);
        biomes = limited(biomes, 128);
        structureMode = normalizeMode(structureMode);
        structures = limited(structures, 256);
        structureSets = limited(structureSets, 256);
        spawnMode = normalizeMode(spawnMode);
        spawnEntities = limited(spawnEntities, 1024);
        spawnCategories = limited(spawnCategories, 32);
        maxPerChunk = Math.max(0, maxPerChunk);
        maxTotal = Math.max(0, maxTotal);
        fixedTime = Math.floorMod(fixedTime, 24000L);
        layered = layered == null ? LayeredGeneration.defaults() : layered;
        // forceSpawn / forceStructures are primitive booleans: Gson leaves them at
        // their default false when an older draft does not carry the members.
    }

    /**
     * Backwards-compatible constructor for callers and tests compiled against the
     * draft shape before the force flags existed.
     */
    public TemplateDraft(
            String id,
            String displayName,
            String description,
            String dimensionType,
            long seed,
            String generator,
            String noiseSettings,
            String biomeMode,
            List<String> biomes,
            String structureMode,
            List<String> structures,
            List<String> structureSets,
            String spawnMode,
            List<String> spawnEntities,
            List<String> spawnCategories,
            int maxPerChunk,
            int maxTotal,
            boolean blockNatural,
            boolean blockSpawnEggs,
            boolean blockSpawners,
            boolean blockCommands,
            boolean purgeIllegalOnLoad,
            boolean lockTime,
            long fixedTime,
            boolean lockWeather,
            boolean raining,
            boolean thundering,
            boolean customSpawn,
            int spawnX,
            int spawnY,
            int spawnZ,
            float spawnYaw,
            LayeredGeneration layered
    ) {
        this(id, displayName, description, dimensionType, seed, generator,
                noiseSettings, biomeMode, biomes, structureMode, structures,
                structureSets, spawnMode, spawnEntities, spawnCategories,
                maxPerChunk, maxTotal, blockNatural, blockSpawnEggs, blockSpawners,
                blockCommands, purgeIllegalOnLoad, lockTime, fixedTime, lockWeather,
                raining, thundering, customSpawn, spawnX, spawnY, spawnZ, spawnYaw,
                layered, false, false);
    }

    private static List<String> limited(List<String> values, int max) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(String::trim)
                .distinct()
                .limit(max)
                .toList();
    }

    /**
     * Normalizes the three-state rule mode used by both the spawn and
     * structure editors. The wire format stays the stable {@code ALLOW /
     * DENY / ALL} enum while the UI can speak "whitelist / blacklist /
     * unrestricted".
     */
    public static String normalizeMode(String raw) {
        if (raw == null || raw.isBlank()) {
            return "ALL";
        }
        return switch (raw.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "WHITELIST", "ALLOW", "ALLOWLIST" -> "ALLOW";
            case "BLACKLIST", "DENY", "DENYLIST" -> "DENY";
            default -> "ALL";
        };
    }

    public static String modeTranslationKey(String raw) {
        return switch (normalizeMode(raw)) {
            case "ALLOW" -> "gui.adtmanagement.mode.allow";
            case "DENY" -> "gui.adtmanagement.mode.deny";
            default -> "gui.adtmanagement.mode.all";
        };
    }
}
