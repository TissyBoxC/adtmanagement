package io.github.tissyboxc.adtmanagement.dimension;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.EnvironmentRule;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.SpawnPoint;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import io.github.tissyboxc.adtmanagement.template.TemplateValidationReport;
import io.github.tissyboxc.adtmanagement.util.Hashes;
import io.github.tissyboxc.adtmanagement.util.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ForcedChunksSavedData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;
import org.slf4j.Logger;

public final class DynamicDimensionService {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private final TemplateManager templates;
    private final DimensionRuleEngine rules;
    private final Logger logger;
    private final Map<String, ManagedDimension> managed = new ConcurrentHashMap<>();
    /**
     * Descriptors that exist on disk but whose restore failed. Keyed by dimension id so
     * {@link #list()} can label them as unavailable instead of "已保存/可用" (P2-4).
     */
    private final Map<String, String> loadFailures = new ConcurrentHashMap<>();
    private volatile Consumer<String> deletionListener = dimensionId -> {
    };
    private volatile MinecraftServer server;
    private volatile Path root;

    public DynamicDimensionService(
            TemplateManager templates,
            DimensionRuleEngine rules,
            Logger logger
    ) {
        this.templates = templates;
        this.rules = rules;
        this.logger = logger;
    }

    public void attachServer(MinecraftServer server) {
        managed.values().forEach(value -> unloadLevel(value.level()));
        managed.clear();
        loadFailures.clear();
        rules.clear();
        this.server = server;
        this.root = server.getWorldPath(LevelResource.ROOT).resolve("adtmanagement/dimensions");
    }

    /**
     * Registers the cache-invalidation hook used by the forced-content service
     * after a managed dimension has been removed.
     */
    public void onDeleted(Consumer<String> listener) {
        deletionListener = listener == null ? dimensionId -> {
        } : listener;
    }

    public boolean isManaged(ResourceKey<Level> dimension) {
        return managed.containsKey(dimension.location().toString());
    }

    public Optional<ServerLevel> level(String dimensionId) {
        ManagedDimension value = managed.get(dimensionId);
        return value == null ? Optional.empty() : Optional.of(value.level());
    }

    /**
     * Resolves a dimension that is currently loaded, whether it is managed by
     * ADT or a built-in/modded server level such as {@code minecraft:overworld}.
     * The managed-only {@link #level(String)} remains the safe variant used by
     * purge and descriptor operations.
     */
    public Optional<ServerLevel> resolveLevel(String dimensionId) {
        ManagedDimension value = managed.get(dimensionId);
        if (value != null) {
            return Optional.of(value.level());
        }
        MinecraftServer currentServer = server;
        if (currentServer == null || !Ids.isValid(dimensionId)) {
            return Optional.empty();
        }
        try {
            ResourceKey<Level> key = ResourceKey.create(
                    Registries.DIMENSION,
                    ResourceLocation.parse(dimensionId)
            );
            return Optional.ofNullable(currentServer.getLevel(key));
        } catch (RuntimeException error) {
            logger.warn("Could not resolve dimension {}", dimensionId, error);
            return Optional.empty();
        }
    }

    /**
     * Side-effect free snapshot of the managed record's template. Used by the
     * GUI to prefill a rule editor without mutating or reloading the dimension.
     */
    public Optional<DimensionTemplate> template(String dimensionId) {
        ManagedDimension value = managed.get(dimensionId);
        if (value == null || value.record() == null || value.record().template() == null) {
            return Optional.empty();
        }
        return Optional.of(value.record().template());
    }

    /**
     * Side-effect free snapshot of the managed dimension's environment rule.
     */
    public Optional<EnvironmentRule> environment(String dimensionId) {
        return template(dimensionId).map(DimensionTemplate::environment);
    }

    public List<DimensionSummary> list() {
        List<DimensionSummary> result = new ArrayList<>();
        for (DynamicDimensionRecord record : recordsSnapshot()) {
            ManagedDimension active = managed.get(record.dimensionId());
            String path = pathFor(record.dimensionId()).map(Path::toString).orElse("");
            String loadError = active == null
                    ? loadFailures.getOrDefault(record.dimensionId(), "")
                    : "";
            result.add(summary(record, active, path, loadError));
        }
        result.sort(Comparator.comparing(DimensionSummary::id));
        return List.copyOf(result);
    }

    /**
     * Operator-facing catalogue: managed/disk dimensions first, then every
     * other loaded server level (overworld, nether, end and modded levels).
     * Built-in rows are read-only; they are surfaced so an operator can inspect
     * and teleport to them from the same UI as dynamic dimensions.
     */
    public List<DimensionSummary> listAll() {
        List<DimensionSummary> builtin = new ArrayList<>();
        MinecraftServer currentServer = server;
        if (currentServer != null) {
            for (ServerLevel level : currentServer.getAllLevels()) {
                builtin.add(builtinSummary(level));
            }
        }
        return mergeBuiltin(list(), builtin);
    }

