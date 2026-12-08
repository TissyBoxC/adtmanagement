package io.github.tissyboxc.adtmanagement.core;

import java.nio.file.Path;
import java.util.Objects;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

/**
 * Immutable context passed to every feature module during construction.
 */
public record AdtContext(
        IEventBus modEventBus,
        ModContainer modContainer,
        AdtServices services,
        Path configRoot,
        Path gameRoot
) {
    public AdtContext {
        Objects.requireNonNull(modEventBus, "modEventBus");
        Objects.requireNonNull(modContainer, "modContainer");
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(configRoot, "configRoot");
        Objects.requireNonNull(gameRoot, "gameRoot");
    }

    public Path templatesDirectory() {
        return configRoot.resolve("templates");
    }

    public Path scanDirectory() {
        return configRoot.resolve("scans");
    }

    public Path generatedDataDirectory() {
        return configRoot.resolve("generated");
    }
}
