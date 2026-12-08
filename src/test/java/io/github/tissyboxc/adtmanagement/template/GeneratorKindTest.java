package io.github.tissyboxc.adtmanagement.template;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GeneratorKindTest {
    @Test
    void parsesTheBuiltInVoidLoader() {
        assertEquals(GeneratorKind.VOID, GeneratorKind.parse("void"));
        assertEquals(GeneratorKind.VOID, GeneratorKind.parse(" VOID "));
        assertEquals(GeneratorKind.NOISE, GeneratorKind.parse(""));
        assertEquals(GeneratorKind.NOISE, GeneratorKind.parse("not_a_generator"));
    }

    @Test
    void validatesOnlyKnownNames() {
        assertTrue(GeneratorKind.isKnown(null));
        assertTrue(GeneratorKind.isKnown("noise"));
        assertTrue(GeneratorKind.isKnown("FLAT"));
        assertTrue(GeneratorKind.isKnown("void"));
        assertFalse(GeneratorKind.isKnown("superflat"));
    }
}
