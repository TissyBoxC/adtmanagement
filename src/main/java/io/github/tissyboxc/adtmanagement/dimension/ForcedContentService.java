package io.github.tissyboxc.adtmanagement.dimension;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.rules.SpawnSource;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.StructureRule;
import io.github.tissyboxc.adtmanagement.util.Ids;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.commands.PlaceCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Positive-content counterpart to {@link DimensionRuleEngine}: when a template
 * explicitly asks for a mob or structure, this service places it without asking
 * vanilla's biome, light, position, structure-set or placement predicates.
 *
 * <p>Both paths are deliberately throttled. Each real player gets one forced
 * spawn attempt per 100 ticks, with at most four spawns per dimension tick, and
 * structures run once per 400 ticks (at most one per dimension). Structure positions
 * that were already attempted successfully are persisted under
 * {@code world/adtmanagement/dimensions/<namespace>/<path>-forced.json}.</p>
 */
public final class ForcedContentService {
    static final int SPAWN_INTERVAL_TICKS = 100;
    static final int STRUCTURE_INTERVAL_TICKS = 400;
    static final int MAX_SPAWNS_PER_TICK = 4;
    static final int SPAWN_MIN_DISTANCE = 8;
    static final int SPAWN_MAX_DISTANCE = 24;
    static final int SPAWN_POSITION_ATTEMPTS = 8;
    static final int STRUCTURE_MIN_DISTANCE = 48;
    static final int STRUCTURE_MAX_DISTANCE = 96;
    // PlaceCommand requires every chunk touched by the structure to be loaded.
    // 2 chunks (5x5) was too small for villages and other multi-chunk pieces;
    // 4 chunks (9x9, 144 blocks across) covers villages and larger pieces.
    // This runs at most once per 400 ticks and only for dimensions that opt in
    // to forcePlacement, so the synchronous chunk load stays bounded.
    static final int STRUCTURE_LOAD_RADIUS = 4;
    static final int STRUCTURE_MAX_PRELOAD_RADIUS = 12;
    static final int MAX_STRUCTURE_ATTEMPTS = 3;
    static final int MAX_STRUCTURE_FAILURES = 2;
    static final int FORCED_SCHEMA_VERSION = 1;
    private static final String SPAWN_SOURCE_KEY = "adtmanagement:spawn_source";
    private static final String DIMENSIONS_PATH = "adtmanagement/dimensions";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private final DynamicDimensionService dimensions;
    private final DimensionRuleEngine rules;
    private final Map<String, LevelState> states = new ConcurrentHashMap<>();

    public ForcedContentService(DynamicDimensionService dimensions, DimensionRuleEngine rules) {
        this.dimensions = dimensions;
        this.rules = rules;
    }

    public void clear() {
        states.clear();
    }

    /**
     * Drops all in-memory placement state for a dimension that has been
     * deleted. Without this, recreating the same dimension id would inherit
     * the old successful placement positions until the next server restart.
     */
    public void forget(String dimensionId) {
        if (dimensionId != null) {
            states.remove(dimensionId);
        }
    }

    public void saveAll() {
        for (LevelState state : states.values()) {
            save(state);
        }
    }

    public void tickLevel(ServerLevel level) {
        if (level == null) {
            return;
        }
        String dimensionId = level.dimension().location().toString();
        Optional<DimensionTemplate> found = dimensions.template(dimensionId);
        if (found.isEmpty()) {
            return;
        }
        DimensionTemplate template = found.get();
        LevelState state = states.computeIfAbsent(dimensionId, id -> loadState(level, id));
        long now = level.getGameTime();

        SpawnRule spawn = template.spawn();
        if (shouldForceSpawn(spawn)) {
            try {
                forceSpawns(level, state, spawn, now);
            } catch (Throwable error) {
                LOGGER.warn("ADT_FORCED_SPAWN_FAIL dim={}", dimensionId, error);
            }
        }

        StructureRule structures = template.structures();
        if (shouldForceStructures(structures)
                && due(now, state.lastStructureTick, STRUCTURE_INTERVAL_TICKS)) {
            state.lastStructureTick = now;
            try {
                forceStructure(level, state, structures);
            } catch (Throwable error) {
                LOGGER.warn("ADT_FORCED_STRUCTURE_FAIL dim={}", dimensionId, error);
            }
        }
    }

