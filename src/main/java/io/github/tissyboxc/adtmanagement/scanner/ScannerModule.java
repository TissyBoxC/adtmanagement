package io.github.tissyboxc.adtmanagement.scanner;

import com.mojang.logging.LogUtils;
import io.github.tissyboxc.adtmanagement.core.AdtContext;
import io.github.tissyboxc.adtmanagement.core.AdtModule;
import net.minecraft.server.MinecraftServer;

/**
 * Lifecycle wiring for the scanner. Add this module to the shared
 * AdtModuleManager during mod bootstrap.
 */
public final class ScannerModule implements AdtModule {
    private ScanServiceImpl service;

    @Override
    public String id() {
        return "registry_scanner";
    }

    @Override
    public void initialize(AdtContext context) {
        service = new ScanServiceImpl(context, LogUtils.getLogger());
        context.services().register(ScanService.class, service);
    }

    @Override
    public void onServerStarted(MinecraftServer server) {
        if (service != null) {
            service.autoScan(server);
        }
    }
}
