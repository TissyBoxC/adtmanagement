package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Asks the server for one page of a registry catalogue. Keeping this separate
 * from {@link PageRequestPayload} means a template editor can request only the
 * handful of ids it needs instead of transferring hundreds of registry rows.
 */
public record OptionRequestPayload(
        int requestId,
        String kind,
        String query,
        int page
) implements CustomPacketPayload {
    public static final Type<OptionRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "option_request")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, OptionRequestPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, OptionRequestPayload::requestId,
                    ByteBufCodecs.stringUtf8(32), OptionRequestPayload::kind,
                    ByteBufCodecs.stringUtf8(96), OptionRequestPayload::query,
                    ByteBufCodecs.VAR_INT, OptionRequestPayload::page,
                    OptionRequestPayload::new
            );

    public OptionRequestPayload {
        kind = kind == null ? "" : kind;
        query = query == null ? "" : query;
        page = Math.max(0, page);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
