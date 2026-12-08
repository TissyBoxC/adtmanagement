package io.github.tissyboxc.adtmanagement.net;

import java.util.Locale;

/**
 * Stable page identifiers shared by commands, payloads and the OWO screen.
 */
public enum GuiView {
    DASHBOARD,
    REGISTRY,
    SCAN,
    TEMPLATES,
    DIMENSIONS,
    RULES,
    AUDIT;

    public static GuiView parse(String value) {
        if (value == null || value.isBlank()) {
            return DASHBOARD;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return DASHBOARD;
        }
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
