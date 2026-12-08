package io.github.tissyboxc.adtmanagement.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record GuiField(String key, String value, String status) {
    public static final StreamCodec<RegistryFriendlyByteBuf, GuiField> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(96), GuiField::key,
            ByteBufCodecs.stringUtf8(4096), GuiField::value,
            ByteBufCodecs.stringUtf8(32), GuiField::status,
            GuiField::new
    );

    public GuiField {
        key = bounded(key, 96);
        value = bounded(value, 4096);
        status = bounded(status == null ? "neutral" : status, 32);
    }

    private static String bounded(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
