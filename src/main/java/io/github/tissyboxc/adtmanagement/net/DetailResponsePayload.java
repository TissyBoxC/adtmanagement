package io.github.tissyboxc.adtmanagement.net;

import io.github.tissyboxc.adtmanagement.ADTManagement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record DetailResponsePayload(
        int requestId,
        boolean ok,
        String title,
        String subtitle,
        List<GuiField> fields
) implements CustomPacketPayload {
    public static final int MAX_FIELDS = 64;

    public static final Type<DetailResponsePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ADTManagement.MODID, "detail_response")
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, DetailResponsePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.VAR_INT, DetailResponsePayload::requestId,
                    ByteBufCodecs.BOOL, DetailResponsePayload::ok,
                    ByteBufCodecs.stringUtf8(256), DetailResponsePayload::title,
                    ByteBufCodecs.stringUtf8(320), DetailResponsePayload::subtitle,
                    GuiField.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_FIELDS)),
                    DetailResponsePayload::fields,
                    DetailResponsePayload::new
            );

    public DetailResponsePayload {
        title = bounded(title, 256);
        subtitle = bounded(subtitle, 320);
        if (fields == null) {
            fields = List.of();
        } else if (fields.size() > MAX_FIELDS) {
            fields = List.copyOf(new ArrayList<>(fields.subList(0, MAX_FIELDS)));
        } else {
            fields = List.copyOf(fields);
        }
    }

    private static String bounded(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
