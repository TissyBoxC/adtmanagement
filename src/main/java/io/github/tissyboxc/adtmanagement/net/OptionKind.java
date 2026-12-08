package io.github.tissyboxc.adtmanagement.net;

import java.util.Locale;
import java.util.Optional;

/**
 * The registry-like catalogues that can be queried for a dropdown in the
 * management screen. The values are deliberately wire-stable: the client sends
 * one of these names and the server resolves it against the live registries.
 */
public enum OptionKind {
    BIOME("option.kind.biome"),
    ENTITY_TYPE("option.kind.entity_type"),
    DIMENSION_TYPE("option.kind.dimension_type"),
    NOISE_SETTINGS("option.kind.noise_settings"),
    STRUCTURE("option.kind.structure"),
    STRUCTURE_SET("option.kind.structure_set"),
    BLOCK("option.kind.block"),
    FLUID("option.kind.fluid"),
    MOB_CATEGORY("option.kind.mob_category"),
    DIMENSION("option.kind.dimension");

    private final String langKey;

    OptionKind(String langKey) {
        this.langKey = langKey;
    }

    public String langKey() {
        return langKey;
    }

    public static Optional<OptionKind> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        try {
            return Optional.of(valueOf(normalized));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }
}
