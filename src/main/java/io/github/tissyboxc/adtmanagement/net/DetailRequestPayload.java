package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DetailRequestPayload(int requestId, String view, String id) implements CustomPacketPayload {
    public static final Type<DetailRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "detail_request")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, DetailRequestPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, DetailRequestPayload::requestId,
                    ByteBufCodecs.stringUtf8(32), DetailRequestPayload::view,
                    ByteBufCodecs.stringUtf8(256), DetailRequestPayload::id,
                    DetailRequestPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
