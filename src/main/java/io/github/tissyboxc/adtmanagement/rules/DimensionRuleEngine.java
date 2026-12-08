package io.github.tissyboxc.adtmanagement.rules;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

public final class DimensionRuleEngine {
    private static final String SPAWN_SOURCE_KEY = "adtmanagement:spawn_source";

    private final Map<ResourceKey<Level>, SpawnRule> rules = new ConcurrentHashMap<>();
    private final Map<SpawnDecision, LongAdder> denials = new ConcurrentHashMap<>();
    private final Map<UUID, TrackedMob> tracked = new ConcurrentHashMap<>();
    /**
     * Mobs approved earlier in the current tick but not yet added to the level's
     * storage. Vanilla spawns packs (2-4 animals, 1-4 monsters) in one pass, so
     * without this counter every member of a pack sees a population of zero and a
     * {@code maxPerChunk} of 1 still produces a chunk with a full pack.
     */
    private final Map<String, PendingSpawn> pending = new ConcurrentHashMap<>();

    public void register(ResourceKey<Level> dimension, SpawnRule rule) {
        if (rule == null || !rule.enabled()) {
            // A disabled rule is still a stored configuration. Drop it from the active
            // map so nothing is enforced, but forget the population index too: while
            // the rule is off no spawn/join/leave events are tracked, so stale entries
            // would inflate maxTotal/limits the moment the rule is re-enabled.
            rules.remove(dimension);
            tracked.values().removeIf(value -> value.dimension().equals(dimension));
            return;
        }
        rules.put(dimension, rule);
    }

    public void unregister(ResourceKey<Level> dimension) {
        rules.remove(dimension);
        tracked.values().removeIf(value -> value.dimension().equals(dimension));
    }

    public void clear() {
        rules.clear();
        denials.clear();
        tracked.clear();
        pending.clear();
    }

    public void clearPending() {
        pending.clear();
    }

    /**
     * Records a mob that was just approved but has not joined the level yet, tagged
     * with the current server tick. Entries from older ticks are ignored, so a lost
     * "join" event can never wedge a chunk at its cap forever.
     */
    public void markPending(ServerLevel level, ChunkPos chunk) {
        if (chunk == null) {
            return;
        }
        long tick = level.getServer() == null ? 0L : level.getServer().getTickCount();
        pending.compute(pendingKey(level.dimension(), chunk), (key, existing) ->
                existing == null || existing.tick() != tick
                        ? new PendingSpawn(tick, 1)
                        : new PendingSpawn(tick, existing.count() + 1));
    }

    public boolean isManaged(ResourceKey<Level> dimension) {
        return rules.containsKey(dimension);
    }

    public Optional<SpawnRule> rule(ResourceKey<Level> dimension) {
        return Optional.ofNullable(rules.get(dimension));
    }

    public Set<ResourceKey<Level>> managedDimensions() {
        return Set.copyOf(rules.keySet());
    }

    /**
     * Number of mobs currently indexed for a dimension. Exposed for diagnostics
     * (and the audit view) so operators can see cap accounting without reading
     * internal maps.
     */
    public int trackedCount(ResourceKey<Level> dimension) {
        int count = 0;
        for (TrackedMob value : tracked.values()) {
            if (value.dimension().equals(dimension)) {
                count++;
            }
        }
        return count;
    }

    public SpawnDecision evaluate(
            ServerLevel level,
            Entity entity,
            SpawnSource source,
            boolean countCaps
    ) {
        return explain(level, entity, source, countCaps).decision();
    }

    public SpawnDecision evaluate(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            Mob mob,
            SpawnSource source,
            boolean countCaps
    ) {
        return explain(level, type, mob, source, countCaps).decision();
    }

    public RuleEvaluation explain(
            ServerLevel level,
            Entity entity,
            SpawnSource source,
            boolean countCaps
    ) {
        return explain(level, entity.getType(), entity instanceof Mob mob ? mob : null, source, countCaps);
    }