    private void forceSpawns(ServerLevel level, LevelState state, SpawnRule rule, long now) {
        List<ServerPlayer> players = realPlayers(level);
        if (players.isEmpty()) {
            return;
        }
        Set<UUID> online = new HashSet<>(players.size());
        for (ServerPlayer player : players) {
            online.add(player.getUUID());
        }
        state.lastSpawnByPlayer.keySet().retainAll(online);

        int attemptsThisTick = 0;
        for (ServerPlayer player : players) {
            if (attemptsThisTick >= MAX_SPAWNS_PER_TICK) {
                break;
            }
            long lastSpawnTick = state.lastSpawnByPlayer.getOrDefault(
                    player.getUUID(), Long.MIN_VALUE);
            if (!due(now, lastSpawnTick, SPAWN_INTERVAL_TICKS)) {
                continue;
            }
            attemptsThisTick++;
            state.lastSpawnByPlayer.put(player.getUUID(), now);
            trySpawnOne(level, player, rule);
        }
    }

    @SuppressWarnings("deprecation")
    private boolean trySpawnOne(ServerLevel level, ServerPlayer player, SpawnRule rule) {
        List<String> ids = rule.entities();
        int attempts = Math.min(ids.size(), SPAWN_POSITION_ATTEMPTS);
        for (int attempt = 0; attempt < attempts; attempt++) {
            String entityId = ids.get(level.random.nextInt(ids.size()));
            EntityType<?> type = resolveEntity(entityId);
            if (type == null) {
                continue;
            }
            BlockPos pos = findSpawnPos(level, player);
            if (pos == null) {
                return false;
            }
            DimensionRuleEngine.RuleEvaluation evaluation = rules.previewAt(
                    level, type, pos, SpawnSource.FORCED, true);
            if (evaluation.decision().denied()) {
                return false;
            }

            Entity entity = type.create(level);
            if (entity == null) {
                continue;
            }
            entity.moveTo(
                    pos.getX() + 0.5D,
                    pos.getY(),
                    pos.getZ() + 0.5D,
                    level.random.nextFloat() * 360.0F,
                    0.0F
            );
            if (entity instanceof Mob mob) {
                DimensionRuleEngine.markForced(mob);
                mob.finalizeSpawn(
                        level,
                        level.getCurrentDifficultyAt(pos),
                        MobSpawnType.COMMAND,
                        null
                );
            } else {
                entity.getPersistentData().putString(SPAWN_SOURCE_KEY, SpawnSource.FORCED.name());
            }
            if (!level.addFreshEntity(entity)) {
                return false;
            }
            LOGGER.info(
                    "ADT_FORCED_SPAWN dim={} entity={} pos={} player={}",
                    level.dimension().location(),
                    entityId,
                    pos,
                    player.getGameProfile().getName()
            );
            return true;
        }
        return false;
    }

