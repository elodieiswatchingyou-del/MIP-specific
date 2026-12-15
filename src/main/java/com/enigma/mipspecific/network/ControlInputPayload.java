package com.enigma.mipspecific.network;

import com.enigma.mipspecific.MIPSpecific;
import com.enigma.mipspecific.possession.PossessionManager;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public record ControlInputPayload(
        float strafe,
        float forward,
        float yaw,
        float pitch,
        boolean jumping,
        boolean sneaking,
        boolean sprinting,
        boolean attacking,
        boolean interacting
) implements CustomPacketPayload {
    public static final Type<ControlInputPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MIPSpecific.MOD_ID, "control_input"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ControlInputPayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> {
                buffer.writeFloat(payload.strafe);
                buffer.writeFloat(payload.forward);
                buffer.writeFloat(payload.yaw);
                buffer.writeFloat(payload.pitch);
                buffer.writeBoolean(payload.jumping);
                buffer.writeBoolean(payload.sneaking);
                buffer.writeBoolean(payload.sprinting);
                buffer.writeBoolean(payload.attacking);
                buffer.writeBoolean(payload.interacting);
            }, buffer -> new ControlInputPayload(
                    buffer.readFloat(),
                    buffer.readFloat(),
                    buffer.readFloat(),
                    buffer.readFloat(),
                    buffer.readBoolean(),
                    buffer.readBoolean(),
                    buffer.readBoolean(),
                    buffer.readBoolean(),
                    buffer.readBoolean()
            ));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handle(ServerPlayer player) {
        PossessionManager.acceptInput(player, this);
    }
}
