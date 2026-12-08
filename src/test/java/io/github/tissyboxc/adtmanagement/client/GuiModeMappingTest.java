package io.github.tissyboxc.adtmanagement.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tissyboxc.adtmanagement.gui.TemplateDraft;
import org.junit.jupiter.api.Test;

/**
 * The GUI may display "whitelist / blacklist / unrestricted" in any language,
 * but the payload must always carry the stable RuleMode enum names. This test
 * pins that boundary without needing a live client.
 */
final class GuiModeMappingTest {
    @Test
    void localizedLabelsNeverLeakIntoThePayload() {
        assertEquals("ALLOW", TemplateDraft.normalizeMode("Whitelist"));
        assertEquals("DENY", TemplateDraft.normalizeMode("Blacklist"));
        assertEquals("ALL", TemplateDraft.normalizeMode("Unrestricted"));
    }

    @Test
    void screenModeLabelsUseTheSharedTranslationKeys() {
        assertEquals("gui.adtmanagement.mode.allow", AdtManagementScreen.modeKey("ALLOW"));
        assertEquals("gui.adtmanagement.mode.deny", AdtManagementScreen.modeKey("DENY"));
        assertEquals("gui.adtmanagement.mode.all", AdtManagementScreen.modeKey("ALL"));
    }
}
