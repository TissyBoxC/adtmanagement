package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.core.AdtServices;
import io.github.tissyboxc.adtmanagement.dimension.DimensionSummary;
import io.github.tissyboxc.adtmanagement.dimension.DynamicDimensionService;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import io.github.tissyboxc.adtmanagement.util.Ids;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.dimension.DimensionType;

final class DimensionCommand {
    private final AdtServices services;

    DimensionCommand(AdtServices services) {
        this.services = services;
    }

    LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> dimension = Commands.literal("dimension");

        dimension.then(Commands.literal("list")
                .executes(context -> list(context.getSource())));

        dimension.then(Commands.literal("show")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(DimensionCommand::suggestAllDimensions)
                        .executes(context -> show(
                                context.getSource(),
                                CommandSupport.id(context, "id")))));

        dimension.then(Commands.literal("create")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .then(Commands.literal("from")
                                .then(Commands.argument("template", ResourceLocationArgument.id())
                                        .suggests(DimensionCommand::suggestTemplates)
                                        .executes(context -> create(
                                                context.getSource(),
                                                CommandSupport.id(context, "id"),
                                                CommandSupport.id(context, "template")))))));

        LiteralArgumentBuilder<CommandSourceStack> delete = Commands.literal("delete")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests((context, builder) -> suggestManaged(builder))
                        .executes(context -> delete(
                                context.getSource(),
                                CommandSupport.id(context, "id"),
                                false))
                        .then(Commands.literal("--data")
                                .executes(context -> delete(
                                        context.getSource(),
                                        CommandSupport.id(context, "id"),
                                        true))));
        dimension.then(delete);

        LiteralArgumentBuilder<CommandSourceStack> teleport = Commands.literal("tp")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests((context, builder) -> suggestAll(context.getSource(), builder))
                        .executes(context -> teleport(
                                context.getSource(),
                                CommandSupport.id(context, "id"),
                                null))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(context -> teleport(
                                        context.getSource(),
                                        CommandSupport.id(context, "id"),
                                        EntityArgument.getPlayer(context, "player")))));
        dimension.then(teleport);

        dimension.then(Commands.literal("purge")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests((context, builder) -> suggestManaged(builder))
                        .executes(context -> purge(
                                context.getSource(),
                                CommandSupport.id(context, "id")))));

        return dimension;
    }

    private int list(CommandSourceStack source) {
        List<DimensionSummary> summaries = dimensions().listAll();
        if (summaries.isEmpty()) {
            return CommandSupport.success(source, "adt.ok.dimension_list_empty",
                    "没有维度", "No dimensions");
        }
        List<String> lines = summaries.stream()
                .map(summary -> summary.id()
                        + " | template=" + summary.templateId()
                        + " | builtin=" + summary.builtin()
                        + " | loaded=" + summary.loaded()
                        + " | players=" + summary.playerCount()
                        + " | generator=" + summary.generatorType()
                        + " | biomes=" + summary.biomeCount()
                        + (summary.loadFailed()
                                ? " | unavailable=" + summary.loadError()
                                : ""))
                .toList();
        return CommandSupport.success(source, "adt.ok.dimension_list",
                "维度列表", "Dimension list", lines);
    }

    private int show(CommandSourceStack source, String id) throws CommandSyntaxException {
        Optional<DimensionSummary> found = dimensions().listAll().stream()
                .filter(summary -> summary.id().equals(id))
                .findFirst();
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.dimension_not_found",
                    "维度不存在：" + id, "Dimension does not exist: " + id);
        }
        DimensionSummary value = found.get();
        List<String> lines = new ArrayList<>();
        lines.add("id: " + value.id() + " | displayName: " + value.displayName());
        lines.add("template: " + (value.builtin() ? "(builtin)" : value.templateId()));
        lines.add("builtin: " + value.builtin()
                + " | deleteAllowed: " + !value.builtin());
        lines.add("loaded: " + value.loaded() + " | players: " + value.playerCount());
        lines.add("generator: " + value.generatorType()
                + " | biomes: " + value.biomeCount()
                + " | spawnFilter: " + value.spawnFilterEnabled());
        lines.add("generatorHash: " + value.generatorHash());
        lines.add("descriptor: " + value.path());
        ServerLevel level = source.getServer().getLevel(TemplateManager.levelKey(value.id()));
        if (level != null) {
            DimensionType type = level.dimensionType();
            lines.add("environment: ultraWarm=" + type.ultraWarm()
                    + " | natural=" + type.natural()
                    + " | hasCeiling=" + type.hasCeiling()
                    + " | hasSkyLight=" + type.hasSkyLight()
                    + " | bedWorks=" + type.bedWorks()
                    + " | respawnAnchorWorks=" + type.respawnAnchorWorks()
                    + " | piglinSafe=" + type.piglinSafe()
                    + " | hasRaids=" + type.hasRaids()
                    + " | waterEvaporates=" + type.ultraWarm());
            lines.add("height: minY=" + type.minY()
                    + " | height=" + type.height()
                    + " | logicalHeight=" + type.logicalHeight()
                    + " | ambientLight=" + type.ambientLight());
        }
        if (value.loadFailed()) {
            lines.add("unavailable: " + value.loadError());
        }
        return CommandSupport.success(source, "adt.ok.dimension_show",
                "维度详情", "Dimension details", lines);
    }

    private int create(CommandSourceStack source, String id, String template)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        ServerPlayer actor = source.getEntity() instanceof ServerPlayer player ? player : null;
        AdtResult<DimensionSummary> result = dimensions()
                .createFromTemplate(id, template, actor, false);
        DimensionSummary value = CommandSupport.value(result);
        CommandSupport.audit(source, "DIMENSION_CREATE", value.id(), true,
                "template=" + template);
        return CommandSupport.success(source, "adt.ok.dimension_created",
                "维度已创建：" + value.id(), "Dimension created: " + value.id(),
                List.of("template: " + value.templateId()
                        + " | loaded: " + value.loaded()
                        + " | descriptor: " + value.path()));
    }

    private int delete(CommandSourceStack source, String id, boolean deleteData)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        if (isBuiltin(id)) {
            throw CommandSupport.error("adt.error.builtin_protected",
                    "内置维度由服务器管理，不能删除：" + id,
                    "Built-in dimension is managed by the server and cannot be deleted: " + id);
        }
        AdtResult<String> result = dimensions().delete(id, deleteData);
        if (result.isFailure()) {
            throw CommandSupport.serviceError(result);
        }
        CommandSupport.audit(source, "DIMENSION_DELETE", id, true,
                "deleteData=" + deleteData);
        return CommandSupport.success(source, "adt.ok.dimension_deleted",
                "维度已删除：" + id + (deleteData ? "（含数据）" : ""),
                "Dimension deleted: " + id + (deleteData ? " (including data)" : ""));
    }

    private int teleport(
            CommandSourceStack source,
            String id,
            ServerPlayer explicitTarget
    ) throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        ServerPlayer target = explicitTarget;
        if (target == null) {
            target = source.getEntity() instanceof ServerPlayer player ? player : null;
        }
        if (target == null) {
            throw CommandSupport.error("adt.error.player_required",
                    "控制台执行传送时必须指定玩家：/adt dimension tp <id> <player>",
                    "Console teleport requires a player: /adt dimension tp <id> <player>");
        }
        AdtResult<String> result;
        try {
            result = dimensions().teleport(target, id);
        } catch (RuntimeException error) {
            String detail = error.getMessage() == null
                    ? error.getClass().getSimpleName()
                    : error.getMessage();
            throw CommandSupport.error("adt.error.teleport_failed",
                    "传送失败：" + target.getGameProfile().getName() + " -> " + id
                            + "（" + detail + "）",
                    "Teleport failed: " + target.getGameProfile().getName() + " -> " + id
                            + " (" + detail + ")");
        }
        if (result.isFailure()) {
            throw CommandSupport.serviceError(result);
        }
        CommandSupport.audit(source, "DIMENSION_TP", id, true,
                "player=" + target.getGameProfile().getName());
        return CommandSupport.success(source, "adt.ok.dimension_tp",
                "已传送 " + target.getGameProfile().getName() + " 到 " + id,
                "Teleported " + target.getGameProfile().getName() + " to " + id);
    }

    private int purge(CommandSourceStack source, String id) throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        if (isBuiltin(id)) {
            throw CommandSupport.error("adt.error.dimension_not_managed",
                    "内置维度没有受管生物规则，不能清理：" + id,
                    "Built-in dimension has no managed spawn rule and cannot be purged: " + id);
        }
        Optional<ServerLevel> level = dimensions().level(id);
        if (level.isEmpty()) {
            throw CommandSupport.error("adt.error.dimension_not_loaded",
                    "维度未加载：" + id, "Dimension is not loaded: " + id);
        }
        int removed = rules().purgeIllegal(level.get());
        CommandSupport.audit(source, "DIMENSION_PURGE", id, true,
                "removed=" + removed);
        return CommandSupport.success(source, "adt.ok.dimension_purged",
                "已清理 " + removed + " 个违规生物：" + id,
                "Purged " + removed + " disallowed mobs: " + id);
    }

    private void validateId(String id) throws CommandSyntaxException {
        if (!Ids.isValid(id)) {
            throw CommandSupport.error("adt.error.invalid_id",
                    "维度 ID 必须使用 namespace:path：" + id,
                    "Dimension id must use namespace:path: " + id);
        }
    }

    private DynamicDimensionService dimensions() {
        return services.require(DynamicDimensionService.class);
    }

    private boolean isBuiltin(String id) {
        return dimensions().listAll().stream()
                .anyMatch(summary -> summary.id().equals(id) && summary.builtin());
    }

    private DimensionRuleEngine rules() {
        return services.require(DimensionRuleEngine.class);
    }

    private static CompletableFuture<Suggestions> suggestAllDimensions(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.complete(builder.getRemaining(), CommandSuggestions.allDimensionIds(
                        context.getSource()))
                .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestTemplates(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.complete(builder.getRemaining(), CommandSuggestions.templateIds())
                .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestManaged(SuggestionsBuilder builder) {
        CommandSuggestions.complete(builder.getRemaining(), CommandSuggestions.managedDimensionIds())
                .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestAll(
            CommandSourceStack source,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.complete(builder.getRemaining(), CommandSuggestions.allDimensionIds(source))
                .forEach(builder::suggest);
        return builder.buildFuture();
    }
}
