package io.github.tissyboxc.adtmanagement.client;

import io.github.tissyboxc.adtmanagement.net.OptionKind;
import io.github.tissyboxc.adtmanagement.net.OptionRequestPayload;
import io.github.tissyboxc.adtmanagement.net.OptionResponsePayload;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Tiny client-side request/response bridge for dropdown pages. It is kept free
 * of Screen types so the payload handler never holds a strong reference to a
 * closed screen longer than one response.
 */
public final class OptionRequestController {
    private static final AtomicInteger NEXT_REQUEST =
            new AtomicInteger((int) (System.nanoTime() & 0x3FFFFFFF));
    private static final Map<Integer, Consumer<OptionResponsePayload>> PENDING =
            new ConcurrentHashMap<>();

    private OptionRequestController() {
    }

    public static int request(
            OptionKind kind,
            String query,
            int page,
            Consumer<OptionResponsePayload> callback
    ) {
        if (kind == null || callback == null) {
            return -1;
        }
        int requestId = NEXT_REQUEST.incrementAndGet();
        PENDING.put(requestId, callback);
        PacketDistributor.sendToServer(new OptionRequestPayload(
                requestId,
                kind.name(),
                query == null ? "" : query,
                Math.max(0, page)
        ));
        return requestId;
    }

    public static void handle(OptionResponsePayload payload) {
        if (payload == null) {
            return;
        }
        Consumer<OptionResponsePayload> callback = PENDING.remove(payload.requestId());
        if (callback != null) {
            callback.accept(payload);
        }
    }

    public static void cancel(int requestId) {
        PENDING.remove(requestId);
    }

    /**
     * Drops every outstanding callback. A screen calls this in
     * {@code removed()} so a late packet cannot mutate a closed editor.
     */
    public static void clear() {
        PENDING.clear();
    }

    static int pendingCount() {
        return PENDING.size();
    }
}
