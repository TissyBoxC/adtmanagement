package io.github.tissyboxc.adtmanagement.core;

import net.minecraft.server.MinecraftServer;

/**
 * A feature slice of the mod. Modules should own one package and communicate
 * through services registered in {@link AdtServices}.
 */
public interface AdtModule {
    String id();

    default void initialize(AdtContext context) {
    }

    default void onServerStarting(MinecraftServer server) {
    }

    default void onServerStarted(MinecraftServer server) {
    }

    default void onServerStopping(MinecraftServer server) {
    }
}
