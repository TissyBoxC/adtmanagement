package io.github.tissyboxc.adtmanagement.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Both language files must ship exactly the same keys, otherwise a client
 * falls back to a raw {@code gui.adtmanagement.*} key or, worse, to Chinese.
 */
final class LangKeysTest {
    private static final String ROOT = "assets/adtmanagement/lang";
    private static final List<String> VIEWS = List.of(
            "dashboard", "registry", "scan", "templates", "dimensions", "rules", "audit");

    @Test
    void chineseAndEnglishFilesDefineTheSameKeys() throws IOException {
        Set<String> chinese = keys("zh_cn.json");
        Set<String> english = keys("en_us.json");

        Set<String> missingInEnglish = new TreeSet<>(chinese);
        missingInEnglish.removeAll(english);
        Set<String> missingInChinese = new TreeSet<>(english);
        missingInChinese.removeAll(chinese);

        assertTrue(missingInEnglish.isEmpty(), "keys missing from en_us.json: " + missingInEnglish);
        assertTrue(missingInChinese.isEmpty(), "keys missing from zh_cn.json: " + missingInChinese);
        assertFalse(chinese.isEmpty());
    }

    @Test
    void everyViewKeepsItsLabelAndDescription() throws IOException {
        Set<String> chinese = keys("zh_cn.json");
        for (String view : VIEWS) {
            assertTrue(chinese.contains("gui.adtmanagement.view." + view + ".label"),
                    "missing label for view " + view);
            assertTrue(chinese.contains("gui.adtmanagement.view." + view + ".description"),
                    "missing description for view " + view);
        }
    }

    @Test
    void everyValueIsNonEmpty() throws IOException {
        JsonObject chinese = read("zh_cn.json");
        for (String key : chinese.keySet()) {
            assertFalse(chinese.get(key).getAsString().isEmpty(), "empty zh_cn value for " + key);
        }
        JsonObject english = read("en_us.json");
        for (String key : english.keySet()) {
            assertFalse(english.get(key).getAsString().isEmpty(), "empty en_us value for " + key);
        }
    }

    /**
     * The two language files agreeing with each other is not enough: a key that
     * the server emits but neither file defines renders as the raw key in game.
     * Every {@code field("...")} in {@code GuiService} is displayed through
     * {@code gui.adtmanagement.detail.<key>}, so all of them must exist.
     */
    @Test
    void everyDetailFieldEmittedByTheServerHasATranslation() throws IOException {
        Path service = locateSource("src/main/java/io/github/tissyboxc/adtmanagement/gui/GuiService.java");
        assertNotNull(service, "GuiService.java must be reachable from the test working directory");
        String source = Files.readString(service, StandardCharsets.UTF_8);

        Set<String> emitted = new LinkedHashSet<>();
        Matcher matcher = Pattern.compile("field\\(\"([A-Za-z0-9_]+)\"").matcher(source);
        while (matcher.find()) {
            emitted.add("gui.adtmanagement.detail." + matcher.group(1));
        }
        assertFalse(emitted.isEmpty(), "no field(...) keys were found; the scan pattern is stale");

        Set<String> chinese = keys("zh_cn.json");
        Set<String> english = keys("en_us.json");
        Set<String> missingChinese = new TreeSet<>();
        Set<String> missingEnglish = new TreeSet<>();
        for (String key : emitted) {
            if (!chinese.contains(key)) {
                missingChinese.add(key);
            }
            if (!english.contains(key)) {
                missingEnglish.add(key);
            }
        }

        assertTrue(missingChinese.isEmpty(), "detail keys missing from zh_cn.json: " + missingChinese);
        assertTrue(missingEnglish.isEmpty(), "detail keys missing from en_us.json: " + missingEnglish);
    }

    private static Set<String> keys(String file) throws IOException {
        return new TreeSet<>(read(file).keySet());
    }

    private static JsonObject read(String file) throws IOException {
        Path source = locate(file);
        if (source != null) {
            try (Reader reader = Files.newBufferedReader(source, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
        try (InputStream stream = LangKeysTest.class.getResourceAsStream("/" + ROOT + "/" + file)) {
            assertNotNull(stream, "missing resource " + ROOT + "/" + file);
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    /**
     * Gradle runs tests with the project directory as working directory, but a
     * manual IDE run may not, so walk up until the resource tree is found.
     */
    private static Path locate(String file) {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve("src/main/resources").resolve(ROOT).resolve(file);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return null;
    }

    private static Path locateSource(String relative) {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relative);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        return null;
    }
}
