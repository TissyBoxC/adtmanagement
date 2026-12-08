package io.github.tissyboxc.adtmanagement.scanner;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Human-readable, stable category names for registry ids. Unknown registries
 * are deliberately supported so new mods (or future Minecraft versions) are
 * still exported instead of silently disappearing.
 */
public final class ScanCategories {
    /**
     * The three category chips that stay visible in the registry facet bar.
     * The fourth pinned chip is the synthetic {@link #TERRAIN_GROUP}.
     */
    public static final List<String> PINNED_CATEGORIES =
            List.of("entity_types", "structures", "biomes");
    public static final String TERRAIN_GROUP = "terrain";
    private static final List<String> TERRAIN_CATEGORIES =
            List.of("blocks", "fluids", "noise_settings", "dimension_types",
                    "world_presets", "flat_presets");

    private static final Map<String, Definition> KNOWN = new LinkedHashMap<>();

    static {
        define("minecraft:block", "blocks", "Blocks");
        define("minecraft:item", "items", "Items");
        define("minecraft:entity_type", "entity_types", "Entity types");
        define("minecraft:worldgen/biome", "biomes", "Biomes / terrain");
        define("minecraft:dimension_type", "dimension_types", "Dimension types");
        define("minecraft:dimension", "dimensions", "Dimensions");
        define("minecraft:worldgen/structure", "structures", "Structures / buildings");
        define("minecraft:worldgen/structure_set", "structure_sets", "Structure sets");
        define("minecraft:worldgen/configured_feature", "configured_features", "Configured features");
        define("minecraft:worldgen/placed_feature", "placed_features", "Placed features");
        define("minecraft:worldgen/template_pool", "template_pools", "Structure template pools");
        define("minecraft:worldgen/processor_list", "processor_lists", "Structure processor lists");
        define("minecraft:worldgen/configured_carver", "configured_carvers", "Configured carvers");
        define("minecraft:worldgen/world_preset", "world_presets", "World presets");
        define("minecraft:worldgen/flat_level_generator_preset", "flat_presets", "Flat world presets");
        define("adtmanagement:runtime_levels", "runtime_dimensions", "Runtime-loaded dimensions");
        define("minecraft:worldgen/noise_settings", "noise_settings", "Noise settings");
        define("minecraft:worldgen/noise", "noises", "Noise parameters");
        define("minecraft:worldgen/density_function", "density_functions", "Density functions");
        define("minecraft:worldgen/carver", "carvers", "Carvers");
        define("minecraft:mob_effect", "mob_effects", "Mob effects");
        define("minecraft:enchantment", "enchantments", "Enchantments");
        define("minecraft:potion", "potions", "Potions");
        define("minecraft:block_entity_type", "block_entity_types", "Block entity types");
        define("minecraft:menu", "menu_types", "Menu types");
        define("minecraft:recipe_type", "recipe_types", "Recipe types");
        define("minecraft:recipe_serializer", "recipe_serializers", "Recipe serializers");
        define("minecraft:particle_type", "particle_types", "Particle types");
        define("minecraft:sound_event", "sound_events", "Sound events");
        define("minecraft:stat_type", "stat_types", "Stat types");
        define("minecraft:command_argument_type", "command_argument_types", "Command argument types");
        define("minecraft:attribute", "attributes", "Attributes");
        define("minecraft:fluid", "fluids", "Fluids");
        define("minecraft:game_event", "game_events", "Game events");
        define("minecraft:painting_variant", "painting_variants", "Painting variants");
        define("minecraft:trim_material", "trim_materials", "Armor trim materials");
        define("minecraft:trim_pattern", "trim_patterns", "Armor trim patterns");
        define("minecraft:armor_material", "armor_materials", "Armor materials");
        define("minecraft:creative_mode_tab", "creative_mode_tabs", "Creative mode tabs");
        define("minecraft:data_component_type", "data_component_types", "Data component types");
        define("minecraft:loot_table", "loot_tables", "Loot tables");
        define("minecraft:item_modifier", "item_modifiers", "Item modifiers");
        define("minecraft:predicate", "predicates", "Predicates");
        define("minecraft:advancement", "advancements", "Advancements");
        define("minecraft:recipe", "recipes", "Recipes");
        define("minecraft:worldgen/feature", "feature_types", "Feature types");
        define("minecraft:worldgen/structure_type", "structure_types", "Structure types");
        define("minecraft:worldgen/structure_placement", "structure_placements", "Structure placement types");
        define("minecraft:worldgen/placement_modifier", "placement_modifiers", "Placement modifiers");
        define("minecraft:worldgen/pool_alias_binding", "pool_alias_bindings", "Pool alias bindings");
        define("minecraft:worldgen/structure_processor", "structure_processors", "Structure processors");
        define("minecraft:worldgen/structure_pool_element", "structure_pool_elements", "Structure pool elements");
        define("minecraft:worldgen/rule_test", "rule_tests", "Rule tests");
        define("minecraft:worldgen/pos_rule_test", "pos_rule_tests", "Position rule tests");
        define("minecraft:worldgen/block_state_provider_type", "block_state_providers", "Block state providers");
        define("minecraft:worldgen/feature_size_type", "feature_size_types", "Feature size types");
        define("minecraft:worldgen/height_provider_type", "height_provider_types", "Height provider types");
        define("minecraft:worldgen/int_provider_type", "int_provider_types", "Int provider types");
        define("minecraft:worldgen/float_provider_type", "float_provider_types", "Float provider types");
        define("minecraft:worldgen/block_predicate_type", "block_predicate_types", "Block predicate types");
        define("minecraft:worldgen/foliage_placer_type", "foliage_placer_types", "Foliage placer types");
        define("minecraft:worldgen/trunk_placer_type", "trunk_placer_types", "Trunk placer types");
        define("minecraft:worldgen/tree_decorator_type", "tree_decorator_types", "Tree decorator types");
        define("minecraft:worldgen/structure_piece", "structure_pieces", "Structure piece types");
        define("minecraft:worldgen/biome_source", "biome_sources", "Biome source types");
        define("minecraft:worldgen/chunk_generator", "chunk_generators", "Chunk generator types");
        define("minecraft:worldgen/material_condition", "material_conditions", "Surface material conditions");
        define("minecraft:worldgen/material_rule", "material_rules", "Surface material rules");
        define("minecraft:worldgen/density_function_type", "density_function_types", "Density function types");
        define("minecraft:worldgen/multi_noise_biome_source_parameter_list", "multi_noise_parameters",
                "Multi-noise biome parameters");
        define("minecraft:worldgen/root_placer_type", "root_placer_types", "Root placer types");
        define("minecraft:worldgen/placement_modifier_type", "placement_modifiers", "Placement modifiers");
        define("minecraft:damage_type", "damage_types", "Damage types");
        define("minecraft:jukebox_song", "jukebox_songs", "Jukebox songs");
        define("minecraft:banner_pattern", "banner_patterns", "Banner patterns");
        define("minecraft:cat_variant", "cat_variants", "Cat variants");
        define("minecraft:wolf_variant", "wolf_variants", "Wolf variants");
        define("minecraft:frog_variant", "frog_variants", "Frog variants");
        define("minecraft:villager_type", "villager_types", "Villager types");
        define("minecraft:villager_profession", "villager_professions", "Villager professions");
        define("minecraft:point_of_interest_type", "point_of_interest_types", "Point of interest types");
        define("minecraft:memory_module_type", "memory_module_types", "Memory module types");
        define("minecraft:sensor_type", "sensor_types", "Sensor types");
        define("minecraft:activity", "activities", "Entity activities");
        define("minecraft:schedule", "schedules", "Entity schedules");
        define("minecraft:trigger_type", "trigger_types", "Criterion trigger types");
        define("minecraft:chat_type", "chat_types", "Chat types");
        define("minecraft:chunk_status", "chunk_statuses", "Chunk statuses");
        define("minecraft:block_type", "block_types", "Block type codecs");
        define("minecraft:position_source_type", "position_source_types", "Position source types");
        define("minecraft:number_format_type", "number_format_types", "Number format types");
        define("minecraft:custom_stat", "custom_stats", "Custom statistics");
        define("minecraft:decorated_pot_pattern", "decorated_pot_patterns", "Decorated pot patterns");
        define("minecraft:map_decoration_type", "map_decoration_types", "Map decoration types");
        define("minecraft:item_sub_predicate_type", "item_sub_predicate_types", "Item sub-predicate types");
        define("minecraft:entity_sub_predicate_type", "entity_sub_predicate_types", "Entity sub-predicate types");
        define("minecraft:rule_block_entity_modifier", "rule_block_entity_modifiers", "Rule block entity modifiers");
        define("minecraft:enchantment_provider", "enchantment_providers", "Enchantment providers");
        define("minecraft:enchantment_provider_type", "enchantment_provider_types", "Enchantment provider types");
        define("minecraft:enchantment_effect_component_type", "enchantment_effect_component_types",
                "Enchantment effect component types");
        define("minecraft:enchantment_entity_effect_type", "enchantment_entity_effect_types",
                "Enchantment entity effect types");
        define("minecraft:enchantment_location_based_effect_type", "enchantment_location_effect_types",
                "Enchantment location effect types");
        define("minecraft:enchantment_level_based_value_type", "enchantment_level_value_types",
                "Enchantment level value types");
        define("minecraft:enchantment_value_effect_type", "enchantment_value_effect_types",
                "Enchantment value effect types");
        define("minecraft:loot_condition_type", "loot_condition_types", "Loot condition types");
        define("minecraft:loot_function_type", "loot_function_types", "Loot function types");
        define("minecraft:loot_pool_entry_type", "loot_pool_entry_types", "Loot pool entry types");
        define("minecraft:loot_number_provider_type", "loot_number_provider_types", "Loot number provider types");
        define("minecraft:loot_nbt_provider_type", "loot_nbt_provider_types", "Loot NBT provider types");
        define("minecraft:loot_score_provider_type", "loot_score_provider_types", "Loot score provider types");
        define("minecraft:block_predicate_type", "block_predicate_types", "Block predicate types");
        define("minecraft:height_provider_type", "height_provider_types", "Height provider types");
        define("minecraft:int_provider_type", "int_provider_types", "Int provider types");
        define("minecraft:float_provider_type", "float_provider_types", "Float provider types");
        define("minecraft:rule_test", "rule_tests", "Rule tests");
        define("minecraft:pos_rule_test", "pos_rule_tests", "Position rule tests");
        define("minecraft:instrument", "instruments", "Instruments");
        define("neoforge:biome_modifier_serializers", "biome_modifier_serializers", "Biome modifier serializers");
        define("neoforge:condition_codecs", "condition_codecs", "Condition codecs");
        define("neoforge:fluid_ingredient_type", "fluid_ingredient_types", "Fluid ingredient types");
        define("neoforge:fluid_type", "fluid_types", "Fluid types");
        define("neoforge:global_loot_modifier_serializers", "global_loot_modifier_serializers",
                "Global loot modifier serializers");
        define("neoforge:holder_set_type", "holder_set_types", "Holder set types");
        define("neoforge:ingredient_serializer", "ingredient_serializers", "Ingredient serializers");
        define("neoforge:structure_modifier_serializers", "structure_modifier_serializers",
                "Structure modifier serializers");
    }

