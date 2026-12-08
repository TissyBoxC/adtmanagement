package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PageRequestPayload(
        int requestId,
        String view,
        String filter,
        String query,
        int page
) implements CustomPacketPayload {
    public static final Type<PageRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "page_request")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, PageRequestPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, PageRequestPayload::requestId,
                    ByteBufCodecs.stringUtf8(32), PageRequestPayload::view,
                    ByteBufCodecs.stringUtf8(96), PageRequestPayload::filter,
                    ByteBufCodecs.stringUtf8(128), PageRequestPayload::query,
                    ByteBufCodecs.VAR_INT, PageRequestPayload::page,
                    PageRequestPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
