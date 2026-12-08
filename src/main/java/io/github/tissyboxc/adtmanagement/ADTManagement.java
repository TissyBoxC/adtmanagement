package io.github.tissyboxc.adtmanagement;

import com.mojang.logging.LogUtils;
import io.github.tissyboxc.adtmanagement.command.AdtCommands;
import io.github.tissyboxc.adtmanagement.core.AdtContext;
import io.github.tissyboxc.adtmanagement.core.AdtModuleManager;
import io.github.tissyboxc.adtmanagement.core.AdtServices;
import io.github.tissyboxc.adtmanagement.dimension.DimensionModule;
import io.github.tissyboxc.adtmanagement.dimension.DynamicDimensionService;
import io.github.tissyboxc.adtmanagement.gui.GuiService;
import io.github.tissyboxc.adtmanagement.gui.OptionService;
import io.github.tissyboxc.adtmanagement.net.AdtNetwork;
import io.github.tissyboxc.adtmanagement.net.AdtNetworkHandlers;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.scanner.ScanService;
import io.github.tissyboxc.adtmanagement.scanner.ScannerModule;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

/**
 * Mod entry point. Feature modules register against {@link #SERVICES} and the
 * shared {@link AdtModuleManager}; integration code should not create a second
 * lifecycle or service registry.
 */
@Mod(ADTManagement.MODID)
public final class ADTManagement {
    public static final String MODID = "adtmanagement";
    public static final String MOD_NAME = "ADT Management";
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final AdtServices SERVICES = new AdtServices();
    private static AdtModuleManager moduleManager;
    private static GuiService guiService;

    public ADTManagement(IEventBus modEventBus, ModContainer modContainer) {
        AdtContext context = new AdtContext(
                modEventBus,
                modContainer,
                SERVICES,
                FMLPaths.CONFIGDIR.get().resolve(MODID),
                FMLPaths.GAMEDIR.get()
        );

        moduleManager = new AdtModuleManager(SERVICES, LOGGER);
        moduleManager.addModule(new ScannerModule());
        moduleManager.addModule(new DimensionModule());
        moduleManager.initialize(context);

        modEventBus.addListener(AdtNetwork::register);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onServerStarting);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onDatapackSync);

        LOGGER.info("{} initialised with {} module(s)", MOD_NAME, moduleManager.modules().size());
    }

    public static AdtServices services() {
        return SERVICES;
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        AdtCommands.register(event.getDispatcher(), SERVICES);
    }

    private void onServerStarting(ServerStartingEvent event) {
        if (moduleManager != null) {
            moduleManager.onServerStarting(event.getServer());
        }
    }

    private void onServerStarted(ServerStartedEvent event) {
        if (moduleManager != null) {
            moduleManager.onServerStarted(event.getServer());
        }
        attachGui(event.getServer());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        AdtNetworkHandlers.detach();
        guiService = null;
        if (moduleManager != null) {
            moduleManager.onServerStopping(event.getServer());
        }
    }

    /**
     * Fires for every player join and for `/reload`. The GUI catalogue is a
     * snapshot of the registries, so a datapack reload must discard it instead
     * of serving stale entries until the TTL expires.
     */
    private void onDatapackSync(OnDatapackSyncEvent event) {
        GuiService gui = guiService;
        if (gui != null) {
            gui.invalidateRegistry();
        }
    }

    private static void attachGui(MinecraftServer server) {
        if (guiService != null) {
            return;
        }
        try {
            guiService = new GuiService(
                    server,
                    SERVICES.require(ScanService.class),
                    SERVICES.require(TemplateManager.class),
                    SERVICES.require(DynamicDimensionService.class),
                    SERVICES.require(DimensionRuleEngine.class),
                    LOGGER
            );
            AdtNetworkHandlers.attach(guiService, new OptionService(server));
            LOGGER.info("ADT management GUI service attached");
        } catch (Throwable error) {
            LOGGER.error("Could not attach ADT management GUI service", error);
        }
    }

    public static GuiService guiService() {
        return guiService;
    }
}
