package com.enigma.mipspecific.client;

import com.enigma.mipspecific.MIPSpecific;
import com.enigma.mipspecific.network.ControlInputPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = MIPSpecific.MOD_ID, value = Dist.CLIENT)
public final class ClientInputHandler {
    private ClientInputHandler() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            PossessionClientState.setActive(false);
            return;
        }
        if (!PossessionClientState.isActive()) {
            return;
        }

        var options = minecraft.options;
        float strafe = (options.keyRight.isDown() ? 1.0F : 0.0F)
                - (options.keyLeft.isDown() ? 1.0F : 0.0F);
        float forward = (options.keyUp.isDown() ? 1.0F : 0.0F)
                - (options.keyDown.isDown() ? 1.0F : 0.0F);

        PacketDistributor.sendToServer(new ControlInputPayload(
                strafe,
                forward,
                minecraft.getCameraEntity() != null ? minecraft.getCameraEntity().getYRot() : minecraft.player.getYRot(),
                minecraft.getCameraEntity() != null ? minecraft.getCameraEntity().getXRot() : minecraft.player.getXRot(),
                options.keyJump.isDown(),
                options.keyShift.isDown(),
                options.keySprint.isDown(),
                options.keyAttack.isDown(),
                options.keyUse.isDown()
        ));
    }
}
