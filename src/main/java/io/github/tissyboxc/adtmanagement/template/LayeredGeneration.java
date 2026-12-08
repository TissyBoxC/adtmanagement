package io.github.tissyboxc.adtmanagement.template;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Configuration for the built-in {@link GeneratorKind#LAYERED} generator.
 *
 * <p>The generator builds a completely artificial, horizontally infinite
 * "slice" world: a bedrock border at the bottom and top, a configurable floor,
 * a configurable ceiling, an optional liquid layer and deterministic ore
 * veins. It does not use noise, carvers, features or structure generation, so
 * the result is independent of the selected dimension type's vanilla terrain.
 * A dimension using this generator can therefore look like a cave/Nether-style
 * layered world without inheriting any Nether behaviour (beds still work and
 * water does not evaporate when the custom dimension type says so).</p>
 *
 * <p>{@link #AUTO} means "derive from the dimension type": the floor becomes
 * {@code minY + 4} and the ceiling becomes {@code maxY - 4}. {@link #NO_LIQUID}
 * disables the liquid layer. All ids are kept as strings so this record remains
 * plain data and can be serialised by Gson as part of a template.</p>
 */
public record LayeredGeneration(
        String floorBlock,
        String ceilingBlock,
        String borderBlock,
        String fluid,
        int floorY,
        int ceilingY,
        int liquidY,
        List<OreLayer> ores,
        List<FillLayer> fills
) {
    /** Sentinel for floor/ceiling coordinates derived from the dimension type. */
    public static final int AUTO = Integer.MIN_VALUE;
    /** Sentinel that disables the liquid layer. */
    public static final int NO_LIQUID = Integer.MIN_VALUE;
    public static final int MIN_WORLD_Y = -2048;
    public static final int MAX_WORLD_Y = 4096;
    public static final int MAX_ORES = 32;

    public LayeredGeneration {
        floorBlock = idOr(floorBlock, "minecraft:stone");
        ceilingBlock = idOr(ceilingBlock, "minecraft:deepslate");
        borderBlock = idOr(borderBlock, "minecraft:bedrock");
        fluid = idOr(fluid, "minecraft:lava");
        ores = normalizeOres(ores);
        fills = normalizeFills(fills);
    }

    /**
     * Legacy constructor kept for existing callers and old code that does not
     * know about arbitrary fill layers. Such templates keep the classic
     * floor/ceiling/liquid layout.
     */
    public LayeredGeneration(
            String floorBlock,
            String ceilingBlock,
            String borderBlock,
            String fluid,
            int floorY,
            int ceilingY,
            int liquidY,
            List<OreLayer> ores
    ) {
        this(floorBlock, ceilingBlock, borderBlock, fluid,
                floorY, ceilingY, liquidY, ores, List.of());
    }

    public static LayeredGeneration defaults() {
        return new LayeredGeneration(
                "minecraft:stone",
                "minecraft:deepslate",
                "minecraft:bedrock",
                "minecraft:lava",
                AUTO,
                AUTO,
                NO_LIQUID,
                List.of(),
                List.of()
        );
    }

    public boolean floorAutomatic() {
        return floorY == AUTO;
    }

    public boolean ceilingAutomatic() {
        return ceilingY == AUTO;
    }

    public boolean liquidEnabled() {
        return liquidY != NO_LIQUID;
    }

    /**
     * Resolves the floor coordinate against a dimension type. The inset is
     * deliberately small so a 256-block-high ceiling dimension still has room
     * for the floor, air gap, liquid and ceiling.
     */
    public int resolvedFloorY(int minY, int height) {
        if (!floorAutomatic()) {
            return floorY;
        }
        return minY + Math.min(4, Math.max(1, height / 8));
    }

    public int resolvedCeilingY(int minY, int height) {
        if (!ceilingAutomatic()) {
            return ceilingY;
        }
        int maxY = minY + Math.max(1, height) - 1;
        return maxY - Math.min(4, Math.max(1, height / 8));
    }

    /**
     * Resolves a safe standing Y above the solid floor and the optional liquid
     * layer. Spawning at {@code floorY + 1} puts the player inside the liquid
     * when the template uses the common "floor, then lava directly above it"
     * layout, so the generator uses this for its spawn/height queries.
     */
    public int resolvedSpawnY(int minY, int height) {
        int maxY = minY + Math.max(1, height) - 1;
        int floor = resolvedFloorY(minY, height);
        int ceiling = resolvedCeilingY(minY, height);
        int y = floor + 1;
        if (liquidEnabled()) {
            int liquid = Math.max(floor + 1, Math.min(liquidY, Math.max(floor + 1, ceiling - 1)));
            y = liquid + 1;
        }
        return Math.max(minY, Math.min(maxY, y));
    }

    public LayeredGeneration withOres(List<OreLayer> newOres) {
        return new LayeredGeneration(
                floorBlock, ceilingBlock, borderBlock, fluid,
                floorY, ceilingY, liquidY, newOres, fills
        );
    }

    public LayeredGeneration withBlocks(String floor, String ceiling, String border, String liquid) {
        return new LayeredGeneration(
                floor, ceiling, border, liquid,
                floorY, ceilingY, liquidY, ores, fills
        );
    }

    public LayeredGeneration withLayers(int newFloorY, int newCeilingY, int newLiquidY) {
        return new LayeredGeneration(
                floorBlock, ceilingBlock, borderBlock, fluid,
                newFloorY, newCeilingY, newLiquidY, ores, fills
        );
    }

    public LayeredGeneration withFills(List<FillLayer> newFills) {
        return new LayeredGeneration(
                floorBlock, ceilingBlock, borderBlock, fluid,
                floorY, ceilingY, liquidY, ores, newFills
        );
    }

    public boolean hasCustomFills() {
        return !fills.isEmpty();
    }

    private static String idOr(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static List<OreLayer> normalizeOres(List<OreLayer> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        Map<String, OreLayer> unique = new LinkedHashMap<>();
        for (OreLayer value : values) {
            if (value == null || value.block().isBlank()) {
                continue;
            }
            OreLayer normalized = value.normalized();
            unique.putIfAbsent(
                    normalized.block() + "|" + normalized.minY() + "|" + normalized.maxY(),
                    normalized
            );
            if (unique.size() >= MAX_ORES) {
                break;
            }
        }
        return List.copyOf(unique.values());
    }

    private static List<FillLayer> normalizeFills(List<FillLayer> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        List<FillLayer> result = new ArrayList<>(values.size());
        for (FillLayer value : values) {
            if (value == null) {
                continue;
            }
            result.add(value.normalized());
        }
        return List.copyOf(result);
    }

    /**
     * One arbitrary block fill layer. Later entries in {@link #fills()} overwrite
     * earlier entries, which lets a template describe a base fill plus veins,
     * fluids or decorative pockets. Coordinates are normalised to the supported
     * world range and swapped when they are given upside down.
     */
    public record FillLayer(String block, int fromY, int toY) {
        public static final Codec<FillLayer> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.STRING.fieldOf("block").forGetter(FillLayer::block),
                        Codec.INT.fieldOf("from_y").forGetter(FillLayer::fromY),
                        Codec.INT.fieldOf("to_y").forGetter(FillLayer::toY)
                ).apply(instance, FillLayer::new)
        );

        public FillLayer {
            block = idOr(block, "");
            fromY = clampWorldY(fromY);
            toY = clampWorldY(toY);
            if (fromY > toY) {
                int swap = fromY;
                fromY = toY;
                toY = swap;
            }
        }

        FillLayer normalized() {
            return new FillLayer(block, fromY, toY);
        }

        private static int clampWorldY(int value) {
            return Math.max(MIN_WORLD_Y, Math.min(MAX_WORLD_Y, value));
        }
    }

    /**
     * One deterministic ore vein definition. The generator places
     * {@code veinsPerChunk} veins per chunk inside {@code [minY, maxY]}, each
     * containing up to {@code veinSize} replacement blocks.
     */
    public record OreLayer(String block, int veinsPerChunk, int veinSize, int minY, int maxY) {
        public static final Codec<OreLayer> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.STRING.fieldOf("block").forGetter(OreLayer::block),
                        Codec.INT.optionalFieldOf("veins_per_chunk", 2)
                                .forGetter(OreLayer::veinsPerChunk),
                        Codec.INT.optionalFieldOf("vein_size", 6)
                                .forGetter(OreLayer::veinSize),
                        Codec.INT.optionalFieldOf("min_y", 0).forGetter(OreLayer::minY),
                        Codec.INT.optionalFieldOf("max_y", 64).forGetter(OreLayer::maxY)
                ).apply(instance, OreLayer::new)
        );

        public OreLayer {
            block = idOr(block, "");
            veinsPerChunk = clamp(veinsPerChunk, 0, 64);
            veinSize = clamp(veinSize, 1, 64);
            if (maxY < minY) {
                int swap = minY;
                minY = maxY;
                maxY = swap;
            }
        }

        OreLayer normalized() {
            return new OreLayer(block, veinsPerChunk, veinSize, minY, maxY);
        }

        private static int clamp(int value, int min, int max) {
            return Math.max(min, Math.min(max, value));
        }
    }

    public static final Codec<LayeredGeneration> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.STRING.optionalFieldOf("floor_block", "minecraft:stone")
                            .forGetter(LayeredGeneration::floorBlock),
                    Codec.STRING.optionalFieldOf("ceiling_block", "minecraft:deepslate")
                            .forGetter(LayeredGeneration::ceilingBlock),
                    Codec.STRING.optionalFieldOf("border_block", "minecraft:bedrock")
                            .forGetter(LayeredGeneration::borderBlock),
                    Codec.STRING.optionalFieldOf("fluid", "minecraft:lava")
                            .forGetter(LayeredGeneration::fluid),
                    Codec.INT.optionalFieldOf("floor_y", AUTO)
                            .forGetter(LayeredGeneration::floorY),
                    Codec.INT.optionalFieldOf("ceiling_y", AUTO)
                            .forGetter(LayeredGeneration::ceilingY),
                    Codec.INT.optionalFieldOf("liquid_y", NO_LIQUID)
                            .forGetter(LayeredGeneration::liquidY),
                    OreLayer.CODEC.listOf().optionalFieldOf("ores", List.of())
                            .forGetter(LayeredGeneration::ores),
                    FillLayer.CODEC.listOf().optionalFieldOf("fills", List.of())
                            .forGetter(LayeredGeneration::fills)
            ).apply(instance, LayeredGeneration::new)
    );

    /** Returns the ores in a stable, readable order for command/UI output. */
    public List<String> oreDescriptions() {
        List<String> result = new ArrayList<>(ores.size());
        for (OreLayer ore : ores) {
            result.add(ore.block() + ":" + ore.veinsPerChunk() + "x" + ore.veinSize()
                    + "@" + ore.minY() + ".." + ore.maxY());
        }
        return List.copyOf(result);
    }

    /** Returns the fill layers in application order for command/UI output. */
    public List<String> fillDescriptions() {
        List<String> result = new ArrayList<>(fills.size());
        for (FillLayer fill : fills) {
            result.add(fill.block() + "@" + fill.fromY() + ".." + fill.toY());
        }
        return List.copyOf(result);
    }
}
