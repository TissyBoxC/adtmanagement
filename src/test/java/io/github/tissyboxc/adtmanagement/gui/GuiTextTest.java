package io.github.tissyboxc.adtmanagement.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

final class GuiTextTest {
    @Test
    void keysKeepTheStablePrefix() {
        assertEquals("gui.adtmanagement.action.rule_updated", GuiText.key("action.rule_updated"));
    }

    @Test
    void onlyPrefixedStringsAreTreatedAsKeys() {
        assertTrue(GuiText.isKey("gui.adtmanagement.status.loading"));
        assertFalse(GuiText.isKey("minecraft:zombie"));
        assertFalse(GuiText.isKey(null));
    }

    @Test
    void aKeyWithoutArgumentsHasNoArgumentList() {
        assertEquals(List.of(), GuiText.arguments("gui.adtmanagement.status.loading"));
    }

    @Test
    void encodedArgumentsKeepTheirOrderAndValues() {
        String encoded = GuiText.tr("action.purged", 3, "adt:test");

        assertEquals(List.of("3", "adt:test"), GuiText.arguments(encoded));
    }

    @Test
    void plainTextStaysLiteral() {
        assertEquals("minecraft:zombie", GuiText.component("minecraft:zombie").getString());
    }

    @Test
    void encodedKeyBecomesATranslatableComponent() {
        assertInstanceOf(TranslatableContents.class,
                GuiText.component(GuiText.tr("action.purged", 1, "adt:x")).getContents());
    }

    @Test
    void plainFormIsReadableForTheAuditLog() {
        assertEquals("action.purged 3 adt:x", GuiText.plain(GuiText.tr("action.purged", 3, "adt:x")));
        assertEquals("status.loading", GuiText.plain("gui.adtmanagement.status.loading"));
        assertEquals("not localised", GuiText.plain("not localised"));
    }

    @Test
    void nestedKeysBecomeTranslatableArguments() {
        String encoded = GuiText.tr("row.rule.subtitle",
                "DENY", GuiText.tr("value.enabled"), 0);

        TranslatableContents contents = assertInstanceOf(TranslatableContents.class,
                GuiText.component(encoded).getContents());
        Object[] args = contents.getArgs();

        assertEquals(3, args.length);
        assertEquals("DENY", args[0]);
        TranslatableContents nested = assertInstanceOf(TranslatableContents.class,
                assertInstanceOf(Component.class, args[1]).getContents());
        assertEquals("gui.adtmanagement.value.enabled", nested.getKey());
        assertEquals("0", args[2]);
    }

    @Test
    void nestedKeysAreFlattenedForTheAuditLog() {
        assertEquals("row.rule.subtitle DENY value.enabled 0",
                GuiText.plain(GuiText.tr("row.rule.subtitle",
                        "DENY", GuiText.tr("value.enabled"), 0)));
    }
}