    /**
     * Pure merge helper (also used by tests): managed rows win on id collisions,
     * built-in rows are appended in id order.
     */
    static List<DimensionSummary> mergeBuiltin(
            List<DimensionSummary> managed,
            List<DimensionSummary> builtin
    ) {
        List<DimensionSummary> result = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        if (managed != null) {
            for (DimensionSummary summary : managed) {
                if (summary != null && seen.add(summary.id())) {
                    result.add(summary);
                }
            }
        }
        List<DimensionSummary> sortedBuiltin = new ArrayList<>();
        if (builtin != null) {
            for (DimensionSummary summary : builtin) {
                if (summary != null && !seen.contains(summary.id())) {
                    sortedBuiltin.add(summary);
                }
            }
        }
        sortedBuiltin.sort(Comparator.comparing(DimensionSummary::id));
        result.addAll(sortedBuiltin);
        return List.copyOf(result);
    }

    static DimensionSummary builtinSummary(ServerLevel level) {
        String id = level.dimension().location().toString();
        String generator;
        try {
            generator = level.getChunkSource().getGenerator().getClass().getSimpleName();
        } catch (Throwable ignored) {
            generator = "BUILTIN";
        }
        int biomes = 0;
        try {
            biomes = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().size();
        } catch (Throwable ignored) {
        }
        return new DimensionSummary(
                id,
                "",
                id,
                true,
                generator,
                biomes,
                false,
                level.players().size(),
                "",
                "",
                "",
                true
        );
    }

    public AdtResult<DimensionSummary> createFromTemplate(
            String dimensionId,
            String templateId,
            ServerPlayer actor,
            boolean teleport
    ) {
        String error = Ids.validate(dimensionId).orElse(null);
        if (error != null) {
            return AdtResult.failure("invalid_id", error);
        }
        Optional<DimensionTemplate> found = templates.get(templateId);
        if (found.isEmpty()) {
            return AdtResult.failure("template_not_found", "Template not found: " + templateId);
        }
        return create(dimensionId, found.get(), actor, teleport);
    }

    public AdtResult<DimensionSummary> create(
            String dimensionId,
            DimensionTemplate template,
            ServerPlayer actor,
            boolean teleport
    ) {
        MinecraftServer currentServer = server;
        if (currentServer == null) {
            return AdtResult.failure("server_not_ready", "Server is not ready");
        }
        String error = Ids.validate(dimensionId).orElse(null);
        if (error != null) {
            return AdtResult.failure("invalid_id", error);
        }
        if (managed.containsKey(dimensionId) || currentServer.getLevel(TemplateManager.levelKey(dimensionId)) != null) {
            return AdtResult.failure("already_exists", "Dimension already exists: " + dimensionId);
        }

        TemplateValidationReport validation = templates.validate(template);
        if (!validation.isValid()) {
            return AdtResult.failure("invalid_template", validation.summary());
        }

        String now = Instant.now().toString();
        String createdBy = actor == null ? "" : actor.getGameProfile().getName();
        String hash = Hashes.sha256(GSON.toJson(template));
        long dayTime = template.environment().lockTime() ? template.environment().fixedTime() : 0L;
        DynamicDimensionRecord record = new DynamicDimensionRecord(
                DynamicDimensionRecord.CURRENT_SCHEMA_VERSION,
                dimensionId,
                template.id(),
                createdBy,
                now,
                template,
                hash,
                dayTime,
                false,
                false
        );

        Path path = pathFor(dimensionId).orElse(null);
        if (path == null) {
            return AdtResult.failure("unsafe_path", "Dimension id resolves outside the dimensions directory");
        }

        DimensionBuildService.BuildResult built;
        // Register the rule before the level is constructed. Creating a ServerLevel
        // generates the spawn chunks, so a rule registered afterwards would miss that
        // very first generation pass and the spawn chunk could exceed maxPerChunk.
        ResourceKey<Level> pendingKey = TemplateManager.levelKey(dimensionId);
        rules.register(pendingKey, template.spawn());
        try {
            built = DimensionBuildService.create(currentServer, record);
        } catch (DimensionBuildService.DimensionBuildException failure) {
            rules.unregister(pendingKey);
            return AdtResult.failure(failure.code(), failure.getMessage());
        } catch (Throwable failure) {
            rules.unregister(pendingKey);
            logger.error("Unexpected failure creating dimension {}", dimensionId, failure);
            return AdtResult.failure("create_failed", "Could not create dimension: " + failure.getMessage());
        }

        IsolatedLevelData data = built.data();
        record = record.withRuntime(data.dayTime(), data.raining(), data.thundering());
        reinstateForcedChunks(built.level());
        try {
            write(path, record);
        } catch (Throwable failure) {
            unloadLevel(built.level());
            rules.unregister(built.level().dimension());
            return AdtResult.failure("io_error", "Could not save dimension descriptor: " + failure.getMessage());
        }

        ManagedDimension value = new ManagedDimension(record, built.level(), data);
        managed.put(dimensionId, value);
        loadFailures.remove(dimensionId);
        rules.rebuildTracking(built.level());
        if (template.spawn().purgeIllegalOnLoad()) {
            rules.purgeIllegal(built.level());
        }
        if (teleport && actor != null) {
            AdtResult<String> teleportResult = teleport(actor, dimensionId);
            if (teleportResult.isFailure()) {
                logger.warn("Dimension {} was created but teleport failed: {}", dimensionId,
                        teleportResult.errorMessage());
            }
        }
        logger.info("Created dimension {} from template {} at {}", dimensionId, template.id(), path);
        return AdtResult.success(summary(record, value, path.toString(), ""));
    }