    public RuleEvaluation explain(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            Mob mob,
            SpawnSource source,
            boolean countCaps
    ) {
        return explain(level, type, mob, source, countCaps,
                mob == null ? 0 : mob.getBlockX(), mob == null ? 0 : mob.getBlockZ());
    }

    /**
     * Variant for spawns whose entity is not positioned yet (chunk generation): the
     * chunk is derived from the spawn coordinates reported by the event instead of
     * {@code mob.blockPosition()}, which can still be a temporary origin at that point.
     */
    public RuleEvaluation explain(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            Mob mob,
            SpawnSource source,
            boolean countCaps,
            double x,
            double z
    ) {
        return explainInternal(level, type, new ChunkPos(BlockPos.containing(x, 0, z)),
                mob, mob == null ? null : mob.getUUID(), source, countCaps, true);
    }

    /** Convenience overload for callers that already hold the entity. */
    public RuleEvaluation explain(
            ServerLevel level,
            Mob mob,
            SpawnSource source,
            boolean countCaps,
            double x,
            double z
    ) {
        return explain(level, mob.getType(), mob, source, countCaps, x, z);
    }

    public RuleEvaluation explainAt(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            BlockPos pos,
            SpawnSource source,
            boolean countCaps
    ) {
        return explainInternal(level, type, pos == null ? null : new ChunkPos(pos), null, null,
                source, countCaps, true);
    }

    public RuleEvaluation previewAt(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            BlockPos pos,
            SpawnSource source,
            boolean countCaps
    ) {
        return explainInternal(level, type, pos == null ? null : new ChunkPos(pos), null, null,
                source, countCaps, false);
    }

    public void noteJoined(ServerLevel level, Mob mob) {
        noteJoined(level, mob, mob.getBlockX(), mob.getBlockZ());
    }

    /**
     * Records the chunk a mob spawned in. Chunk-generation spawns pass the coordinates
     * from the spawn event because {@code mob.blockPosition()} is not final yet.
     */
    public void noteJoined(ServerLevel level, Mob mob, double x, double z) {
        tracked.put(mob.getUUID(), new TrackedMob(
                mob.getUUID(),
                level.dimension(),
                mob.getType(),
                new ChunkPos(BlockPos.containing(x, 0, z))
        ));
    }

    public void noteRemoved(ServerLevel level, Mob mob) {
        tracked.remove(mob.getUUID());
    }

    public void noteTrackingEnd(ServerLevel level, Mob mob) {
        if (mob.isRemoved() || !mob.isAlive() || mob.level() != level) {
            tracked.remove(mob.getUUID());
        }
    }

    public void resetTracking() {
        tracked.clear();
    }