    private void forceStructure(ServerLevel level, LevelState state, StructureRule rule) {
        List<ServerPlayer> players = realPlayers(level);
        if (players.isEmpty() || rule.structures().isEmpty()) {
            return;
        }
        List<String> structures = rule.structures();
        for (int attempt = 0; attempt < MAX_STRUCTURE_ATTEMPTS; attempt++) {
            ServerPlayer player = players.get(level.random.nextInt(players.size()));
            String structureId = structures.get(level.random.nextInt(structures.size()));
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            int distance = STRUCTURE_MIN_DISTANCE
                    + level.random.nextInt(STRUCTURE_MAX_DISTANCE - STRUCTURE_MIN_DISTANCE + 1);
            int x = Mth.floor(player.getX() + Math.cos(angle) * distance);
            int z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
            String placedKey = placedKey(structureId, x, z);
            String positionKey = positionKey(x, z);
            if (state.placed.contains(placedKey) || state.placedPositions.contains(positionKey)) {
                continue;
            }
            if (state.failures.getOrDefault(placedKey, 0) >= MAX_STRUCTURE_FAILURES) {
                continue;
            }

            Holder.Reference<Structure> holder = resolveStructure(level, structureId);
            if (holder == null) {
                state.failures.merge(placedKey, 1, Integer::sum);
                LOGGER.warn(
                        "ADT_FORCED_STRUCTURE_SKIP dim={} structure={} pos={} reason=structure_not_found",
                        level.dimension().location(),
                        structureId,
                        new BlockPos(x, level.getMinBuildHeight(), z)
                );
                continue;
            }

            BlockPos pos = new BlockPos(x, surfaceY(level, player, x, z), z);
            try {
                preloadStructureChunks(level, holder, pos);
                CommandSourceStack source = level.getServer().createCommandSourceStack()
                        .withLevel(level)
                        .withPosition(Vec3.atCenterOf(pos))
                        .withSuppressedOutput();
                PlaceCommand.placeStructure(source, holder, pos);
            } catch (Throwable error) {
                state.failures.merge(placedKey, 1, Integer::sum);
                LOGGER.warn(
                        "ADT_FORCED_STRUCTURE_FAIL dim={} structure={} pos={} attempt={} error={}",
                        level.dimension().location(),
                        structureId,
                        pos,
                        attempt + 1,
                        error.toString()
                );
                continue;
            }

            state.placed.add(placedKey);
            state.placedPositions.add(positionKey);
            state.failures.remove(placedKey);
            state.dirty = true;
            save(state);
            LOGGER.info(
                    "ADT_FORCED_STRUCTURE dim={} structure={} pos={} player={}",
                    level.dimension().location(),
                    structureId,
                    pos,
                    player.getGameProfile().getName()
            );
            return;
        }
    }

    private static void preloadChunks(ServerLevel level, int x, int z) {
        int chunkX = SectionPos.blockToSectionCoord(x);
        int chunkZ = SectionPos.blockToSectionCoord(z);
        for (int dx = -STRUCTURE_LOAD_RADIUS; dx <= STRUCTURE_LOAD_RADIUS; dx++) {
            for (int dz = -STRUCTURE_LOAD_RADIUS; dz <= STRUCTURE_LOAD_RADIUS; dz++) {
                level.getChunk(chunkX + dx, chunkZ + dz);
            }
        }
    }

    /**
     * PlaceCommand checks every chunk covered by the generated structure's
     * bounding box, which can be much larger than the 9x9 center area. Generate
     * the structure start first (deterministic for a chunk position and seed),
     * then load exactly the chunks PlaceCommand will require. A hard radius cap
     * keeps a malicious or unusually large structure from loading thousands of
     * chunks in one tick.
     */
    private static void preloadStructureChunks(
            ServerLevel level,
            Holder.Reference<Structure> holder,
            BlockPos pos
    ) {
        int centerChunkX = SectionPos.blockToSectionCoord(pos.getX());
        int centerChunkZ = SectionPos.blockToSectionCoord(pos.getZ());
        preloadChunks(level, pos.getX(), pos.getZ());
        try {
            ChunkGenerator generator = level.getChunkSource().getGenerator();
            StructureStart start = holder.value().generate(
                    level.registryAccess(),
                    generator,
                    generator.getBiomeSource(),
                    level.getChunkSource().randomState(),
                    level.getStructureManager(),
                    level.getSeed(),
                    new ChunkPos(pos),
                    0,
                    level,
                    biome -> true
            );
            if (!start.isValid()) {
                return;
            }
            BoundingBox box = start.getBoundingBox();
            int[] xRange = boundedChunkRange(centerChunkX, box.minX(), box.maxX(),
                    STRUCTURE_MAX_PRELOAD_RADIUS);
            int[] zRange = boundedChunkRange(centerChunkZ, box.minZ(), box.maxZ(),
                    STRUCTURE_MAX_PRELOAD_RADIUS);
            int minX = xRange[0];
            int maxX = xRange[1];
            int minZ = zRange[0];
            int maxZ = zRange[1];
            for (int chunkX = minX; chunkX <= maxX; chunkX++) {
                for (int chunkZ = minZ; chunkZ <= maxZ; chunkZ++) {
                    level.getChunk(chunkX, chunkZ);
                }
            }
        } catch (Throwable error) {
            LOGGER.debug("Could not pre-generate structure bounding box for {}",
                    holder.key().location(), error);
        }
    }