    public void loadAll() {
        MinecraftServer currentServer = server;
        if (currentServer == null || root == null || !Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(DynamicDimensionService::isDimensionDescriptor)
                    .sorted()
                    .forEach(this::loadRecord);
        } catch (IOException error) {
            logger.error("Could not enumerate dynamic dimensions under {}", root, error);
        }
    }

    public void saveAll() {
        for (ManagedDimension value : managed.values()) {
            DynamicDimensionRecord record = value.data() == null
                    ? value.record()
                    : value.record().withRuntime(
                            value.data().dayTime(),
                            value.data().raining(),
                            value.data().thundering()
                    );
            value = new ManagedDimension(record, value.level(), value.data());
            managed.put(record.dimensionId(), value);
            pathFor(record.dimensionId()).ifPresent(path -> {
                try {
                    write(path, record);
                } catch (IOException error) {
                    logger.error("Could not save dimension descriptor {}", record.dimensionId(), error);
                }
            });
            try {
                value.level().save(null, true, false);
            } catch (Throwable error) {
                logger.warn("Could not save dimension level {}", record.dimensionId(), error);
            }
        }
    }

    /**
     * Unloads and removes a managed dimension. Deletion is refused with
     * {@code respawn_bound} while any online player has this dimension as their
     * respawn target, and with {@code players_present} while players remain in
     * the level. File failures and residual descriptor/data paths are returned
     * as {@code partial_delete}; a successful result means the server level map
     * no longer contains the dimension and every requested path is gone.
     */
    public AdtResult<String> delete(String dimensionId, boolean deleteData) {
        MinecraftServer currentServer = server;
        if (currentServer == null) {
            return AdtResult.failure("server_not_ready", "Server is not ready");
        }
        ManagedDimension value = managed.get(dimensionId);
        boolean loadedBuiltin = value == null && resolveLevel(dimensionId).isPresent();
        String deletionCode = deletionFailureCode(value != null, loadedBuiltin);
        if (!deletionCode.isEmpty()) {
            if ("builtin_protected".equals(deletionCode)) {
                return AdtResult.failure(deletionCode,
                        "Built-in dimension " + dimensionId
                                + " is managed by the server and cannot be deleted");
            }
            return AdtResult.failure("not_found", "Dimension is not loaded: " + dimensionId);
        }

        List<PlayerRespawnView> onlinePlayers = new ArrayList<>();
        for (ServerPlayer player : currentServer.getPlayerList().getPlayers()) {
            ResourceKey<Level> respawn = player.getRespawnDimension();
            onlinePlayers.add(new PlayerRespawnView(
                    player.getGameProfile().getName(),
                    respawn == null ? "" : respawn.location().toString()
            ));
        }
        List<String> playersInside = value.level().players().stream()
                .map(player -> player.getGameProfile().getName())
                .toList();
        AdtResult<String> policy = checkDeletionPolicy(dimensionId, onlinePlayers, playersInside);
        if (policy.isFailure()) {
            logger.warn("Refusing to delete dimension {}: {}", dimensionId, policy.errorMessage());
            return policy;
        }

        try {
            value.level().save(null, true, false);
        } catch (Throwable error) {
            logger.warn("Could not save dimension {} before deletion", dimensionId, error);
            return AdtResult.failure("save_failed",
                    "Could not save dimension before deletion: " + safeMessage(error));
        }

        AdtResult<String> unloaded = unload(dimensionId);
        if (unloaded.isFailure()) {
            return unloaded;
        }

        List<String> failures = new ArrayList<>();
        Path descriptor = pathFor(dimensionId).orElse(null);
        if (descriptor == null) {
            return AdtResult.failure("unsafe_path", "Invalid dimension path for " + dimensionId);
        }
        deleteFile(descriptor, "descriptor", failures);
        Path forcedState = ForcedContentService.forcedPath(root, dimensionId);
        if (forcedState == null) {
            failures.add("unsafe forced-content path for " + dimensionId);
        } else {
            deleteFile(forcedState, "forced-content state", failures);
        }

        Path dataPath = null;
        if (deleteData) {
            dataPath = dimensionDataPath(currentServer.getWorldPath(LevelResource.ROOT), dimensionId);
            if (dataPath == null) {
                failures.add("unsafe dimension data path for " + dimensionId);
            } else {
                deleteTree(dataPath, failures);
            }
        }

        List<String> residuals = new ArrayList<>(residualDeletionPaths(
                descriptor,
                forcedState,
                dataPath,
                deleteData
        ));
        if (currentServer.getLevel(TemplateManager.levelKey(dimensionId)) != null) {
            residuals.add("server level still loaded: " + dimensionId);
        }
        for (String failure : failures) {
            logger.warn("Dimension {} deletion problem: {}", dimensionId, failure);
        }
        deletionListener.accept(dimensionId);
        if (!failures.isEmpty() || !residuals.isEmpty()) {
            StringBuilder message = new StringBuilder("Deletion of dimension ")
                    .append(dimensionId)
                    .append(" is incomplete");
            if (!residuals.isEmpty()) {
                message.append("; residual paths: ").append(String.join(", ", residuals));
            }
            if (!failures.isEmpty()) {
                message.append("; failures: ").append(String.join(", ", failures));
            }
            return AdtResult.failure("partial_delete", message.toString());
        }
        logger.info("Deleted dimension {}", dimensionId);
        return AdtResult.success(dimensionId);
    }

