package com.enigma.mipspecific.client;

import com.enigma.mipspecific.MIPSpecific;
import com.enigma.mipspecific.network.ControlInputPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = MIPSpecific.MOD_ID, value = Dist.CLIENT)
public final class ClientInputHandler {
    private ClientInputHandler() {}

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        // The rendered first-person arms belong to the hidden player, not the
        // possessed Mob. Suppress them to avoid the apparent duplicate hands/items.
        if (PossessionClientState.isActive()) {
            event.setCanceled(true);
        }
    }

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

        // Mouse input still updates the real player rotation while the camera is
        // attached to a Mob. Copy that rotation onto the client-side camera entity
        // immediately, then send the same angles to the server for movement/aiming.
        float yaw = minecraft.player.getYRot();
        float pitch = minecraft.player.getXRot();
        var camera = minecraft.getCameraEntity();
        if (camera != null && camera != minecraft.player) {
            camera.setYRot(yaw);
            camera.setXRot(pitch);
            camera.setYHeadRot(yaw);
            camera.setYBodyRot(yaw);
        }

        PacketDistributor.sendToServer(new ControlInputPayload(
                strafe,
                forward,
                yaw,
                pitch,
                options.keyJump.isDown(),
                options.keyShift.isDown(),
                options.keySprint.isDown(),
                options.keyAttack.isDown(),
                options.keyUse.isDown()
        ));
    }
}
