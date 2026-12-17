package com.enigma.mipspecific;

import com.enigma.mipspecific.network.ControlInputPayload;
import com.enigma.mipspecific.network.MIPPayloads;
import com.enigma.mipspecific.possession.PossessionManager;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(MIPSpecific.MOD_ID)
public final class MIPSpecific {
    public static final String MOD_ID = "mipspecific";

    public MIPSpecific(IEventBus modBus) {
        modBus.addListener(this::registerPayloads);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.register(this);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        MIPPayloads.register(event);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("possess")
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    if (!player.connection.hasChannel(ControlInputPayload.TYPE)) {
                        player.sendSystemMessage(Component.literal(
                                "Install MIP-specific on your client to use /possess."
                        ));
                        return 0;
                    }
                    if (PossessionManager.start(player)) {
                        player.sendSystemMessage(Component.literal("You are now possessing that entity. Use /unpossess to return."));
                        return 1;
                    }
                    player.sendSystemMessage(Component.literal("No controllable Mob in sight. Look at a Mob within 8 blocks."));
                    return 0;
                }));

        event.getDispatcher().register(Commands.literal("unpossess")
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    if (PossessionManager.stop(player, true)) {
                        player.sendSystemMessage(Component.literal("Possession ended."));
                        return 1;
                    }
                    PossessionManager.recoverOrphanedPlayer(player);
                    player.sendSystemMessage(Component.literal("No active possession session. Player movement state has been reset."));
                    return 0;
                }));
    }

    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // Some modded hostile mobs keep reacquiring Creative players
            // through custom target goals. Clear targets that bypassed the
            // target-change event, even when no possession session is active.
            if (player.isCreative()) {
                PossessionManager.clearMobsTargetingPlayer(player, null);
            }
            PossessionManager.tick(player);
        }
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // Repair stale no-physics/no-gravity flags from an interrupted older session.
            PossessionManager.recoverOrphanedPlayer(player);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // Restore the real player before logout/save; never leave controller flags behind.
            PossessionManager.stop(player, true);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // A death ends the possession session, but the respawned player is a
            // new entity instance. Normalize controller-only flags on that instance.
            PossessionManager.recoverOrphanedPlayer(player);
            PossessionManager.clearMobsTargetingPlayer(player, null);
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            // Stop possession and release its Mob even if the controller died first.
            PossessionManager.stop(player, true);
            PossessionManager.clearMobsTargetingPlayer(player, event.getSource().getEntity());
        } else if (event.getEntity() instanceof net.minecraft.world.entity.Mob mob) {
            // Do not leave the player camera attached to a Mob that has died.
            PossessionManager.stopForMobDeath(mob);
        }
    }

    @SubscribeEvent
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        // During possession hostile mobs see the hidden ServerPlayer at the
        // possessed Mob's position. Prevent them from acquiring that controller
        // as a target; otherwise attacks appear to hit the possessed Mob.
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer player
                && (player.isCreative() || PossessionManager.isPossessing(player))) {
            event.setCanceled(true);
        }
    }
}
