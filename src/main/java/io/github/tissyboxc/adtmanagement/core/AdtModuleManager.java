package io.github.tissyboxc.adtmanagement.core;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

/**
 * Deterministic lifecycle fan-out for all feature modules. A failing module is
 * isolated so that one broken integration cannot prevent the server starting.
 */
public final class AdtModuleManager {
    private final AdtServices services;
    private final Logger logger;
    private final List<AdtModule> modules = new CopyOnWriteArrayList<>();
    private AdtContext context;

    public AdtModuleManager(AdtServices services, Logger logger) {
        this.services = Objects.requireNonNull(services, "services");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public void addModule(AdtModule module) {
        Objects.requireNonNull(module, "module");
        if (module.id() == null || module.id().isBlank()) {
            throw new IllegalArgumentException("Module id must not be blank");
        }
        if (modules.stream().anyMatch(existing -> existing.id().equals(module.id()))) {
            throw new IllegalStateException("Duplicate module id: " + module.id());
        }
        modules.add(module);
    }

    public void initialize(AdtContext context) {
        if (this.context != null) {
            throw new IllegalStateException("Modules already initialised");
        }
        this.context = Objects.requireNonNull(context, "context");
        for (AdtModule module : modules) {
            try {
                module.initialize(context);
            } catch (Throwable error) {
                logger.error("Module '{}' failed to initialise", module.id(), error);
            }
        }
    }

    public void onServerStarting(MinecraftServer server) {
        forEach("onServerStarting", module -> module.onServerStarting(server));
    }

    public void onServerStarted(MinecraftServer server) {
        forEach("onServerStarted", module -> module.onServerStarted(server));
    }

    public void onServerStopping(MinecraftServer server) {
        forEach("onServerStopping", module -> module.onServerStopping(server));
    }

    public AdtContext context() {
        return context;
    }

    public AdtServices services() {
        return services;
    }

    public List<AdtModule> modules() {
        return List.copyOf(modules);
    }

    private void forEach(String phase, ModuleAction action) {
        for (AdtModule module : modules) {
            try {
                action.run(module);
            } catch (Throwable error) {
                logger.error("Module '{}' failed during {}", module.id(), phase, error);
            }
        }
    }

    @FunctionalInterface
    private interface ModuleAction {
        void run(AdtModule module);
    }
}
