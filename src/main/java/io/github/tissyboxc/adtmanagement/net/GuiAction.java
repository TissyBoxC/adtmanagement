package io.github.tissyboxc.adtmanagement.net;

import java.util.Locale;
import java.util.Optional;

/**
 * Every mutation the management screen may request. Sharing one enum between
 * the client screen and the server handler means a new button can never be
 * wired to an action the server does not implement: the exhaustive switch in
 * {@code GuiService} stops compiling first.
 */
public enum GuiAction {
    SCAN,
    TEMPLATE_FROM_PLAYER,
    TEMPLATE_CREATE,
    TEMPLATE_CLONE,
    TEMPLATE_DELETE,
    TEMPLATE_VALIDATE,
    DIMENSION_CREATE,
    DIMENSION_DELETE,
    DIMENSION_TP,
    DIMENSION_PURGE,
    RULE_UPDATE;

    public String key() {
        return name();
    }

    public static Optional<GuiAction> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(value.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }
}
