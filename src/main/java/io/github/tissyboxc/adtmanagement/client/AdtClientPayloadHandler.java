package io.github.tissyboxc.adtmanagement.client;

import io.github.tissyboxc.adtmanagement.net.ActionResultPayload;
import io.github.tissyboxc.adtmanagement.net.DetailResponsePayload;
import io.github.tissyboxc.adtmanagement.net.OpenGuiPayload;
import io.github.tissyboxc.adtmanagement.net.OptionResponsePayload;
import io.github.tissyboxc.adtmanagement.net.PageResponsePayload;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-only packet bridge. This class is only referenced behind a runtime
 * client check and must never be loaded on a dedicated server.
 */
public final class AdtClientPayloadHandler {
    private AdtClientPayloadHandler() {
    }

    public static void handleOpenGui(OpenGuiPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> Minecraft.getInstance().setScreen(
                new AdtManagementScreen(payload.view(), payload.canWrite())
        ));
    }

    public static void handlePageResponse(PageResponsePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof AdtManagementScreen screen) {
                screen.acceptPage(payload);
            }
        });
    }

    public static void handleDetailResponse(DetailResponsePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof AdtManagementScreen screen) {
                screen.acceptDetail(payload);
            }
        });
    }

    public static void handleActionResult(ActionResultPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (Minecraft.getInstance().screen instanceof AdtManagementScreen screen) {
                screen.acceptAction(payload);
            }
        });
    }

    public static void handleOptionResponse(OptionResponsePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> OptionRequestController.handle(payload));
    }
}
