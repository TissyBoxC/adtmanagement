package io.github.tissyboxc.adtmanagement.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class GuiActionTest {
    /**
     * The screen may only send actions this enum declares, and every declared
     * action must be handled by {@code GuiService.action} (whose switch is
     * exhaustive over the enum, so the compiler enforces the server side).
     */
    @Test
    void everyActionRoundTripsThroughItsKey() {
        for (GuiAction action : GuiAction.values()) {
            assertEquals(action, GuiAction.parse(action.key()).orElseThrow(),
                    "action key must parse back to itself: " + action.key());
            assertEquals(action, GuiAction.parse(action.key().toLowerCase(java.util.Locale.ROOT))
                    .orElseThrow(), "parsing must be case-insensitive");
        }
    }

    @Test
    void unknownOrBlankActionsAreRejected() {
        assertTrue(GuiAction.parse(null).isEmpty());
        assertTrue(GuiAction.parse("").isEmpty());
        assertTrue(GuiAction.parse("   ").isEmpty());
        assertTrue(GuiAction.parse("DROP_TABLE").isEmpty());
    }

    @Test
    void enumCoversEveryDocumentedGuiOperation() {
        Set<GuiAction> expected = EnumSet.of(
                GuiAction.SCAN,
                GuiAction.TEMPLATE_FROM_PLAYER,
                GuiAction.TEMPLATE_CREATE,
                GuiAction.TEMPLATE_CLONE,
                GuiAction.TEMPLATE_DELETE,
                GuiAction.TEMPLATE_VALIDATE,
                GuiAction.DIMENSION_CREATE,
                GuiAction.DIMENSION_DELETE,
                GuiAction.DIMENSION_TP,
                GuiAction.DIMENSION_PURGE,
                GuiAction.RULE_UPDATE
        );
        assertEquals(expected, EnumSet.allOf(GuiAction.class),
                "adding or removing a GUI action requires updating the client, the server switch and this test");
    }
}
