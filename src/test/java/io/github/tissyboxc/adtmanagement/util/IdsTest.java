package io.github.tissyboxc.adtmanagement.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IdsTest {
    @Test
    void acceptsNamespacedResourceLocations() {
        assertTrue(Ids.isValid("alexscaves:primordial_caves"));
        assertTrue(Ids.isValid("minecraft:the_nether"));
        assertTrue(Ids.isValid("mymod:path.with_underscores-1"));
        assertEquals("alexscaves", Ids.namespace("alexscaves:primordial_caves"));
        assertEquals("primordial_caves", Ids.path("alexscaves:primordial_caves"));
    }

    @Test
    void rejectsMalformedOrUnsafeIds() {
        assertFalse(Ids.isValid(null));
        assertFalse(Ids.isValid(""));
        assertFalse(Ids.isValid("NoNamespace"));
        assertFalse(Ids.isValid("Upper:path"));
        assertFalse(Ids.isValid("mod:../escape"));
        assertFalse(Ids.isValid("mod:path:extra"));
        assertTrue(Ids.validate("mod:../escape").orElseThrow().contains("unsafe"));
        assertTrue(Ids.isValidFileSegment("dimension_01"));
        assertFalse(Ids.isValidFileSegment("../dimension"));
    }
}