    /**
     * Pure deletion decision used by {@link #delete(String, boolean)} and tests.
     * Built-in levels are visible in the UI but must never be deletable.
     */
    static String deletionFailureCode(boolean managed, boolean loadedBuiltin) {
        if (managed) {
            return "";
        }
        return loadedBuiltin ? "builtin_protected" : "not_found";
    }

    static AdtResult<String> checkDeletionPolicy(
            String dimensionId,
            List<PlayerRespawnView> onlinePlayers,
            List<String> playersInside
    ) {
        List<String> respawnBound = new ArrayList<>();
        if (onlinePlayers != null) {
            for (PlayerRespawnView player : onlinePlayers) {
                if (player != null && dimensionId.equals(player.respawnDimension())) {
                    respawnBound.add(player.name());
                }
            }
        }
        if (!respawnBound.isEmpty()) {
            respawnBound = List.copyOf(new java.util.TreeSet<>(respawnBound));
            return AdtResult.failure("respawn_bound",
                    "Cannot delete dimension " + dimensionId
                            + ": players have their respawn point bound to it: "
                            + String.join(", ", respawnBound)
                            + ". Clear their respawn point before deleting the dimension.");
        }
        if (playersInside != null && !playersInside.isEmpty()) {
            List<String> inside = List.copyOf(new java.util.TreeSet<>(playersInside));
            return AdtResult.failure("players_present",
                    "Players are still inside dimension " + dimensionId + ": "
                            + String.join(", ", inside));
        }
        return AdtResult.success(dimensionId);
    }

    static List<String> residualDeletionPaths(
            Path descriptor,
            Path forcedState,
            Path dataPath,
            boolean expectDataGone
    ) {
        List<String> residuals = new ArrayList<>();
        if (descriptor != null && Files.exists(descriptor)) {
            residuals.add(descriptor.toString());
        }
        if (forcedState != null && Files.exists(forcedState)) {
            residuals.add(forcedState.toString());
        }
        if (expectDataGone && dataPath != null && Files.exists(dataPath)) {
            residuals.add(dataPath.toString());
        }
        return List.copyOf(residuals);
    }

    static List<String> residualDeletionPaths(Path descriptor, Path dataPath, boolean expectDataGone) {
        return residualDeletionPaths(descriptor, null, dataPath, expectDataGone);
    }

    static Path dimensionDataPath(Path worldRoot, String dimensionId) {
        if (worldRoot == null || !Ids.isValid(dimensionId)) {
            return null;
        }
        Path dimensionsRoot = worldRoot.resolve("dimensions").normalize();
        Path target = dimensionsRoot
                .resolve(Ids.namespace(dimensionId))
                .resolve(Ids.path(dimensionId))
                .normalize();
        if (target.equals(dimensionsRoot) || !target.startsWith(dimensionsRoot)) {
            return null;
        }
        return target;
    }

