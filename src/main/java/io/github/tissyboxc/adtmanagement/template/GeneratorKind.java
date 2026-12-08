package io.github.tissyboxc.adtmanagement.template;

public enum GeneratorKind {
    NOISE,
    FLAT,
    /**
     * Built-in all-air generator: no terrain, no carvers, no features, no
     * structures and no natural mob spawns. See {@code VoidChunkGenerator}.
     */
    VOID,
    /**
     * Built-in layered, Nether-shaped-but-not-Nether generator. The floor,
     * ceiling, border, liquid and ore layers are fully user configurable and
     * the generator performs no noise, feature or structure generation. See
     * {@code LayeredChunkGenerator}.
     */
    LAYERED;

    public static GeneratorKind parse(String value) {
        if (value == null || value.isBlank()) {
            return NOISE;
        }
        String normalized = value.trim().toUpperCase(java.util.Locale.ROOT);
        if (normalized.equals("CUSTOM_HELL") || normalized.equals("HELL")) {
            return LAYERED;
        }
        try {
            return valueOf(normalized);
        } catch (IllegalArgumentException ignored) {
            return NOISE;
        }
    }

    public static boolean isKnown(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String normalized = value.trim().toUpperCase(java.util.Locale.ROOT);
        if (normalized.equals("CUSTOM_HELL") || normalized.equals("HELL")) {
            return true;
        }
        for (GeneratorKind kind : values()) {
            if (kind.name().equals(normalized)) {
                return true;
            }
        }
        return false;
    }
}
