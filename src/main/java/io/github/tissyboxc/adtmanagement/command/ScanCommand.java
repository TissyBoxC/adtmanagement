package io.github.tissyboxc.adtmanagement.command;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.core.AdtServices;
import io.github.tissyboxc.adtmanagement.scanner.ScanCategories;
import io.github.tissyboxc.adtmanagement.scanner.ScanFilter;
import io.github.tissyboxc.adtmanagement.scanner.ScanService;
import io.github.tissyboxc.adtmanagement.scanner.ScanSummary;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;

final class ScanCommand {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private final AdtServices services;

    ScanCommand(AdtServices services) {
        this.services = services;
    }

    LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> scan = Commands.literal("scan");
        scan.executes(context -> runScan(context.getSource(), null, null, false));
        scan.then(Commands.literal("list")
                .executes(context -> listScans(context.getSource())));
        addFlagBranches(
                scan,
                EnumSet.allOf(ScanFlag.class),
                EnumSet.noneOf(ScanFlag.class),
                null,
                null,
                false
        );
        return scan;
    }

    private void addFlagBranches(
            ArgumentBuilder<CommandSourceStack, ?> builder,
            EnumSet<ScanFlag> remaining,
            EnumSet<ScanFlag> included,
            String baseNamespace,
            String baseCategory,
            boolean baseJson
    ) {
        // Every prefix must be executable: `/adt scan --mod x` is valid on its own,
        // and so is `/adt scan --mod x --json`. Registering `executes` only once all
        // flags had been consumed made every partial combination unparseable, which
        // is why `/adt scan --mod minecraft` used to report "Unknown command".
        builder.executes(context -> executeWithFlags(
                context,
                included,
                baseNamespace,
                baseCategory,
                baseJson
        ));
        if (remaining.isEmpty()) {
            return;
        }

        for (ScanFlag flag : List.copyOf(remaining)) {
            EnumSet<ScanFlag> nextRemaining = EnumSet.copyOf(remaining);
            nextRemaining.remove(flag);
            EnumSet<ScanFlag> nextIncluded = EnumSet.copyOf(included);
            nextIncluded.add(flag);

            switch (flag) {
                case MOD -> {
                    LiteralArgumentBuilder<CommandSourceStack> flagNode = Commands.literal("--mod");
                    ArgumentBuilder<CommandSourceStack, ?> valueNode = Commands.argument(
                                    "namespace", StringArgumentType.word())
                            .suggests((context, suggestions) -> {
                                String remainingText = suggestions.getRemaining();
                                CommandSuggestions.complete(remainingText,
                                                CommandSuggestions.namespaces(context.getSource().getServer()))
                                        .forEach(suggestions::suggest);
                                return suggestions.buildFuture();
                            });
                    addFlagBranches(valueNode, nextRemaining, nextIncluded,
                            baseNamespace, baseCategory, baseJson);
                    flagNode.then(valueNode);
                    builder.then(flagNode);
                }
                case CATEGORY -> {
                    LiteralArgumentBuilder<CommandSourceStack> flagNode = Commands.literal("--category");
                    ArgumentBuilder<CommandSourceStack, ?> valueNode = Commands.argument(
                                    "category", ResourceLocationArgument.id())
                            .suggests((context, suggestions) -> {
                                String remainingText = suggestions.getRemaining();
                                CommandSuggestions.complete(remainingText,
                                                CommandSuggestions.registryIds(context.getSource().getServer()))
                                        .forEach(suggestions::suggest);
                                return suggestions.buildFuture();
                            });
                    addFlagBranches(valueNode, nextRemaining, nextIncluded,
                            baseNamespace, baseCategory, baseJson);
                    flagNode.then(valueNode);
                    builder.then(flagNode);
                }
                case JSON -> {
                    LiteralArgumentBuilder<CommandSourceStack> flagNode = Commands.literal("--json");
                    addFlagBranches(flagNode, nextRemaining, nextIncluded,
                            baseNamespace, baseCategory, true);
                    builder.then(flagNode);
                }
                default -> throw new IllegalStateException("Unhandled scan flag " + flag);
            }
        }
    }

    private int executeWithFlags(
            CommandContext<CommandSourceStack> context,
            EnumSet<ScanFlag> included,
            String baseNamespace,
            String baseCategory,
            boolean baseJson
    ) throws CommandSyntaxException {
        String namespace = included.contains(ScanFlag.MOD)
                ? StringArgumentType.getString(context, "namespace")
                : baseNamespace;
        String category = included.contains(ScanFlag.CATEGORY)
                ? CommandSupport.id(context, "category")
                : baseCategory;
        boolean json = baseJson || included.contains(ScanFlag.JSON);
        return runScan(context.getSource(), namespace, category, json);
    }

    private int runScan(
            CommandSourceStack source,
            String namespace,
            String category,
            boolean json
    ) throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        ScanService scan = services.require(ScanService.class);
        String resolvedCategory = resolveCategory(source, category);
        ScanFilter filter;
        try {
            filter = new ScanFilter(namespace, resolvedCategory);
        } catch (IllegalArgumentException error) {
            throw CommandSupport.error("adt.error.invalid_filter",
                    "扫描过滤条件无效：" + error.getMessage(),
                    "Invalid scan filter: " + error.getMessage());
        }
        if (scan.isScanning()) {
            throw CommandSupport.error("adt.error.scan_busy",
                    "已有扫描正在进行",
                    "A registry scan is already running");
        }
        // A full scan writes several megabytes across hundreds of files. Doing that
        // inline would freeze the server thread for the whole write, so the scan is
        // started asynchronously and the result is reported once it is ready.
        scan.scanAsync(source.getServer(), filter).whenComplete((result, error) ->
                source.getServer().execute(() -> reportScan(source, result, error, json)));
        return CommandSupport.success(source, "adt.ok.scan_started",
                "扫描已开始，完成后会输出结果", "Scan started; results will be reported when finished");
    }

    private static void reportScan(
            CommandSourceStack source,
            AdtResult<ScanSummary> result,
            Throwable error,
            boolean json
    ) {
        if (error != null) {
            source.sendFailure(net.minecraft.network.chat.Component.literal(
                    "Scan failed: " + error.getMessage()));
            return;
        }
        if (result == null || result.isFailure()) {
            source.sendFailure(net.minecraft.network.chat.Component.literal(
                    "Scan failed: " + (result == null ? "unknown" : result.errorMessage())));
            return;
        }
        ScanSummary summary = result.value();
        CommandSupport.audit(source, "SCAN", summary.scanId(), true,
                summary.totalEntries() + " entries; filter " + summary.filterDescription());
        if (json) {
            source.sendSuccess(() -> net.minecraft.network.chat.Component.literal(GSON.toJson(summary)), false);
            return;
        }
        List<String> lines = new ArrayList<>();
        lines.add("scanId: " + summary.scanId());
        lines.add("entries: " + summary.totalEntries() + " | registries: "
                + summary.registryCount() + " | mods: " + summary.modCount()
                + " | warnings: " + summary.warningCount());
        lines.add("filter: " + summary.filterDescription());
        lines.add("started: " + summary.startedAt() + " | completed: " + summary.completedAt());
        lines.add("output: " + summary.outputPath());
        CommandSupport.success(source, "adt.ok.scan_complete",
                "扫描完成", "Scan completed", lines);
    }

    private int listScans(CommandSourceStack source) {
        ScanService scan = services.require(ScanService.class);
        List<ScanSummary> summaries = scan.list(20);
        if (summaries.isEmpty()) {
            return CommandSupport.success(source, "adt.ok.scan_list_empty",
                    "没有已保存的扫描", "No saved scans");
        }
        List<String> lines = summaries.stream()
                .map(summary -> summary.scanId()
                        + " | " + summary.totalEntries() + " entries"
                        + " | " + summary.completedAt()
                        + " | " + summary.outputPath())
                .toList();
        return CommandSupport.success(source, "adt.ok.scan_list",
                "最近扫描（最多 20 条）", "Recent scans (up to 20)", lines);
    }

    private String resolveCategory(CommandSourceStack source, String raw)
            throws CommandSyntaxException {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        List<String> registryIds = RegistryCatalog.registryIds(source.getServer());
        List<String> categories = RegistryCatalog.categories(source.getServer());
        if (value.contains(":")) {
            if (registryIds.contains(value)) {
                return ScanCategories.forRegistry(value).category();
            }
            int colon = value.indexOf(':');
            String namespace = value.substring(0, colon);
            String path = value.substring(colon + 1);
            if (namespace.equals("minecraft") && categories.contains(path)) {
                return path;
            }
            throw CommandSupport.error("adt.error.invalid_category",
                    "当前注册表列表中没有该注册表 ID：" + value,
                    "The live registry list has no registry id: " + value);
        }
        if (!categories.contains(value)) {
            throw CommandSupport.error("adt.error.invalid_category",
                    "未知扫描分类：" + value + "（可用分类：" + String.join(", ", categories) + "）",
                    "Unknown scan category: " + value
                            + " (available: " + String.join(", ", categories) + ")");
        }
        return value;
    }

    private enum ScanFlag {
        MOD,
        CATEGORY,
        JSON
    }
}
