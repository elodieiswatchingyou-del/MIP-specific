package com.enigma.mipspecific.client;

import com.enigma.mipspecific.MIPSpecific;
import com.enigma.mipspecific.network.ControlInputPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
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

        // Mouse input is applied to the active camera entity. Read its live
        // rotation instead of copying the hidden player's stale rotation back
        // onto it (which caused a client/server tug-of-war and right-turn jitter).
        var camera = minecraft.getCameraEntity();
        float yaw = camera != null ? camera.getYRot() : minecraft.player.getYRot();
        float pitch = camera != null ? camera.getXRot() : minecraft.player.getXRot();
        if (camera != null && camera != minecraft.player) {
            // Avoid interpolation between an old angle and a wrapped new angle.
            camera.yRotO = yaw;
            camera.xRotO = pitch;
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
