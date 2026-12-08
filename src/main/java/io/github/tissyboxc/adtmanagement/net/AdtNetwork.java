package io.github.tissyboxc.adtmanagement.net;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * All ADT payloads are registered in one place so client and dedicated server
 * always negotiate the same version and codecs.
 */
public final class AdtNetwork {
    /**
     * Bumped for the dropdown-option request channel. Client and server are
     * shipped from the same jar, so a mismatch is rejected instead of silently
     * decoding an unknown payload.
     */
    public static final String VERSION = "2";

    private AdtNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION);
        registrar.playToClient(OpenGuiPayload.TYPE, OpenGuiPayload.STREAM_CODEC,
                AdtNetworkHandlers::handleOpenGui);
        registrar.playToClient(PageResponsePayload.TYPE, PageResponsePayload.STREAM_CODEC,
                AdtNetworkHandlers::handlePageResponse);
        registrar.playToClient(DetailResponsePayload.TYPE, DetailResponsePayload.STREAM_CODEC,
                AdtNetworkHandlers::handleDetailResponse);
        registrar.playToClient(ActionResultPayload.TYPE, ActionResultPayload.STREAM_CODEC,
                AdtNetworkHandlers::handleActionResult);
        registrar.playToClient(OptionResponsePayload.TYPE, OptionResponsePayload.STREAM_CODEC,
                AdtNetworkHandlers::handleOptionResponse);

        registrar.playToServer(PageRequestPayload.TYPE, PageRequestPayload.STREAM_CODEC,
                AdtNetworkHandlers::handlePageRequest);
        registrar.playToServer(DetailRequestPayload.TYPE, DetailRequestPayload.STREAM_CODEC,
                AdtNetworkHandlers::handleDetailRequest);
        registrar.playToServer(ActionRequestPayload.TYPE, ActionRequestPayload.STREAM_CODEC,
                AdtNetworkHandlers::handleActionRequest);
        registrar.playToServer(OptionRequestPayload.TYPE, OptionRequestPayload.STREAM_CODEC,
                AdtNetworkHandlers::handleOptionRequest);
    }
}
