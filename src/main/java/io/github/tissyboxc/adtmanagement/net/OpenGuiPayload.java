package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record OpenGuiPayload(String view, boolean canWrite) implements CustomPacketPayload {
    public static final Type<OpenGuiPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "open_gui")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenGuiPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(32), OpenGuiPayload::view,
            ByteBufCodecs.BOOL, OpenGuiPayload::canWrite,
            OpenGuiPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
