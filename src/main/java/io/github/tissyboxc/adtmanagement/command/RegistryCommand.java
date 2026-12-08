package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.tissyboxc.adtmanagement.scanner.ScanCategories;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;

final class RegistryCommand {
    private static final int PAGE_SIZE = 20;

    LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> registry = Commands.literal("registry");

        registry.then(Commands.literal("list")
                .executes(context -> list(context.getSource(), null, 1))
                .then(Commands.argument("query", StringArgumentType.greedyString())
                        .suggests(RegistryCommand::suggestQuery)
                        .executes(context -> listQuery(
                                context.getSource(),
                                StringArgumentType.getString(context, "query")))));

        registry.then(Commands.literal("show")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(RegistryCommand::suggestEntryIds)
                        .executes(context -> show(
                                context.getSource(),
                                ResourceLocationArgument.getId(context, "id").toString()))));

        return registry;
    }

    private int listQuery(CommandSourceStack source, String raw) throws CommandSyntaxException {
        String value = raw == null ? "" : raw.trim();
        String filter = value.isEmpty() ? null : value;
        int page = 1;
        int split = value.lastIndexOf(' ');
        if (split > 0) {
            String tail = value.substring(split + 1);
            if (!tail.isEmpty() && tail.chars().allMatch(Character::isDigit)) {
                try {
                    page = Integer.parseInt(tail);
                } catch (NumberFormatException error) {
                    page = -1;
                }
                filter = value.substring(0, split).trim();
            }
        }
        if (page < 1 || page > 100_000) {
            throw CommandSupport.error("adt.error.page_out_of_range",
                    "页码必须在 1 到 100000 之间：" + page,
                    "Page must be between 1 and 100000: " + page);
        }
        return list(source, filter, page);
    }

    private int list(CommandSourceStack source, String filterRaw, int page)
            throws CommandSyntaxException {
        List<RegistryCatalog.Entry> all = applyFilter(
                source, RegistryCatalog.snapshot(source.getServer()), filterRaw);
        CommandSupport.Page<RegistryCatalog.Entry> paged =
                CommandSupport.Page.of(all, page, PAGE_SIZE);
        if (paged.total() == 0) {
            return CommandSupport.success(source, "adt.ok.registry_list_empty",
                    "过滤后没有条目", "No entries matched the filter",
                    List.of("filter: " + RegistryCatalog.filterDescription(filterRaw)));
        }
        if (paged.page() > paged.pages()) {
            throw CommandSupport.error("adt.error.page_out_of_range",
                    "页码超出范围，最大页码为 " + paged.pages(),
                    "Page is out of range; the last page is " + paged.pages());
        }
        List<String> lines = new ArrayList<>();
        for (RegistryCatalog.Entry entry : paged.items()) {
            lines.add(entry.registryId() + " | " + entry.category() + " | " + entry.id());
        }
        return CommandSupport.success(source, "adt.ok.registry_list",
                "注册表条目 第 " + paged.page() + "/" + paged.pages() + " 页，共 "
                        + paged.total() + " 条",
                "Registry entries page " + paged.page() + "/" + paged.pages()
                        + ", total " + paged.total(),
                lines);
    }

    private int show(CommandSourceStack source, String id) throws CommandSyntaxException {
        List<RegistryCatalog.Entry> found = RegistryCatalog.findAll(source.getServer(), id);
        if (found.isEmpty()) {
            throw CommandSupport.error("adt.error.registry_entry_not_found",
                    "当前注册表中没有该条目：" + id,
                    "The live registries do not contain this entry: " + id);
        }
        List<String> lines = new ArrayList<>();
        for (RegistryCatalog.Entry entry : found) {
            String translationKey = RegistryCatalog.translationKey(entry);
            lines.add("id: " + entry.id());
            lines.add("namespace: " + entry.namespace());
            lines.add("registry: " + entry.registryId());
            lines.add("category: " + entry.category() + " (" + entry.categoryLabel() + ")");
            lines.add("translationKey: " + (translationKey.isBlank() ? "<none>" : translationKey));
            if (found.size() > 1) {
                lines.add("-");
            }
        }
        return CommandSupport.success(source, "adt.ok.registry_show",
                found.size() == 1 ? "注册表条目详情" : "注册表条目详情（" + found.size() + " 个注册表）",
                "Registry entry details", lines);
    }

    private List<RegistryCatalog.Entry> applyFilter(
            CommandSourceStack source,
            List<RegistryCatalog.Entry> entries,
            String raw
    ) throws CommandSyntaxException {
        if (raw == null || raw.isBlank()
                || raw.equalsIgnoreCase("all")
                || raw.equalsIgnoreCase("*")) {
            return entries;
        }
        String value = raw.trim();
        String namespace = null;
        String category = null;
        if (value.toLowerCase(Locale.ROOT).startsWith("mod:")) {
            namespace = value.substring(4);
        } else if (RegistryCatalog.categories(source.getServer()).contains(value)) {
            category = value;
        } else if (value.contains(":")
                && RegistryCatalog.registryIds(source.getServer()).contains(value)) {
            category = ScanCategories.forRegistry(value).category();
        } else if (RegistryCatalog.namespaces(source.getServer()).contains(value)) {
            namespace = value;
        } else {
            throw CommandSupport.error("adt.error.invalid_registry_filter",
                    "过滤条件必须是 all、分类、mod:<命名空间> 或当前命名空间：" + value,
                    "Filter must be all, a category, mod:<namespace>, or a live namespace: " + value);
        }
        String selectedNamespace = namespace;
        String selectedCategory = category;
        return entries.stream()
                .filter(entry -> selectedNamespace == null
                        || entry.namespace().equals(selectedNamespace))
                .filter(entry -> selectedCategory == null
                        || entry.category().equals(selectedCategory))
                .toList();
    }

    private static CompletableFuture<Suggestions> suggestQuery(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        String remaining = builder.getRemaining();
        int split = remaining.lastIndexOf(' ');
        if (split < 0) {
            CommandSuggestions.complete(
                            remaining,
                            CommandSuggestions.registryFilters(context.getSource().getServer()))
                    .forEach(builder::suggest);
            return builder.buildFuture();
        }
        String filter = remaining.substring(0, split).trim();
        String pagePrefix = remaining.substring(split + 1);
        String head = remaining.substring(0, split + 1);
        if (!pagePrefix.isEmpty() && !pagePrefix.chars().allMatch(Character::isDigit)) {
            return builder.buildFuture();
        }
        int pages = 9;
        try {
            List<RegistryCatalog.Entry> entries = new RegistryCommand()
                    .applyFilter(context.getSource(),
                            RegistryCatalog.snapshot(context.getSource().getServer()),
                            filter.isEmpty() ? null : filter);
            pages = Math.max(1, (entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        } catch (RuntimeException | CommandSyntaxException ignored) {
        }
        int limit = Math.min(pages, 20);
        for (int page = 1; page <= limit; page++) {
            String value = Integer.toString(page);
            if (value.startsWith(pagePrefix)) {
                builder.suggest(head + value);
            }
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestEntryIds(
            CommandContext<CommandSourceStack> context,
            SuggestionsBuilder builder
    ) {
        CommandSuggestions.complete(
                        builder.getRemaining(),
                        CommandSuggestions.registryEntryIds(context.getSource().getServer()))
                .forEach(builder::suggest);
        return builder.buildFuture();
    }
}
