package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.util.Ids;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/**
 * Parser for the repeatable rule-set options. The dimension remains a normal
 * Brigadier argument; the option tail is greedy so entity/category flags can be
 * repeated any number of times and in any order while still having contextual
 * completions.
 */
record RuleOptions(
        boolean enabled,
        RuleMode mode,
        List<String> entities,
        List<String> categories,
        int maxPerChunk,
        int maxTotal,
        boolean blockNatural,
        boolean blockSpawnEggs,
        boolean blockSpawners,
        boolean blockCommands,
        boolean purgeIllegalOnLoad,
        boolean forceSpawn
) {
    static RuleOptions parse(CommandSourceStack source, String input, SpawnRule base)
            throws CommandSyntaxException {
        // Null-tolerant so a probe or a test can parse a mode/cap-only tail without
        // a live server; only `--category` actually needs the registry.
        List<String> available = source == null || source.getServer() == null
                ? List.of()
                : CommandSuggestions.mobCategories(source.getServer());
        return parse(input, base, available::contains,
                value -> BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(value)),
                available);
    }

    /**
     * Server-free overload for tests: the category list is supplied by the
     * caller and entity existence is not checked (id syntax still is).
     */
    static RuleOptions parse(String input, SpawnRule base, Predicate<String> categoryValidator)
            throws CommandSyntaxException {
        return parse(input, base, categoryValidator, value -> true, List.of());
    }

    /**
     * The single implementation. Both registries are injected so the parser can
     * be exercised without a running server; production passes the live lookups.
     */
    static RuleOptions parse(
            String input,
            SpawnRule base,
            Predicate<String> categoryValidator,
            Predicate<String> entityValidator,
            List<String> availableCategories
    ) throws CommandSyntaxException {
        // `rule set` is an explicit edit, so it activates the rule unless the
        // operator asks otherwise with `--disable` or `--reset`. Keeping a
        // disabled rule disabled would silently make a new cap or flag inert.
        boolean enabled = true;
        if (base == null) {
            base = SpawnRule.unrestricted();
        }
        RuleMode mode = base.mode();
        List<String> entities = new ArrayList<>(base.entities());
        List<String> categories = new ArrayList<>(base.categories());
        int maxPerChunk = base.maxPerChunk();
        int maxTotal = base.maxTotal();
        boolean blockNatural = base.blockNatural();
        boolean blockSpawnEggs = base.blockSpawnEggs();
        boolean blockSpawners = base.blockSpawners();
        boolean blockCommands = base.blockCommands();
        boolean purgeIllegalOnLoad = base.purgeIllegalOnLoad();
        boolean forceSpawn = base.forceSpawn();
        boolean modeSpecified = false;
        boolean listSpecified = false;
        boolean reset = false;

        String trimmed = input == null ? "" : input.trim();
        if (trimmed.isEmpty()) {
            throw CommandSupport.error("adt.error.rule_no_options",
                    "至少提供一个规则选项", "Provide at least one rule option");
        }
        String[] tokens = trimmed.split("\\s+");
        for (int index = 0; index < tokens.length; index++) {
            String token = tokens[index];
            switch (token) {
                case "--mode" -> {
                    String value = requiredValue(tokens, ++index, token);
                    mode = parseMode(value);
                    modeSpecified = true;
                }
                case "--whitelist" -> {
                    mode = RuleMode.ALLOW;
                    modeSpecified = true;
                }
                case "--blacklist" -> {
                    mode = RuleMode.DENY;
                    modeSpecified = true;
                }
                case "--unrestricted" -> {
                    mode = RuleMode.ALL;
                    modeSpecified = true;
                }
                case "--entity" -> {
                    String value = requiredValue(tokens, ++index, token);
                    String entity = validateEntity(value, entityValidator);
                    listSpecified = true;
                    if (!entities.contains(entity)) {
                        entities.add(entity);
                    }
                }
                case "--remove-entity" -> {
                    String value = requiredValue(tokens, ++index, token);
                    // Removing is not an "allow only these" edit, so it must not
                    // upgrade ALL to ALLOW; a missing entry is simply a no-op.
                    entities.remove(normalizeEntity(value));
                }
                case "--category" -> {
                    String value = requiredValue(tokens, ++index, token);
                    String category = validateCategory(value, categoryValidator, availableCategories);
                    listSpecified = true;
                    if (!categories.contains(category)) {
                        categories.add(category);
                    }
                }
                case "--remove-category" -> {
                    String value = requiredValue(tokens, ++index, token);
                    // Removing only normalizes; a name that is no longer in the
                    // registry must still be removable from an old rule.
                    categories.remove(value.toLowerCase(Locale.ROOT));
                }
                case "--max-per-chunk" -> {
                    maxPerChunk = parseLimit(
                            requiredValue(tokens, ++index, token), token);
                }
                case "--max-total" -> {
                    maxTotal = parseLimit(
                            requiredValue(tokens, ++index, token), token);
                }
                case "--block-natural" -> blockNatural = true;
                case "--block-spawn-eggs" -> blockSpawnEggs = true;
                case "--block-spawners" -> blockSpawners = true;
                case "--block-commands" -> blockCommands = true;
                case "--purge-on-load" -> purgeIllegalOnLoad = true;
                case "--force-spawn" -> forceSpawn = true;
                case "--unblock-natural" -> blockNatural = false;
                case "--unblock-spawn-eggs" -> blockSpawnEggs = false;
                case "--unblock-spawners" -> blockSpawners = false;
                case "--unblock-commands" -> blockCommands = false;
                case "--no-purge" -> purgeIllegalOnLoad = false;
                case "--no-force-spawn" -> forceSpawn = false;
                case "--enable" -> enabled = true;
                case "--disable" -> enabled = false;
                case "--clear-entities" -> entities.clear();
                case "--clear-categories" -> categories.clear();
                // `--reset` is applied after the loop so it wins regardless of
                // where it appears; otherwise `--reset --block-natural` would
                // leave a disabled rule that still carries a flag.
                case "--reset" -> reset = true;
                default -> throw CommandSupport.error("adt.error.rule_unknown_option",
                        "未知规则选项：" + token,
                        "Unknown rule option: " + token);
            }
        }
        mode = resolveMode(mode, modeSpecified, listSpecified);
        if (reset) {
            enabled = false;
            mode = RuleMode.ALL;
            entities.clear();
            categories.clear();
            maxPerChunk = 0;
            maxTotal = 0;
            blockNatural = false;
            blockSpawnEggs = false;
            blockSpawners = false;
            blockCommands = false;
            purgeIllegalOnLoad = false;
            forceSpawn = false;
        }
        entities.sort(String::compareTo);
        categories.sort(String::compareTo);
        return new RuleOptions(
                enabled,
                mode,
                List.copyOf(entities),
                List.copyOf(categories),
                maxPerChunk,
                maxTotal,
                blockNatural,
                blockSpawnEggs,
                blockSpawners,
                blockCommands,
                purgeIllegalOnLoad,
                forceSpawn
        );
    }

    SpawnRule toSpawnRule() {
        return new SpawnRule(
                enabled,
                mode,
                entities,
                categories,
                maxPerChunk,
                maxTotal,
                blockNatural,
                blockSpawnEggs,
                blockSpawners,
                blockCommands,
                purgeIllegalOnLoad,
                forceSpawn
        );
    }

    /**
     * Caps, source flags and environment settings are orthogonal to the
     * entity/category list. Only a list edit implies "allow only these";
     * a cap-only or flag-only edit must keep {@link RuleMode#ALL} so the
     * dimension does not silently lose every mob.
     */
    static RuleMode resolveMode(RuleMode baseMode, boolean modeSpecified, boolean listSpecified) {
        if (!modeSpecified && listSpecified && baseMode == RuleMode.ALL) {
            return RuleMode.ALLOW;
        }
        return baseMode;
    }

    private static String requiredValue(String[] tokens, int index, String option)
            throws CommandSyntaxException {
        if (index >= tokens.length || tokens[index].startsWith("--")) {
            throw CommandSupport.error("adt.error.rule_missing_value",
                    "选项缺少参数：" + option,
                    "Option requires a value: " + option);
        }
        return tokens[index];
    }

    private static RuleMode parseMode(String value) throws CommandSyntaxException {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        RuleMode mode = switch (normalized) {
            case "allow", "whitelist", "white" -> RuleMode.ALLOW;
            case "deny", "blacklist", "black" -> RuleMode.DENY;
            case "all", "off", "none", "unrestricted" -> RuleMode.ALL;
            default -> null;
        };
        if (mode != null) {
            return mode;
        }
        throw CommandSupport.error("adt.error.rule_mode",
                "模式必须是白名单（ALLOW/whitelist）、黑名单（DENY/blacklist）或不限制（ALL/off）",
                "Mode must be whitelist (ALLOW), blacklist (DENY) or unrestricted (ALL/off)");
    }

    private static String normalizeEntity(String value) throws CommandSyntaxException {
        if (!Ids.isValid(value)) {
            throw CommandSupport.error("adt.error.invalid_id",
                    "实体 ID 必须使用 namespace:path：" + value,
                    "Entity id must use namespace:path: " + value);
        }
        ResourceLocation location;
        try {
            location = ResourceLocation.parse(value);
        } catch (RuntimeException error) {
            throw CommandSupport.error("adt.error.invalid_id",
                    "无效的实体 ID：" + value,
                    "Invalid entity id: " + value);
        }
        return value;
    }

    private static String validateEntity(String value, Predicate<String> entityValidator)
            throws CommandSyntaxException {
        String entity = normalizeEntity(value);
        if (!entityValidator.test(entity)) {
            throw CommandSupport.error("adt.error.entity_not_found",
                    "当前注册表中没有该实体：" + value,
                    "The current registry does not contain this entity: " + value);
        }
        return entity;
    }

    private static String validateCategory(
            String value,
            Predicate<String> categoryValidator,
            List<String> availableCategories
    )
            throws CommandSyntaxException {
        String normalized = value.toLowerCase(Locale.ROOT);
        if (!categoryValidator.test(normalized)) {
            throw CommandSupport.error("adt.error.category_not_found",
                    "当前实体注册表中没有该分类：" + value,
                    "The current entity registry has no such category: " + value
                            + (availableCategories.isEmpty() ? ""
                            : " (available: " + String.join(", ", availableCategories) + ")"));
        }
        return normalized;
    }

    private static int parseLimit(String value, String option) throws CommandSyntaxException {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed >= 0 && parsed <= 1_000_000) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
        }
        throw CommandSupport.error("adt.error.rule_limit",
                option + " 必须是 0..1000000 的整数",
                option + " must be an integer in 0..1000000");
    }
}
