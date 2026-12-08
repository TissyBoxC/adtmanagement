package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PageResponsePayload(
        int requestId,
        long revision,
        String view,
        int page,
        int total,
        int flags,
        List<GuiRow> rows,
        List<GuiOption> options
) implements CustomPacketPayload {
    public static final int FLAG_CAN_WRITE = 1;
    public static final int MAX_ROWS = 50;
    // Category and mod facets for the registry view travel in one payload.
    // Large adventure packs can easily exceed 512 namespaces; keeping the cap
    // at 4096 leaves room for thousands of mods while still bounding the packet.
    public static final int MAX_OPTIONS = 4096;

    public static final Type<PageResponsePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "page_response")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, PageResponsePayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public PageResponsePayload decode(RegistryFriendlyByteBuf buffer) {
                    int requestId = ByteBufCodecs.VAR_INT.decode(buffer);
                    long revision = buffer.readLong();
                    String view = ByteBufCodecs.stringUtf8(32).decode(buffer);
                    int page = ByteBufCodecs.VAR_INT.decode(buffer);
                    int total = ByteBufCodecs.VAR_INT.decode(buffer);
                    int flags = ByteBufCodecs.VAR_INT.decode(buffer);
                    List<GuiRow> rows = GuiRow.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ROWS)).decode(buffer);
                    List<GuiOption> options = GuiOption.STREAM_CODEC
                            .apply(ByteBufCodecs.list(MAX_OPTIONS)).decode(buffer);
                    return new PageResponsePayload(requestId, revision, view, page, total, flags, rows, options);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buffer, PageResponsePayload payload) {
                    ByteBufCodecs.VAR_INT.encode(buffer, payload.requestId());
                    buffer.writeLong(payload.revision());
                    ByteBufCodecs.stringUtf8(32).encode(buffer, payload.view());
                    ByteBufCodecs.VAR_INT.encode(buffer, payload.page());
                    ByteBufCodecs.VAR_INT.encode(buffer, payload.total());
                    ByteBufCodecs.VAR_INT.encode(buffer, payload.flags());
                    List<GuiRow> safeRows = payload.rows().size() > MAX_ROWS
                            ? payload.rows().subList(0, MAX_ROWS)
                            : payload.rows();
                    GuiRow.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ROWS)).encode(buffer, new ArrayList<>(safeRows));
                    List<GuiOption> safeOptions = payload.options().size() > MAX_OPTIONS
                            ? payload.options().subList(0, MAX_OPTIONS)
                            : payload.options();
                    GuiOption.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_OPTIONS))
                            .encode(buffer, new ArrayList<>(safeOptions));
                }
            };

    public PageResponsePayload {
        view = view == null ? "dashboard" : view;
        page = Math.max(0, page);
        total = Math.max(0, total);
        rows = rows == null ? List.of() : List.copyOf(rows);
        options = options == null ? List.of() : List.copyOf(options);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