    public AdtResult<String> teleport(ServerPlayer player, String dimensionId) {
        ManagedDimension value = managed.get(dimensionId);
        ServerLevel target;
        SpawnPoint configured;
        if (value != null) {
            target = value.level();
            configured = value.record().template().spawnPoint();
        } else {
            Optional<ServerLevel> builtin = resolveLevel(dimensionId);
            if (builtin.isEmpty()) {
                return AdtResult.failure("not_found", "Dimension is not loaded: " + dimensionId);
            }
            target = builtin.get();
            configured = SpawnPoint.automatic();
        }
        BlockPos spawn = configured.enabled()
                ? new BlockPos(configured.x(), configured.y(), configured.z())
                : target.getSharedSpawnPos();
        if (!configured.enabled() && value != null) {
            GeneratorKind generatorKind = value.record().template() == null
                    ? GeneratorKind.NOISE
                    : value.record().template().generatorType();
            if (generatorKind == GeneratorKind.LAYERED) {
                spawn = layeredSpawn(target, spawn);
            } else if (generatorKind == GeneratorKind.VOID) {
                spawn = voidSpawn(target, spawn);
            } else {
                spawn = target.getHeightmapPos(
                        net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        spawn
                );
            }
        }
        float yaw = configured.enabled() ? configured.yaw() : target.getSharedSpawnAngle();
        target.getChunk(spawn.getX() >> 4, spawn.getZ() >> 4);
        player.teleportTo(target,
                spawn.getX() + 0.5D,
                spawn.getY() + 0.1D,
                spawn.getZ() + 0.5D,
                yaw,
                0.0F);
        logger.info("Teleported {} to {} at ({}, {}, {}), minY={}",
                player.getGameProfile().getName(),
                dimensionId,
                spawn.getX() + 0.5D,
                spawn.getY() + 0.1D,
                spawn.getZ() + 0.5D,
                target.getMinBuildHeight());
        return AdtResult.success(dimensionId);
    }

    /**
     * A layered dimension has a solid ceiling, so MOTION_BLOCKING_NO_LEAVES
     * resolves to the roof. Use the generator's own floor-relative spawn height
     * instead; if the level is not backed by the expected generator, keep the
     * shared spawn position and warn rather than failing the teleport.
     */
    private BlockPos layeredSpawn(ServerLevel level, BlockPos sharedSpawn) {
        try {
            net.minecraft.world.level.chunk.ChunkGenerator generator =
                    level.getChunkSource().getGenerator();
            if (generator instanceof LayeredChunkGenerator layered) {
                return layeredSpawn(
                        sharedSpawn,
                        layered.getSpawnHeight(level),
                        level.getMinBuildHeight(),
                        level.getMaxBuildHeight()
                );
            }
            logger.warn("Layered dimension {} is backed by {}, not LayeredChunkGenerator; "
                            + "using shared spawn",
                    level.dimension().location(), generator.getClass().getName());
        } catch (Throwable error) {
            logger.warn("Could not resolve layered spawn height for {}; using shared spawn",
                    level.dimension().location(), error);
        }
        return sharedSpawn;
    }

    /**
     * A void level has no heightmap entries, so the normal heightmap lookup can
     * resolve to the minimum build height. The void generator exposes a stable
     * 64-block spawn height relative to its floor instead.
     */
    private BlockPos voidSpawn(ServerLevel level, BlockPos sharedSpawn) {
        try {
            net.minecraft.world.level.chunk.ChunkGenerator generator =
                    level.getChunkSource().getGenerator();
            if (generator instanceof VoidChunkGenerator voidGenerator) {
                return layeredSpawn(
                        sharedSpawn,
                        voidGenerator.getSpawnHeight(level),
                        level.getMinBuildHeight(),
                        level.getMaxBuildHeight()
                );
            }
            logger.warn("Void dimension {} is backed by {}, not VoidChunkGenerator; "
                            + "using shared spawn",
                    level.dimension().location(), generator.getClass().getName());
        } catch (Throwable error) {
            logger.warn("Could not resolve void spawn height for {}; using shared spawn",
                    level.dimension().location(), error);
        }
        return sharedSpawn;
    }

    static BlockPos layeredSpawn(BlockPos sharedSpawn, int spawnHeight, int minY, int maxHeightExclusive) {
        int highest = Math.max(minY, maxHeightExclusive - 1);
        int y = Math.max(minY, Math.min(highest, spawnHeight));
        return new BlockPos(sharedSpawn.getX(), y, sharedSpawn.getZ());
    }

    public AdtResult<String> setRespawnAnchor(ServerPlayer player, String dimensionId) {
        ManagedDimension value = managed.get(dimensionId);
        if (value == null) {
            return AdtResult.failure("not_found", "Dimension is not loaded: " + dimensionId);
        }
        BlockPos spawn = value.level().getSharedSpawnPos();
        player.setRespawnPosition(value.level().dimension(), spawn, value.level().getSharedSpawnAngle(),
                true, false);
        return AdtResult.success(dimensionId);
    }

