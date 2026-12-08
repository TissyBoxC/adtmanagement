package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record ActionResultPayload(
        int requestId,
        boolean ok,
        String code,
        String message,
        boolean refresh
) implements CustomPacketPayload {
    public static final Type<ActionResultPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "action_result")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, ActionResultPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, ActionResultPayload::requestId,
                    ByteBufCodecs.BOOL, ActionResultPayload::ok,
                    ByteBufCodecs.stringUtf8(64), ActionResultPayload::code,
                    ByteBufCodecs.stringUtf8(1024), ActionResultPayload::message,
                    ByteBufCodecs.BOOL, ActionResultPayload::refresh,
                    ActionResultPayload::new
            );

    public ActionResultPayload {
        code = code == null ? "" : code;
        message = message == null ? "" : message;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
