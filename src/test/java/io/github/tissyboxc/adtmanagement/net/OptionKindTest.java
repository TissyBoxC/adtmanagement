package io.github.tissyboxc.adtmanagement.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OptionKindTest {
    @Test
    void parsesEveryWireNameCaseInsensitively() {
        for (OptionKind kind : OptionKind.values()) {
            assertEquals(kind, OptionKind.parse(kind.name()).orElseThrow());
            assertEquals(kind, OptionKind.parse(kind.name().toLowerCase()).orElseThrow());
            assertEquals(kind, OptionKind.parse("  " + kind.name() + "  ").orElseThrow());
        }
    }

    @Test
    void rejectsUnknownAndBlankValues() {
        assertTrue(OptionKind.parse(null).isEmpty());
        assertTrue(OptionKind.parse("").isEmpty());
        assertTrue(OptionKind.parse("not_a_kind").isEmpty());
    }

    @Test
    void exposesStableTranslationKeys() {
        assertEquals("option.kind.biome", OptionKind.BIOME.langKey());
        assertEquals("option.kind.dimension_type", OptionKind.DIMENSION_TYPE.langKey());
        assertFalse(OptionKind.BLOCK.langKey().isBlank());
    }
}
