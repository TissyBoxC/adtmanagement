package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.arguments.StringArgumentType;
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
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import io.github.tissyboxc.adtmanagement.util.Ids;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

final class RuleCommand {
    private final AdtServices services;

    RuleCommand(AdtServices services) {
        this.services = services;
    }

    LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> rule = Commands.literal("rule");

        rule.then(Commands.literal("show")
                .then(Commands.argument("dimension", ResourceLocationArgument.id())
                        .suggests(RuleCommand::suggestManagedDimensions)
                        .executes(context -> show(
                                context.getSource(),
                                CommandSupport.id(context, "dimension")))));

        rule.then(Commands.literal("set")
                .then(Commands.argument("dimension", ResourceLocationArgument.id())
                        .suggests(RuleCommand::suggestManagedDimensions)
                        .executes(context -> {
                            throw CommandSupport.error("adt.error.rule_no_options",
                                    "至少提供一个规则选项",
                                    "Provide at least one rule option");
                        })
                        .then(Commands.argument("options", StringArgumentType.greedyString())
                                .suggests(RuleCommand::suggestRuleOptions)
                                .executes(context -> set(
                                        context.getSource(),
                                        CommandSupport.id(context, "dimension"),
                                        StringArgumentType.getString(context, "options"))))));

        rule.then(Commands.literal("template")
                .then(Commands.literal("show")
                        .then(Commands.argument("template", ResourceLocationArgument.id())
                                .suggests(TemplateCommand::suggestTemplates)
                                .executes(context -> showTemplate(
                                        context.getSource(),
                                        CommandSupport.id(context, "template")))))
                .then(Commands.literal("set")
                        .then(Commands.argument("template", ResourceLocationArgument.id())
                                .suggests(TemplateCommand::suggestTemplates)
                                .executes(context -> {
                                    throw CommandSupport.error("adt.error.rule_no_options",
                                            "至少提供一个规则选项",
                                            "Provide at least one rule option");
                                })
                                .then(Commands.argument("options", StringArgumentType.greedyString())
                                        .suggests(RuleCommand::suggestRuleOptions)
                                        .executes(context -> setTemplate(
                                                context.getSource(),
                                                CommandSupport.id(context, "template"),
                                                StringArgumentType.getString(context, "options")))))));

