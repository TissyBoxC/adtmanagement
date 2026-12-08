package io.github.tissyboxc.adtmanagement.gui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.dimension.DimensionSummary;
import io.github.tissyboxc.adtmanagement.dimension.DynamicDimensionService;
import io.github.tissyboxc.adtmanagement.net.ActionRequestPayload;
import io.github.tissyboxc.adtmanagement.net.ActionResultPayload;
import io.github.tissyboxc.adtmanagement.net.DetailResponsePayload;
import io.github.tissyboxc.adtmanagement.net.GuiAction;
import io.github.tissyboxc.adtmanagement.net.GuiField;
import io.github.tissyboxc.adtmanagement.net.GuiRow;
import io.github.tissyboxc.adtmanagement.net.GuiView;
import io.github.tissyboxc.adtmanagement.net.OpenGuiPayload;
import io.github.tissyboxc.adtmanagement.net.PageRequestPayload;
import io.github.tissyboxc.adtmanagement.net.PageResponsePayload;
import io.github.tissyboxc.adtmanagement.rules.DimensionRuleEngine;
import io.github.tissyboxc.adtmanagement.scanner.ScanFilter;
import io.github.tissyboxc.adtmanagement.scanner.ScanService;
import io.github.tissyboxc.adtmanagement.scanner.ScanSummary;
import io.github.tissyboxc.adtmanagement.template.BiomeMode;
import io.github.tissyboxc.adtmanagement.template.DimensionTemplate;
import io.github.tissyboxc.adtmanagement.template.EnvironmentRule;
import io.github.tissyboxc.adtmanagement.template.GeneratorKind;
import io.github.tissyboxc.adtmanagement.template.RuleMode;
import io.github.tissyboxc.adtmanagement.template.SpawnPoint;
import io.github.tissyboxc.adtmanagement.template.SpawnRule;
import io.github.tissyboxc.adtmanagement.template.StructureRule;
import io.github.tissyboxc.adtmanagement.template.TemplateManager;
import io.github.tissyboxc.adtmanagement.template.TemplateSummary;
import io.github.tissyboxc.adtmanagement.template.TemplateValidationReport;
import io.github.tissyboxc.adtmanagement.util.Ids;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Server-authoritative query/action facade shared by commands and packets.
 */
public final class GuiService {
    public static final int PAGE_SIZE = PageResponsePayload.MAX_ROWS;
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final MinecraftServer server;
    private final ScanService scan;
    private final TemplateManager templates;
    private final DynamicDimensionService dimensions;
    private final DimensionRuleEngine rules;
    private final Logger logger;
    private final GuiAuditLog audit;
    private final GuiRegistryIndex registryIndex = new GuiRegistryIndex();
    private volatile boolean registryBuilt;
    private volatile long registryBuiltAt;
    private static final long REGISTRY_TTL_NANOS = 30_000_000_000L;

    public GuiService(
            MinecraftServer server,
            ScanService scan,
            TemplateManager templates,
            DynamicDimensionService dimensions,
            DimensionRuleEngine rules,
            Logger logger
    ) {
        this.server = server;
        this.scan = scan;
        this.templates = templates;
        this.dimensions = dimensions;
        this.rules = rules;
        this.logger = logger;
        this.audit = new GuiAuditLog(server);
    }

    public GuiAuditLog audit() {
        return audit;
    }

