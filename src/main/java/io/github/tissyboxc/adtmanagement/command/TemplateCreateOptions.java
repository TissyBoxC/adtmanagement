package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.template.BiomeMode;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.StructureRule;
import io.github.tissyboxc.adtmanagement.util.Ids;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure parser for the greedy {@code /adt template create ... <options>} tail.
 *
 * <p>Keeping this out of the Brigadier command body makes the layered options
 * testable without a live server. The parser never touches a registry: IDs are
 * only syntax-checked here, while {@code TemplateValidator} performs the live
 * holder lookup when the template is saved.</p>
 */
final class TemplateCreateOptions {
    private static final int MIN_WORLD_Y = -2048;
    private static final int MAX_WORLD_Y = 4096;

    GeneratorKind generator = GeneratorKind.NOISE;
    String noiseSettings = "minecraft:overworld";
    String dimensionType = "minecraft:overworld";
    long seed;
    BiomeMode biomeMode = BiomeMode.FIXED;
    boolean hellPreset;
    boolean anyLayerOption;

    String floorBlock = "minecraft:stone";
    String ceilingBlock = "minecraft:deepslate";
    String borderBlock = "minecraft:bedrock";
    String fluid = "minecraft:lava";
    int floorY = LayeredGeneration.AUTO;
    int ceilingY = LayeredGeneration.AUTO;
    int liquidY = LayeredGeneration.NO_LIQUID;
    final List<LayeredGeneration.OreLayer> ores = new ArrayList<>();
    private boolean explicitOres;
    final List<LayeredGeneration.FillLayer> fills = new ArrayList<>();
    private boolean explicitFills;
    final List<String> spawnEntities = new ArrayList<>();
    final List<String> structures = new ArrayList<>();
    boolean forceSpawn;
    boolean forceStructures;
    private boolean anySpawnOption;
    private boolean anyStructureOption;
    private boolean explicitSpawnList;
    private boolean explicitStructureList;
    private RuleMode spawnMode = RuleMode.ALL;
    private RuleMode structureMode = RuleMode.ALL;

    private TemplateCreateOptions() {
    }

