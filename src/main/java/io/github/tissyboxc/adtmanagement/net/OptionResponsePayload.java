package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * One page of dropdown choices. The response always echoes the request id so a
 * slow answer for an older query cannot overwrite a newer dropdown result.
 */
public record OptionResponsePayload(
        int requestId,
        String kind,
        int page,
        int total,
        String error,
        List<GuiOption> options
) implements CustomPacketPayload {
    public static final int MAX_OPTIONS = 40;

    public static final Type<OptionResponsePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "option_response")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, OptionResponsePayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public OptionResponsePayload decode(RegistryFriendlyByteBuf buffer) {
                    int requestId = ByteBufCodecs.VAR_INT.decode(buffer);
                    String kind = ByteBufCodecs.stringUtf8(32).decode(buffer);
                    int page = ByteBufCodecs.VAR_INT.decode(buffer);
                    int total = ByteBufCodecs.VAR_INT.decode(buffer);
                    String error = ByteBufCodecs.stringUtf8(512).decode(buffer);
                    List<GuiOption> options = GuiOption.STREAM_CODEC
                            .apply(ByteBufCodecs.list(MAX_OPTIONS))
                            .decode(buffer);
                    return new OptionResponsePayload(requestId, kind, page, total, error, options);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buffer, OptionResponsePayload payload) {
                    ByteBufCodecs.VAR_INT.encode(buffer, payload.requestId());
                    ByteBufCodecs.stringUtf8(32).encode(buffer, payload.kind());
                    ByteBufCodecs.VAR_INT.encode(buffer, payload.page());
                    ByteBufCodecs.VAR_INT.encode(buffer, payload.total());
                    ByteBufCodecs.stringUtf8(512).encode(buffer, payload.error());
                    List<GuiOption> safe = payload.options().size() > MAX_OPTIONS
                            ? payload.options().subList(0, MAX_OPTIONS)
                            : payload.options();
                    GuiOption.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_OPTIONS))
                            .encode(buffer, new ArrayList<>(safe));
                }
            };

    public OptionResponsePayload {
        kind = kind == null ? "" : kind;
        page = Math.max(0, page);
        total = Math.max(0, total);
        error = error == null ? "" : error;
        options = options == null ? List.of() : List.copyOf(options);
    }

    public boolean ok() {
        return error.isEmpty();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
