package io.github.tissyboxc.adtmanagement.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One bounded list row. It never contains registry objects or client classes.
 */
public record GuiRow(
        String id,
        String category,
        String title,
        String subtitle,
        String status,
        int flags
) {
    public static final int FLAG_ACTIONABLE = 1;
    public static final int FLAG_DANGER = 1 << 1;
    public static final int FLAG_ACTIVE = 1 << 2;

    public static final StreamCodec<RegistryFriendlyByteBuf, GuiRow> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(256), GuiRow::id,
            ByteBufCodecs.stringUtf8(64), GuiRow::category,
            ByteBufCodecs.stringUtf8(256), GuiRow::title,
            ByteBufCodecs.stringUtf8(320), GuiRow::subtitle,
            ByteBufCodecs.stringUtf8(48), GuiRow::status,
            ByteBufCodecs.VAR_INT, GuiRow::flags,
            GuiRow::new
    );

    public GuiRow {
        id = bounded(id, 256);
        category = bounded(category, 64);
        title = bounded(title, 256);
        subtitle = bounded(subtitle, 320);
        status = bounded(status, 48);
    }

    private static String bounded(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
