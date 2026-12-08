package io.github.tissyboxc.adtmanagement.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

final class ScanWriterTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void writesHumanReadableAndMachineReadableArtifacts() throws Exception {
        Path worldScanRoot = temporaryDirectory.resolve("world/scans");
        Path configScanRoot = temporaryDirectory.resolve("config/scans");
        ScanSnapshot snapshot = new ScanSnapshot(
                ScanSnapshot.CURRENT_SCHEMA,
                "20261201-120000Z-test1234",
                "2026-12-01T12:00:00Z",
                "2026-12-01T12:00:01Z",
                "1.21.1",
                "21.1.268",
                ScanFilter.ALL,
                List.of(
                        new ModDescriptor("minecraft", "Minecraft", "1.21.1", "mod"),
                        new ModDescriptor("alexscaves", "Alex's Caves", "2.0.0", "mod")
                ),
                List.of(
                        new RegistryEntryData(
                                "minecraft:worldgen/biome", "biomes", "Biomes / terrain",
                                "alexscaves:primordial_caves", "alexscaves", "primordial_caves",
                                "biome.alexscaves.primordial_caves",
                                List.of("alexscaves:primordial_caves"), "Biome"),
                        new RegistryEntryData(
                                "minecraft:entity_type", "entity_types", "Entity types",
                                "alexscaves:relicheirus", "alexscaves", "relicheirus",
                                "entity.alexscaves.relicheirus", List.of(), "EntityType"),
                        new RegistryEntryData(
                                "minecraft:worldgen/biome", "biomes", "Biomes / terrain",
                                "minecraft:plains", "minecraft", "plains",
                                "biome.minecraft.plains", List.of(), "Biome")
                ),
                List.of("synthetic warning")
        );

        ScanSummary summary = new ScanWriter(LoggerFactory.getLogger("test")).write(
                snapshot, worldScanRoot, configScanRoot
        );

        Path output = Path.of(summary.outputPath());
        assertTrue(Files.isRegularFile(output.resolve("summary.txt")));
        assertTrue(Files.isRegularFile(output.resolve("manifest.json")));
        assertTrue(Files.isRegularFile(output.resolve("report.html")));
        assertTrue(Files.isRegularFile(output.resolve("mods/alexscaves/OVERVIEW.txt")));
        assertTrue(Files.isRegularFile(output.resolve("mods/alexscaves/biomes.txt")));
        assertTrue(Files.isRegularFile(output.resolve("namespaces/alexscaves/biomes.txt")));
        assertTrue(Files.isRegularFile(output.resolve("namespaces/minecraft/OVERVIEW.txt")));
        assertTrue(Files.isRegularFile(output.resolve("registry/entity_types.txt")));
        assertTrue(Files.isRegularFile(worldScanRoot.resolve("latest.json")));
        assertTrue(Files.isRegularFile(configScanRoot.resolve("latest.txt")));

        String summaryText = Files.readString(output.resolve("summary.txt"), StandardCharsets.UTF_8);
        assertTrue(summaryText.contains("Entries        : 3"));
        assertTrue(summaryText.contains("Alex's Caves"));
        assertTrue(summaryText.contains("ALL SCANNED ENTRIES (3)"));
        assertTrue(summaryText.contains("minecraft:worldgen/biome\talexscaves:primordial_caves"));
        assertTrue(summaryText.contains("synthetic warning"));

        String biomeFile = Files.readString(output.resolve("mods/alexscaves/biomes.txt"), StandardCharsets.UTF_8);
        assertTrue(biomeFile.contains("alexscaves:primordial_caves"));
        assertTrue(biomeFile.contains("alexscaves:primordial_caves"));
        assertFalse(biomeFile.contains("minecraft:plains"));

