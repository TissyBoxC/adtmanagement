package io.github.tissyboxc.adtmanagement.dimension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The built-in "hell-like" dimension type must stay visually enclosed while
 * keeping overworld mechanics: beds do not explode, water is placeable and
 * only overworld materials are infinitely flammable.
 */
final class CustomHellDimensionTypeTest {
    @Test
    void customHellKeepsOverworldMechanics() throws IOException {
        JsonObject json = read();

        assertFalse(json.get("ultrawarm").getAsBoolean(), "ultrawarm would evaporate water");
        assertTrue(json.get("bed_works").getAsBoolean(), "beds explode when bed_works is false");
        assertTrue(json.get("has_ceiling").getAsBoolean(), "the dimension must be enclosed at the top");
        assertFalse(json.get("has_skylight").getAsBoolean());
        assertFalse(json.get("natural").getAsBoolean());
        assertFalse(json.get("piglin_safe").getAsBoolean(),
                "piglins must not get the Nether's safe treatment");
        assertFalse(json.get("respawn_anchor_works").getAsBoolean(),
                "respawn anchors must stay inactive outside the Nether");
        assertFalse(json.get("has_raids").getAsBoolean());
        assertEquals("#minecraft:infiniburn_overworld", json.get("infiniburn").getAsString());
        assertEquals("minecraft:overworld", json.get("effects").getAsString());
        assertEquals(0, json.get("min_y").getAsInt());
        assertEquals(256, json.get("height").getAsInt());
    }

    private static JsonObject read() throws IOException {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(
                    "src/main/resources/data/adtmanagement/dimension_type/custom_hell.json");
            if (Files.isRegularFile(candidate)) {
                try (Reader reader = Files.newBufferedReader(candidate, StandardCharsets.UTF_8)) {
                    return JsonParser.parseReader(reader).getAsJsonObject();
                }
            }
            current = current.getParent();
        }
        throw new IOException("custom_hell.json not found");
    }
}
