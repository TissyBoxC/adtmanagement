package io.github.tissyboxc.adtmanagement.dimension;

import java.util.ArrayList;
import java.util.List;

import com.mojang.logging.LogUtils;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.rules.SpawnDecision;
import io.github.tissyboxc.adtmanagement.rules.SpawnSource;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.ServerLevelAccessor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;

final class DimensionEventHandlers {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final DynamicDimensionService dimensions;
    private final DimensionRuleEngine rules;
    private final ForcedContentService forced;

    DimensionEventHandlers(
            DynamicDimensionService dimensions,
            DimensionRuleEngine rules,
            ForcedContentService forced
    ) {
        this.dimensions = dimensions;
        this.rules = rules;
        this.forced = forced;
    }

    @SubscribeEvent
    public void onPotentialSpawns(LevelEvent.PotentialSpawns event) {
        ServerLevel level = serverLevel(event.getLevel());
        if (level == null) {
            return;
        }
        if (!rules.isManaged(level.dimension())) {
            return;
        }
        if (rules.isSourceBlocked(level, SpawnSource.NATURAL)) {
            event.setCanceled(true);
            return;
        }
        List<MobSpawnSettings.SpawnerData> snapshot = new ArrayList<>(event.getSpawnerDataList());
        for (MobSpawnSettings.SpawnerData data : snapshot) {
            if (!rules.isListed(level, data.type, null)) {
                event.removeSpawnerData(data);
            }
        }
    }

    @SubscribeEvent
    public void onSpawnPlacement(MobSpawnEvent.SpawnPlacementCheck event) {
        ServerLevel level = serverLevel(event.getLevel());
        if (level == null) {
            return;
        }
        if (!rules.isManaged(level.dimension())) {
            return;
        }
        SpawnSource source = SpawnSource.from(event.getSpawnType());
        // Caps are deliberately not counted here: this event fires once per spawn
        // *attempt* (NaturalSpawner tries several positions per spawn, and the event
        // also fires for attempts that later fail). Counting here would compare a
        // "would this be allowed" question against a population that is already at
        // the cap and reject the attempt even though it does not add a mob. The
        // authoritative cap check happens once in onFinalizeSpawn, right before the
        // mob is added, so this stage only needs the list/source decision.
        DimensionRuleEngine.RuleEvaluation evaluation = rules.explain(
                level, event.getEntityType(), null, source, false);
        if (evaluation.decision().denied()) {
            logDenial("spawn_placement", level, evaluation, event.getPos());
            event.setResult(MobSpawnEvent.SpawnPlacementCheck.Result.FAIL);
        }
    }

