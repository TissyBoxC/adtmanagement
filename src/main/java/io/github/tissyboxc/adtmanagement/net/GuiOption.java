package io.github.tissyboxc.adtmanagement.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One selectable filter chip (category or mod namespace) with its entry count.
 * Sent alongside registry pages so the client can render the facet bars without
 * knowing anything about the server registries.
 */
public record GuiOption(String value, String label, int count) {
    public static final StreamCodec<RegistryFriendlyByteBuf, GuiOption> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.stringUtf8(160), GuiOption::value,
                    ByteBufCodecs.stringUtf8(160), GuiOption::label,
                    ByteBufCodecs.VAR_INT, GuiOption::count,
                    GuiOption::new
            );
}