        return rule;
    }

    private int show(CommandSourceStack source, String dimensionId)
            throws CommandSyntaxException {
        validateId(dimensionId);
        ResourceKey<Level> key = TemplateManager.levelKey(dimensionId);
        Optional<SpawnRule> found = rules().rule(key);
        // A disabled rule is no longer enforced by the engine, but it is still the
        // stored configuration. Show it so an operator can inspect and re-enable it
        // instead of being told the dimension has no rule at all.
        if (found.isEmpty()) {
            found = dimensions().template(dimensionId).map(DimensionTemplate::spawn);
        }
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.rule_not_found",
                    "维度没有受管生成规则：" + dimensionId,
                    "Dimension has no managed spawn rule: " + dimensionId);
        }
        SpawnRule value = found.get();
        List<String> lines = new ArrayList<>();
        lines.add("dimension: " + dimensionId + " | enabled: " + value.enabled()
                + " | mode: " + value.mode());
        lines.add("entities: " + String.join(", ", value.entities()));
        lines.add("categories: " + String.join(", ", value.categories()));
        lines.add("limits: perChunk=" + value.maxPerChunk() + " total=" + value.maxTotal());
        lines.add("block: natural=" + value.blockNatural()
                + " spawners=" + value.blockSpawners()
                + " spawnEggs=" + value.blockSpawnEggs()
                + " commands=" + value.blockCommands());
        lines.add("forceSpawn: " + value.forceSpawn());
        lines.add("purgeIllegalOnLoad: " + value.purgeIllegalOnLoad());
        return CommandSupport.success(source, "adt.ok.rule_show",
                "生成规则", "Spawn rule", lines);
    }

    private int set(CommandSourceStack source, String dimensionId, String options)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(dimensionId);
        DynamicDimensionService dimensions = dimensions();
        if (dimensions.level(dimensionId).isEmpty()) {
            throw CommandSupport.error("adt.error.dimension_not_loaded",
                    "维度未加载，无法更新规则：" + dimensionId,
                    "Dimension is not loaded; cannot update its rule: " + dimensionId);
        }
        // A disabled rule is unregistered from the engine (nothing is enforced), but
        // its entities/caps/flags still live in the dimension descriptor. Reading the
        // base from the descriptor keeps `--enable` from silently rebuilding an empty
        // rule, which used to wipe every stored option.
        SpawnRule base = dimensions.template(dimensionId)
                .map(DimensionTemplate::spawn)
                .orElseGet(() -> rules().rule(TemplateManager.levelKey(dimensionId)).orElse(null));
        RuleOptions parsed = RuleOptions.parse(source, options, base);
        SpawnRule updatedRule = parsed.toSpawnRule();
        AdtResult<DimensionSummary> result = dimensions.updateSpawnRule(
                dimensionId, updatedRule);
        DimensionSummary updated = CommandSupport.value(result);
        CommandSupport.audit(source, "RULE_UPDATE", dimensionId, true,
                "mode=" + updatedRule.mode()
                        + "; entities=" + updatedRule.entities().size()
                        + "; categories=" + updatedRule.categories().size());
        List<String> lines = new ArrayList<>();
        lines.add("dimension: " + updated.id() + " | enabled: " + updatedRule.enabled()
                + " | mode: " + updatedRule.mode()
                + " | entities: " + updatedRule.entities().size()
                + " | categories: " + updatedRule.categories().size());
        lines.add("limits: perChunk=" + updatedRule.maxPerChunk()
                + " total=" + updatedRule.maxTotal());
        lines.add("block: natural=" + updatedRule.blockNatural()
                + " spawners=" + updatedRule.blockSpawners()
                + " spawnEggs=" + updatedRule.blockSpawnEggs()
                + " commands=" + updatedRule.blockCommands());
        lines.add("forceSpawn: " + updatedRule.forceSpawn());
        return CommandSupport.success(source, "adt.ok.rule_updated",
                "生成规则已更新", "Spawn rule updated", lines);
    }

    /**
     * Rule editing for a template, before any dimension is created from it.
     * <p>
     * A dimension copies its template's spawn rule when it is built, so a rule
     * configured here is already active for the very first chunk that the new
     * dimension generates. Without this path the only way to configure a rule was
     * {@code rule set <dimension>}, which requires the dimension to exist and has
     * therefore already generated its spawn area unrestricted.
     */
    private int setTemplate(CommandSourceStack source, String templateId, String options)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        validateId(templateId);
        TemplateManager templates = templates();
        Optional<DimensionTemplate> found = templates.get(templateId);
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.template_not_found",
                    "模板不存在：" + templateId,
                    "Template does not exist: " + templateId);
        }
        DimensionTemplate template = found.get();
        RuleOptions parsed = RuleOptions.parse(source, options, template.spawn());
        SpawnRule updatedRule = parsed.toSpawnRule();
        AdtResult<DimensionTemplate> saved = templates.save(
                template.withSpawn(updatedRule), true);
        DimensionTemplate stored = CommandSupport.value(saved);
        CommandSupport.audit(source, "TEMPLATE_RULE_UPDATE", templateId, true,
                "mode=" + updatedRule.mode()
                        + "; entities=" + updatedRule.entities().size()
                        + "; categories=" + updatedRule.categories().size());
        return CommandSupport.success(source, "adt.ok.template_rule_updated",
                "模板生成规则已更新", "Template spawn rule updated",
                ruleLines(templateId, stored.spawn()));
    }

    private int showTemplate(CommandSourceStack source, String templateId)
            throws CommandSyntaxException {
        validateId(templateId);
        Optional<DimensionTemplate> found = templates().get(templateId);
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.template_not_found",
                    "模板不存在：" + templateId,
                    "Template does not exist: " + templateId);
        }
        return CommandSupport.success(source, "adt.ok.template_rule_show",
                "模板生成规则", "Template spawn rule",
                ruleLines(templateId, found.get().spawn()));
    }

    private static List<String> ruleLines(String id, SpawnRule value) {
        List<String> lines = new ArrayList<>();
        lines.add("target: " + id + " | enabled: " + value.enabled()
                + " | mode: " + value.mode());
        lines.add("entities: " + String.join(", ", value.entities()));
        lines.add("categories: " + String.join(", ", value.categories()));
        lines.add("limits: perChunk=" + value.maxPerChunk() + " total=" + value.maxTotal());
        lines.add("block: natural=" + value.blockNatural()
                + " spawners=" + value.blockSpawners()
                + " spawnEggs=" + value.blockSpawnEggs()
                + " commands=" + value.blockCommands());
        lines.add("forceSpawn: " + value.forceSpawn());
        lines.add("purgeIllegalOnLoad: " + value.purgeIllegalOnLoad());
        return lines;
    }

    private void validateId(String id) throws CommandSyntaxException {
        if (!Ids.isValid(id)) {
            throw CommandSupport.error("adt.error.invalid_id",
                    "维度 ID 必须使用 namespace:path：" + id,
                    "Dimension id must use namespace:path: " + id);
        }
    }

    private DimensionRuleEngine rules() {
        return services.require(DimensionRuleEngine.class);
    }

    private DynamicDimensionService dimensions() {
        return services.require(DynamicDimensionService.class);
    }

    private TemplateManager templates() {
        return services.require(TemplateManager.class);
    }

    private static CompletableFuture<Suggestions> suggestManagedDimensions(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.complete(builder.getRemaining(),
                        CommandSuggestions.managedDimensionIds())
                .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestRuleOptions(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.ruleOptionCompletions(context.getSource(), builder.getRemaining())
                .forEach(builder::suggest);
        return builder.buildFuture();
    }
}