    @SubscribeEvent
    public void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        ServerLevel level = serverLevel(event.getLevel());
        if (level == null) {
            return;
        }
        if (!rules.isManaged(level.dimension())) {
            return;
        }
        SpawnSource source = SpawnSource.from(event.getSpawnType());
        // Same reasoning as onSpawnPlacement: position checks can run more than once
        // per spawn attempt (and for spawner/egg paths too), so they must not count
        // caps. Only onFinalizeSpawn counts, which is the last step before the mob
        // joins the level.
        DimensionRuleEngine.RuleEvaluation evaluation = rules.explain(
                level, event.getEntity(), source, false);
        if (evaluation.decision().denied()) {
            logDenial("position_check", level, evaluation, event.getEntity().blockPosition());
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    @SubscribeEvent
    public void onFinalizeSpawn(FinalizeSpawnEvent event) {
        ServerLevel level = serverLevel(event.getLevel());
        if (level == null) {
            return;
        }
        if (!rules.isManaged(level.dimension())) {
            return;
        }
        Mob mob = event.getEntity();
        // The forced-content path marks the mob before calling finalizeSpawn.
        // NeoForge may still route that call through this event, so never
        // overwrite a FORCED marker with the event's synthetic spawn type. The
        // source used for evaluation must also stay FORCED: the forced path uses
        // MobSpawnType.COMMAND, and a rule with blockCommands=true must not
        // cancel content the operator explicitly asked to inject.
        SpawnSource source = DimensionRuleEngine.sourceOf(mob);
        if (source != SpawnSource.FORCED) {
            DimensionRuleEngine.markSource(mob, event.getSpawnType());
            source = SpawnSource.from(event.getSpawnType());
        }
        // Count caps for every spawn source, including chunk generation. The event's
        // level may be a WorldGenRegion during worldgen; the resolved `level` above is
        // always the owning ServerLevel, so caps are evaluated against the real level
        // instead of being silently skipped. DimensionRuleEngine only reads the level's
        // entity storage when it is on the server thread, and otherwise falls back to
        // its own thread-safe tracked index (see DimensionRuleEngine#canQueryLevel).
        DimensionRuleEngine.RuleEvaluation evaluation = rules.explain(
                level, mob, source, true, event.getX(), event.getZ());
        if (evaluation.decision().denied()) {
            logDenial("finalize_spawn", level, evaluation, mob.blockPosition());
            event.setSpawnCancelled(true);
        } else {
            // Worldgen mobs are written into a ProtoChunk through WorldGenRegion and are
            // not in the level's entity storage yet; their EntityJoinLevelEvent only fires
            // later, when the chunk is promoted on the server thread. Track them now so
            // the very next mob of the same generation pass sees them in the per-chunk /
            // per-level counts. The later join event refreshes the same UUID entry.
            // This can over-count if another mod cancels the spawn after us; that errs on
            // the strict side and is cleared by a restart/rebuild.
            if (!(event.getLevel() instanceof ServerLevel)) {
                // During chunk generation the mob is not attached to a chunk yet, so its
                // blockPosition() can still be the temporary origin. Record the chunk the
                // spawn event actually reports, otherwise the per-chunk counter attributes
                // the mob to the wrong chunk and lets that chunk exceed maxPerChunk.
                rules.noteJoined(level, mob, event.getX(), event.getZ());
            }
            if ((evaluation.source() == SpawnSource.NATURAL
                    || evaluation.source() == SpawnSource.CHUNK_GENERATION)
                    && rules.rule(level.dimension())
                    .map(rule -> rule.mode() == RuleMode.ALLOW)
                    .orElse(false)) {
                logAllow("finalize_spawn", level, evaluation, mob.blockPosition());
            }
        }
    }

    @SubscribeEvent
    public void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob)) {
            return;
        }
        if (!rules.isManaged(level.dimension())) {
            return;
        }
        if (event.loadedFromDisk()) {
            rules.noteJoined(level, mob);
            boolean purge = rules.rule(level.dimension())
                    .map(rule -> rule.purgeIllegalOnLoad())
                    .orElse(false);
            if (purge && !rules.isListed(level, mob.getType(), mob)) {
                level.getServer().execute(() -> {
                    if (!mob.isRemoved() && mob.isAlive()) {
                        rules.noteRemoved(level, mob);
                        mob.discard();
                    }
                });
                return;
            }
            // Re-check mobs that already exist (old chunks, other mods, a rule change
            // while the chunk was unloaded). The guard is the important part: an
            // unrestricted rule must never deny a pre-existing mob, otherwise a
            // dimension with no rule would wipe its own population on load.
            boolean recheck = rules.rule(level.dimension())
                    .map(DimensionRuleEngine::needsLoadedRecheck)
                    .orElse(false);
            if (!recheck) {
                return;
            }
            SpawnSource source = DimensionRuleEngine.sourceOf(mob);
            // countCaps=false on purpose: this path only enforces the entity/category
            // list and the source flags. Caps describe new spawns, so applying them to
            // already-saved mobs would delete population the operator never asked to
            // remove; purgeIllegalOnLoad remains the explicit cleanup switch.
            DimensionRuleEngine.RuleEvaluation evaluation = rules.explain(level, mob, source, false);
            if (!evaluation.decision().denied()) {
                return;
            }
            logDenial("entity_load", level, evaluation, mob.blockPosition());
            event.setCanceled(true);
            // Cancelling the event stops the entity from entering the level's storage
            // (PersistentEntitySectionManager#addEntity returns false). The explicit
            // discard is still issued, but deferred to the next server tick: at this
            // point the entity's level callback is still NULL, and another mod may have
            // attached one earlier, so mutating it outside the join callback is the
            // safe option. noteRemoved() keeps cap accounting consistent regardless.
            rules.noteRemoved(level, mob);
            level.getServer().execute(() -> {
                if (!mob.isRemoved() && mob.isAlive()) {
                    mob.discard();
                }
            });
            return;
        }
        SpawnSource source = DimensionRuleEngine.sourceOf(mob);
        // This is the authoritative cap check: the mob is about to enter the level's
        // storage, so the population it is compared against is real. Packs and
        // structure spawns (villagers, cats, golems) all pass through here, which is
        // why caps are enforced at join time rather than only during worldgen.
        DimensionRuleEngine.RuleEvaluation evaluation = rules.explain(level, mob, source, true);
        SpawnDecision decision = evaluation.decision();
        DimensionRuleEngine.clearSource(mob);
        if (decision.denied()) {
            logDenial("entity_join", level, evaluation, mob.blockPosition());
            event.setCanceled(true);
        } else {
            rules.noteJoined(level, mob);
        }
    }

    @SubscribeEvent
    public void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level
                && event.getEntity() instanceof Mob mob
                && rules.isManaged(level.dimension())) {
            rules.noteTrackingEnd(level, mob);
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Mob mob
                && mob.level() instanceof ServerLevel level
                && rules.isManaged(level.dimension())) {
            rules.noteRemoved(level, mob);
        }
    }

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            dimensions.tickLevel(level);
            forced.tickLevel(level);
        }
    }

    private static ServerLevel serverLevel(LevelAccessor accessor) {
        if (accessor instanceof ServerLevel level) {
            return level;
        }
        if (accessor instanceof ServerLevelAccessor serverAccessor) {
            return serverAccessor.getLevel();
        }
        return null;
    }

    private static void logDenial(
            String stage,
            ServerLevel level,
            DimensionRuleEngine.RuleEvaluation evaluation,
            BlockPos pos
    ) {
        LOGGER.info(
                "ADT_RULE_DENY stage={} dim={} entity={} category={} source={} decision={} pos={} "
                        + "inChunk={} inLevel={} maxPerChunk={} maxTotal={} countedCaps={}",
                stage,
                level.dimension().location(),
                evaluation.entityId(),
                evaluation.category(),
                evaluation.source(),
                evaluation.decision(),
                pos,
                evaluation.countInChunk(),
                evaluation.countInLevel(),
                evaluation.maxPerChunk(),
                evaluation.maxTotal(),
                evaluation.countedCaps()
        );
    }

    private static void logAllow(
            String stage,
            ServerLevel level,
            DimensionRuleEngine.RuleEvaluation evaluation,
            BlockPos pos
    ) {
        LOGGER.info(
                "ADT_RULE_ALLOW stage={} dim={} entity={} category={} source={} decision={} pos={} "
                        + "inChunk={} inLevel={}",
                stage,
                level.dimension().location(),
                evaluation.entityId(),
                evaluation.category(),
                evaluation.source(),
                evaluation.decision(),
                pos,
                evaluation.countInChunk(),
                evaluation.countInLevel()
        );
    }
}
