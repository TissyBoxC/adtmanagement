package io.github.tissyboxc.adtmanagement.dimension;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.template.BiomeMode;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.slf4j.Logger;

/**
 * Development-only runtime proof. It is inert unless the dedicated server is
 * launched with {@code ADT_PROOF_DIR} set. The harness captures a template from
 * a fake player in the overworld, creates a dimension from it, verifies that a
 * respawn-bound player blocks deletion, unbinds that player, deletes the
 * dimension, and writes the observed JSON evidence.
 */
final class DevProofHarness {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TEMPLATE_ID = "adtproof:snapshot";
    private static final String DIMENSION_ID = "adtproof:snapshotdim";

    private DevProofHarness() {
    }

    static void schedule(
            MinecraftServer server,
            TemplateManager templates,
            DynamicDimensionService dimensions
    ) {
        String configured = System.getenv("ADT_PROOF_DIR");
        if (configured == null || configured.isBlank()) {
            return;
        }
        Path output = Path.of(configured).toAbsolutePath().normalize();
        LOGGER.info("[ADT-PROOF] scheduled; output={}", output);
        server.execute(() -> run(server, templates, dimensions, output));
    }

    private static void run(
            MinecraftServer server,
            TemplateManager templates,
            DynamicDimensionService dimensions,
            Path output
    ) {
        try {
            Files.createDirectories(output);
            ServerLevel overworld = server.overworld();
            BlockPos spawn = overworld.getSharedSpawnPos();
            FakePlayer player = new FakePlayer(
                    overworld,
                    new GameProfile(
                            UUID.nameUUIDFromBytes("adt-capture-player".getBytes(StandardCharsets.UTF_8)),
                            "CaptureProof"
                    )
            );
            player.setPos(spawn.getX() + 0.5D, spawn.getY() + 0.1D, spawn.getZ() + 0.5D);
            player.setYRot(123.5F);

            JsonObject capture = captureProof(server, templates, player);
            write(output.resolve("capture-proof.json"), capture);

            JsonObject deletion = deleteProof(server, dimensions, player);
            write(output.resolve("delete-proof.json"), deletion);

            boolean captureOk = capture.get("allMatch").getAsBoolean();
            boolean deleteOk = deletion.get("allPassed").getAsBoolean();
            writeEvidence(output, capture, deletion, captureOk && deleteOk);
            LOGGER.info("[ADT-PROOF] captureAllMatch={} deleteAllPassed={}", captureOk, deleteOk);
            if (!captureOk || !deleteOk) {
                throw new IllegalStateException("Runtime proof checks failed");
            }
        } catch (Throwable error) {
            LOGGER.error("[ADT-PROOF] failed", error);
            writeFailure(output, error);
        } finally {
            Thread stopper = new Thread(() -> {
                try {
                    Thread.sleep(1_500L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                server.halt(false);
            }, "adt-proof-halt");
            stopper.setDaemon(true);
            stopper.start();
        }
    }

    private static JsonObject captureProof(
            MinecraftServer server,
            TemplateManager templates,
            FakePlayer player
    ) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        Holder<Biome> currentBiome = level.getBiome(pos);
        String currentBiomeId = currentBiome.unwrapKey()
                .map(key -> key.location().toString())
                .orElseThrow(() -> new IllegalStateException("Current biome has no key"));

        AdtResult<DimensionTemplate> captured = templates.createFromPlayer(TEMPLATE_ID, player);
        if (captured.isFailure()) {
            throw new IllegalStateException("Template capture failed: "
                    + captured.errorCode() + ": " + captured.errorMessage());
        }
        DimensionTemplate template = captured.value();

        ChunkGenerator generator = level.getChunkSource().getGenerator();
        String actualDimensionType = level.dimensionTypeRegistration().unwrapKey()
                .map(key -> key.location().toString())
                .orElse(null);
        GeneratorKind actualKind;
        String actualNoiseSettings;
        if (generator instanceof NoiseBasedChunkGenerator noise) {
            actualKind = GeneratorKind.NOISE;
            actualNoiseSettings = noise.generatorSettings().unwrapKey()
                    .map(key -> key.location().toString())
                    .orElse(null);
        } else if (generator instanceof FlatLevelSource) {
            actualKind = GeneratorKind.FLAT;
            actualNoiseSettings = "minecraft:overworld";
        } else {
            throw new IllegalStateException("Unsupported generator " + generator.getClass().getName());
        }

        TreeSet<String> actualBiomes = new TreeSet<>();
        for (Holder<Biome> holder : generator.getBiomeSource().possibleBiomes()) {
            holder.unwrapKey().map(key -> key.location().toString()).ifPresent(actualBiomes::add);
        }
        actualBiomes.add(currentBiomeId);

        TreeSet<String> actualStructureSets = new TreeSet<>();
        TreeSet<String> actualStructures = new TreeSet<>();
        for (Holder<StructureSet> holder : level.getChunkSource().getGeneratorState().possibleStructureSets()) {
            holder.unwrapKey().map(key -> key.location().toString()).ifPresent(actualStructureSets::add);
            for (StructureSet.StructureSelectionEntry entry : holder.value().structures()) {
                entry.structure().unwrapKey()
                        .map(key -> key.location().toString())
                        .ifPresent(actualStructures::add);
            }
        }

        TreeSet<String> actualSpawnEntities = new TreeSet<>();
        MobSpawnSettings spawnSettings = currentBiome.value().getMobSettings();
        for (MobCategory category : MobCategory.values()) {
            for (MobSpawnSettings.SpawnerData data : spawnSettings.getMobs(category).unwrap()) {
                actualSpawnEntities.add(BuiltInRegistries.ENTITY_TYPE.getKey(data.type).toString());
            }
        }

        JsonArray checks = new JsonArray();
        boolean allMatch = true;
        allMatch &= check(checks, "dimensionType", actualDimensionType, template.dimensionType(),
                java.util.Objects.equals(actualDimensionType, template.dimensionType()));
        allMatch &= check(checks, "generator", actualKind.name(), template.generatorType().name(),
                actualKind == template.generatorType());
        allMatch &= check(checks, "noiseSettings", actualNoiseSettings, template.noiseSettings(),
                java.util.Objects.equals(actualNoiseSettings, template.noiseSettings()));
        allMatch &= check(checks, "biomes", actualBiomes, template.biomes(),
                actualBiomes.equals(new TreeSet<>(template.biomes())));
        BiomeMode expectedBiomeMode = actualBiomes.size() == 1
                ? BiomeMode.FIXED
                : BiomeMode.CHECKERBOARD;
        allMatch &= check(checks, "biomeMode", expectedBiomeMode.name(), template.biomeMode().name(),
                expectedBiomeMode == template.biomeMode());
        allMatch &= check(checks, "structureSets", actualStructureSets, template.structures().structureSets(),
                actualStructureSets.equals(new TreeSet<>(template.structures().structureSets())));
        allMatch &= check(checks, "structures", actualStructures, template.structures().structures(),
                actualStructures.equals(new TreeSet<>(template.structures().structures())));
        boolean expectedSpawnEnabled = !actualSpawnEntities.isEmpty();
        boolean spawnMatch = template.spawn().enabled() == expectedSpawnEnabled
                && (!expectedSpawnEnabled
                || actualSpawnEntities.equals(new TreeSet<>(template.spawn().entities())));
        allMatch &= check(checks, "spawnRule",
                expectedSpawnEnabled ? "ALLOW:" + actualSpawnEntities : "ALL(unrestricted)",
                template.spawn().enabled() ? "ALLOW:" + template.spawn().entities() : "ALL(unrestricted)",
                spawnMatch);
        boolean spawnPointMatch = template.spawnPoint().enabled()
                && template.spawnPoint().x() == pos.getX()
                && template.spawnPoint().y() == pos.getY()
                && template.spawnPoint().z() == pos.getZ()
                && Math.abs(template.spawnPoint().yaw() - player.getYRot()) < 1.0E-4F;
        allMatch &= check(checks, "spawnPoint",
                List.of(pos.getX(), pos.getY(), pos.getZ(), player.getYRot()),
                List.of(template.spawnPoint().x(), template.spawnPoint().y(),
                        template.spawnPoint().z(), template.spawnPoint().yaw()),
                spawnPointMatch);
        allMatch &= check(checks, "seed", level.getSeed(), template.seed(),
                level.getSeed() == template.seed());
        allMatch &= check(checks, "environmentLock",
                "time=false,weather=false",
                "time=" + template.environment().lockTime()
                        + ",weather=" + template.environment().lockWeather(),
                !template.environment().lockTime() && !template.environment().lockWeather());

        JsonObject actual = new JsonObject();
        actual.addProperty("dimension", level.dimension().location().toString());
        actual.addProperty("generatorClass", generator.getClass().getName());
        actual.addProperty("dimensionType", actualDimensionType);
        actual.addProperty("generator", actualKind.name());
        actual.addProperty("noiseSettings", actualNoiseSettings);
        actual.add("biomes", GSON.toJsonTree(actualBiomes));
        actual.add("structureSets", GSON.toJsonTree(actualStructureSets));
        actual.add("structures", GSON.toJsonTree(actualStructures));
        actual.add("spawnEntities", GSON.toJsonTree(actualSpawnEntities));
        actual.add("spawnPoint", GSON.toJsonTree(List.of(
                pos.getX(), pos.getY(), pos.getZ(), player.getYRot())));
        actual.addProperty("seed", level.getSeed());
        actual.addProperty("raining", level.isRaining());
        actual.addProperty("thundering", level.isThundering());
        actual.addProperty("dayTime", level.getDayTime());

        JsonObject playerJson = new JsonObject();
        playerJson.addProperty("name", player.getGameProfile().getName());
        playerJson.addProperty("dimension", level.dimension().location().toString());
        playerJson.add("blockPosition", GSON.toJsonTree(List.of(pos.getX(), pos.getY(), pos.getZ())));
        playerJson.addProperty("yaw", player.getYRot());
        playerJson.addProperty("currentBiome", currentBiomeId);

        JsonObject root = new JsonObject();
        root.addProperty("proof", "capture-from-player");
        root.addProperty("generatedAt", Instant.now().toString());
        root.addProperty("templateId", TEMPLATE_ID);
        root.add("player", playerJson);
        root.add("template", GSON.toJsonTree(template));
        root.add("actual", actual);
        root.add("checks", checks);
        root.addProperty("allMatch", allMatch);
        JsonArray limitations = new JsonArray();
        limitations.add("Biomes are every biome the active biome source reports, plus the player's current biome.");
        limitations.add("Structure ids are the union of structure entries in the generator state's possible structure sets.");
        limitations.add("Spawn entities come from the player's biome MobSpawnSettings; an empty table is recorded as unrestricted.");
        limitations.add("Spawn point is the player's block position and yaw; environment is natural (no time/weather lock).");
        root.add("limitations", limitations);
        return root;
    }

    private static JsonObject deleteProof(
            MinecraftServer server,
            DynamicDimensionService dimensions,
            FakePlayer player
    ) throws Exception {
        Path worldRoot = server.getWorldPath(LevelResource.ROOT);
        Path descriptor = worldRoot.resolve("adtmanagement/dimensions/adtproof/snapshotdim.json").normalize();
        Path dataPath = DynamicDimensionService.dimensionDataPath(worldRoot, DIMENSION_ID);
        if (dataPath == null) {
            throw new IllegalStateException("Could not resolve dimension data path");
        }
        ResourceKey<Level> key = TemplateManager.levelKey(DIMENSION_ID);

        AdtResult<DimensionSummary> created = dimensions.createFromTemplate(
                DIMENSION_ID,
                TEMPLATE_ID,
                player,
                false
        );
        if (created.isFailure()) {
            throw new IllegalStateException("Dimension creation failed: "
                    + created.errorCode() + ": " + created.errorMessage());
        }

        boolean dataSeeded = false;
        if (!Files.exists(dataPath)) {
            Files.createDirectories(dataPath);
            dataSeeded = true;
        }
        Files.writeString(dataPath.resolve("proof-marker.txt"),
                "synthetic proof marker; the production cleanup must remove this directory\n",
                StandardCharsets.UTF_8);
        dataSeeded = true;

        boolean descriptorExistsBefore = Files.exists(descriptor);
        boolean dataExistsBefore = Files.exists(dataPath);
        boolean accessorAvailable = dimensions.template(DIMENSION_ID).isPresent()
                && dimensions.environment(DIMENSION_ID).isPresent();

        PlayerList playerList = server.getPlayerList();
        Field playersField = PlayerList.class.getDeclaredField("players");
        playersField.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<ServerPlayer> online = (List<ServerPlayer>) playersField.get(playerList);
        online.add(player);
        boolean playerAdded = false;
        try {
            ServerLevel dimension = dimensions.level(DIMENSION_ID)
                    .orElseThrow(() -> new IllegalStateException("Created dimension is not loaded"));
            player.setRespawnPosition(
                    dimension.dimension(),
                    dimension.getSharedSpawnPos(),
                    0.0F,
                    true,
                    false
            );
            playerAdded = true;
            boolean respawnBound = player.getRespawnDimension().equals(key);

            AdtResult<String> refused = dimensions.delete(DIMENSION_ID, true);
            boolean refusalOk = refused.isFailure()
                    && "respawn_bound".equals(refused.errorCode())
                    && refused.errorMessage().contains(player.getGameProfile().getName());
            boolean survivedRefusal = dimensions.isManaged(key)
                    && server.getLevel(key) != null
                    && Files.exists(descriptor)
                    && Files.exists(dataPath);

            player.setRespawnPosition(Level.OVERWORLD, null, 0.0F, false, false);
            boolean unbound = player.getRespawnDimension().equals(Level.OVERWORLD);

            AdtResult<String> deleted = dimensions.delete(DIMENSION_ID, true);
            boolean deleteOk = deleted.isSuccess();
            boolean descriptorGone = !Files.exists(descriptor);
            boolean dataGone = !Files.exists(dataPath);
            boolean levelGone = server.getLevel(key) == null;
            boolean unmanaged = !dimensions.isManaged(key);
            boolean accessorCleared = dimensions.template(DIMENSION_ID).isEmpty()
                    && dimensions.environment(DIMENSION_ID).isEmpty();

            JsonArray checks = new JsonArray();
            boolean allPassed = true;
            allPassed &= check(checks, "created", true, created.isSuccess(), created.isSuccess());
            allPassed &= check(checks, "descriptorExistsBefore", true, descriptorExistsBefore,
                    descriptorExistsBefore);
            allPassed &= check(checks, "dataExistsBefore", true, dataExistsBefore, dataExistsBefore);
            allPassed &= check(checks, "readOnlyAccessors", true, accessorAvailable, accessorAvailable);
            allPassed &= check(checks, "respawnBound", true, respawnBound, respawnBound);
            allPassed &= check(checks, "refusalCode", "respawn_bound", refused.errorCode(), refusalOk);
            allPassed &= check(checks, "stillLoadedAfterRefusal", true, survivedRefusal, survivedRefusal);
            allPassed &= check(checks, "unbound", true, unbound, unbound);
            allPassed &= check(checks, "deleteSucceeded", true, deleteOk, deleteOk);
            allPassed &= check(checks, "descriptorGone", true, descriptorGone, descriptorGone);
            allPassed &= check(checks, "dataGone", true, dataGone, dataGone);
            allPassed &= check(checks, "serverLevelGone", true, levelGone, levelGone);
            allPassed &= check(checks, "unmanaged", true, unmanaged, unmanaged);
            allPassed &= check(checks, "accessorsCleared", true, accessorCleared, accessorCleared);

            JsonObject root = new JsonObject();
            root.addProperty("proof", "safe-dimension-delete");
            root.addProperty("generatedAt", Instant.now().toString());
            root.addProperty("dimensionId", DIMENSION_ID);
            root.addProperty("dataSeededByProof", dataSeeded);
            root.addProperty("descriptorPath", descriptor.toString());
            root.addProperty("dataPath", dataPath.toString());
            root.addProperty("refusalCode", refused.errorCode());
            root.addProperty("refusalMessage", refused.errorMessage());
            root.addProperty("deleteResult", deleted.isFailure() ? deleted.errorCode() : "success");
            root.addProperty("deleteMessage", deleted.isFailure() ? deleted.errorMessage() : "");
            root.add("checks", checks);
            root.addProperty("allPassed", allPassed);
            JsonArray limitations = new JsonArray();
            limitations.add("A FakePlayer is inserted into PlayerList.players via reflection for respawn-bound testing; "
                    + "no network player is required.");
            limitations.add("The proof writes a marker under the target dimension data directory before deletion so "
                    + "the cleanup is observable even when no chunk has been generated.");
            root.add("limitations", limitations);
            return root;
        } finally {
            if (playerAdded) {
                online.remove(player);
            }
        }
    }

    private static boolean check(
            JsonArray checks,
            String field,
            Object expected,
            Object actual,
            boolean match
    ) {
        JsonObject check = new JsonObject();
        check.addProperty("field", field);
        check.add("expected", GSON.toJsonTree(expected));
        check.add("actual", GSON.toJsonTree(actual));
        check.addProperty("match", match);
        checks.add(check);
        return match;
    }

    private static void write(Path path, JsonObject value) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(value), StandardCharsets.UTF_8);
    }

    private static void writeFailure(Path output, Throwable error) {
        try {
            JsonObject failure = new JsonObject();
            failure.addProperty("generatedAt", Instant.now().toString());
            failure.addProperty("error", error.getClass().getName());
            failure.addProperty("message", String.valueOf(error.getMessage()));
            write(output.resolve("proof-error.json"), failure);
        } catch (Throwable ignored) {
            LOGGER.warn("[ADT-PROOF] could not write failure evidence", ignored);
        }
    }

    private static void writeEvidence(
            Path output,
            JsonObject capture,
            JsonObject deletion,
            boolean passed
    ) throws IOException {
        StringBuilder text = new StringBuilder();
        text.append("# ADT Management runtime proof\n\n");
        text.append("- generatedAt: `").append(Instant.now()).append("`\n");
        text.append("- captureAllMatch: `").append(capture.get("allMatch").getAsBoolean()).append("`\n");
        text.append("- deleteAllPassed: `").append(deletion.get("allPassed").getAsBoolean()).append("`\n");
        text.append("- overallPassed: `").append(passed).append("`\n\n");
        text.append("## Capture\n\n");
        JsonObject template = capture.getAsJsonObject("template");
        text.append("- dimensionType: `").append(template.get("dimensionType").getAsString()).append("`\n");
        text.append("- generator: `").append(template.get("generatorType").getAsString())
                .append("` / `").append(template.get("noiseSettings").getAsString()).append("`\n");
        text.append("- biomeMode: `").append(template.get("biomeMode").getAsString())
                .append("` with ").append(template.getAsJsonArray("biomes").size()).append(" biomes\n");
        text.append("- structureSets: `").append(template.getAsJsonObject("structures")
                .getAsJsonArray("structureSets").size()).append("`\n");
        text.append("- spawn entities: `").append(template.getAsJsonObject("spawn")
                .getAsJsonArray("entities").size()).append("`\n");
        text.append("- spawnPoint: `").append(template.getAsJsonObject("spawnPoint")).append("`\n\n");
        text.append("## Delete\n\n");
        text.append("- refusal code: `").append(deletion.get("refusalCode").getAsString()).append("`\n");
        text.append("- delete result: `").append(deletion.get("deleteResult").getAsString()).append("`\n");
        text.append("- descriptor path: `").append(deletion.get("descriptorPath").getAsString()).append("`\n");
        text.append("- data path: `").append(deletion.get("dataPath").getAsString()).append("`\n\n");
        text.append("Both JSON files contain per-field expected/actual values and the limitations list.\n");
        text.append("The server log captured by the surrounding Gradle invocation contains `[ADT-PROOF]` lines.\n");
        Files.writeString(output.resolve("evidence.md"), text.toString(), StandardCharsets.UTF_8);
    }
}