        String manifest = Files.readString(output.resolve("manifest.json"), StandardCharsets.UTF_8);
        assertTrue(manifest.contains("\"totalEntries\": 3"));
        assertTrue(manifest.contains("\"sha256\""));
        assertFalse(manifest.contains(".tmp-"));
        JsonObject manifestJson = JsonParser.parseString(manifest).getAsJsonObject();
        JsonArray manifestFiles = manifestJson.getAsJsonArray("files");
        boolean containsIndex = false;
        for (JsonElement element : manifestFiles) {
            if ("index.json".equals(element.getAsJsonObject().get("path").getAsString())) {
                containsIndex = true;
                break;
            }
        }
        assertTrue(containsIndex, "manifest.files must include index.json");
        long diskFiles;
        try (var stream = Files.walk(output)) {
            diskFiles = stream.filter(Files::isRegularFile)
                    .filter(path -> !path.getFileName().toString().equals("manifest.json"))
                    .count();
        }
        assertEquals(diskFiles, manifestFiles.size(),
                "manifest.files must match the number of files on disk excluding manifest.json");
        String index = Files.readString(output.resolve("index.json"), StandardCharsets.UTF_8);
        assertTrue(index.contains(output.toAbsolutePath().normalize().toString().replace("\\", "\\\\")));
        assertEquals("20261201-120000Z-test1234", summary.scanId());
        assertEquals(2, summary.modCount());
        assertEquals(2, summary.namespaceCount());
        assertEquals(0, summary.unattributedEntryCount());
        assertEquals(1, summary.warningCount());
    }

    @Test
    void writesUnattributedBucketAndRawNamespaceView() throws Exception {
        Path worldScanRoot = temporaryDirectory.resolve("world-unattributed/scans");
        Path configScanRoot = temporaryDirectory.resolve("config-unattributed/scans");
        ScanSnapshot snapshot = new ScanSnapshot(
                ScanSnapshot.CURRENT_SCHEMA,
                "20261201-130000Z-unattr01",
                "2026-12-01T13:00:00Z",
                "2026-12-01T13:00:01Z",
                "1.21.1",
                "21.1.268",
                ScanFilter.ALL,
                List.of(new ModDescriptor("minecraft", "Minecraft", "1.21.1", "mod")),
                List.of(
                        new RegistryEntryData(
                                "minecraft:worldgen/biome", "biomes", "Biomes / terrain",
                                "minecraft:plains", "minecraft", "plains",
                                "biome.minecraft.plains", List.of(), "Biome"),
                        new RegistryEntryData(
                                "minecraft:worldgen/biome", "biomes", "Biomes / terrain",
                                "datapack_only:custom_biome", "datapack_only", "custom_biome",
                                "", List.of(), "Biome")
                ),
                List.of()
        );

        ScanSummary summary = new ScanWriter(LoggerFactory.getLogger("test")).write(
                snapshot, worldScanRoot, configScanRoot
        );

        Path output = Path.of(summary.outputPath());
        assertTrue(Files.isRegularFile(output.resolve("mods/minecraft/biomes.txt")));
        assertTrue(Files.isRegularFile(output.resolve("unattributed/OVERVIEW.txt")));
        assertTrue(Files.isRegularFile(output.resolve("unattributed/biomes.txt")));
        assertTrue(Files.isRegularFile(output.resolve("namespaces/datapack_only/biomes.txt")));

        String overview = Files.readString(output.resolve("unattributed/OVERVIEW.txt"), StandardCharsets.UTF_8);
        assertTrue(overview.contains("datapack_only"));
        assertTrue(overview.contains("does not expose the source pack"));
        String bucket = Files.readString(output.resolve("unattributed/biomes.txt"), StandardCharsets.UTF_8);
        assertTrue(bucket.contains("datapack_only:custom_biome"));
        assertFalse(bucket.contains("minecraft:plains"));

        assertEquals(1, summary.modCount());
        assertEquals(2, summary.namespaceCount());
        assertEquals(1, summary.unattributedEntryCount());
        assertEquals(Map.of("minecraft", 1), summary.modCounts());
        assertEquals(Map.of("datapack_only", 1), summary.unattributedNamespaceCounts());
    }

    @Test
    void platformNamespaceGetsItsOwnModBucket() throws Exception {
        Path worldScanRoot = temporaryDirectory.resolve("world-platform/scans");
        Path configScanRoot = temporaryDirectory.resolve("config-platform/scans");
        ScanSnapshot snapshot = new ScanSnapshot(
                ScanSnapshot.CURRENT_SCHEMA,
                "20261201-140000Z-platform",
                "2026-12-01T14:00:00Z",
                "2026-12-01T14:00:01Z",
                "1.21.1",
                "21.1.268",
                ScanFilter.ALL,
                List.of(new ModDescriptor("minecraft", "Minecraft", "1.21.1", "mod")),
                List.of(new RegistryEntryData(
                        "minecraft:command_argument_type", "command_argument_types",
                        "Command argument types", "brigadier:bool", "brigadier", "bool",
                        "", List.of(), "ArgumentTypeInfo")),
                List.of()
        );

        ScanSummary summary = new ScanWriter(LoggerFactory.getLogger("test")).write(
                snapshot, worldScanRoot, configScanRoot
        );

        Path output = Path.of(summary.outputPath());
        assertTrue(Files.isRegularFile(output.resolve("mods/brigadier/command_argument_types.txt")));
        assertTrue(Files.isRegularFile(output.resolve("mods/brigadier/OVERVIEW.txt")));
        assertTrue(Files.isRegularFile(output.resolve("namespaces/brigadier/command_argument_types.txt")));
        assertEquals(1, summary.modCount());
        assertEquals(1, summary.namespaceCount());
        assertEquals(Map.of("brigadier", 1), summary.modCounts());
    }
}
