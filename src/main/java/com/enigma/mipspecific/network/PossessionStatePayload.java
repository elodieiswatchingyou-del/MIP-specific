package com.enigma.mipspecific.network;

import com.enigma.mipspecific.MIPSpecific;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record PossessionStatePayload(boolean active) implements CustomPacketPayload {
    public static final Type<PossessionStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MIPSpecific.MOD_ID, "possession_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PossessionStatePayload> STREAM_CODEC =
            StreamCodec.of(
                    (buffer, payload) -> buffer.writeBoolean(payload.active),
                    buffer -> new PossessionStatePayload(buffer.readBoolean())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
