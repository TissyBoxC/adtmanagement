package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.core.AdtServices;
import io.github.tissyboxc.adtmanagement.template.BiomeMode;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import io.github.tissyboxc.adtmanagement.template.TemplateSummary;
import io.github.tissyboxc.adtmanagement.template.TemplateValidationReport;
import io.github.tissyboxc.adtmanagement.util.Ids;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

final class TemplateCommand {
    private final AdtServices services;

    TemplateCommand(AdtServices services) {
        this.services = services;
    }

    LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> template = Commands.literal("template");

        template.then(Commands.literal("list")
                .executes(context -> list(context.getSource())));

        template.then(Commands.literal("show")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(TemplateCommand::suggestTemplates)
                        .executes(context -> show(
                                context.getSource(),
                                CommandSupport.id(context, "id")))));

        template.then(Commands.literal("create")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .then(Commands.argument("biome", ResourceLocationArgument.id())
                                .suggests(TemplateCommand::suggestBiomes)
                                .executes(context -> create(
                                        context.getSource(),
                                        CommandSupport.id(context, "id"),
                                        CommandSupport.id(context, "biome"),
                                        ""))
                                .then(Commands.argument("options", StringArgumentType.greedyString())
                                        .suggests(TemplateCommand::suggestCreateOptions)
                                        .executes(context -> create(
                                                context.getSource(),
                                                CommandSupport.id(context, "id"),
                                                CommandSupport.id(context, "biome"),
                                                StringArgumentType.getString(context, "options")))))));

        template.then(Commands.literal("from-player")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .executes(context -> fromPlayer(
                                context.getSource(),
                                CommandSupport.id(context, "id")))));

        template.then(Commands.literal("clone")
                .then(Commands.argument("source", ResourceLocationArgument.id())
                        .suggests(TemplateCommand::suggestTemplates)
                        .then(Commands.argument("destination", ResourceLocationArgument.id())
                                .executes(context -> clone(
                                        context.getSource(),
                                        CommandSupport.id(context, "source"),
                                        CommandSupport.id(context, "destination"))))));

        template.then(Commands.literal("delete")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(TemplateCommand::suggestTemplates)
                        .executes(context -> delete(
                                context.getSource(),
                                CommandSupport.id(context, "id")))));

        template.then(Commands.literal("validate")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(TemplateCommand::suggestTemplates)
                        .executes(context -> validate(
                                context.getSource(),
                                CommandSupport.id(context, "id")))));

        LiteralArgumentBuilder<CommandSourceStack> export = Commands.literal("export")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(TemplateCommand::suggestTemplates)
                        .executes(context -> export(
                                context.getSource(),
                                CommandSupport.id(context, "id"),
                                null))
                        .then(Commands.argument("file", StringArgumentType.greedyString())
                                .executes(context -> export(
                                        context.getSource(),
                                        CommandSupport.id(context, "id"),
                                        StringArgumentType.getString(context, "file")))));
        template.then(export);

        template.then(Commands.literal("import")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .then(Commands.argument("json", StringArgumentType.greedyString())
                                .executes(context -> importJson(
                                        context.getSource(),
                                        CommandSupport.id(context, "id"),
                                        StringArgumentType.getString(context, "json"))))));

        return template;
    }

    private int list(CommandSourceStack source) {
        List<TemplateSummary> summaries = templates().list();
        if (summaries.isEmpty()) {
            return CommandSupport.success(source, "adt.ok.template_list_empty",
                    "没有模板", "No templates");
        }
        List<String> lines = summaries.stream()
                .map(summary -> summary.id()
                        + " | " + summary.displayName()
                        + " | biomes=" + summary.biomeCount()
                        + " | structures=" + summary.structureCount()
                        + " | spawn=" + summary.spawnFilterEnabled()
                        + " | " + summary.updatedAt())
                .toList();
        return CommandSupport.success(source, "adt.ok.template_list",
                "模板列表", "Template list", lines);
    }

    private int show(CommandSourceStack source, String id) throws CommandSyntaxException {
        Optional<DimensionTemplate> found = templates().get(id);
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.template_not_found",
                    "模板不存在：" + id, "Template does not exist: " + id);
        }
        DimensionTemplate value = found.get();
        List<String> lines = new ArrayList<>();
        lines.add("id: " + value.id() + " | displayName: " + value.displayName());
        lines.add("dimensionType: " + value.dimensionType() + " | seed: " + value.seed());
        lines.add("generator: " + value.generatorType() + " | noiseSettings: " + value.noiseSettings());
        if (value.generatorType() == GeneratorKind.LAYERED) {
            LayeredGeneration layers = value.layered();
            lines.add("layered: floor=" + layers.floorBlock()
                    + " | ceiling=" + layers.ceilingBlock()
                    + " | border=" + layers.borderBlock()
                    + " | fluid=" + layers.fluid()
                    + " | floorY=" + (layers.floorAutomatic() ? "auto" : layers.floorY())
                    + " | ceilingY=" + (layers.ceilingAutomatic() ? "auto" : layers.ceilingY())
                    + " | liquidY=" + (layers.liquidEnabled() ? layers.liquidY() : "none"));
            if (layers.hasCustomFills()) {
                lines.add("layeredFills: " + String.join(", ", layers.fillDescriptions()));
            } else {
                lines.add("layeredFills: none (legacy floor/ceiling/liquid layout)");
            }
            lines.add("layeredOres: " + String.join(", ", layers.oreDescriptions()));
            if (layers.hasCustomFills()) {
                lines.add("layeredNote: ores replace any solid non-fluid block below the border");
            } else {
                lines.add("layeredNote: ores only replace solid floor/ceiling blocks; air cavities stay open");
            }
        }
        lines.add("biomeMode: " + value.biomeMode() + " | biomes: " + String.join(", ", value.biomes()));
        lines.add("structures: " + value.structures().mode() + " | "
                + String.join(", ", value.structures().structures())
                + (value.structures().structureSets().isEmpty()
                ? "" : " | sets: " + String.join(", ", value.structures().structureSets()))
                + " | forcePlacement=" + value.structures().forcePlacement());
        lines.add("spawn: " + (value.spawn().enabled() ? value.spawn().mode() : "UNRESTRICTED")
                + " | entities: " + String.join(", ", value.spawn().entities())
                + " | categories: " + String.join(", ", value.spawn().categories())
                + " | forceSpawn=" + value.spawn().forceSpawn());
        lines.add("limits: perChunk=" + value.spawn().maxPerChunk()
                + " total=" + value.spawn().maxTotal()
                + " | block(natural/spawners/eggs/commands)="
                + value.spawn().blockNatural() + "/" + value.spawn().blockSpawners()
                + "/" + value.spawn().blockSpawnEggs() + "/" + value.spawn().blockCommands());
        lines.add("environment: lockTime=" + value.environment().lockTime()
                + " fixedTime=" + value.environment().fixedTime()
                + " lockWeather=" + value.environment().lockWeather()
                + " rain=" + value.environment().raining()
                + " thunder=" + value.environment().thundering());
        lines.add("spawnPoint: " + (value.spawnPoint().enabled()
                ? value.spawnPoint().x() + "," + value.spawnPoint().y() + ","
                + value.spawnPoint().z() + " yaw=" + value.spawnPoint().yaw()
                : "automatic"));
        lines.add("updated: " + value.updatedAt() + " by " + value.createdBy());
        return CommandSupport.success(source, "adt.ok.template_show",
                "模板详情", "Template details", lines);
    }

    private int create(CommandSourceStack source, String id, String biome, String options)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        validateBiome(source, biome);
        TemplateCreateOptions parsed = TemplateCreateOptions.parse(options);
        DimensionTemplate template;
        if (parsed.generator == GeneratorKind.LAYERED) {
            template = DimensionTemplate.blankLayered(
                            id,
                            parsed.dimensionType,
                            biome,
                            parsed.layered(),
                            parsed.seed
                    )
                    .withWorld(parsed.dimensionType, parsed.seed, parsed.biomeMode);
        } else {
            template = templates().blank(id, biome, parsed.generator, parsed.noiseSettings)
                    .withWorld(parsed.dimensionType, parsed.seed, parsed.biomeMode);
        }
        if (parsed.spawnRule() != null) {
            template = template.withSpawn(parsed.spawnRule());
        }
        if (parsed.structureRule() != null) {
            template = template.withStructures(parsed.structureRule());
        }
        AdtResult<DimensionTemplate> saved = templates().save(template, true);
        DimensionTemplate value = CommandSupport.value(saved);
        CommandSupport.audit(source, "TEMPLATE_CREATE", value.id(), true,
                "biome=" + biome + "; dimensionType=" + parsed.dimensionType
                        + "; generator=" + parsed.generator
                        + (parsed.generator == GeneratorKind.LAYERED
                        ? "; layered=" + parsed.layered().oreDescriptions() : ""));
        TemplateValidationReport report = templates().validate(value);
        List<String> lines = new ArrayList<>();
        lines.add("biome: " + biome
                + " | dimensionType: " + parsed.dimensionType
                + " | generator: " + parsed.generator
                + " | forceSpawn: " + parsed.forceSpawn
                + " | forceStructures: " + parsed.forceStructures
                + " | path: " + templates().root().resolve(value.id()
                .replace(':', '/') + ".json"));
        if (!report.warnings().isEmpty()) {
            lines.add("warnings: " + String.join(" | ", report.warnings()));
        }
        return CommandSupport.success(source, "adt.ok.template_created",
                "模板已创建：" + value.id(), "Template created: " + value.id(),
                lines);
    }

    private int fromPlayer(CommandSourceStack source, String id) throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        ServerPlayer player = source.getEntity() instanceof ServerPlayer value ? value : null;
        if (player == null) {
            throw CommandSupport.error("adt.error.player_required",
                    "该命令必须由玩家执行", "This command must be run by a player");
        }
        AdtResult<DimensionTemplate> saved = templates().createFromPlayer(id, player);
        DimensionTemplate value = CommandSupport.value(saved);
        CommandSupport.audit(source, "TEMPLATE_FROM_PLAYER", value.id(), true,
                "player=" + player.getGameProfile().getName());
        return CommandSupport.success(source, "adt.ok.template_created",
                "已从玩家位置创建模板：" + value.id(),
                "Template created from player: " + value.id(),
                List.of("biome: " + String.join(", ", value.biomes())
                        + " | dimensionType: " + value.dimensionType()));
    }

    private int clone(CommandSourceStack source, String sourceId, String destinationId)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(destinationId);
        Optional<DimensionTemplate> sourceTemplate = templates().get(sourceId);
        if (sourceTemplate.isEmpty()) {
            throw CommandSupport.error("adt.error.template_not_found",
                    "源模板不存在：" + sourceId, "Source template does not exist: " + sourceId);
        }
        DimensionTemplate clone = sourceTemplate.get().withId(destinationId);
        DimensionTemplate value = CommandSupport.value(templates().save(clone, true));
        CommandSupport.audit(source, "TEMPLATE_CLONE", value.id(), true,
                "source=" + sourceId);
        return CommandSupport.success(source, "adt.ok.template_cloned",
                "模板已克隆：" + sourceId + " -> " + value.id(),
                "Template cloned: " + sourceId + " -> " + value.id());
    }

    private int delete(CommandSourceStack source, String id) throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        AdtResult<String> deleted = templates().delete(id);
        if (deleted.isFailure()) {
            throw CommandSupport.serviceError(deleted);
        }
        CommandSupport.audit(source, "TEMPLATE_DELETE", id, true, "deleted");
        return CommandSupport.success(source, "adt.ok.template_deleted",
                "模板已删除：" + id, "Template deleted: " + id);
    }

    private int validate(CommandSourceStack source, String id) throws CommandSyntaxException {
        Optional<DimensionTemplate> found = templates().get(id);
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.template_not_found",
                    "模板不存在：" + id, "Template does not exist: " + id);
        }
        TemplateValidationReport report = templates().validate(found.get());
        List<String> lines = new ArrayList<>();
        lines.add("valid: " + report.isValid());
        if (!report.errors().isEmpty()) {
            lines.add("errors: " + String.join(" | ", report.errors()));
        }
        if (!report.warnings().isEmpty()) {
            lines.add("warnings: " + String.join(" | ", report.warnings()));
        }
        return CommandSupport.success(source,
                report.isValid() ? "adt.ok.template_valid" : "adt.error.template_invalid",
                report.isValid() ? "模板有效" : "模板无效",
                report.isValid() ? "Template is valid" : "Template is invalid",
                lines);
    }

    private int export(CommandSourceStack source, String id, String file)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        Optional<DimensionTemplate> found = templates().get(id);
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.template_not_found",
                    "模板不存在：" + id, "Template does not exist: " + id);
        }
        Path exportRoot = templates().root().getParent().resolve("exports");
        Path output;
        if (file == null || file.isBlank()) {
            output = exportRoot.resolve(id.replace(':', '/') + ".json").normalize();
        } else {
            Path requested;
            try {
                requested = Path.of(file.trim());
            } catch (RuntimeException error) {
                throw CommandSupport.error("adt.error.invalid_path",
                        "无效的导出路径：" + file,
                        "Invalid export path: " + file);
            }
            if (requested.isAbsolute()) {
                throw CommandSupport.error("adt.error.export_outside_root",
                        "导出路径必须相对于 " + exportRoot.toAbsolutePath().normalize(),
                        "Export path must be relative to " + exportRoot.toAbsolutePath().normalize());
            }
            Path normalizedRoot = exportRoot.toAbsolutePath().normalize();
            output = normalizedRoot.resolve(requested).normalize();
            if (!output.startsWith(normalizedRoot)) {
                throw CommandSupport.error("adt.error.export_outside_root",
                        "导出路径不能跳出导出目录：" + exportRoot.toAbsolutePath().normalize(),
                        "Export path escapes the export root: " + exportRoot.toAbsolutePath().normalize());
            }
        }
        try {
            if (output.getParent() != null) {
                Files.createDirectories(output.getParent());
            }
            Files.writeString(output, templates().toJson(found.get()),
                    StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw CommandSupport.error("adt.error.io_error",
                    "导出失败：" + error.getMessage(),
                    "Export failed: " + error.getMessage());
        }
        CommandSupport.audit(source, "TEMPLATE_EXPORT", id, true,
                "file=" + output);
        return CommandSupport.success(source, "adt.ok.template_exported",
                "模板已导出：" + output, "Template exported: " + output);
    }

    private int importJson(CommandSourceStack source, String id, String json)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(id);
        AdtResult<DimensionTemplate> result = templates().importJson(id, json);
        DimensionTemplate value = CommandSupport.value(result);
        CommandSupport.audit(source, "TEMPLATE_IMPORT", value.id(), true, "imported");
        return CommandSupport.success(source, "adt.ok.template_imported",
                "模板已导入：" + value.id(), "Template imported: " + value.id());
    }

    private void validateId(String id) throws CommandSyntaxException {
        if (!Ids.isValid(id)) {
            throw CommandSupport.error("adt.error.invalid_id",
                    "模板 ID 必须使用 namespace:path：" + id,
                    "Template id must use namespace:path: " + id);
        }
    }

    private void validateBiome(CommandSourceStack source, String biome)
            throws CommandSyntaxException {
        if (!Ids.isValid(biome)) {
            throw CommandSupport.error("adt.error.invalid_biome",
                    "群系 ID 必须使用 namespace:path：" + biome,
                    "Biome id must use namespace:path: " + biome);
        }
        ResourceLocation location;
        try {
            location = ResourceLocation.parse(biome);
        } catch (RuntimeException error) {
            throw CommandSupport.error("adt.error.invalid_biome",
                    "无效的群系 ID：" + biome, "Invalid biome id: " + biome);
        }
        if (!source.getServer().registryAccess().registryOrThrow(Registries.BIOME)
                .containsKey(location)) {
            throw CommandSupport.error("adt.error.biome_not_found",
                    "当前注册表中没有该群系：" + biome,
                    "The current registry does not contain this biome: " + biome);
        }
    }

    private TemplateManager templates() {
        return services.require(TemplateManager.class);
    }

    static CompletableFuture<Suggestions> suggestTemplates(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.complete(builder.getRemaining(), CommandSuggestions.templateIds())
                .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestBiomes(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.complete(
                        builder.getRemaining(),
                        CommandSuggestions.biomes(context.getSource().getServer()))
                .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestCreateOptions(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.templateOptionCompletions(
                        context.getSource(), builder.getRemaining())
                .forEach(builder::suggest);
        return builder.buildFuture();
    }
}
