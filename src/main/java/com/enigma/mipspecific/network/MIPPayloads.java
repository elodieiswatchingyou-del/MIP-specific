package com.enigma.mipspecific.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class MIPPayloads {
    private MIPPayloads() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(
                ControlInputPayload.TYPE,
                ControlInputPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() ->
                        payload.handle((net.minecraft.server.level.ServerPlayer) context.player()))
        );
    }
}