    public AdtResult<DimensionSummary> updateSpawnRule(String dimensionId, SpawnRule rule) {
        return updateTemplate(dimensionId, record -> record.withTemplate(record.template().withSpawn(rule)));
    }

    /**
     * Applies spawn and environment changes in a single write so a failure cannot
     * leave the descriptor with only half of the operator's edit.
     */
    public AdtResult<DimensionSummary> updateSpawnRuleAndEnvironment(
            String dimensionId, SpawnRule rule, EnvironmentRule environment
    ) {
        return updateTemplate(dimensionId, record -> record.withTemplate(
                record.template().withSpawn(rule).withEnvironment(environment)));
    }

    public AdtResult<DimensionSummary> updateEnvironment(String dimensionId, EnvironmentRule environment) {
        return updateTemplate(dimensionId, record -> record.withTemplate(record.template().withEnvironment(environment)));
    }

    public AdtResult<DimensionSummary> updateSpawnPoint(String dimensionId, SpawnPoint spawnPoint) {
        return updateTemplate(dimensionId, record -> record.withTemplate(record.template().withSpawnPoint(spawnPoint)));
    }

    public void tickLevel(ServerLevel level) {
        ManagedDimension value = managed.get(level.dimension().location().toString());
        if (value == null) {
            return;
        }
        // Pending spawn approvals are only valid inside the tick that produced them.
        // Mobs that actually joined are tracked, so clearing here cannot lose them.
        rules.clearPending();
        EnvironmentRule environment = value.record().template().environment();
        applyEnvironment(level, environment);
    }

    private static void applyEnvironment(ServerLevel level, EnvironmentRule environment) {
        if (environment.lockTime()) {
            long desired = lockedDayTime(level.getDayTime(), environment.fixedTime());
            if (level.getDayTime() != desired) {
                level.setDayTime(desired);
            }
        }
        if (environment.lockWeather()) {
            LevelData data = level.getLevelData();
            boolean dataMismatch = data.isRaining() != environment.raining()
                    || data.isThundering() != environment.thundering();
            if (dataMismatch) {
                if (environment.raining() || environment.thundering()) {
                    level.setWeatherParameters(0, 1_000_000, environment.raining(), environment.thundering());
                } else {
                    level.setWeatherParameters(1_000_000, 1_000_000, false, false);
                }
            }
        }
    }

    static long lockedDayTime(long currentDayTime, long fixedTime) {
        long day = Math.floorDiv(currentDayTime, 24000L);
        return day * 24000L + Math.floorMod(fixedTime, 24000L);
    }

    private AdtResult<DimensionSummary> updateTemplate(
            String dimensionId,
            java.util.function.UnaryOperator<DynamicDimensionRecord> change
    ) {
        ManagedDimension value = managed.get(dimensionId);
        if (value == null) {
            return AdtResult.failure("not_found", "Dimension is not loaded: " + dimensionId);
        }
        DynamicDimensionRecord updated = change.apply(value.record());
        TemplateValidationReport validation = templates.validate(updated.template());
        if (!validation.isValid()) {
            return AdtResult.failure("invalid_template", validation.summary());
        }
        updated = updated.withRuntime(
                value.data() == null ? value.level().getDayTime() : value.data().dayTime(),
                value.data() == null ? value.level().isRaining() : value.data().raining(),
                value.data() == null ? value.level().isThundering() : value.data().thundering()
        );
        Path path = pathFor(dimensionId).orElse(null);
        if (path == null) {
            return AdtResult.failure("unsafe_path", "Invalid dimension path");
        }
        try {
            write(path, updated);
        } catch (IOException error) {
            return AdtResult.failure("io_error", "Could not save dimension descriptor: " + error.getMessage());
        }
        ManagedDimension replacement = new ManagedDimension(updated, value.level(), value.data());
        managed.put(dimensionId, replacement);
        rules.register(value.level().dimension(), updated.template().spawn());
        // `register` drops the population index when the rule is disabled. Rebuild it
        // when the rule is (re-)enabled so caps start from the mobs that actually exist
        // instead of an empty (or stale) index.
        if (updated.template().spawn().enabled()) {
            rules.rebuildTracking(value.level());
        }
        if (updated.template().spawn().purgeIllegalOnLoad()) {
            rules.purgeIllegal(value.level());
        }
        return AdtResult.success(summary(updated, replacement, path.toString(), ""));
    }