    private ScanCategories() {
    }

    public static Definition forRegistry(String registryId) {
        Definition known = KNOWN.get(registryId);
        if (known != null) {
            return known;
        }
        String safe = sanitize(registryId);
        return new Definition("other_" + safe, "Other (" + registryId + ")");
    }

    public static String sanitize(String value) {
        String lower = value == null ? "unknown" : value.toLowerCase(Locale.ROOT);
        StringBuilder result = new StringBuilder(lower.length());
        boolean lastUnderscore = false;
        for (int index = 0; index < lower.length(); index++) {
            char character = lower.charAt(index);
            boolean allowed = (character >= 'a' && character <= 'z')
                    || (character >= '0' && character <= '9')
                    || character == '_' || character == '.' || character == '-';
            if (allowed) {
                if (character == '_' && lastUnderscore) {
                    continue;
                }
                result.append(character);
                lastUnderscore = character == '_';
            } else if (!lastUnderscore) {
                result.append('_');
                lastUnderscore = true;
            }
        }
        String sanitized = result.toString().replaceAll("_+", "_").replaceAll("^[._-]+|[._-]+$", "");
        return sanitized.isEmpty() ? "unknown" : sanitized;
    }

    public static String safeFileSegment(String value) {
        String sanitized = sanitize(value);
        return sanitized.length() > 160 ? sanitized.substring(0, 160) : sanitized;
    }

