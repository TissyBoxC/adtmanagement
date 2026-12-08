package io.github.tissyboxc.adtmanagement.dimension;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.level.storage.WorldData;
import net.minecraft.world.level.timers.TimerQueue;
import org.jetbrains.annotations.Nullable;

final class IsolatedLevelData implements ServerLevelData {
    private final WorldData worldData;
    private final ServerLevelData wrapped;
    private final String levelName;
    private BlockPos spawnPos;
    private float spawnAngle;
    private long gameTime;
    private long dayTime;
    private boolean raining;
    private boolean thundering;
    private int rainTime;
    private int thunderTime;
    private int clearWeatherTime;
    private boolean initialized;
    private int wanderingTraderSpawnDelay;
    private int wanderingTraderSpawnChance;
    private UUID wanderingTraderId;
    private WorldBorder.Settings worldBorder;
    private GameType gameType;
    private float dayTimeFraction = 1.0F;
    private float dayTimePerTick = -1.0F;

    IsolatedLevelData(WorldData worldData) {
        this.worldData = worldData;
        this.wrapped = worldData.overworldData();
        this.levelName = worldData.getLevelName();
        this.spawnPos = wrapped.getSpawnPos();
        this.spawnAngle = wrapped.getSpawnAngle();
        this.gameTime = wrapped.getGameTime();
        this.dayTime = wrapped.getDayTime();
        this.raining = wrapped.isRaining();
        this.thundering = wrapped.isThundering();
        this.rainTime = wrapped.getRainTime();
        this.thunderTime = wrapped.getThunderTime();
        this.clearWeatherTime = wrapped.getClearWeatherTime();
        this.initialized = true;
        this.worldBorder = wrapped.getWorldBorder();
        this.gameType = worldData.getGameType();
    }

    long dayTime() {
        return dayTime;
    }

    boolean raining() {
        return raining;
    }

    boolean thundering() {
        return thundering;
    }

    void restoreRuntime(long dayTime, boolean raining, boolean thundering) {
        this.dayTime = dayTime;
        this.raining = raining;
        this.thundering = thundering;
    }

    @Override
    public BlockPos getSpawnPos() {
        return spawnPos;
    }

    @Override
    public float getSpawnAngle() {
        return spawnAngle;
    }

    @Override
    public long getGameTime() {
        return gameTime;
    }

    @Override
    public long getDayTime() {
        return dayTime;
    }

    @Override
    public String getLevelName() {
        return levelName;
    }

    @Override
    public int getClearWeatherTime() {
        return clearWeatherTime;
    }

    @Override
    public void setClearWeatherTime(int value) {
        clearWeatherTime = value;
    }

    @Override
    public boolean isThundering() {
        return thundering;
    }

    @Override
    public int getThunderTime() {
        return thunderTime;
    }

    @Override
    public boolean isRaining() {
        return raining;
    }

    @Override
    public int getRainTime() {
        return rainTime;
    }

    @Override
    public GameType getGameType() {
        return gameType;
    }

    @Override
    public void setGameTime(long value) {
        gameTime = value;
    }

    @Override
    public void setDayTime(long value) {
        dayTime = value;
    }

    @Override
    public void setSpawn(BlockPos position, float angle) {
        spawnPos = position.immutable();
        spawnAngle = angle;
    }

    @Override
    public void setThundering(boolean value) {
        thundering = value;
    }

    @Override
    public void setThunderTime(int value) {
        thunderTime = value;
    }

    @Override
    public void setRaining(boolean value) {
        raining = value;
    }

    @Override
    public void setRainTime(int value) {
        rainTime = value;
    }

    @Override
    public boolean isHardcore() {
        return worldData.isHardcore();
    }

    @Override
    public boolean isAllowCommands() {
        return worldData.isAllowCommands();
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    @Override
    public void setInitialized(boolean value) {
        initialized = value;
    }

    @Override
    public GameRules getGameRules() {
        return worldData.getGameRules();
    }

    @Override
    public WorldBorder.Settings getWorldBorder() {
        return worldBorder;
    }

    @Override
    public void setWorldBorder(WorldBorder.Settings value) {
        worldBorder = value;
    }

    @Override
    public void setGameType(GameType value) {
        gameType = value;
    }

    @Override
    public Difficulty getDifficulty() {
        return worldData.getDifficulty();
    }

    @Override
    public boolean isDifficultyLocked() {
        return worldData.isDifficultyLocked();
    }

    @Override
    public TimerQueue<MinecraftServer> getScheduledEvents() {
        return wrapped.getScheduledEvents();
    }

    @Override
    public int getWanderingTraderSpawnDelay() {
        return wanderingTraderSpawnDelay;
    }

    @Override
    public void setWanderingTraderSpawnDelay(int value) {
        wanderingTraderSpawnDelay = value;
    }

    @Override
    public int getWanderingTraderSpawnChance() {
        return wanderingTraderSpawnChance;
    }

    @Override
    public void setWanderingTraderSpawnChance(int value) {
        wanderingTraderSpawnChance = value;
    }

    @Nullable
    @Override
    public UUID getWanderingTraderId() {
        return wanderingTraderId;
    }

    @Override
    public void setWanderingTraderId(UUID value) {
        wanderingTraderId = value;
    }

    @Override
    public float getDayTimeFraction() {
        return dayTimeFraction;
    }

    @Override
    public float getDayTimePerTick() {
        return dayTimePerTick;
    }

    @Override
    public void setDayTimeFraction(float value) {
        dayTimeFraction = value;
    }

    @Override
    public void setDayTimePerTick(float value) {
        dayTimePerTick = value;
    }
}