    /**
     * Sends the open-screen payload to one player. Command handling calls this
     * after resolving the view; the client-side handler performs the actual
     * {@code Minecraft.setScreen} call in a client-only class.
     */
    public AdtResult<String> open(ServerPlayer player, String view) {
        if (player == null) {
            return AdtResult.failure("player_required", "A player is required to open the GUI");
        }
        GuiView parsed;
        try {
            parsed = GuiView.valueOf(view == null ? "DASHBOARD" : view.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            return AdtResult.failure("invalid_gui_view", "Unknown GUI view: " + view);
        }
        boolean canWrite = player.hasPermissions(2);
        logger.info("ADT_GUI_SEND player={} uuid={} view={} canWrite={} payload={}",
                player.getGameProfile().getName(),
                player.getUUID(),
                parsed.id(),
                canWrite,
                OpenGuiPayload.class.getSimpleName());
        try {
            PacketDistributor.sendToPlayer(player, new OpenGuiPayload(parsed.id(), canWrite));
        } catch (Throwable error) {
            logger.error("ADT_GUI_SEND_FAILED player={} view={}",
                    player.getGameProfile().getName(), parsed.id(), error);
            return AdtResult.failure("send_failed", safeMessage(error));
        }
        return AdtResult.success(parsed.id());
    }

    public PageResponsePayload page(ServerPlayer player, PageRequestPayload request) {
        GuiView view = GuiView.parse(request.view());
        int page = Math.max(0, Math.min(request.page(), 10_000));
        boolean canWrite = player.hasPermissions(2);
        int flags = canWrite ? PageResponsePayload.FLAG_CAN_WRITE : 0;
        try {
            Paged paged = switch (view) {
                case DASHBOARD -> dashboard();
                case REGISTRY -> registry(request.filter(), request.query(), page);
                case SCAN -> scans(page);
                case TEMPLATES -> templates(request.query(), page);
                case DIMENSIONS -> dimensionRows(request.query(), page);
                case RULES -> rules(request.query(), page);
                case AUDIT -> auditRows(page);
            };
            return new PageResponsePayload(
                    request.requestId(),
                    System.currentTimeMillis(),
                    view.id(),
                    page,
                    paged.total(),
                    flags,
                    paged.rows(),
                    view == GuiView.REGISTRY ? registryIndex.options() : List.of()
            );
        } catch (Throwable error) {
            logger.error("ADT_GUI_PAGE_FAILED view={} player={}", view.id(),
                    player.getGameProfile().getName(), error);
            return new PageResponsePayload(
                    request.requestId(),
                    System.currentTimeMillis(),
                    view.id(),
                    page,
                    0,
                    flags,
                    List.of(new GuiRow("error", "error", GuiText.tr("row.error.title"),
                            safeMessage(error), "danger", 0)),
                    List.of()
            );
        }
    }

    public DetailResponsePayload detail(ServerPlayer player, int requestId, String viewRaw, String id) {
        GuiView view = GuiView.parse(viewRaw);
        try {
            return switch (view) {
                case REGISTRY -> registryDetail(requestId, id);
                case SCAN -> scanDetail(requestId, id);
                case TEMPLATES -> templateDetail(requestId, id);
                case DIMENSIONS -> dimensionDetail(requestId, id);
                case RULES -> ruleDetail(requestId, id);
                case AUDIT -> auditDetail(requestId, id);
                case DASHBOARD -> ok(requestId, GuiText.tr("detail.dashboard.title"), "ADT Management", List.of(
                        field("status", GuiText.tr("value.server_authoritative"), "ok"),
                        field("permission", player.hasPermissions(2)
                                ? GuiText.tr("value.op_write")
                                : GuiText.tr("value.read_only"), "neutral"),
                        field("hint", GuiText.tr("detail.hint.value"), "neutral")
                ));
            };
        } catch (Throwable error) {
            logger.warn("GUI detail failed for {} / {}", viewRaw, id, error);
            return fail(requestId, GuiText.tr("error.detail_failed"), error.getMessage());
        }
    }

    public ActionResultPayload action(ServerPlayer player, ActionRequestPayload request) {
        ActionResultPayload result;
        Optional<GuiAction> action = GuiAction.parse(request.action());
        try {
            result = switch (action.orElse(null)) {
                case SCAN -> startScan(player, request);
                case TEMPLATE_FROM_PLAYER -> templateFromPlayer(player, request);
                case TEMPLATE_CREATE -> templateCreate(player, request);
                case TEMPLATE_CLONE -> templateClone(player, request);
                case TEMPLATE_DELETE -> templateDelete(player, request);
                case TEMPLATE_VALIDATE -> templateValidate(player, request);
                case DIMENSION_CREATE -> dimensionCreate(player, request);
                case DIMENSION_DELETE -> dimensionDelete(player, request);
                case DIMENSION_TP -> dimensionTeleport(player, request);
                case DIMENSION_PURGE -> dimensionPurge(player, request);
                case RULE_UPDATE -> ruleUpdate(player, request);
                case null -> result(request, false, "unknown_action",
                        GuiText.tr("action.unknown", request.action()), false);
            };
        } catch (Throwable error) {
            logger.error("GUI action failed: {}", request.action(), error);
            result = result(request, false, "internal_error", safeMessage(error), true);
        }
        audit.append(player.getGameProfile().getName(), request.action(), request.targetId(),
                result.ok(), GuiText.plain(result.message()));
        return result;
    }

    private Paged dashboard() {
        ensureRegistry();
        Optional<ScanSummary> latest = scan.latest();
        List<TemplateSummary> templateList = templates.list();
        List<DimensionSummary> dimensionList = dimensions.listAll();
        List<GuiRow> rows = new ArrayList<>();
        rows.add(new GuiRow("stat:registry", "stat", GuiText.tr("row.registry.title"),
                GuiText.tr("row.registry.subtitle",
                        registryIndex.size(), registryIndex.categories().size()),
                GuiText.tr("row.registry.status"), GuiRow.FLAG_ACTIONABLE));
        rows.add(new GuiRow("stat:scan", "stat", GuiText.tr("row.scan.title"),
                latest.map(value -> GuiText.tr("row.scan.subtitle",
                                value.totalEntries(), displayTime(value.completedAt())))
                        .orElse(GuiText.tr("row.scan.empty")),
                latest.isPresent() ? GuiText.tr("row.scan.status.done") : GuiText.tr("row.scan.status.pending"),
                GuiRow.FLAG_ACTIONABLE));
        rows.add(new GuiRow("stat:templates", "stat", GuiText.tr("row.templates.title"),
                GuiText.tr("row.templates.subtitle", templateList.size()),
                GuiText.tr("row.templates.status"), GuiRow.FLAG_ACTIONABLE));
        rows.add(new GuiRow("stat:dimensions", "stat", GuiText.tr("row.dimensions.title"),
                GuiText.tr("row.dimensions.subtitle", dimensionList.size(),
                        dimensionList.stream().filter(DimensionSummary::loaded).count()),
                GuiText.tr("row.dimensions.status"), GuiRow.FLAG_ACTIONABLE));
        return new Paged(rows, rows.size());
    }

    private Paged registry(String filter, String query, int page) {
        ensureRegistry();
        List<GuiRow> filtered = registryIndex.filter(filter, query);
        return slice(filtered, page);
    }

    private static String displayTime(String raw) {
        try {
            return DISPLAY_TIME.format(Instant.parse(raw));
        } catch (RuntimeException ignored) {
            return raw;
        }
    }

    private Paged scans(int page) {
        List<ScanSummary> scans = scan.list(100);
        List<GuiRow> rows = scans.stream()
                .map(value -> new GuiRow(
                        value.scanId(),
                        "scan",
                        value.scanId(),
                        GuiText.tr("row.scan.subtitle_multi",
                                value.totalEntries(), value.registryCount(), value.modCount(),
                                displayTime(value.completedAt())),
                        value.warningCount() == 0
                                ? GuiText.tr("row.scan.status_ok")
                                : GuiText.tr("row.scan.status_warnings", value.warningCount()),
                        GuiRow.FLAG_ACTIONABLE
                ))
                .toList();
        return slice(rows, page);
    }

    private Paged templates(String query, int page) {
        String search = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<GuiRow> rows = templates.list().stream()
                .filter(value -> search.isEmpty()
                        || value.id().toLowerCase(Locale.ROOT).contains(search)
                        || value.displayName().toLowerCase(Locale.ROOT).contains(search))
                .map(value -> new GuiRow(
                        value.id(),
                        "template",
                        value.displayName(),
                        GuiText.tr("row.template.subtitle",
                                value.id(), value.biomeCount(), value.structureCount()),
                        value.spawnFilterEnabled()
                                ? GuiText.tr("row.template.status_filtered")
                                : GuiText.tr("row.template.status_unrestricted"),
                        GuiRow.FLAG_ACTIONABLE
                ))
                .toList();
        return slice(rows, page);
    }

    private Paged dimensionRows(String query, int page) {
        String search = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<GuiRow> rows = dimensions.listAll().stream()
                .filter(value -> search.isEmpty()
                        || value.id().toLowerCase(Locale.ROOT).contains(search)
                        || value.templateId().toLowerCase(Locale.ROOT).contains(search))
                .map(value -> new GuiRow(
                        value.id(),
                        "dimension",
                        value.builtin()
                                ? GuiText.tr("row.dimension.builtin", value.displayName())
                                : value.displayName(),
                        GuiText.tr("row.dimension.subtitle",
                                value.id(), value.generatorType(), value.playerCount()),
                        value.loadFailed()
                                ? GuiText.tr("value.load_failed")
                                : value.builtin()
                                ? GuiText.tr("value.builtin")
                                : value.loaded() ? GuiText.tr("value.loaded") : GuiText.tr("value.saved"),
                        GuiRow.FLAG_ACTIONABLE
                                | (value.loaded() ? GuiRow.FLAG_ACTIVE : 0)
                                | (value.loadFailed() ? GuiRow.FLAG_DANGER : 0)
                ))
                .toList();
        return slice(rows, page);
    }

    private Paged rules(String query, int page) {
        String search = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<GuiRow> rows = new ArrayList<>();
        // Rules are listed for every managed dimension plus every dimension that
        // exists but has no rule yet, so the first rule for a dimension can be
        // created from the GUI instead of only from the command line.
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        for (ResourceKey<Level> key : rules.managedDimensions()) {
            ids.add(key.location().toString());
        }
        dimensions.list().stream()
                .filter(DimensionSummary::loaded)
                .map(DimensionSummary::id)
                .forEach(ids::add);
        for (String id : ids) {
            if (!search.isEmpty() && !id.toLowerCase(Locale.ROOT).contains(search)) {
                continue;
            }
            ResourceKey<Level> key = levelKey(id).orElse(null);
            // A disabled rule is unregistered from the engine but still stored in the
            // dimension descriptor; list it so the operator can see and re-enable it.
            Optional<SpawnRule> rule = dimensions.template(id)
                    .map(DimensionTemplate::spawn)
                    .filter(value -> value.enabled() || RuleDraftMerger.restricted(value))
                    .or(() -> key == null ? Optional.empty() : rules.rule(key));
            rows.add(new GuiRow(
                    id,
                    "rule",
                    id,
                    rule.map(value -> GuiText.tr("row.rule.subtitle",
                                    value.mode().name(),
                                    value.enabled() ? GuiText.tr("value.enabled") : GuiText.tr("value.disabled"),
                                    value.entities().size()))
                            .orElse(GuiText.tr("row.rule.none")),
                    rule.map(value -> value.enabled()
                                    ? GuiText.tr("value.managed")
                                    : GuiText.tr("value.disabled"))
                            .orElse(GuiText.tr("value.unregistered")),
                    GuiRow.FLAG_ACTIONABLE
            ));
        }
        rows.sort(Comparator.comparing(GuiRow::id));
        return slice(rows, page);
    }

    private Paged auditRows(int page) {
        List<GuiRow> rows = audit.recent(200).stream()
                .map(value -> new GuiRow(
                        value.time(),
                        "audit",
                        value.action(),
                        GuiText.tr("row.audit.subtitle", value.actor(), value.target()),
                        value.ok() ? GuiText.tr("value.success") : GuiText.tr("value.failure"),
                        GuiRow.FLAG_ACTIONABLE
                ))
                .toList();
        return slice(rows, page);
    }

    private DetailResponsePayload registryDetail(int requestId, String id) {
        ensureRegistry();
        GuiRow row = registryIndex.row(id);
        if (row == null) {
            return fail(requestId, GuiText.tr("error.registry_not_found"), id);
        }
        String registry = registryIndex.registryId(id);
        String entryId = GuiRegistryIndex.entryId(id);
        return ok(requestId, row.title(), row.subtitle(), List.of(
                field("id", entryId, "accent"),
                field("registry", registry, "neutral"),
                field("category", row.category(), "neutral"),
                field("namespace", Ids.isValid(entryId) ? Ids.namespace(entryId) : "", "neutral"),
                field("translationKey", translationKey(registry, entryId), "neutral"),
                field("description", GuiText.tr("detail.registry.description"), "neutral")
        ));
    }

    private DetailResponsePayload scanDetail(int requestId, String id) {
        Optional<ScanSummary> summary = scan.latest().filter(value -> value.scanId().equals(id))
                .or(() -> scan.list(100).stream().filter(value -> value.scanId().equals(id)).findFirst());
        if (summary.isEmpty()) {
            return fail(requestId, GuiText.tr("error.scan_not_found"), id);
        }
        ScanSummary value = summary.get();
        return ok(requestId, GuiText.tr("detail.scan.title", value.scanId()), value.outputPath(), List.of(
                field("startedAt", value.startedAt(), "neutral"),
                field("completedAt", displayTime(value.completedAt()), "neutral"),
                field("entries", Integer.toString(value.totalEntries()), "accent"),
                field("registries", Integer.toString(value.registryCount()), "neutral"),
                field("mods", Integer.toString(value.modCount()), "neutral"),
                field("warnings", Integer.toString(value.warningCount()),
                        value.warningCount() == 0 ? "ok" : "warn"),
                field("filter", value.filterDescription(), "neutral"),
                field("outputPath", value.outputPath(), "neutral")
        ));
    }

    private DetailResponsePayload templateDetail(int requestId, String id) {
        Optional<DimensionTemplate> template = templates.get(id);
        if (template.isEmpty()) {
            return fail(requestId, GuiText.tr("error.template_not_found"), id);
        }
        DimensionTemplate value = template.get();
        return ok(requestId, value.displayName(), value.id(), List.of(
                field("templateId", value.id(), "accent"),
                field("dimensionType", value.dimensionType(), "neutral"),
                field("seed", Long.toString(value.seed()), "neutral"),
                field("generator", value.generatorType().name(), "neutral"),
                field("biomeMode", value.biomeMode().name(), "neutral"),
                field("biomes", String.join(", ", value.biomes()), "neutral"),
                field("structureMode", value.structures().mode().name(), "neutral"),
                field("structureSets", String.join(", ", value.structures().structureSets()), "neutral"),
                field("spawnRule", value.spawn().enabled()
                        ? value.spawn().mode().name()
                        : GuiText.tr("value.unrestricted"), "neutral"),
                field("allowedEntities", String.join(", ", value.spawn().entities()), "neutral"),
                field("caps", GuiText.tr("detail.caps.value",
                        value.spawn().maxPerChunk(), value.spawn().maxTotal()), "neutral"),
                field("environment", value.environment().lockTime()
                        ? GuiText.tr("value.fixed_time", value.environment().fixedTime())
                        : GuiText.tr("value.natural_time"), "neutral"),
                field("templateJson", truncate(templates.toJson(value), 3800), "code")
        ));
    }

    private DetailResponsePayload dimensionDetail(int requestId, String id) {
        Optional<DimensionSummary> summary = dimensions.listAll().stream()
                .filter(value -> value.id().equals(id))
                .findFirst();
        if (summary.isEmpty()) {
            return fail(requestId, GuiText.tr("error.dimension_not_found"), id);
        }
        DimensionSummary value = summary.get();
        return ok(requestId, value.displayName(), value.id(), List.of(
                field("id", value.id(), "accent"),
                field("builtin", Boolean.toString(value.builtin()),
                        value.builtin() ? "warn" : "neutral"),
                field("deleteAllowed", Boolean.toString(!value.builtin()),
                        value.builtin() ? "danger" : "ok"),
                field("templateId", value.builtin()
                        ? GuiText.tr("value.builtin") : value.templateId(), "neutral"),
                field("status", value.loadFailed()
                                ? GuiText.tr("value.load_failed")
                                : value.loaded() ? GuiText.tr("value.loaded") : GuiText.tr("value.saved"),
                        value.loadFailed() ? "danger" : value.loaded() ? "ok" : "warn"),
                field("generator", value.generatorType(), "neutral"),
                field("biomeCount", Integer.toString(value.biomeCount()), "neutral"),
                field("playerCount", Integer.toString(value.playerCount()), "neutral"),
                field("generatorHash", value.generatorHash(), "neutral"),
                field("descriptorPath", value.path(), "neutral"),
                field("loadError", value.loadFailed() ? value.loadError() : "", "danger")
        ));
    }

    private DetailResponsePayload ruleDetail(int requestId, String id) {
        Optional<ResourceKey<Level>> resolved = levelKey(id);
        if (resolved.isEmpty()) {
            return fail(requestId, GuiText.tr("error.dimension_id_invalid"), id);
        }
        ResourceKey<Level> key = resolved.get();
        Optional<DimensionTemplate> template = dimensions.template(id);
        // A rule that is disabled but still carries caps/flags must stay editable,
        // otherwise a hand-edited JSON could never be re-enabled from the GUI.
        // A dimension that exists but has no rule yet opens an empty editor so the
        // first rule can be created without dropping to the command line.
        boolean exists = dimensions.list().stream().anyMatch(value -> value.id().equals(id));
        Optional<SpawnRule> rule = rules.rule(key)
                .or(() -> template.map(DimensionTemplate::spawn))
                .filter(value -> value.enabled() || RuleDraftMerger.restricted(value))
                .or(() -> exists ? Optional.of(SpawnRule.unrestricted()) : Optional.empty());
        if (rule.isEmpty()) {
            return fail(requestId, GuiText.tr("error.rule_not_managed"), id);
        }
        SpawnRule value = rule.get();
        EnvironmentRule environment = template.map(DimensionTemplate::environment)
                .orElseGet(EnvironmentRule::natural);
        return ok(requestId, GuiText.tr("detail.rule.title", id), value.mode().name(), List.of(
                field("enabled", Boolean.toString(value.enabled()), value.enabled() ? "ok" : "warn"),
                field("mode", value.mode().name(), "accent"),
                field("entities", String.join(",", value.entities()), "neutral"),
                field("categories", String.join(",", value.categories()), "neutral"),
                field("maxPerChunk", Integer.toString(value.maxPerChunk()), "neutral"),
                field("maxTotal", Integer.toString(value.maxTotal()), "neutral"),
                field("blockNatural", Boolean.toString(value.blockNatural()), "neutral"),
                field("blockSpawners", Boolean.toString(value.blockSpawners()), "neutral"),
                field("blockSpawnEggs", Boolean.toString(value.blockSpawnEggs()), "neutral"),
                field("blockCommands", Boolean.toString(value.blockCommands()), "neutral"),
                field("purgeIllegalOnLoad", Boolean.toString(value.purgeIllegalOnLoad()), "neutral"),
                field("forceSpawn", Boolean.toString(value.forceSpawn()), "neutral"),
                field("lockTime", Boolean.toString(environment.lockTime()), "neutral"),
                field("fixedTime", Long.toString(environment.fixedTime()), "neutral"),
                field("lockWeather", Boolean.toString(environment.lockWeather()), "neutral"),
                field("raining", Boolean.toString(environment.raining()), "neutral"),
                field("thundering", Boolean.toString(environment.thundering()), "neutral")
        ));
    }

    private DetailResponsePayload auditDetail(int requestId, String id) {
        return ok(requestId, GuiText.tr("detail.audit.title"), id, List.of(
                field("time", id, "neutral"),
                field("note", GuiText.tr("detail.audit.note"), "neutral")
        ));
    }

    private ActionResultPayload startScan(ServerPlayer player, ActionRequestPayload request) {
        JsonObject data = parseObject(request.data());
        String namespace = string(data, "namespace");
        String category = string(data, "category");
        ScanFilter filter;
        try {
            filter = new ScanFilter(namespace, category);
        } catch (IllegalArgumentException error) {
            return result(request, false, "invalid_filter", error.getMessage(), true);
        }
        if (scan.isScanning()) {
            return result(request, false, "scan_busy", GuiText.tr("action.scan_busy"), true);
        }
        scan.scanAsync(server, filter).whenComplete((result, error) -> {
            if (error != null) {
                logger.warn("GUI scan failed", error);
            } else if (result != null && result.isFailure()) {
                logger.warn("GUI scan failed: {} {}", result.errorCode(), result.errorMessage());
            }
        });
        return result(request, true, "scan_started", GuiText.tr("action.scan_started"), true);
    }

    private ActionResultPayload templateFromPlayer(ServerPlayer player, ActionRequestPayload request) {
        if (!Ids.isValid(request.targetId())) {
            return result(request, false, "invalid_id", GuiText.tr("action.invalid_template_id"), false);
        }
        AdtResult<DimensionTemplate> saved = templates.createFromPlayer(request.targetId(), player);
        return fromTemplateResult(request, saved, "action.template_created");
    }

    private ActionResultPayload templateCreate(ServerPlayer player, ActionRequestPayload request) {
        TemplateDraft draft;
        try {
            draft = GSON.fromJson(request.data(), TemplateDraft.class);
        } catch (RuntimeException error) {
            return result(request, false, "invalid_data", GuiText.tr("action.invalid_template_data"), false);
        }
        if (draft == null || !Ids.isValid(draft.id())) {
            return result(request, false, "invalid_id", GuiText.tr("action.invalid_template_id"), false);
        }
        if (!GeneratorKind.isKnown(draft.generator())) {
            return result(request, false, "invalid_generator",
                    GuiText.tr("action.invalid_generator", draft.generator()), false);
        }
        DimensionTemplate template;
        try {
            template = toTemplate(draft, player);
        } catch (IllegalArgumentException error) {
            return result(request, false, "invalid_template_data", safeMessage(error), false);
        }
        TemplateValidationReport validation = templates.validate(template);
        if (!validation.isValid()) {
            return result(request, false, "invalid_template", validation.summary(), false);
        }
        AdtResult<DimensionTemplate> saved = templates.save(template, true);
        return fromTemplateResult(request, saved, "action.template_saved");
    }

    private ActionResultPayload templateClone(ServerPlayer player, ActionRequestPayload request) {
        JsonObject data = parseObject(request.data());
        String newId = string(data, "newId");
        if (!Ids.isValid(newId)) {
            return result(request, false, "invalid_id", GuiText.tr("action.invalid_new_template_id"), false);
        }
        Optional<DimensionTemplate> source = templates.get(request.targetId());
        if (source.isEmpty()) {
            return result(request, false, "not_found", GuiText.tr("action.template_source_missing"), true);
        }
        DimensionTemplate clone = source.get()
                .withId(newId)
                .withTimestamps(player.getGameProfile().getName(), Instant.now().toString(), Instant.now().toString());
        return fromTemplateResult(request, templates.save(clone, true), "action.template_cloned");
    }

    private ActionResultPayload templateDelete(ServerPlayer player, ActionRequestPayload request) {
        AdtResult<String> deleted = templates.delete(request.targetId());
        return deleted.isSuccess()
                ? result(request, true, "deleted",
                        GuiText.tr("action.template_deleted", request.targetId()), true)
                : result(request, false, deleted.errorCode(), deleted.errorMessage(), true);
    }

    private ActionResultPayload templateValidate(ServerPlayer player, ActionRequestPayload request) {
        Optional<DimensionTemplate> template = templates.get(request.targetId());
        if (template.isEmpty()) {
            return result(request, false, "not_found", GuiText.tr("action.template_missing"), true);
        }
        TemplateValidationReport report = templates.validate(template.get());
        return result(request, report.isValid(), report.isValid() ? "valid" : "invalid",
                report.summary(), false);
    }

    private ActionResultPayload dimensionCreate(ServerPlayer player, ActionRequestPayload request) {
        JsonObject data = parseObject(request.data());
        String templateId = string(data, "templateId");
        boolean teleport = data.has("teleport") && data.get("teleport").getAsBoolean();
        AdtResult<DimensionSummary> created = dimensions.createFromTemplate(
                request.targetId(), templateId, player, teleport);
        return created.isSuccess()
                ? result(request, true, "created",
                        GuiText.tr("action.dimension_created", request.targetId()), true)
                : result(request, false, created.errorCode(), created.errorMessage(), true);
    }

    private ActionResultPayload dimensionDelete(ServerPlayer player, ActionRequestPayload request) {
        if (dimensions.listAll().stream()
                .anyMatch(value -> value.id().equals(request.targetId()) && value.builtin())) {
            return result(request, false, "builtin_protected",
                    "内置维度不可删除 / Built-in dimensions cannot be deleted: "
                            + request.targetId(), true);
        }
        JsonObject data = parseObject(request.data());
        boolean deleteData = data.has("deleteData") && data.get("deleteData").getAsBoolean();
        AdtResult<String> deleted = dimensions.delete(request.targetId(), deleteData);
        return deleted.isSuccess()
                ? result(request, true, "deleted",
                        GuiText.tr("action.dimension_deleted", request.targetId()), true)
                : result(request, false, deleted.errorCode(), deleted.errorMessage(), true);
    }

    private ActionResultPayload dimensionTeleport(ServerPlayer player, ActionRequestPayload request) {
        AdtResult<String> teleported = dimensions.teleport(player, request.targetId());
        return teleported.isSuccess()
                ? result(request, true, "teleported",
                        GuiText.tr("action.teleported", request.targetId()), false)
                : result(request, false, teleported.errorCode(), teleported.errorMessage(), true);
    }

    /**
     * Mirrors {@code /adt dimension purge}: discard every loaded mob that the
     * dimension's current rule does not allow, without touching chunk data.
     */
    private ActionResultPayload dimensionPurge(ServerPlayer player, ActionRequestPayload request) {
        Optional<ResourceKey<Level>> keyResult = levelKey(request.targetId());
        if (keyResult.isEmpty()) {
            return result(request, false, "invalid_id", GuiText.tr("action.invalid_dimension_id"), false);
        }
        Optional<ServerLevel> resolved = dimensions.resolveLevel(request.targetId());
        if (resolved.isEmpty()) {
            return result(request, false, "not_loaded",
                    GuiText.tr("action.dimension_not_loaded", request.targetId()), true);
        }
        ServerLevel level = resolved.get();
        ResourceKey<Level> key = level.dimension();
        if (!rules.isManaged(key)) {
            return result(request, false, "not_managed",
                    GuiText.tr("action.dimension_not_managed", request.targetId()), true);
        }
        int removed = rules.purgeIllegal(level);
        return result(request, true, "purged",
                GuiText.tr("action.purged", removed, request.targetId()), false);
    }

    private ActionResultPayload ruleUpdate(ServerPlayer player, ActionRequestPayload request) {
        JsonObject draft;
        try {
            draft = parseObject(request.data());
        } catch (RuntimeException error) {
            return result(request, false, "invalid_data", GuiText.tr("action.invalid_rule_data"), false);
        }
        if (draft == null || draft.size() == 0) {
            return result(request, false, "invalid_data", GuiText.tr("action.rule_data_empty"), false);
        }
        Optional<ResourceKey<Level>> resolved = levelKey(request.targetId());
        if (resolved.isEmpty()) {
            return result(request, false, "invalid_id", GuiText.tr("action.invalid_dimension_id"), false);
        }
        ResourceKey<Level> key = resolved.get();
        // Missing draft members must keep the stored values instead of falling
        // back to Gson's boolean/int defaults, so merge onto the current rule.
        Optional<DimensionTemplate> template = dimensions.template(request.targetId());
        SpawnRule baseSpawn = template.map(DimensionTemplate::spawn)
                .or(() -> rules.rule(key))
                .orElseGet(SpawnRule::unrestricted);
        EnvironmentRule baseEnvironment = template.map(DimensionTemplate::environment)
                .orElseGet(EnvironmentRule::natural);
        SpawnRule spawn;
        EnvironmentRule environment;
        try {
            spawn = RuleDraftMerger.mergeSpawn(baseSpawn, draft);
            environment = RuleDraftMerger.mergeEnvironment(baseEnvironment, draft);
        } catch (IllegalArgumentException error) {
            return result(request, false, "invalid_data",
                    GuiText.tr("action.rule_data_invalid", safeMessage(error)), false);
        }
        AdtResult<DimensionSummary> updated = dimensions.updateSpawnRuleAndEnvironment(
                request.targetId(), spawn, environment);
        return updated.isSuccess()
                ? result(request, true, "updated",
                        GuiText.tr("action.rule_updated", request.targetId()), true)
                : result(request, false, updated.errorCode(), updated.errorMessage(), true);
    }

    private DimensionTemplate toTemplate(TemplateDraft draft, ServerPlayer player) {
        String now = Instant.now().toString();
        DimensionTemplate template = DimensionTemplate.blank(
                draft.id(),
                draft.dimensionType(),
                draft.biomes().isEmpty() ? "minecraft:plains" : draft.biomes().getFirst(),
                "minecraft:overworld",
                draft.seed()
        ).withTimestamps(player.getGameProfile().getName(), now, now);
        return new DimensionTemplate(
                DimensionTemplate.CURRENT_SCHEMA_VERSION,
                template.id(),
                draft.displayName().isBlank() ? template.id() : draft.displayName(),
                draft.description(),
                player.getGameProfile().getName(),
                now,
                now,
                draft.dimensionType(),
                draft.seed(),
                GeneratorKind.parse(draft.generator()),
                draft.noiseSettings(),
                BiomeMode.valueOf(draft.biomeMode()),
                draft.biomes(),
                new StructureRule(
                        ruleMode(draft.structureMode()),
                        draft.structures(),
                        draft.structureSets(),
                        draft.forceStructures()
                ),
                toSpawnRule(draft),
                new EnvironmentRule(
                        draft.lockTime(), draft.fixedTime(), draft.lockWeather(),
                        draft.raining(), draft.thundering()
                ),
                draft.customSpawn()
                        ? new SpawnPoint(true, draft.spawnX(), draft.spawnY(), draft.spawnZ(), draft.spawnYaw())
                        : SpawnPoint.automatic(),
                draft.layered()
        );
    }

    private SpawnRule toSpawnRule(TemplateDraft draft) {
        RuleMode mode = ruleMode(draft.spawnMode());
        boolean restricted = mode != RuleMode.ALL
                || draft.maxPerChunk() > 0
                || draft.maxTotal() > 0
                || draft.blockNatural()
                || draft.blockSpawnEggs()
                || draft.blockSpawners()
                || draft.blockCommands()
                || draft.purgeIllegalOnLoad()
                || draft.forceSpawn();
        return new SpawnRule(
                restricted,
                mode,
                draft.spawnEntities(),
                draft.spawnCategories(),
                draft.maxPerChunk(),
                draft.maxTotal(),
                draft.blockNatural(),
                draft.blockSpawnEggs(),
                draft.blockSpawners(),
                draft.blockCommands(),
                draft.purgeIllegalOnLoad(),
                draft.forceSpawn()
        );
    }

    private static RuleMode ruleMode(String raw) {
        return RuleMode.valueOf(TemplateDraft.normalizeMode(raw));
    }

    private ActionResultPayload fromTemplateResult(
            ActionRequestPayload request,
            AdtResult<DimensionTemplate> templateResult,
            String successKey
    ) {
        if (templateResult.isSuccess()) {
            DimensionTemplate template = templateResult.value();
            TemplateValidationReport report = templates.validate(template);
            if (!report.warnings().isEmpty()) {
                return result(request, true, "saved_with_warnings",
                        GuiText.tr("action.template_saved_warnings", template.id(),
                                String.join("; ", report.warnings())),
                        true);
            }
            return result(request, true, "saved", GuiText.tr(successKey, template.id()), true);
        }
        return result(request, false, templateResult.errorCode(), templateResult.errorMessage(), false);
    }

    private void ensureRegistry() {
        long now = System.nanoTime();
        if (registryBuilt && now - registryBuiltAt <= REGISTRY_TTL_NANOS) {
            return;
        }
        synchronized (registryIndex) {
            if (registryBuilt && System.nanoTime() - registryBuiltAt <= REGISTRY_TTL_NANOS) {
                return;
            }
            registryIndex.build(server);
            registryBuilt = true;
            registryBuiltAt = System.nanoTime();
        }
    }

    /**
     * Lets a datapack reload discard the cached catalogue instead of waiting
     * for the short TTL to expire.
     */
    public void invalidateRegistry() {
        registryBuilt = false;
        registryBuiltAt = 0L;
    }

    private Paged slice(List<GuiRow> rows, int page) {
        int start = Math.max(0, page * PAGE_SIZE);
        if (start >= rows.size()) {
            return new Paged(List.of(), rows.size());
        }
        int end = Math.min(rows.size(), start + PAGE_SIZE);
        return new Paged(List.copyOf(rows.subList(start, end)), rows.size());
    }

    private static DetailResponsePayload ok(int requestId, String title, String subtitle, List<GuiField> fields) {
        return new DetailResponsePayload(requestId, true, title, subtitle, fields);
    }

    private static DetailResponsePayload fail(int requestId, String title, String message) {
        return new DetailResponsePayload(requestId, false, title, message, List.of());
    }

    private static GuiField field(String key, String value, String status) {
        return new GuiField(key, value == null ? "" : value, status);
    }

    private static ActionResultPayload result(
            ActionRequestPayload request,
            boolean ok,
            String code,
            String message,
            boolean refresh
    ) {
        return new ActionResultPayload(request.requestId(), ok, code, message, refresh);
    }

    private static JsonObject parseObject(String data) {
        if (data == null || data.isBlank()) {
            return new JsonObject();
        }
        JsonObject object = GSON.fromJson(data, JsonObject.class);
        return object == null ? new JsonObject() : object;
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
    }

    private static String safeMessage(Throwable error) {
        return error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "... (truncated)";
    }

    private static String translationKey(String registry, String id) {
        if (!Ids.isValid(id)) {
            return "";
        }
        String namespace = Ids.namespace(id);
        String path = Ids.path(id);
        return switch (registry) {
            case "minecraft:block" -> "block." + namespace + "." + path;
            case "minecraft:item" -> "item." + namespace + "." + path;
            case "minecraft:entity_type" -> "entity." + namespace + "." + path;
            case "minecraft:worldgen/biome" -> "biome." + namespace + "." + path;
            default -> "";
        };
    }

    /**
     * Tolerates malformed ids: GUI payloads are client input, and a bad id must
     * produce a readable error instead of escaping as an exception.
     */
    private static Optional<ResourceKey<Level>> levelKey(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)));
        } catch (RuntimeException error) {
            return Optional.empty();
        }
    }

    private record Paged(List<GuiRow> rows, int total) {
    }
}