    /**
     * Rebuilds the hidden-mob index from the entities the level currently has loaded.
     * <p>
     * The {@code tracked} map is the only place that remembers mobs outside loaded
     * chunks, and it is cleared by {@link #clear()} on every server attach, which used
     * to reset {@code maxTotal} accounting on restart. Calling this right after a
     * dimension is registered restores the count for everything the server has loaded.
     * <p>
     * Only entities returned by {@link ServerLevel#getAllEntities()} are visible here;
     * mobs that live in chunks the server has not loaded yet are not included and are
     * picked up by {@link #noteJoined(ServerLevel, Mob)} when their chunk loads. This
     * method must be called from the server thread.
     *
     * @return the number of mobs re-indexed
     */
    public int rebuildTracking(ServerLevel level) {
        SpawnRule rule = rules.get(level.dimension());
        if (rule == null || !rule.enabled()) {
            return 0;
        }
        int rebuilt = 0;
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Mob mob && mob.isAlive() && !mob.isRemoved()) {
                tracked.put(mob.getUUID(), new TrackedMob(
                        mob.getUUID(),
                        level.dimension(),
                        mob.getType(),
                        new ChunkPos(mob.blockPosition())
                ));
                rebuilt++;
            }
        }
        return rebuilt;
    }

    private RuleEvaluation explainInternal(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            ChunkPos chunk,
            Mob mob,
            UUID exclude,
            SpawnSource source,
            boolean countCaps,
            boolean recordDenial
    ) {
        SpawnRule rule = rules.get(level.dimension());
        String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        String category = type.getCategory().getName();
        if (rule == null) {
            return new RuleEvaluation(id, category, source, SpawnDecision.ALLOW,
                    0, 0, 0, 0, false);
        }
        boolean countedCaps = countCaps && rule.enabled()
                && (rule.maxPerChunk() > 0 || rule.maxTotal() > 0);
        int perChunk = countedCaps && rule.maxPerChunk() > 0 && chunk != null
                ? countInChunk(level, chunk, exclude) : 0;
        int total = countedCaps && rule.maxTotal() > 0 ? countInLevel(level, type, exclude) : 0;
        SpawnDecision decision = evaluateRule(rule, id, category, source, perChunk, total, countCaps);
        if (decision.denied() && recordDenial) {
            denials.computeIfAbsent(decision, ignored -> new LongAdder()).increment();
        }
        return new RuleEvaluation(
                id,
                category,
                source,
                decision,
                perChunk,
                total,
                rule.maxPerChunk(),
                rule.maxTotal(),
                countedCaps
        );
    }

    public Map<SpawnDecision, Long> denialCounts() {
        Map<SpawnDecision, Long> result = new EnumMap<>(SpawnDecision.class);
        denials.forEach((decision, count) -> result.put(decision, count.sum()));
        return Map.copyOf(result);
    }

    public void resetDenialCounts() {
        denials.clear();
    }

    /**
     * Evaluates a spawn rule. A missing or disabled rule is unrestricted. When a rule is
     * enabled its source flags and population caps apply regardless of {@link RuleMode};
     * {@link RuleMode#ALL} only removes the entity/category list restriction, it does not
     * make flags or caps inert.
     */
    public static SpawnDecision evaluateRule(
            SpawnRule rule,
            String entityId,
            String category,
            SpawnSource source,
            int countInChunk,
            int countInLevel,
            boolean countCaps
    ) {
        if (rule == null || !rule.enabled()) {
            return SpawnDecision.ALLOW;
        }
        if (sourceBlocked(rule, source)) {
            return SpawnDecision.DENY_SOURCE;
        }
        if (rule.mode() != RuleMode.ALL && !listed(rule, entityId, category)) {
            return SpawnDecision.DENY_RULE;
        }
        if (countCaps) {
            if (rule.maxPerChunk() > 0 && countInChunk >= rule.maxPerChunk()) {
                return SpawnDecision.DENY_MAX_PER_CHUNK;
            }
            if (rule.maxTotal() > 0 && countInLevel >= rule.maxTotal()) {
                return SpawnDecision.DENY_MAX_TOTAL;
            }
        }
        return SpawnDecision.ALLOW;
    }

    /**
     * Decides whether an entity that is being loaded from disk needs a full rule
     * evaluation. This is the guard that keeps existing mobs alive: an unrestricted
     * rule (no rule at all, a disabled rule, or {@link RuleMode#ALL} with no cap and
     * no source flag) can never deny a pre-existing mob, so it must not be evaluated
     * at all. Only a real restriction (list mode, cap, or source flag) opts in.
     * <p>
     * Caps are intentionally not part of this check: the loaded-from-disk path
     * evaluates with {@code countCaps = false} (it only applies the entity/category
     * list and the source flags), so a cap-only rule has nothing that could deny an
     * existing mob. Enforcing caps at load time would silently delete the excess
     * population from disk; {@code purgeIllegalOnLoad} stays the explicit opt-in for
     * destructive cleanup.
     */
    public static boolean needsLoadedRecheck(SpawnRule rule) {
        if (rule == null || !rule.enabled()) {
            return false;
        }
        return rule.mode() != RuleMode.ALL
                || rule.blockNatural()
                || rule.blockSpawners()
                || rule.blockSpawnEggs()
                || rule.blockCommands();
    }

    public boolean isListed(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            Entity entity
    ) {
        SpawnRule rule = rules.get(level.dimension());
        if (rule == null || !rule.enabled() || rule.mode() == RuleMode.ALL) {
            return true;
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        return listed(rule, id, type.getCategory().getName());
    }

    public boolean isSourceBlocked(ServerLevel level, SpawnSource source) {
        SpawnRule rule = rules.get(level.dimension());
        return rule != null
                && rule.enabled()
                && sourceBlocked(rule, source);
    }

    public int purgeIllegal(ServerLevel level) {
        SpawnRule rule = rules.get(level.dimension());
        if (rule == null || !rule.enabled()) {
            return 0;
        }
        List<Mob> mobs = new ArrayList<>();
        level.getEntities(EntityTypeTest.forClass(Mob.class), mob -> {
            String id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
            return !listed(rule, id, mob.getType().getCategory().getName());
        }, mobs);
        int removed = 0;
        for (Mob mob : mobs) {
            noteRemoved(level, mob);
            mob.discard();
            removed++;
        }
        return removed;
    }

    public static SpawnSource sourceOf(Entity entity) {
        if (entity == null) {
            return SpawnSource.OTHER;
        }
        String value = entity.getPersistentData().getString(SPAWN_SOURCE_KEY);
        if (value.isBlank()) {
            return SpawnSource.OTHER;
        }
        try {
            return SpawnSource.valueOf(value);
        } catch (IllegalArgumentException ignored) {
            return SpawnSource.OTHER;
        }
    }

    public static void markSource(Mob mob, MobSpawnType type) {
        markSource(mob, SpawnSource.from(type));
    }

    public static void markSource(Mob mob, SpawnSource source) {
        if (mob != null) {
            mob.getPersistentData().putString(SPAWN_SOURCE_KEY,
                    (source == null ? SpawnSource.OTHER : source).name());
        }
    }

    /**
     * Marks a mob produced by the forced-content path. The marker survives
     * finalization so the join-time cap check still sees a FORCED source, and
     * {@code blockCommands} cannot reject it.
     */
    public static void markForced(Mob mob) {
        markSource(mob, SpawnSource.FORCED);
    }

    public static void clearSource(Entity entity) {
        if (entity != null) {
            entity.getPersistentData().remove(SPAWN_SOURCE_KEY);
        }
    }

    private static boolean listed(SpawnRule rule, String id, String category) {
        boolean found = rule.entities().contains(id) || rule.categories().contains(category);
        if (rule.mode() == RuleMode.ALLOW) {
            return found;
        }
        if (rule.mode() == RuleMode.DENY) {
            return !found;
        }
        return true;
    }

    private static boolean sourceBlocked(SpawnRule rule, SpawnSource source) {
        return switch (source) {
            case NATURAL, CHUNK_GENERATION -> rule.blockNatural();
            case SPAWNER, TRIAL_SPAWNER -> rule.blockSpawners();
            case SPAWN_EGG -> rule.blockSpawnEggs();
            case COMMAND -> rule.blockCommands();
            case FORCED -> false;
            default -> false;
        };
    }

    /**
     * Counts every mob in the chunk, not just the one being spawned.
     * <p>
     * {@code maxPerChunk} is a population cap for the whole dimension, so a rule
     * of 1 must mean "one mob in this chunk", not "one mob of each type". Counting
     * per type let four species each pass a cap of 1 and produced chunks with 8
     * mobs in live testing.
     */
    private int countInChunk(ServerLevel level, ChunkPos chunk, UUID exclude) {
        boolean queryLevel = canQueryLevel(level);
        int visible = 0;
        if (queryLevel) {
            AABB box = new AABB(
                    chunk.getMinBlockX(),
                    level.getMinBuildHeight(),
                    chunk.getMinBlockZ(),
                    chunk.getMaxBlockX() + 1.0D,
                    level.getMaxBuildHeight(),
                    chunk.getMaxBlockZ() + 1.0D
            );
            visible = level.getEntities(
                    EntityTypeTest.forClass(Mob.class),
                    box,
                    candidate -> candidate.isAlive() && !candidate.getUUID().equals(exclude)
            ).size();
        }
        int hidden = 0;
        for (TrackedMob value : tracked.values()) {
            if (value.dimension().equals(level.dimension())
                    && value.chunk().equals(chunk)
                    && !value.uuid().equals(exclude)
                    && (!queryLevel || level.getEntities().get(value.uuid()) == null)) {
                hidden++;
            }
        }
        return visible + hidden + pendingIn(level, chunk);
    }

    private int countInLevel(
            ServerLevel level,
            net.minecraft.world.entity.EntityType<?> type,
            UUID exclude
    ) {
        boolean queryLevel = canQueryLevel(level);
        int visible = 0;
        Set<UUID> visibleIds = queryLevel ? new HashSet<>() : Set.of();
        if (queryLevel) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof Mob mob && mob.isAlive() && mob.getType() == type) {
                    visible++;
                    visibleIds.add(mob.getUUID());
                }
            }
        }
        int hidden = 0;
        for (TrackedMob value : tracked.values()) {
            if (value.dimension().equals(level.dimension())
                    && value.type() == type
                    && !value.uuid().equals(exclude)
                    && !visibleIds.contains(value.uuid())) {
                hidden++;
            }
        }
        return visible + hidden + pendingInLevel(level);
    }

    private int pendingIn(ServerLevel level, ChunkPos chunk) {
        PendingSpawn value = pending.get(pendingKey(level.dimension(), chunk));
        return value == null || value.tick() != tickOf(level) ? 0 : value.count();
    }

    private int pendingInLevel(ServerLevel level) {
        int total = 0;
        String prefix = level.dimension().location() + "@";
        long tick = tickOf(level);
        for (Map.Entry<String, PendingSpawn> entry : pending.entrySet()) {
            if (entry.getKey().startsWith(prefix) && entry.getValue().tick() == tick) {
                total += entry.getValue().count();
            }
        }
        return total;
    }

    private static long tickOf(ServerLevel level) {
        return level.getServer() == null ? 0L : level.getServer().getTickCount();
    }

    private static String pendingKey(ResourceKey<Level> dimension, ChunkPos chunk) {
        return dimension.location() + "@" + chunk.toLong();
    }

    /**
     * Population counts read {@link ServerLevel}'s entity storage, which is only
     * mutated on the server thread. Worldgen spawns are evaluated on
     * {@code ChunkMap}'s background {@code worldgen} mailbox, so touching
     * {@code ServerLevel#getAllEntities()}/{@code getEntities()} there would be an
     * unsynchronized read of {@code EntityLookup}'s maps. In that case we fall back to
     * the thread-safe {@code tracked} index (mobs ADT has already seen spawn), which is
     * conservative: it can over-count but never races.
     * <p>
     * Note that {@code WorldGenRegion#getEntities} is technically safe but always
     * returns an empty list (see {@code WorldGenRegion#getEntities(EntityTypeTest, AABB,
     * Predicate)}), so it cannot be used for counting either.
     */
    private static boolean canQueryLevel(ServerLevel level) {
        MinecraftServer server = level.getServer();
        return server != null && server.isSameThread();
    }

    public record RuleEvaluation(
            String entityId,
            String category,
            SpawnSource source,
            SpawnDecision decision,
            int countInChunk,
            int countInLevel,
            int maxPerChunk,
            int maxTotal,
            boolean countedCaps
    ) {
    }

    private record TrackedMob(
            UUID uuid,
            ResourceKey<Level> dimension,
            net.minecraft.world.entity.EntityType<?> type,
            ChunkPos chunk
    ) {
    }

    private record PendingSpawn(long tick, int count) {
    }
}
