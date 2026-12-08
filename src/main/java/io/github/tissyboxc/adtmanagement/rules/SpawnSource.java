package io.github.tissyboxc.adtmanagement.rules;

import net.minecraft.world.entity.MobSpawnType;

public enum SpawnSource {
    NATURAL,
    CHUNK_GENERATION,
    SPAWNER,
    TRIAL_SPAWNER,
    SPAWN_EGG,
    COMMAND,
    STRUCTURE,
    BREEDING,
    EVENT,
    REINFORCEMENT,
    PATROL,
    DISPENSER,
    CONVERSION,
    FORCED,
    OTHER;

    public static SpawnSource from(MobSpawnType type) {
        if (type == null) {
            return OTHER;
        }
        return switch (type) {
            case NATURAL -> NATURAL;
            case CHUNK_GENERATION -> CHUNK_GENERATION;
            case SPAWNER -> SPAWNER;
            case TRIAL_SPAWNER -> TRIAL_SPAWNER;
            case SPAWN_EGG -> SPAWN_EGG;
            case COMMAND -> COMMAND;
            case STRUCTURE -> STRUCTURE;
            case BREEDING -> BREEDING;
            case EVENT, MOB_SUMMONED, JOCKEY, TRIGGERED, BUCKET -> EVENT;
            case REINFORCEMENT -> REINFORCEMENT;
            case PATROL -> PATROL;
            case DISPENSER -> DISPENSER;
            case CONVERSION -> CONVERSION;
        };
    }
}
