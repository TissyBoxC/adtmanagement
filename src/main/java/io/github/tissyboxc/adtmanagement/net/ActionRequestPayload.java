package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Small, server-validated mutation request. `data` is bounded and is never
 * interpreted as a command or executable input.
 */
public record ActionRequestPayload(
        int requestId,
        String action,
        String targetId,
        String data
) implements CustomPacketPayload {
    public static final int MAX_DATA = 32_768;
    public static final Type<ActionRequestPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "action_request")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, ActionRequestPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, ActionRequestPayload::requestId,
                    ByteBufCodecs.stringUtf8(48), ActionRequestPayload::action,
                    ByteBufCodecs.stringUtf8(256), ActionRequestPayload::targetId,
                    ByteBufCodecs.stringUtf8(MAX_DATA), ActionRequestPayload::data,
                    ActionRequestPayload::new
            );

    public ActionRequestPayload {
        action = action == null ? "" : action;
        targetId = targetId == null ? "" : targetId;
        data = data == null ? "" : data;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
