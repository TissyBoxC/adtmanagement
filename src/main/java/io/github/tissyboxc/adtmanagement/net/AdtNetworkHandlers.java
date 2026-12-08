package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import io.github.tissyboxc.adtmanagement.client.AdtClientPayloadHandler;
import io.github.tissyboxc.adtmanagement.gui.GuiService;
import io.github.tissyboxc.adtmanagement.gui.OptionService;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Network handlers. Client-only work is isolated behind a run-time dist check
 * so the dedicated server never loads OWO or Screen classes.
 */
public final class AdtNetworkHandlers {
    private static final Map<UUID, RateWindow> WINDOWS = new ConcurrentHashMap<>();
    private static final int READ_LIMIT = 20;
    private static final int WRITE_LIMIT = 4;
    private static volatile GuiService service;
    private static volatile OptionService optionService;

    private AdtNetworkHandlers() {
    }

    public static void attach(GuiService guiService) {
        attach(guiService, null);
    }

    public static void attach(GuiService guiService, OptionService options) {
        service = guiService;
        optionService = options;
        WINDOWS.clear();
    }

    public static void detach() {
        service = null;
        optionService = null;
        WINDOWS.clear();
    }

    static void handleOpenGui(OpenGuiPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            AdtClientPayloadHandler.handleOpenGui(payload, context);
        }
    }

    static void handlePageResponse(PageResponsePayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            AdtClientPayloadHandler.handlePageResponse(payload, context);
        }
    }

    static void handleDetailResponse(DetailResponsePayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            AdtClientPayloadHandler.handleDetailResponse(payload, context);
        }
    }

    static void handleActionResult(ActionResultPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            AdtClientPayloadHandler.handleActionResult(payload, context);
        }
    }

    static void handleOptionResponse(OptionResponsePayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            AdtClientPayloadHandler.handleOptionResponse(payload, context);
        }
    }

    static void handlePageRequest(PageRequestPayload payload, IPayloadContext context) {
        ServerPlayer player = serverPlayer(context);
        GuiService gui = service;
        if (player == null || gui == null) {
            return;
        }
        if (!player.hasPermissions(2)) {
            PacketDistributor.sendToPlayer(player, new PageResponsePayload(
                    payload.requestId(), 0L, payload.view(), 0, 0, 0, java.util.List.of(
                            new GuiRow("error", "error", "权限不足 / Permission denied",
                                    "需要权限等级 2 / Requires permission level 2", "danger", 0)),
                    java.util.List.of()));
            return;
        }
        if (!allow(player, false)) {
            PacketDistributor.sendToPlayer(player, new PageResponsePayload(
                    payload.requestId(), 0L, payload.view(), 0, 0, 0, java.util.List.of(
                            new GuiRow("error", "error", "请求过快 / Rate limited",
                                    "请稍后重试 / Please retry shortly", "warn", 0)),
                    java.util.List.of()));
            return;
        }
        PacketDistributor.sendToPlayer(player, gui.page(player, payload));
    }

    static void handleDetailRequest(DetailRequestPayload payload, IPayloadContext context) {
        ServerPlayer player = serverPlayer(context);
        GuiService gui = service;
        if (player == null || gui == null) {
            return;
        }
        if (!player.hasPermissions(2)) {
            PacketDistributor.sendToPlayer(player, new DetailResponsePayload(
                    payload.requestId(), false, "权限不足 / Permission denied",
                    "需要权限等级 2 / Requires permission level 2", java.util.List.of()));
            return;
        }
        if (!allow(player, false)) {
            PacketDistributor.sendToPlayer(player, new DetailResponsePayload(
                    payload.requestId(), false, "请求过快 / Rate limited",
                    "请稍后重试 / Please retry shortly", java.util.List.of()));
            return;
        }
        PacketDistributor.sendToPlayer(player, gui.detail(player, payload.requestId(), payload.view(), payload.id()));
    }

    static void handleActionRequest(ActionRequestPayload payload, IPayloadContext context) {
        ServerPlayer player = serverPlayer(context);
        GuiService gui = service;
        if (player == null || gui == null) {
            return;
        }
        if (!player.hasPermissions(2)) {
            PacketDistributor.sendToPlayer(player, new ActionResultPayload(
                    payload.requestId(), false, "permission", "需要权限等级 2", false));
            return;
        }
        if (!allow(player, true)) {
            PacketDistributor.sendToPlayer(player, new ActionResultPayload(
                    payload.requestId(), false, "rate_limited", "操作过快，请稍后重试", false));
            return;
        }
        if (payload.action().isBlank() || payload.action().length() > 48
                || payload.data().length() > ActionRequestPayload.MAX_DATA) {
            PacketDistributor.sendToPlayer(player, new ActionResultPayload(
                    payload.requestId(), false, "invalid_request", "请求字段超出限制", false));
            return;
        }
        PacketDistributor.sendToPlayer(player, gui.action(player, payload));
    }

    /**
     * Read-only catalogue request. It shares the read bucket with page/detail
     * requests, and the client debounces search input before hitting this path.
     */
    static void handleOptionRequest(OptionRequestPayload payload, IPayloadContext context) {
        ServerPlayer player = serverPlayer(context);
        OptionService options = optionService;
        if (player == null || options == null) {
            return;
        }
        if (!player.hasPermissions(2)) {
            PacketDistributor.sendToPlayer(player, new OptionResponsePayload(
                    payload.requestId(), payload.kind(), 0, 0,
                    "permission", java.util.List.of()));
            return;
        }
        if (!allow(player, false)) {
            PacketDistributor.sendToPlayer(player, new OptionResponsePayload(
                    payload.requestId(), payload.kind(), 0, 0,
                    "rate_limited", java.util.List.of()));
            return;
        }
        PacketDistributor.sendToPlayer(player, options.query(payload));
    }

    private static ServerPlayer serverPlayer(IPayloadContext context) {
        try {
            return context.player() instanceof ServerPlayer player ? player : null;
        } catch (RuntimeException error) {
            ADTManagement.LOGGER.warn("ADT payload received without a player", error);
            return null;
        }
    }

    /**
     * Small fixed-window limiter. Reads and writes use independent buckets so
     * paging through the GUI can never consume the write budget.
     */
    private static boolean allow(ServerPlayer player, boolean write) {
        if (WINDOWS.size() > 256) {
            prune(player);
        }
        long now = System.nanoTime();
        RateWindow window = WINDOWS.computeIfAbsent(player.getUUID(), ignored -> new RateWindow());
        synchronized (window) {
            window.lastSeenMillis = System.currentTimeMillis();
            long start = write ? window.writeStart : window.readStart;
            if (now - start >= 1_000_000_000L) {
                if (write) {
                    window.writeStart = now;
                    window.writeCount = 0;
                } else {
                    window.readStart = now;
                    window.readCount = 0;
                }
            }
            if (write) {
                window.writeCount++;
                return window.writeCount <= WRITE_LIMIT;
            }
            window.readCount++;
            return window.readCount <= READ_LIMIT;
        }
    }

    private static void prune(ServerPlayer player) {
        long cutoff = System.currentTimeMillis() - 300_000L;
        WINDOWS.entrySet().removeIf(entry ->
                entry.getValue().lastSeenMillis < cutoff
                        || player.getServer().getPlayerList().getPlayer(entry.getKey()) == null);
    }

    private static final class RateWindow {
        private long readStart;
        private int readCount;
        private long writeStart;
        private int writeCount;
        private volatile long lastSeenMillis;
    }
}