    private void loadRecord(Path path) {
        DynamicDimensionRecord record;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            record = GSON.fromJson(reader, DynamicDimensionRecord.class);
        } catch (IOException | RuntimeException error) {
            logger.error("Could not read dimension descriptor {}", path, error);
            return;
        }
        if (record == null) {
            logger.warn("Skipping empty dimension descriptor {}", path);
            return;
        }
        if (record.schemaVersion() > DynamicDimensionRecord.CURRENT_SCHEMA_VERSION) {
            logger.warn("Skipping unsupported dimension descriptor {}", path);
            recordLoadFailure(record.dimensionId(),
                    "unsupported descriptor schema " + record.schemaVersion()
                            + " (current " + DynamicDimensionRecord.CURRENT_SCHEMA_VERSION + ")");
            return;
        }
        if (!Ids.isValid(record.dimensionId()) || record.template() == null) {
            logger.warn("Skipping invalid dimension descriptor {}", path);
            recordLoadFailure(record.dimensionId(), "descriptor is missing a valid id or template");
            return;
        }
        Optional<Path> expected = pathFor(record.dimensionId());
        if (expected.isEmpty() || !expected.get().normalize().equals(path.normalize())) {
            logger.warn("Skipping descriptor at unexpected path {}", path);
            recordLoadFailure(record.dimensionId(), "descriptor is stored at an unexpected path");
            return;
        }
        ResourceKey<Level> key = TemplateManager.levelKey(record.dimensionId());
        boolean registeredForCreate = false;
        try {
            ServerLevel existing = server.getLevel(key);
            if (existing != null) {
                ManagedDimension value = new ManagedDimension(record, existing, null);
                managed.put(record.dimensionId(), value);
                loadFailures.remove(record.dimensionId());
                rules.register(existing.dimension(), record.template().spawn());
                reinstateForcedChunks(existing);
                rules.rebuildTracking(existing);
                applyEnvironment(existing, record.template().environment());
                if (record.template().spawn().purgeIllegalOnLoad()) {
                    rules.purgeIllegal(existing);
                }
                return;
            }
            // Register before constructing the level: ServerLevel creation generates the
            // spawn chunks, and that first generation pass must already see the rule.
            rules.register(key, record.template().spawn());
            registeredForCreate = true;
            DimensionBuildService.BuildResult built = DimensionBuildService.create(server, record);
            DynamicDimensionRecord restored = record.withRuntime(
                    built.data().dayTime(),
                    built.data().raining(),
                    built.data().thundering()
            );
            ManagedDimension value = new ManagedDimension(restored, built.level(), built.data());
            managed.put(record.dimensionId(), value);
            loadFailures.remove(record.dimensionId());
            reinstateForcedChunks(built.level());
            rules.rebuildTracking(built.level());
            applyEnvironment(built.level(), record.template().environment());
            if (record.template().spawn().purgeIllegalOnLoad()) {
                rules.purgeIllegal(built.level());
            }
            logger.info("Restored dynamic dimension {} from {}", record.dimensionId(), path);
        } catch (DimensionBuildService.DimensionBuildException error) {
            if (registeredForCreate) {
                rules.unregister(key);
            }
            logger.error("Could not restore dimension {}: {}", record.dimensionId(), error.getMessage());
            recordLoadFailure(record.dimensionId(), error.getMessage());
        } catch (Throwable error) {
            if (registeredForCreate) {
                rules.unregister(key);
            }
            logger.error("Unexpected failure restoring dimension {}", record.dimensionId(), error);
            recordLoadFailure(record.dimensionId(), safeMessage(error));
        }
    }

    /**
     * Dynamic levels are attached after vanilla's startup pass has already replayed
     * forced chunks for the levels it knew about. Reapply both vanilla forceload
     * tickets and NeoForge's persistent block/entity tickets for a restored level so
     * a pre-restart {@code forceload} keeps working instead of becoming a no-op.
     */
    private void reinstateForcedChunks(ServerLevel level) {
        ForcedChunksSavedData data = level.getDataStorage()
                .get(ForcedChunksSavedData.factory(), ForcedChunksSavedData.FILE_ID);
        if (data == null) {
            return;
        }
        for (long packed : data.getChunks()) {
            level.getChunkSource().updateChunkForced(new ChunkPos(packed), true);
        }
        ForcedChunkManager.reinstatePersistentChunks(level, data);
    }

    private AdtResult<String> unload(String dimensionId) {
        ManagedDimension value = managed.get(dimensionId);
        if (value == null) {
            return AdtResult.failure("not_found", "Dimension is not loaded: " + dimensionId);
        }
        MinecraftServer currentServer = server;
        if (currentServer == null) {
            return AdtResult.failure("server_not_ready", "Server is not ready");
        }
        ServerLevel level = value.level();
        ResourceKey<Level> key = level.dimension();
        rules.unregister(key);
        try {
            currentServer.forgeGetWorldMap().remove(key);
            currentServer.markWorldsDirty();
        } catch (Throwable error) {
            logger.warn("Could not detach dimension {} from the server level map", dimensionId, error);
            return AdtResult.failure("unload_failed",
                    "Could not detach dimension " + dimensionId + " from the server: "
                            + safeMessage(error));
        }

        Throwable closeError = null;
        try {
            level.close();
        } catch (Throwable error) {
            closeError = error;
        }
        rules.unregister(key);
        managed.remove(dimensionId);
        loadFailures.remove(dimensionId);
        if (closeError != null) {
            logger.warn("Could not close level {} during deletion", dimensionId, closeError);
            return AdtResult.failure("unload_failed",
                    "Could not close dimension " + dimensionId + ": " + safeMessage(closeError));
        }
        if (currentServer.getLevel(key) != null) {
            return AdtResult.failure("unload_failed",
                    "Dimension is still registered after unload: " + dimensionId);
        }
        return AdtResult.success(dimensionId);
    }

    private void unloadLevel(ServerLevel level) {
        MinecraftServer currentServer = server;
        if (currentServer == null || level == null) {
            return;
        }
        rules.unregister(level.dimension());
        currentServer.forgeGetWorldMap().remove(level.dimension());
        currentServer.markWorldsDirty();
        try {
            level.close();
        } catch (Throwable ignored) {
        }
    }

    private void deleteFile(Path path, String label, List<String> failures) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException error) {
            logger.warn("Could not delete {} {}", label, path, error);
            failures.add(path + ": " + safeMessage(error));
        }
    }

    private void deleteTree(Path root, List<String> failures) {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException error) {
                    logger.warn("Could not delete dimension data {}", path, error);
                    failures.add(path + ": " + safeMessage(error));
                }
            });
        } catch (IOException error) {
            logger.warn("Could not walk dimension data {}", root, error);
            failures.add(root + ": " + safeMessage(error));
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getName() : message;
    }

    static boolean isDimensionDescriptor(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return false;
        }
        String name = path.getFileName().toString();
        return name.endsWith(".json") && !name.endsWith("-forced.json");
    }

    private List<DynamicDimensionRecord> recordsSnapshot() {
        List<DynamicDimensionRecord> result = new ArrayList<>();
        for (ManagedDimension value : managed.values()) {
            result.add(value.record());
        }
        if (root != null && Files.isDirectory(root)) {
            try (Stream<Path> paths = Files.walk(root)) {
                paths.filter(DynamicDimensionService::isDimensionDescriptor)
                        .forEach(path -> {
                            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                                DynamicDimensionRecord record = GSON.fromJson(reader, DynamicDimensionRecord.class);
                                if (record != null && Ids.isValid(record.dimensionId())
                                        && managed.values().stream()
                                                .noneMatch(value -> value.record().dimensionId()
                                                        .equals(record.dimensionId()))) {
                                    result.add(record);
                                }
                            } catch (Throwable ignored) {
                            }
                        });
            } catch (IOException ignored) {
            }
        }
        return result;
    }

    private DimensionSummary summary(
            DynamicDimensionRecord record,
            ManagedDimension active,
            String path,
            String loadError
    ) {
        ServerLevel level = active == null ? null : active.level();
        return new DimensionSummary(
                record.dimensionId(),
                record.templateId(),
                record.template() == null ? record.dimensionId() : record.template().displayName(),
                level != null,
                record.template() == null ? "UNKNOWN" : record.template().generatorType().name(),
                record.template() == null ? 0 : record.template().biomes().size(),
                record.template() != null && record.template().spawn().enabled(),
                level == null ? 0 : level.players().size(),
                record.generatorHash(),
                path,
                loadError,
                false
        );
    }

    private void recordLoadFailure(String dimensionId, String reason) {
        if (dimensionId == null || !Ids.isValid(dimensionId)) {
            return;
        }
        String message = reason == null || reason.isBlank() ? "restore failed" : reason;
        loadFailures.put(dimensionId, message);
        logger.warn("Dimension {} is present on disk but unavailable: {}", dimensionId, message);
    }

    private Optional<Path> pathFor(String dimensionId) {
        if (root == null || !Ids.isValid(dimensionId)) {
            return Optional.empty();
        }
        int colon = dimensionId.indexOf(':');
        String namespace = dimensionId.substring(0, colon);
        String[] segments = dimensionId.substring(colon + 1).split("/");
        for (String segment : segments) {
            if (!Ids.isValidFileSegment(segment)) {
                return Optional.empty();
            }
        }
        Path path = root.resolve(namespace);
        for (String segment : segments) {
            path = path.resolve(segment);
        }
        path = path.resolveSibling(path.getFileName() + ".json").normalize();
        return path.startsWith(root.normalize()) ? Optional.of(path) : Optional.empty();
    }

    private void write(Path path, DynamicDimensionRecord record) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
            GSON.toJson(record, writer);
        }
        try {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private record ManagedDimension(
            DynamicDimensionRecord record,
            ServerLevel level,
            IsolatedLevelData data
    ) {
    }

    record PlayerRespawnView(String name, String respawnDimension) {
    }
}
