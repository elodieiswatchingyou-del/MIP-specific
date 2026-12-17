package com.enigma.mipspecific.possession;

import com.enigma.mipspecific.network.ControlInputPayload;
import com.enigma.mipspecific.network.PossessionStatePayload;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PossessionManager {
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();
    private static final double WALK_SPEED = 0.22;
    private static final double SPRINT_SPEED = 0.34;
    private static final double SNEAK_SPEED = 0.10;
    private static final double JUMP_VELOCITY = 0.42;

    private PossessionManager() {}

    public static boolean start(ServerPlayer player) {
        if (SESSIONS.containsKey(player.getUUID())) {
            return false;
        }

        Mob mob = findLookedAtMob(player, 8.0D);
        if (mob == null
                || SESSIONS.values().stream().anyMatch(active -> active.mob.getUUID().equals(mob.getUUID()))) {
            return false;
        }

        Session session = new Session(
                player,
                mob,
                player.gameMode.getGameModeForPlayer(),
                player.position(),
                mob.isNoAi(),
                mob.getTarget(),
                mob.isShiftKeyDown(),
                mob.isSprinting(),
                mob.getDeltaMovement(),
                player.isInvisible(),
                player.noPhysics,
                player.isNoGravity()
        );
        SESSIONS.put(player.getUUID(), session);
        // Clear any zombie that had already acquired the hidden controller.
        clearMobsTargetingPlayer(player, null);

        mob.setNoAi(true);
        mob.setTarget(null);
        // Keep the original game mode so right-click interactions remain valid.
        // The camera is detached from the player body; the body itself is hidden and frozen.
        player.setInvisible(true);
        player.noPhysics = true;
        player.setNoGravity(true);
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(mob.getX(), mob.getY(), mob.getZ());
        player.setCamera(mob);
        if (player.connection.hasChannel(PossessionStatePayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new PossessionStatePayload(true));
        }
        return true;
    }

    public static boolean stop(ServerPlayer player, boolean restorePlayer) {
        Session session = SESSIONS.remove(player.getUUID());
        if (session == null) {
            if (restorePlayer) {
                recoverOrphanedPlayer(player);
            }
            return false;
        }

        Mob mob = session.mob;
        if (mob.isAlive()) {
            mob.setNoAi(session.originalNoAi);
            mob.setDeltaMovement(session.originalVelocity);
            mob.setTarget(session.originalTarget != null && session.originalTarget.isAlive()
                    ? session.originalTarget : null);
            mob.setShiftKeyDown(session.originalShift);
            mob.setSprinting(session.originalSprinting);
        }

        if (restorePlayer) {
            if (player.isAlive()) {
                player.setCamera(player);
                player.setGameMode(session.originalGameMode);
                player.noPhysics = session.originalNoPhysics;
                player.setNoGravity(session.originalNoGravity);
                player.setInvisible(session.originalInvisible);
                player.teleportTo(session.originalPosition.x, session.originalPosition.y, session.originalPosition.z);
            }
        }
        // Always clear the client-side possession flag, including when the
        // controller died and its physical state must be normalized on respawn.
        if (player.connection.hasChannel(PossessionStatePayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new PossessionStatePayload(false));
        }
        return true;
    }

    /**
     * Repair stale controller flags left by an interrupted/older possession
     * session. Only non-spectators are normalized; spectator physics is vanilla.
     */
    public static void recoverOrphanedPlayer(ServerPlayer player) {
        if (SESSIONS.containsKey(player.getUUID()) || !player.isAlive()) {
            return;
        }
        player.setCamera(player);
        if (player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
            player.noPhysics = false;
            player.setNoGravity(false);
            player.setInvisible(false);
        }
    }

    /** True while this player is the hidden controller of a possessed Mob. */
    public static boolean isPossessing(Player player) {
        return SESSIONS.containsKey(player.getUUID());
    }

    /**
     * End a session immediately when its possessed Mob dies. Waiting for the
     * next player tick can leave the client camera attached to a removed entity.
     */
    public static void stopForMobDeath(Mob mob) {
        for (Session session : SESSIONS.values()) {
            if (session.mob.getUUID().equals(mob.getUUID())) {
                stop(session.controller, true);
                return;
            }
        }
    }

    /** Clear stale hostile targets when the real player dies or respawns. */
    public static void clearMobsTargetingPlayer(ServerPlayer player, Entity attacker) {
        if (attacker instanceof Mob mob && mob.getTarget() == player) {
            mob.setTarget(null);
        }
        for (Entity entity : player.level().getEntities(
                player, player.getBoundingBox().inflate(32.0D),
                candidate -> candidate instanceof Mob mob && mob.getTarget() == player)) {
            ((Mob) entity).setTarget(null);
        }
    }

    public static void acceptInput(ServerPlayer player, ControlInputPayload input) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || !session.mob.isAlive()) {
            return;
        }
        if (!Float.isFinite(input.strafe()) || !Float.isFinite(input.forward())
                || !Float.isFinite(input.yaw()) || !Float.isFinite(input.pitch())) {
            return;
        }
        session.strafe = clamp(input.strafe(), -1.0F, 1.0F);
        session.forward = clamp(input.forward(), -1.0F, 1.0F);
        session.yaw = wrapDegrees(input.yaw());
        session.pitch = clamp(input.pitch(), -90.0F, 90.0F);
        session.jumping = input.jumping();
        session.sneaking = input.sneaking();
        session.sprinting = input.sprinting();
        session.attacking = input.attacking();
        session.interacting = input.interacting();
    }

    public static void tick(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return;
        }
        Mob mob = session.mob;
        if (!mob.isAlive() || mob.level() != player.level()) {
            stop(player, true);
            return;
        }

        // Reassert server-side invisibility every tick. Some server mods or
        // entity-state updates can clear the flag after possession starts;
        // without this, remote clients may render the player inside the Mob.
        player.setInvisible(true);

        // The controller must never become a passenger: doing so makes the
        // client display the vehicle UI (for example, a horse jump bar) while
        // the possessed Mob remains on the ground.
        if (player.isPassenger()) {
            player.stopRiding();
        }

        // Keep the hidden controller close enough for vanilla interaction-distance checks.
        player.teleportTo(mob.getX(), mob.getY(), mob.getZ());
        mob.setYRot(session.yaw);
        mob.setXRot(session.pitch);
        mob.setYHeadRot(session.yaw);
        mob.setYBodyRot(session.yaw);
        // Keep the hidden ServerPlayer's rotation aligned with the possessed camera.
        // Vanilla interaction and item-use checks read the player's rotation/eye position.
        player.setYRot(session.yaw);
        player.setXRot(session.pitch);
        player.setYHeadRot(session.yaw);
        mob.setShiftKeyDown(session.sneaking);
        mob.setSprinting(session.sprinting);

        float yawRadians = session.yaw * ((float) Math.PI / 180.0F);
        Vec3 forwardVector = new Vec3(-Math.sin(yawRadians), 0.0D, Math.cos(yawRadians));
        Vec3 rightVector = new Vec3(-Math.cos(yawRadians), 0.0D, -Math.sin(yawRadians));
        Vec3 movement = forwardVector.scale(session.forward).add(rightVector.scale(session.strafe));
        if (movement.lengthSqr() > 1.0D) {
            movement = movement.normalize();
        }

        double speed = session.sprinting ? SPRINT_SPEED : session.sneaking ? SNEAK_SPEED : WALK_SPEED;
        Vec3 currentVelocity = mob.getDeltaMovement();
        Vec3 horizontalVelocity = movement.scale(speed);

        // Mob AI is disabled during possession, which also prevents its normal
        // travel() path from consuming the velocity we send. Move it explicitly,
        // while applying the same basic gravity/drag step that vanilla normally
        // performs. This preserves collision resolution and lets it fall/jump.
        double verticalVelocity = currentVelocity.y;
        if (!mob.isNoGravity() && !mob.isInWaterOrBubble() && !mob.onGround()) {
            verticalVelocity = (verticalVelocity - 0.08D) * 0.98D;
        } else if (mob.onGround() && verticalVelocity < 0.0D) {
            verticalVelocity = 0.0D;
        }
        mob.setDeltaMovement(horizontalVelocity.x, verticalVelocity, horizontalVelocity.z);
        mob.move(MoverType.SELF, mob.getDeltaMovement());
        if (mob.horizontalCollision) {
            mob.setDeltaMovement(0.0D, mob.getDeltaMovement().y, 0.0D);
        }
        if (mob.verticalCollision && mob.getDeltaMovement().y < 0.0D) {
            mob.setDeltaMovement(mob.getDeltaMovement().x, 0.0D, mob.getDeltaMovement().z);
        }
        mob.hasImpulse = true;

        if (!session.jumping) {
            session.jumpTriggered = false;
        } else if (!session.jumpTriggered && (mob.onGround() || mob.isInWaterOrBubble())) {
            mob.setDeltaMovement(mob.getDeltaMovement().x, JUMP_VELOCITY, mob.getDeltaMovement().z);
            mob.hasImpulse = true;
            session.jumpTriggered = true;
        }

        if (session.attackCooldown > 0) {
            session.attackCooldown--;
        }

        if (session.attacking) {
            Entity target = findLookTarget(mob, player, 3.8D);
            if (target instanceof LivingEntity living && living.isAlive()
                    && mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
                stopMining(player, session);
                // Only mobs with an attack-damage attribute can use vanilla melee combat.
                // Chickens, cows, and other passive mobs must never call doHurtTarget().
                if (session.attackCooldown <= 0) {
                    mob.swing(InteractionHand.MAIN_HAND, true);
                    mob.doHurtTarget(living);
                    session.attackCooldown = 10;
                }
            } else if (!session.attackConsumed) {
                HitResult miningHit = mob.pick(5.0D, 1.0F, false);
                if (miningHit instanceof BlockHitResult blockHit
                        && blockHit.getType() == HitResult.Type.BLOCK) {
                    session.miningPos = blockHit.getBlockPos().immutable();
                    player.gameMode.handleBlockBreakAction(
                            session.miningPos,
                            ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                            blockHit.getDirection(),
                            player.level().getMaxBuildHeight(),
                            session.nextSequence++
                    );
                    // One press can initiate only one block break. Require the
                    // player to release and press again before selecting another.
                    session.attackConsumed = true;
                }
            }
        } else {
            stopMining(player, session);
            session.attackConsumed = false;
        }

        if (session.interacting && !session.wasInteracting) {
            Entity target = findLookTarget(mob, player, 4.5D);
            if (target != null) {
                // Route mount interactions to the possessed Mob, not the
                // hidden ServerPlayer. Calling player.interactOn() would mount
                // the controller and show vehicle UI without moving the Mob.
                if (target == mob || !mob.startRiding(target)) {
                    // If the target cannot accept this Mob as a passenger,
                    // retain the normal interaction path (buttons, doors, etc.).
                    player.interactOn(target, InteractionHand.MAIN_HAND);
                }
            } else {
                HitResult blockHit = mob.pick(4.5D, 1.0F, false);
                if (blockHit instanceof BlockHitResult block) {
                    player.gameMode.useItemOn(player, player.serverLevel(),
                            player.getItemInHand(InteractionHand.MAIN_HAND),
                            InteractionHand.MAIN_HAND, block);
                } else {
                    player.gameMode.useItem(player, player.serverLevel(),
                            player.getItemInHand(InteractionHand.MAIN_HAND),
                            InteractionHand.MAIN_HAND);
                }
            }
        }

        session.wasInteracting = session.interacting;
    }

    private static void stopMining(ServerPlayer player, Session session) {
        if (session.miningPos != null) {
            player.gameMode.handleBlockBreakAction(
                    session.miningPos,
                    ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
                    Direction.UP,
                    player.level().getMaxBuildHeight(),
                    session.nextSequence++
            );
            session.miningPos = null;
        }
    }

    /**
     * ServerPlayer#pick performs a block ray trace; it does not return the
     * entity under the crosshair. Resolve the entity ray explicitly on the
     * server so /possess works in both integrated and dedicated servers.
     */
    private static Mob findLookedAtMob(ServerPlayer player, double range) {
        Vec3 start = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = start.add(look.scale(range));
        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0D);

        HitResult blockHit = player.level().clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double maxDistance = blockHit.getType() == HitResult.Type.MISS
                ? range * range
                : start.distanceToSqr(blockHit.getLocation());

        Mob closest = null;
        double closestDistance = maxDistance;
        for (Entity candidate : player.level().getEntities(player, searchBox, entity ->
                entity instanceof Mob mob && mob.isAlive() && mob.isPickable())) {
            var hit = candidate.getBoundingBox().inflate(0.2D).clip(start, end);
            if (hit.isPresent()) {
                double distance = start.distanceToSqr(hit.get());
                if (distance < closestDistance) {
                    closestDistance = distance;
                    closest = (Mob) candidate;
                }
            }
        }
        return closest;
    }

    private static Entity findLookTarget(Mob mob, Player controller, double range) {
        Vec3 start = mob.getEyePosition();
        Vec3 look = mob.getViewVector(1.0F);
        Vec3 end = start.add(look.scale(range));
        AABB searchBox = mob.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0D);

        // An entity behind a solid block must not be attackable or interactable.
        HitResult blockHit = mob.level().clip(new ClipContext(
                start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
        double maxDistance = blockHit.getType() == HitResult.Type.MISS
                ? range * range
                : start.distanceToSqr(blockHit.getLocation());

        Entity closest = null;
        double closestDistance = maxDistance;
        for (Entity candidate : mob.level().getEntities(mob, searchBox, entity ->
                entity.isPickable() && entity.isAlive() && entity != mob && entity != controller)) {
            var hit = candidate.getBoundingBox().inflate(0.2D).clip(start, end);
            if (hit.isPresent()) {
                double distance = start.distanceToSqr(hit.get());
                if (distance < closestDistance) {
                    closestDistance = distance;
                    closest = candidate;
                }
            }
        }
        return closest;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float wrapDegrees(float value) {
        value %= 360.0F;
        if (value >= 180.0F) value -= 360.0F;
        if (value < -180.0F) value += 360.0F;
        return value;
    }

    private static final class Session {
        private final ServerPlayer controller;
        private final Mob mob;
        private final GameType originalGameMode;
        private final Vec3 originalPosition;
        private final boolean originalNoAi;
        private final LivingEntity originalTarget;
        private final boolean originalShift;
        private final boolean originalSprinting;
        private final Vec3 originalVelocity;
        private final boolean originalInvisible;
        private final boolean originalNoPhysics;
        private final boolean originalNoGravity;
        private float strafe;
        private float forward;
        private float yaw;
        private float pitch;
        private boolean jumping;
        private boolean sneaking;
        private boolean sprinting;
        private boolean attacking;
        private boolean interacting;
        private boolean jumpTriggered;
        private boolean attackConsumed;
        private BlockPos miningPos;
        private int nextSequence;
        private int attackCooldown;
        private boolean wasInteracting;

        private Session(ServerPlayer controller, Mob mob, GameType originalGameMode, Vec3 originalPosition, boolean originalNoAi,
                        LivingEntity originalTarget, boolean originalShift, boolean originalSprinting,
                        Vec3 originalVelocity, boolean originalInvisible, boolean originalNoPhysics, boolean originalNoGravity) {
            this.controller = controller;
            this.mob = mob;
            this.originalGameMode = originalGameMode;
            this.originalPosition = originalPosition;
            this.originalNoAi = originalNoAi;
            this.originalTarget = originalTarget;
            this.originalShift = originalShift;
            this.originalSprinting = originalSprinting;
            this.originalVelocity = originalVelocity;
            this.originalInvisible = originalInvisible;
            this.originalNoPhysics = originalNoPhysics;
            this.originalNoGravity = originalNoGravity;
            this.yaw = mob.getYRot();
            this.pitch = mob.getXRot();
        }
    }
}