    private static List<ServerPlayer> realPlayers(ServerLevel level) {
        List<ServerPlayer> result = new ArrayList<>(level.players().size());
        for (ServerPlayer player : level.players()) {
            if (!player.isRemoved() && !player.isSpectator()) {
                result.add(player);
            }
        }
        return result;
    }

    private static BlockPos findSpawnPos(ServerLevel level, ServerPlayer player) {
        for (int attempt = 0; attempt < SPAWN_POSITION_ATTEMPTS; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            int distance = SPAWN_MIN_DISTANCE
                    + level.random.nextInt(SPAWN_MAX_DISTANCE - SPAWN_MIN_DISTANCE + 1);
            int x = Mth.floor(player.getX() + Math.cos(angle) * distance);
            int z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
            BlockPos pos = new BlockPos(x, surfaceY(level, player, x, z), z);
            if (canOccupy(level, pos)) {
                return pos;
            }
        }
        return null;
    }

    private static boolean canOccupy(ServerLevel level, BlockPos pos) {
        BlockPos head = pos.above();
        if (!level.isInWorldBounds(pos) || !level.isInWorldBounds(head)) {
            return false;
        }
        BlockState feet = level.getBlockState(pos);
        BlockState headState = level.getBlockState(head);
        return !feet.isSuffocating(level, pos) && !headState.isSuffocating(level, head);
    }

    /**
     * Uses the generator's own height query so the layered generator lands on
     * the air floor above its liquid layer instead of on the liquid surface.
     */
    static int surfaceY(ServerLevel level, int x, int z) {
        int min = level.getMinBuildHeight();
        int max = level.getMaxBuildHeight() - 1;
        int height;
        try {
            ChunkGenerator generator = level.getChunkSource().getGenerator();
            height = generator.getBaseHeight(
                    x,
                    z,
                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    level,
                    level.getChunkSource().randomState()
            );
        } catch (Throwable ignored) {
            height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        }
        return Mth.clamp(height, min, max);
    }

    /**
     * Void dimensions report {@code minBuildHeight} for every column. Spawning
     * there drops the entity into the void, so an empty column falls back to
     * the player's Y (or a safe mid-air height when the player is also at the
     * bottom). Solid generators keep their real surface height.
     */
    static int surfaceY(ServerLevel level, ServerPlayer player, int x, int z) {
        int min = level.getMinBuildHeight();
        int max = level.getMaxBuildHeight() - 1;
        int surface = surfaceY(level, x, z);
        boolean supported = surface > min
                && !level.getBlockState(new BlockPos(x, surface - 1, z)).isAir();
        return chooseSpawnY(surface, min, max, Mth.floor(player.getY()), supported);
    }

    static int chooseSpawnY(
            int surface,
            int minY,
            int maxY,
            int playerY,
            boolean surfaceSupported
    ) {
        if (surfaceSupported && surface > minY) {
            return Mth.clamp(surface, minY + 1, maxY - 1);
        }
        int preferred = playerY;
        if (preferred <= minY + 1) {
            preferred = minY + 64;
        }
        return Mth.clamp(preferred, minY + 1, maxY - 1);
    }

    static int[] boundedChunkRange(
            int centerChunk,
            int boxMinBlock,
            int boxMaxBlock,
            int maxRadius
    ) {
        int min = Math.max(centerChunk - maxRadius,
                SectionPos.blockToSectionCoord(boxMinBlock));
        int max = Math.min(centerChunk + maxRadius,
                SectionPos.blockToSectionCoord(boxMaxBlock));
        return new int[]{min, max};
    }

    private static EntityType<?> resolveEntity(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? null : BuiltInRegistries.ENTITY_TYPE.get(location);
    }

