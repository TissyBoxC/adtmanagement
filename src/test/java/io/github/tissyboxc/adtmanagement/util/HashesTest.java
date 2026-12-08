package io.github.tissyboxc.adtmanagement.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HashesTest {
    @Test
    void sha256IsStableAndDifferentForDifferentInputs() {
        String empty = Hashes.sha256("");
        String abc = Hashes.sha256("abc");
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", empty);
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", abc);
        assertNotEquals(empty, abc);
        assertTrue(empty.matches("[0-9a-f]{64}"));
    }

    @Test
    void byteAndStringHashesAgree() {
        assertEquals(Hashes.sha256("dimension"), Hashes.sha256("dimension".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
}
