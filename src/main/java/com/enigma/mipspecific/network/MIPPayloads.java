package com.enigma.mipspecific.network;

import com.enigma.mipspecific.client.PossessionClientState;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class MIPPayloads {
    private MIPPayloads() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(
                ControlInputPayload.TYPE,
                ControlInputPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        payload.handle((net.minecraft.server.level.ServerPlayer) context.player()))
        );
        registrar.playToClient(
                PossessionStatePayload.TYPE,
                PossessionStatePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        PossessionClientState.setActive(payload.active()))
        );
    }
}