    /**
     * Categories represented by a synthetic facet group. A group lets the GUI
     * put dozens of low-frequency categories into one dropdown entry without
     * losing the ability to filter by them through {@code cat:}.
     */
    public static List<String> groupCategories(String group) {
        if (group == null) {
            return List.of();
        }
        return TERRAIN_GROUP.equalsIgnoreCase(group.trim())
                ? TERRAIN_CATEGORIES
                : List.of();
    }

    public static boolean isTerrainCategory(String category) {
        return category != null && TERRAIN_CATEGORIES.contains(category);
    }

    public static boolean isPinnedCategory(String category) {
        return category != null && PINNED_CATEGORIES.contains(category);
    }

    /**
     * Stable ordering used by the registry facet dropdown: pinned categories
     * first, then terrain, then everything else alphabetically by the caller.
     */
    public static int categoryRank(String category) {
        int pinned = PINNED_CATEGORIES.indexOf(category);
        if (pinned >= 0) {
            return pinned;
        }
        return isTerrainCategory(category) ? PINNED_CATEGORIES.size() : 100;
    }

    public static String pinnedLabel(String category) {
        return switch (category) {
            case "entity_types" -> "Creatures";
            case "structures" -> "Structures";
            case "biomes" -> "Biomes";
            default -> category == null ? "" : category;
        };
    }

    private static void define(String registryId, String category, String label) {
        KNOWN.put(registryId, new Definition(category, label));
    }

    public record Definition(String category, String label) {
    }
}
