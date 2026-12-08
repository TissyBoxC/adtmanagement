package io.github.tissyboxc.adtmanagement.dimension;

import com.mojang.logging.LogUtils;
import io.github.tissyboxc.adtmanagement.core.AdtContext;
import io.github.tissyboxc.adtmanagement.core.AdtModule;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

public final class DimensionModule implements AdtModule {
    public static final String ID = "dimension";
    private static final Logger LOGGER = LogUtils.getLogger();

    private TemplateManager templates;
    private DimensionRuleEngine rules;
    private DynamicDimensionService dimensions;
    private ForcedContentService forced;
    private DimensionEventHandlers events;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void initialize(AdtContext context) {
        templates = new TemplateManager(context.templatesDirectory(), LOGGER);
        rules = new DimensionRuleEngine();
        dimensions = new DynamicDimensionService(templates, rules, LOGGER);
        forced = new ForcedContentService(dimensions, rules);
        dimensions.onDeleted(forced::forget);
        templates.setManagedSpawnRuleProvider(key ->
                dimensions.template(key.location().toString()).map(DimensionTemplate::spawn));
        events = new DimensionEventHandlers(dimensions, rules, forced);
        context.services().register(TemplateManager.class, templates);
        context.services().register(DimensionRuleEngine.class, rules);
        context.services().register(DynamicDimensionService.class, dimensions);
        context.services().register(ForcedContentService.class, forced);
        NeoForge.EVENT_BUS.register(events);
        LOGGER.info("Dimension module initialised");
    }

    @Override
    public void onServerStarting(MinecraftServer server) {
        forced.clear();
        templates.attachServer(server);
        dimensions.attachServer(server);
    }

    @Override
    public void onServerStarted(MinecraftServer server) {
        dimensions.loadAll();
    }

    @Override
    public void onServerStopping(MinecraftServer server) {
        forced.saveAll();
        dimensions.saveAll();
    }
}