    static TemplateCreateOptions parse(String options) throws CommandSyntaxException {
        TemplateCreateOptions parsed = new TemplateCreateOptions();
        String trimmed = options == null ? "" : options.trim();
        if (trimmed.isEmpty()) {
            return parsed;
        }
        String[] tokens = trimmed.split("\\s+");
        // Pre-scan so --hell-preset acts as a base regardless of where it
        // appears; explicit layer flags in the main pass always override it.
        for (String token : tokens) {
            if ("--hell-preset".equals(token)) {
                parsed.applyHellPreset();
                break;
            }
        }
        for (int index = 0; index < tokens.length; index++) {
            String token = tokens[index];
            switch (token) {
                case "--hell-preset" -> {
                    // Already applied by the pre-scan.
                }
                case "--generator" -> {
                    String value = requiredValue(tokens, ++index, token);
                    if (!GeneratorKind.isKnown(value)) {
                        throw CommandSupport.error("adt.error.invalid_generator",
                                "未知生成器：" + value
                                        + "（可用：noise、flat、void、layered/custom_hell）",
                                "Unknown generator: " + value
                                        + " (available: noise, flat, void, layered/custom_hell)");
                    }
                    parsed.generator = GeneratorKind.parse(value);
                }
                case "--noise-settings" -> {
                    parsed.noiseSettings = requiredValue(tokens, ++index, token);
                }
                case "--dimension-type" -> {
                    parsed.dimensionType = requiredValue(tokens, ++index, token);
                }
                case "--seed" -> {
                    String value = requiredValue(tokens, ++index, token);
                    try {
                        parsed.seed = Long.parseLong(value);
                    } catch (NumberFormatException error) {
                        throw CommandSupport.error("adt.error.invalid_seed",
                                "无效种子：" + value, "Invalid seed: " + value);
                    }
                }
                case "--biome-mode" -> {
                    String value = requiredValue(tokens, ++index, token);
                    try {
                        parsed.biomeMode = BiomeMode.valueOf(
                                value.trim().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException error) {
                        throw CommandSupport.error("adt.error.invalid_biome_mode",
                                "未知群系模式：" + value + "（可用：fixed、checkerboard）",
                                "Unknown biome mode: " + value
                                        + " (available: fixed, checkerboard)");
                    }
                }
                case "--layer-floor" -> {
                    parsed.anyLayerOption = true;
                    parsed.floorBlock = blockId(requiredValue(tokens, ++index, token), token);
                }
                case "--layer-ceiling" -> {
                    parsed.anyLayerOption = true;
                    parsed.ceilingBlock = blockId(requiredValue(tokens, ++index, token), token);
                }
                case "--layer-border" -> {
                    parsed.anyLayerOption = true;
                    parsed.borderBlock = blockId(requiredValue(tokens, ++index, token), token);
                }
                case "--layer-fluid" -> {
                    parsed.anyLayerOption = true;
                    parsed.fluid = blockId(requiredValue(tokens, ++index, token), token);
                }
                case "--layer-floor-y" -> {
                    parsed.anyLayerOption = true;
                    parsed.floorY = layerY(requiredValue(tokens, ++index, token), token);
                }
                case "--layer-ceiling-y" -> {
                    parsed.anyLayerOption = true;
                    parsed.ceilingY = layerY(requiredValue(tokens, ++index, token), token);
                }
                case "--layer-liquid-y" -> {
                    parsed.anyLayerOption = true;
                    String value = requiredValue(tokens, ++index, token);
                    if (value.equalsIgnoreCase("none") || value.equalsIgnoreCase("off")) {
                        parsed.liquidY = LayeredGeneration.NO_LIQUID;
                    } else {
                        parsed.liquidY = parseWorldY(value, token);
                    }
                }
                case "--layer-ore" -> {
                    parsed.anyLayerOption = true;
                    if (!parsed.explicitOres) {
                        // The first explicit ore replaces the preset/default list,
                        // so `--hell-preset --layer-ore diamond...` can be narrowed.
                        parsed.ores.clear();
                        parsed.explicitOres = true;
                    }
                    String block = blockId(requiredValue(tokens, ++index, token), token);
                    int veins = parseInt(requiredValue(tokens, ++index, token), token, 0, 64);
                    int size = parseInt(requiredValue(tokens, ++index, token), token, 1, 64);
                    int minY = parseWorldY(requiredValue(tokens, ++index, token), token);
                    int maxY = parseWorldY(requiredValue(tokens, ++index, token), token);
                    if (maxY < minY) {
                        throw CommandSupport.error("adt.error.layer_ore_range",
                                "--layer-ore 的 maxY 必须大于等于 minY",
                                "--layer-ore maxY must be greater than or equal to minY");
                    }
                    parsed.ores.add(new LayeredGeneration.OreLayer(block, veins, size, minY, maxY));
                }
                case "--layer-ore-clear" -> {
                    parsed.anyLayerOption = true;
                    parsed.ores.clear();
                    parsed.explicitOres = true;
                }
                case "--layer-fill" -> {
                    parsed.anyLayerOption = true;
                    if (!parsed.explicitFills) {
                        // Like --layer-ore, the first explicit fill replaces the
                        // preset list so a preset can be narrowed deterministically.
                        parsed.fills.clear();
                        parsed.explicitFills = true;
                    }
                    String block = blockId(requiredValue(tokens, ++index, token), token);
                    int fromY = parseWorldY(requiredValue(tokens, ++index, token), token);
                    int toY = parseWorldY(requiredValue(tokens, ++index, token), token);
                    parsed.fills.add(new LayeredGeneration.FillLayer(block, fromY, toY));
                }
                case "--layer-fill-clear" -> {
                    parsed.anyLayerOption = true;
                    parsed.fills.clear();
                    parsed.explicitFills = true;
                }
                case "--force-spawn" -> {
                    parsed.anySpawnOption = true;
                    parsed.forceSpawn = true;
                }
                case "--no-force-spawn" -> parsed.forceSpawn = false;
                case "--force-structures" -> {
                    parsed.anyStructureOption = true;
                    parsed.forceStructures = true;
                }
                case "--no-force-structures" -> parsed.forceStructures = false;
                case "--spawn" -> {
                    if (!parsed.explicitSpawnList) {
                        // The first explicit entity turns the spawn rule into a
                        // whitelist, matching how --layer-ore and --layer-fill
                        // replace their preset lists.
                        parsed.spawnEntities.clear();
                        parsed.spawnMode = RuleMode.ALLOW;
                        parsed.explicitSpawnList = true;
                    }
                    parsed.anySpawnOption = true;
                    parsed.spawnEntities.add(id(requiredValue(tokens, ++index, token), token));
                }
                case "--structure" -> {
                    if (!parsed.explicitStructureList) {
                        parsed.structures.clear();
                        parsed.structureMode = RuleMode.ALLOW;
                        parsed.explicitStructureList = true;
                    }
                    parsed.anyStructureOption = true;
                    parsed.structures.add(id(requiredValue(tokens, ++index, token), token));
                }
                default -> throw CommandSupport.error("adt.error.template_unknown_option",
                        "未知模板选项：" + token, "Unknown template option: " + token);
            }
        }
        parsed.finish();
        return parsed;
    }

    LayeredGeneration layered() {
        return new LayeredGeneration(
                floorBlock,
                ceilingBlock,
                borderBlock,
                fluid,
                floorY,
                ceilingY,
                liquidY,
                List.copyOf(ores),
                List.copyOf(fills)
        );
    }

    /**
     * Returns {@code null} when the command did not touch spawn settings, so the
     * caller keeps {@link SpawnRule#unrestricted()} instead of accidentally
     * enabling an empty whitelist.
     */
    SpawnRule spawnRule() {
        if (!anySpawnOption) {
            return null;
        }
        return new SpawnRule(
                true,
                spawnMode,
                List.copyOf(spawnEntities),
                List.of(),
                0,
                0,
                false,
                false,
                false,
                false,
                false,
                forceSpawn
        );
    }

    /**
     * Returns {@code null} when the command did not touch structure settings.
     */
    StructureRule structureRule() {
        if (!anyStructureOption) {
            return null;
        }
        return new StructureRule(
                structureMode,
                List.copyOf(structures),
                List.of(),
                forceStructures
        );
    }

    private void applyHellPreset() {
        hellPreset = true;
        generator = GeneratorKind.LAYERED;
        dimensionType = "adtmanagement:custom_hell";
        floorBlock = "minecraft:stone";
        ceilingBlock = "minecraft:deepslate";
        borderBlock = "minecraft:bedrock";
        fluid = "minecraft:lava";
        // A thin auto floor (minY+4) would leave almost no solid rock for
        // ore veins. The preset therefore uses a Nether-like floor at Y=32
        // and a ceiling at Y=200, with a one-block lava sea above the floor.
        floorY = 32;
        ceilingY = 200;
        liquidY = 33;
        ores.clear();
        ores.add(new LayeredGeneration.OreLayer("minecraft:iron_ore", 8, 9, 5, 31));
        ores.add(new LayeredGeneration.OreLayer("minecraft:gold_ore", 4, 7, 5, 28));
        ores.add(new LayeredGeneration.OreLayer("minecraft:redstone_ore", 6, 8, 5, 24));
        ores.add(new LayeredGeneration.OreLayer("minecraft:diamond_ore", 1, 4, 5, 16));
        ores.add(new LayeredGeneration.OreLayer("minecraft:ancient_debris", 1, 3, 5, 12));
        fills.clear();
        fills.add(new LayeredGeneration.FillLayer("minecraft:stone", 1, 32));
        fills.add(new LayeredGeneration.FillLayer("minecraft:lava", 33, 33));
        fills.add(new LayeredGeneration.FillLayer("minecraft:deepslate", 200, 254));
        explicitFills = false;
    }

    private void finish() throws CommandSyntaxException {
        if (hellPreset) {
            // A preset without a layered generator would be meaningless.
            generator = GeneratorKind.LAYERED;
        }
        if (anyLayerOption && generator != GeneratorKind.LAYERED) {
            throw CommandSupport.error("adt.error.layer_requires_layered",
                    "层状参数需要 --generator layered（或使用 --hell-preset）",
                    "Layered options require --generator layered (or --hell-preset)");
        }
        if (Ids.validate(dimensionType).isPresent()) {
            throw CommandSupport.error("adt.error.invalid_dimension_type",
                    "无效维度类型 ID：" + dimensionType,
                    "Invalid dimension type id: " + dimensionType);
        }
        if (generator == GeneratorKind.NOISE && Ids.validate(noiseSettings).isPresent()) {
            throw CommandSupport.error("adt.error.invalid_noise_settings",
                    "无效噪声设置 ID：" + noiseSettings,
                    "Invalid noise settings id: " + noiseSettings);
        }
    }

    private static String blockId(String value, String option) throws CommandSyntaxException {
        if (!Ids.isValid(value)) {
            throw CommandSupport.error("adt.error.invalid_layer_id",
                    option + " 需要 namespace:path 形式的 ID：" + value,
                    option + " requires a namespace:path id: " + value);
        }
        return value;
    }

    private static String id(String value, String option) throws CommandSyntaxException {
        if (!Ids.isValid(value)) {
            throw CommandSupport.error("adt.error.invalid_registry_id",
                    option + " 需要 namespace:path 形式的 ID：" + value,
                    option + " requires a namespace:path id: " + value);
        }
        return value;
    }

    private static int layerY(String value, String option) throws CommandSyntaxException {
        if (value.equalsIgnoreCase("auto")) {
            return LayeredGeneration.AUTO;
        }
        return parseWorldY(value, option);
    }

    private static int parseWorldY(String value, String option) throws CommandSyntaxException {
        return parseInt(value, option, MIN_WORLD_Y, MAX_WORLD_Y);
    }

    private static int parseInt(String value, String option, int min, int max)
            throws CommandSyntaxException {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed >= min && parsed <= max) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
        }
        throw CommandSupport.error("adt.error.layer_invalid_number",
                option + " 需要 " + min + ".." + max + " 的整数：" + value,
                option + " requires an integer in " + min + ".." + max + ": " + value);
    }

    private static String requiredValue(String[] tokens, int index, String option)
            throws CommandSyntaxException {
        if (index >= tokens.length || tokens[index].startsWith("--")) {
            throw CommandSupport.error("adt.error.template_missing_value",
                    "选项缺少参数：" + option, "Option requires a value: " + option);
        }
        return tokens[index];
    }
}