    private static Holder.Reference<Structure> resolveStructure(ServerLevel level, String id) {
        try {
            ResourceLocation location = ResourceLocation.tryParse(id);
            if (location == null) {
                return null;
            }
            ResourceKey<Structure> key = ResourceKey.create(Registries.STRUCTURE, location);
            return level.registryAccess()
                    .registryOrThrow(Registries.STRUCTURE)
                    .getHolder(key)
                    .orElse(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private LevelState loadState(ServerLevel level, String dimensionId) {
        LevelState state = new LevelState();
        MinecraftServer server = level.getServer();
        if (server == null) {
            return state;
        }
        Path root = server.getWorldPath(LevelResource.ROOT).resolve(DIMENSIONS_PATH);
        state.path = forcedPath(root, dimensionId);
        if (state.path == null || !Files.isRegularFile(state.path)) {
            return state;
        }
        try (Reader reader = Files.newBufferedReader(state.path, StandardCharsets.UTF_8)) {
            ForcedState loaded = GSON.fromJson(reader, ForcedState.class);
            if (loaded != null) {
                for (String key : loaded.placed()) {
                    if (key == null || key.isBlank()) {
                        continue;
                    }
                    if (state.placed.add(key)) {
                        state.placedPositions.add(positionFromKey(key));
                    }
                }
            }
        } catch (Throwable error) {
            LOGGER.warn("Could not read forced-content state {}", state.path, error);
        }
        return state;
    }

    private static void save(LevelState state) {
        if (state == null || !state.dirty || state.path == null) {
            return;
        }
        try {
            Files.createDirectories(state.path.getParent());
            Path temporary = state.path.resolveSibling(state.path.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                GSON.toJson(
                        new ForcedState(FORCED_SCHEMA_VERSION, new ArrayList<>(state.placed)),
                        writer
                );
            }
            try {
                Files.move(temporary, state.path, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, state.path, StandardCopyOption.REPLACE_EXISTING);
            }
            state.dirty = false;
        } catch (Throwable error) {
            LOGGER.warn("Could not save forced-content state {}", state.path, error);
        }
    }

    /**
     * Mirrors {@code DynamicDimensionService}'s descriptor layout. The caller
     * passes {@code world/adtmanagement/dimensions} as the root.
     */
    static Path forcedPath(Path dimensionsRoot, String dimensionId) {
        if (dimensionsRoot == null || !Ids.isValid(dimensionId)) {
            return null;
        }
        int colon = dimensionId.indexOf(':');
        if (colon < 1) {
            return null;
        }
        String namespace = dimensionId.substring(0, colon);
        String[] segments = dimensionId.substring(colon + 1).split("/");
        if (segments.length == 0) {
            return null;
        }
        for (String segment : segments) {
            if (!Ids.isValidFileSegment(segment)) {
                return null;
            }
        }
        Path path = dimensionsRoot.resolve(namespace);
        for (String segment : segments) {
            path = path.resolve(segment);
        }
        path = path.resolveSibling(path.getFileName() + "-forced.json").normalize();
        Path root = dimensionsRoot.normalize();
        return path.startsWith(root) ? path : null;
    }

    static boolean shouldForceSpawn(SpawnRule rule) {
        return rule != null
                && rule.forceSpawn()
                && rule.mode() == RuleMode.ALLOW
                && !rule.entities().isEmpty();
    }

    static boolean shouldForceStructures(StructureRule rule) {
        return rule != null
                && rule.forcePlacement()
                && rule.mode() == RuleMode.ALLOW
                && !rule.structures().isEmpty();
    }

    static boolean due(long gameTime, long lastRunTick, int intervalTicks) {
        return lastRunTick == Long.MIN_VALUE || gameTime - lastRunTick >= intervalTicks;
    }

    static String positionKey(int x, int z) {
        return x + "," + z;
    }

    static String placedKey(String structureId, int x, int z) {
        return structureId + "@" + positionKey(x, z);
    }

    static String positionFromKey(String placedKey) {
        if (placedKey == null) {
            return "";
        }
        int at = placedKey.lastIndexOf('@');
        return at < 0 ? placedKey : placedKey.substring(at + 1);
    }

    private static final class LevelState {
        private final Set<String> placed = new HashSet<>();
        private final Set<String> placedPositions = new HashSet<>();
        private final Map<String, Integer> failures = new HashMap<>();
        private final Map<UUID, Long> lastSpawnByPlayer = new HashMap<>();
        private Path path;
        private long lastStructureTick = Long.MIN_VALUE;
        private boolean dirty;
    }

    static record ForcedState(int schemaVersion, List<String> placed) {
        ForcedState {
            placed = placed == null
                    ? List.of()
                    : placed.stream().filter(value -> value != null).toList();
        }
    }
}
