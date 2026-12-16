package com.enigma.mipspecific.client;

import com.enigma.mipspecific.MIPSpecific;
import com.enigma.mipspecific.network.ControlInputPayload;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = MIPSpecific.MOD_ID, value = Dist.CLIENT)
public final class ClientInputHandler {
    private ClientInputHandler() {}

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        // The controller's real player entity remains at the possessed Mob's
        // position for server-side interaction checks. Explicitly suppress its
        // player renderer on the client so it cannot appear inside the Mob.
        if (PossessionClientState.isActive()
                && Minecraft.getInstance().player == event.getEntity()) {
            event.setCanceled(true);
        }
    }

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

        // The server hides the controller too, but force the local render
        // state immediately: canceling RenderPlayerEvent.Pre suppresses the
        // player model, while the entity dispatcher may still draw its shadow.
        minecraft.player.setInvisible(true);

        var options = minecraft.options;
        float strafe = (options.keyRight.isDown() ? 1.0F : 0.0F)
                - (options.keyLeft.isDown() ? 1.0F : 0.0F);
        float forward = (options.keyUp.isDown() ? 1.0F : 0.0F)
                - (options.keyDown.isDown() ? 1.0F : 0.0F);

        // Minecraft's mouse handler still applies look input to the local
        // ServerPlayer even while another entity is used as the render camera.
        // Read the player's live angles here; the camera Mob is updated by the
        // server from this packet. Reading the Mob camera itself leaves pitch
        // stuck at its previous value (usually level).
        float yaw = minecraft.player.getYRot();
        float pitch = minecraft.player.getXRot();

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
