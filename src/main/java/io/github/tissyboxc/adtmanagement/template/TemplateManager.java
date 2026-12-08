package io.github.tissyboxc.adtmanagement.template;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.util.Ids;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.slf4j.Logger;

public final class TemplateManager {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private final Path root;
    private final Logger logger;
    private volatile MinecraftServer server;
    private volatile Function<ResourceKey<Level>, Optional<SpawnRule>> managedSpawnRules =
            key -> Optional.empty();

    public TemplateManager(Path root, Logger logger) {
        this.root = root;
        this.logger = logger;
    }

    public void attachServer(MinecraftServer server) {
        this.server = server;
    }

    /**
     * Lets the dimension module expose the live spawn rule for dimensions it
     * manages. Capture falls back to the biome's natural spawn table when the
     * current level is not managed by ADT.
     */
    public void setManagedSpawnRuleProvider(
            Function<ResourceKey<Level>, Optional<SpawnRule>> provider
    ) {
        this.managedSpawnRules = provider == null ? key -> Optional.empty() : provider;
    }

    public Path root() {
        return root;
    }

    public List<TemplateSummary> list() {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        List<TemplateSummary> result = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".json"))
                    .forEach(path -> {
                        try {
                            DimensionTemplate template = read(path);
                            result.add(summary(template, path));
                        } catch (Throwable error) {
                            logger.warn("Could not read template {}", path, error);
                        }
                    });
        } catch (IOException error) {
            logger.error("Could not enumerate templates under {}", root, error);
        }
        result.sort(Comparator.comparing(TemplateSummary::id));
        return List.copyOf(result);
    }

    public Optional<DimensionTemplate> get(String id) {
        Path path = pathFor(id);
        if (path == null || !Files.isRegularFile(path)) {
            return Optional.empty();
        }
        try {
            return Optional.of(read(path));
        } catch (Throwable error) {
            logger.warn("Could not read template {}", id, error);
            return Optional.empty();
        }
    }

    public TemplateValidationReport validate(DimensionTemplate template) {
        MinecraftServer attached = server;
        return TemplateValidator.validate(template, attached == null ? null : attached.registryAccess());
    }

    public AdtResult<DimensionTemplate> save(DimensionTemplate template, boolean requireValid) {
        String idError = Ids.validate(template.id()).orElse(null);
        if (idError != null) {
            return AdtResult.failure("invalid_id", idError);
        }
        if (requireValid) {
            TemplateValidationReport report = validate(template);
            if (!report.isValid()) {
                return AdtResult.failure("invalid_template", report.summary());
            }
        }
        Path path = pathFor(template.id());
        if (path == null) {
            return AdtResult.failure("unsafe_path", "Refusing to write outside the template directory");
        }
        String now = Instant.now().toString();
        String createdAt = template.createdAt().isBlank() ? now : template.createdAt();
        DimensionTemplate stored = template.withTimestamps(
                template.createdBy(),
                createdAt,
                now
        );
        try {
            write(path, stored);
            return AdtResult.success(stored);
        } catch (Throwable error) {
            logger.error("Could not save template {}", template.id(), error);
            return AdtResult.failure("io_error", "Could not save template: " + error.getMessage());
        }
    }

    public AdtResult<String> delete(String id) {
        Path path = pathFor(id);
        if (path == null) {
            return AdtResult.failure("invalid_id", "Invalid template id");
        }
        try {
            boolean deleted = Files.deleteIfExists(path);
            if (deleted) {
                pruneEmptyDirectories(path.getParent());
                return AdtResult.success(id);
            }
            return AdtResult.failure("not_found", "Template not found: " + id);
        } catch (IOException error) {
            return AdtResult.failure("io_error", "Could not delete template: " + error.getMessage());
        }
    }

    /**
     * Captures the current world at the player's position without persisting it.
     * The returned template is a best-effort snapshot: the dimension type, the
     * real chunk-generator family/settings, all biomes the active biome source
     * can produce, every structure set the generator state can place, the
     * player's spawn point, and the natural mob table of the player's biome.
     *
     * <p>Limitations are reported as failures rather than silently replaced by
     * defaults when a registry key cannot be recovered. Custom chunk generators
     * that are neither noise-based nor flat are not representable by the
     * template model and fail with {@code unsupported_generator}. Flat
     * generators have no noise-settings key; the template keeps a valid
     * placeholder in that field and the flat builder ignores it. Biome lists
     * are not capped, so a very large modded biome source produces a
     * correspondingly large CHECKERBOARD template.</p>
     */
    public AdtResult<DimensionTemplate> captureFromPlayer(String id, ServerPlayer player) {
        if (!Ids.isValid(id)) {
            return AdtResult.failure("invalid_id", "Dimension id must be namespace:path");
        }
        if (player == null) {
            return AdtResult.failure("player_required", "A player is required to capture a template");
        }
        var level = player.serverLevel();
        String dimensionType = level.dimensionTypeRegistration().unwrapKey()
                .map(key -> key.location().toString())
                .orElse(null);
        if (dimensionType == null) {
            return AdtResult.failure("dimension_type_unregistered",
                    "The current dimension type has no registry key and cannot be captured");
        }

        Holder<Biome> currentBiome = level.getBiome(player.blockPosition());
        String currentBiomeId = currentBiome.unwrapKey()
                .map(key -> key.location().toString())
                .orElse(null);
        if (currentBiomeId == null) {
            return AdtResult.failure("biome_unregistered",
                    "The biome at the player position has no registry key and cannot be captured");
        }

        ChunkGenerator generator = level.getChunkSource().getGenerator();
        GeneratorKind generatorKind;
        String noiseSettings;
        if (generator instanceof NoiseBasedChunkGenerator noise) {
            generatorKind = GeneratorKind.NOISE;
            noiseSettings = noise.generatorSettings().unwrapKey()
                    .map(key -> key.location().toString())
                    .orElse(null);
            if (noiseSettings == null) {
                return AdtResult.failure("noise_settings_unregistered",
                        "The active noise generator settings have no registry key");
            }
        } else if (generator instanceof FlatLevelSource) {
            generatorKind = GeneratorKind.FLAT;
            // FLAT presets do not carry noise settings; the field is still a
            // required template field and is ignored by the flat builder.
            noiseSettings = "minecraft:overworld";
        } else {
            return AdtResult.failure("unsupported_generator",
                    "Cannot capture chunk generator " + generator.getClass().getName()
                            + ": only noise-based and flat generators are representable");
        }

        TreeSet<String> possibleBiomes = new TreeSet<>();
        for (Holder<Biome> holder : generator.getBiomeSource().possibleBiomes()) {
            holder.unwrapKey().map(key -> key.location().toString()).ifPresent(possibleBiomes::add);
        }
        BiomeCapture biomeCapture = selectBiomes(possibleBiomes, currentBiomeId);

        var generatorState = level.getChunkSource().getGeneratorState();
        TreeSet<String> structureSetIds = new TreeSet<>();
        TreeSet<String> structureIds = new TreeSet<>();
        for (Holder<StructureSet> holder : generatorState.possibleStructureSets()) {
            holder.unwrapKey().map(key -> key.location().toString()).ifPresent(structureSetIds::add);
            for (StructureSet.StructureSelectionEntry entry : holder.value().structures()) {
                entry.structure().unwrapKey()
                        .map(key -> key.location().toString())
                        .ifPresent(structureIds::add);
            }
        }
        StructureRule structureRule = captureStructures(structureSetIds, structureIds);

        SpawnRule spawnRule;
        Optional<SpawnRule> managed = managedSpawnRules.apply(level.dimension());
        if (managed.isPresent()) {
            spawnRule = managed.get();
        } else {
            TreeSet<String> entities = new TreeSet<>();
            MobSpawnSettings spawnSettings = currentBiome.value().getMobSettings();
            for (MobCategory category : MobCategory.values()) {
                for (MobSpawnSettings.SpawnerData data : spawnSettings.getMobs(category).unwrap()) {
                    String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(data.type).toString();
                    entities.add(entityId);
                }
            }
            spawnRule = captureSpawnRule(entities);
            if (!spawnRule.enabled()) {
                logger.warn("Captured biome {} has no natural mob spawn entries; "
                        + "template {} spawn rule falls back to unrestricted", currentBiomeId, id);
            }
        }

        var pos = player.blockPosition();
        SpawnPoint spawnPoint = new SpawnPoint(true, pos.getX(), pos.getY(), pos.getZ(), player.getYRot());
        String now = Instant.now().toString();
        DimensionTemplate template = new DimensionTemplate(
                DimensionTemplate.CURRENT_SCHEMA_VERSION,
                id,
                id,
                "",
                player.getGameProfile().getName(),
                now,
                now,
                dimensionType,
                level.getSeed(),
                generatorKind,
                noiseSettings,
                biomeCapture.mode(),
                biomeCapture.biomes(),
                structureRule,
                spawnRule,
                EnvironmentRule.natural(),
                spawnPoint
        );
        return AdtResult.success(template);
    }

    public AdtResult<DimensionTemplate> createFromPlayer(String id, ServerPlayer player) {
        AdtResult<DimensionTemplate> captured = captureFromPlayer(id, player);
        if (captured.isFailure()) {
            return captured;
        }
        return save(captured.value(), true);
    }

    record BiomeCapture(BiomeMode mode, List<String> biomes) {
        BiomeCapture {
            biomes = List.copyOf(biomes);
        }
    }

    static BiomeCapture selectBiomes(Collection<String> possibleBiomes, String currentBiome) {
        TreeSet<String> ids = new TreeSet<>();
        if (possibleBiomes != null) {
            possibleBiomes.stream().filter(Objects::nonNull).forEach(ids::add);
        }
        if (currentBiome != null && !currentBiome.isBlank()) {
            ids.add(currentBiome);
        }
        if (ids.isEmpty()) {
            return new BiomeCapture(BiomeMode.FIXED, List.of("minecraft:plains"));
        }
        return new BiomeCapture(
                ids.size() == 1 ? BiomeMode.FIXED : BiomeMode.CHECKERBOARD,
                List.copyOf(ids)
        );
    }

    static StructureRule captureStructures(
            Collection<String> structureSetIds,
            Collection<String> structureIds
    ) {
        TreeSet<String> sets = new TreeSet<>(structureSetIds == null ? List.of() : structureSetIds);
        TreeSet<String> structures = new TreeSet<>(structureIds == null ? List.of() : structureIds);
        if (sets.isEmpty() && structures.isEmpty()) {
            return StructureRule.all();
        }
        return new StructureRule(RuleMode.ALLOW, List.copyOf(structures), List.copyOf(sets));
    }

    static SpawnRule captureSpawnRule(Collection<String> entityIds) {
        TreeSet<String> entities = new TreeSet<>(entityIds == null ? List.of() : entityIds);
        if (entities.isEmpty()) {
            return SpawnRule.unrestricted();
        }
        return SpawnRule.allowOnly(List.copyOf(entities));
    }

    public DimensionTemplate blank(String id, String biome) {
        return blank(id, biome, GeneratorKind.NOISE, "minecraft:overworld");
    }

    public DimensionTemplate blank(
            String id,
            String biome,
            GeneratorKind generator,
            String noiseSettings
    ) {
        return DimensionTemplate.blank(
                id,
                "minecraft:overworld",
                biome == null || biome.isBlank() ? "minecraft:plains" : biome,
                "minecraft:overworld",
                0L
        ).withGenerator(generator, noiseSettings)
                .withTimestamps("", Instant.now().toString(), Instant.now().toString());
    }

    public String toJson(DimensionTemplate template) {
        return GSON.toJson(template);
    }

    public AdtResult<DimensionTemplate> importJson(String expectedId, String json) {
        DimensionTemplate parsed;
        try {
            parsed = GSON.fromJson(json, DimensionTemplate.class);
        } catch (RuntimeException error) {
            return AdtResult.failure("json_error", "Template JSON is invalid: " + error.getMessage());
        }
        if (parsed == null) {
            return AdtResult.failure("json_error", "Template JSON is empty");
        }
        if (expectedId != null && !expectedId.isBlank()) {
            parsed = parsed.withId(expectedId);
        }
        return save(parsed, true);
    }

    private DimensionTemplate read(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            DimensionTemplate template = GSON.fromJson(reader, DimensionTemplate.class);
            if (template == null) {
                throw new IOException("Empty template: " + path);
            }
            return template;
        }
    }

    private void write(Path path, DimensionTemplate template) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
            GSON.toJson(template, writer);
        }
        try {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ignored) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private Path pathFor(String id) {
        if (!Ids.isValid(id)) {
            return null;
        }
        int colon = id.indexOf(':');
        String namespace = id.substring(0, colon);
        String[] segments = id.substring(colon + 1).split("/");
        for (String segment : segments) {
            if (!Ids.isValidFileSegment(segment)) {
                return null;
            }
        }
        Path path = root.resolve(namespace);
        for (String segment : segments) {
            path = path.resolve(segment);
        }
        path = path.resolveSibling(path.getFileName() + ".json");
        Path normalized = path.normalize();
        return normalized.startsWith(root.normalize()) ? normalized : null;
    }

    private void pruneEmptyDirectories(Path directory) {
        try {
            while (directory != null && !directory.equals(root) && Files.isDirectory(directory)
                    && isDirectoryEmpty(directory)) {
                Files.delete(directory);
                directory = directory.getParent();
            }
        } catch (IOException ignored) {
        }
    }

    private boolean isDirectoryEmpty(Path directory) throws IOException {
        try (Stream<Path> children = Files.list(directory)) {
            return children.findAny().isEmpty();
        }
    }

    private TemplateSummary summary(DimensionTemplate template, Path path) {
        return new TemplateSummary(
                template.id(),
                template.displayName(),
                template.dimensionType(),
                template.biomeMode().name(),
                template.generatorType().name(),
                template.biomes().size(),
                template.structures().structures().size() + template.structures().structureSets().size(),
                template.spawn().enabled(),
                template.updatedAt(),
                path.toString()
        );
    }

    public static ResourceKey<Level> levelKey(String dimensionId) {
        return ResourceKey.create(Registries.DIMENSION,
                net.minecraft.resources.ResourceLocation.parse(dimensionId));
    }
}
