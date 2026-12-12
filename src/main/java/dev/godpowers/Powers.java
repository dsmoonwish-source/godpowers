package dev.godpowers;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** All powers run on the server, so they also work in multiplayer. */
public final class Powers {
    private static final String TAG = "godpowers_god";
    private static final Set<UUID> LASERS = new HashSet<>();
    private static final Map<UUID, Held> HELD = new HashMap<>();
    private static final Map<UUID, Heat> HEAT = new HashMap<>();
    private static final Map<UUID, Integer> COOLDOWN = new HashMap<>();
    private static UUID timeOwner;

    private record Held(Entity entity, double distance) {}
    private record Heat(BlockPos pos, int ticks) {}

    public static boolean isGod(ServerPlayer player) {
        return player.getPersistentData().getCompound(ServerPlayer.PERSISTED_NBT_TAG).getBoolean(TAG);
    }

    public static void setGod(ServerPlayer player, boolean on) {
        var data = player.getPersistentData().getCompound(ServerPlayer.PERSISTED_NBT_TAG);
        data.putBoolean(TAG, on);
        player.getPersistentData().put(ServerPlayer.PERSISTED_NBT_TAG, data);
        fx(player, FxPayload.GOD, on ? 1 : 0, 0);
        if (!on) {
            stop(player);
            if (!player.isCreative() && !player.isSpectator()) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
        }
    }

    public static void stop(ServerPlayer player) {
        laserOff(player);
        release(player);
        if (player.getUUID().equals(timeOwner)) time(player, 20, false);
    }

    public static void clearAll() {
        LASERS.clear();
        HELD.clear();
        HEAT.clear();
        COOLDOWN.clear();
        timeOwner = null;
    }

    public static void handle(ActionPayload msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!isGod(player) || player.isSpectator() || !player.isAlive()) return;
        int action = msg.action();
        var clock = player.server.tickRateManager();
        switch (action) {
            case ActionPayload.LASER -> LASERS.add(player.getUUID());
            case ActionPayload.LASER_OFF -> laserOff(player);
            case ActionPayload.GRAB -> { if (HELD.containsKey(player.getUUID())) release(player); else grab(player); }
            case ActionPayload.THROW -> throwHeld(player);
            default -> {
                if (!ready(player)) return;
                switch (action) {
                    case ActionPayload.SMITE -> smite(player);
                    case ActionPayload.SHOCKWAVE -> shockwave(player);
                    // Pressing the same time ability again returns to normal speed.
                    case ActionPayload.STOP -> time(player, 20, !clock.isFrozen());
                    case ActionPayload.SLOW -> time(player, clock.tickrate() < 20 && !clock.isFrozen() ? 20 : 5, false);
                    case ActionPayload.FAST -> time(player, clock.tickrate() > 20 && !clock.isFrozen() ? 20 : 60, false);
                    case ActionPayload.BLINK -> blink(player);
                    case ActionPayload.METEOR -> meteor(player);
                    case ActionPayload.HEAL -> heal(player);
                    default -> {}
                }
            }
        }
    }

    public static void tick(ServerPlayer player) {
        if (!isGod(player)) return;
        if (player.tickCount % 10 == 0) fx(player, FxPayload.GOD, 1, 0);
        if (!player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            player.onUpdateAbilities();
        }
        if (!player.isAlive() || player.isSpectator()) {
            stop(player);
            return;
        }
        if (LASERS.contains(player.getUUID())) laser(player);
        hold(player);
    }

    private static void fx(ServerPlayer player, int kind, int id, double on) {
        PacketDistributor.sendToPlayer(player, new FxPayload(kind, id, on, 0, 0));
    }

    private static void around(Entity source, FxPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source, payload);
    }

    private static void ring(ServerPlayer player, Vec3 at) {
        around(player, new FxPayload(FxPayload.RING, 0, at.x, at.y, at.z));
    }

    private static void laserOff(ServerPlayer player) {
        HEAT.remove(player.getUUID());
        if (LASERS.remove(player.getUUID())) around(player, new FxPayload(FxPayload.LASER, player.getId(), 0, 0, 0));
    }

    private static void time(ServerPlayer player, float rate, boolean frozen) {
        var clock = player.server.tickRateManager();
        clock.setFrozen(frozen);
        clock.setTickRate(rate);
        timeOwner = frozen || rate != 20 ? player.getUUID() : null;
        ring(player, player.position());
        sound(player, SoundEvents.BEACON_ACTIVATE, 1f, rate < 20 || frozen ? 0.5f : 1.8f);
    }

    private static boolean ready(ServerPlayer player) {
        // Player ticks keep counting while the world is frozen.
        int now = player.tickCount;
        Integer last = COOLDOWN.get(player.getUUID());
        if (last != null && now >= last && now - last < 10) return false;
        COOLDOWN.put(player.getUUID(), now);
        return true;
    }

    private static void blink(ServerPlayer player) {
        BlockHitResult hit = blockHit(player, 48);
        Vec3 to = hit.getLocation();
        if (hit.getType() == HitResult.Type.BLOCK) {
            to = Vec3.atBottomCenterOf(hit.getBlockPos().relative(hit.getDirection()));
        }
        if (!player.level().noCollision(player, player.getBoundingBox().move(to.subtract(player.position())))) return;
        ring(player, player.position());
        player.stopRiding();
        player.teleportTo(to.x, to.y, to.z);
        player.fallDistance = 0;
        ring(player, to);
        sound(player, SoundEvents.ENDERMAN_TELEPORT, 1f, 1.2f);
    }

    private static void meteor(ServerPlayer player) {
        BlockHitResult hit = blockHit(player, 128);
        if (hit.getType() == HitResult.Type.MISS) return;
        Vec3 at = hit.getLocation();
        LargeFireball ball = new LargeFireball(player.level(), player, new Vec3(0, -1, 0), 4);
        ball.moveTo(at.x, at.y + 30, at.z);
        player.level().addFreshEntity(ball);
        ring(player, at);
    }

    private static void heal(ServerPlayer player) {
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.clearFire();
        player.removeAllEffects();
        ring(player, player.position());
        player.serverLevel().sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1, player.getZ(), 12, 0.6, 0.6, 0.6, 0);
        sound(player, SoundEvents.PLAYER_LEVELUP, 0.8f, 1.4f);
    }

    private static BlockHitResult blockHit(ServerPlayer player, double range) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(range));
        return player.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    private static EntityHitResult entityHit(ServerPlayer player, double range) {
        Vec3 start = player.getEyePosition();
        Vec3 end = blockHit(player, range).getLocation();
        return ProjectileUtil.getEntityHitResult(player.level(), player, start, end,
                player.getBoundingBox().expandTowards(end.subtract(start)).inflate(1.0),
                e -> e != player && !e.isSpectator() && e.isPickable());
    }

    private static void laser(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockHitResult block = blockHit(player, 64);
        EntityHitResult target = entityHit(player, 64);
        Vec3 end = target != null ? target.getLocation() : block.getLocation();
        if (player.tickCount % 4 == 0) around(player, new FxPayload(FxPayload.LASER, player.getId(), 1, 0, 0));
        if (player.tickCount % 6 == 0) sound(player, SoundEvents.BLAZE_SHOOT, 0.4f, 1.8f);

        // Grass and flowers have no collision box, so walk along the beam to find them.
        Vec3 start = player.getEyePosition();
        Vec3 dir = end.subtract(start).normalize();
        double length = start.distanceTo(end);
        for (double d = 1; d < length; d += 0.4) {
            BlockPos pos = BlockPos.containing(start.add(dir.scale(d)));
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && state.canBeReplaced() && state.getFluidState().isEmpty()
                    && !(state.getBlock() instanceof BaseFireBlock) && canBreak(player, pos)) {
                level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
            }
        }

        if (target != null) {
            Entity e = target.getEntity();
            if (e.hurt(level.damageSources().playerAttack(player), 6f)) e.igniteForSeconds(4);
            HEAT.remove(player.getUUID());
        } else if (block.getType() == HitResult.Type.BLOCK) {
            BlockPos fire = block.getBlockPos().relative(block.getDirection());
            if (player.mayBuild() && level.mayInteract(player, fire)
                    && BaseFireBlock.canBePlacedAt(level, fire, player.getDirection())) {
                level.setBlockAndUpdate(fire, BaseFireBlock.getState(level, fire));
            }
            burn(player, block.getBlockPos());
            level.sendParticles(ParticleTypes.LAVA, end.x, end.y, end.z, 1, 0.1, 0.1, 0.1, 0);
        }
    }

    private static boolean canBreak(ServerPlayer player, BlockPos pos) {
        BlockState state = player.level().getBlockState(pos);
        float hardness = state.getDestroySpeed(player.level(), pos);
        return !state.isAir() && hardness >= 0 && hardness < 50
                && player.mayBuild() && player.level().mayInteract(player, pos);
    }

    private static void burn(ServerPlayer player, BlockPos pos) {
        if (!canBreak(player, pos)) return;
        Heat heat = HEAT.get(player.getUUID());
        int ticks = heat != null && heat.pos().equals(pos) ? heat.ticks() + 1 : 1;
        if (ticks >= 10) {
            // Turf is scorched into dirt, everything else melts.
            if (player.level().getBlockState(pos).is(Blocks.GRASS_BLOCK)) {
                player.level().setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            } else {
                player.level().destroyBlock(pos, true, player);
            }
            HEAT.remove(player.getUUID());
        } else {
            HEAT.put(player.getUUID(), new Heat(pos.immutable(), ticks));
        }
    }

    private static void grab(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        EntityHitResult hit = entityHit(player, 32);
        Entity entity;
        if (hit != null) {
            entity = hit.getEntity();
            entity.stopRiding();
        } else {
            BlockHitResult block = blockHit(player, 32);
            BlockPos pos = block.getBlockPos();
            if (block.getType() != HitResult.Type.BLOCK || !canBreak(player, pos)) return;
            BlockState state = level.getBlockState(pos);
            // Chests and other block entities would lose their contents.
            if (state.hasBlockEntity()) return;
            entity = FallingBlockEntity.fall(level, pos, state);
        }
        entity.setNoGravity(true);
        double distance = Math.max(3, Math.min(12, player.distanceTo(entity)));
        HELD.put(player.getUUID(), new Held(entity, distance));
        sound(player, SoundEvents.BEACON_ACTIVATE, 0.7f, 1.6f);
    }

    private static void hold(ServerPlayer player) {
        Held held = HELD.get(player.getUUID());
        if (held == null) return;
        Entity e = held.entity();
        if (!e.isAlive() || e.level() != player.level()) {
            release(player);
            return;
        }
        Vec3 goal = player.getEyePosition().add(player.getLookAngle().scale(held.distance()))
                .subtract(0, e.getBbHeight() / 2, 0);
        e.setDeltaMovement(goal.subtract(e.position()).scale(0.35));
        e.hurtMarked = true;
        e.fallDistance = 0;
        // Keeps a lifted block from expiring while it is held.
        if (e instanceof FallingBlockEntity falling) falling.time = 1;
        if (player.tickCount % 4 == 0) around(player, new FxPayload(FxPayload.HOLD, e.getId(), 1, 0, 0));
    }

    private static Entity release(ServerPlayer player) {
        Held held = HELD.remove(player.getUUID());
        if (held == null) return null;
        held.entity().setNoGravity(false);
        around(player, new FxPayload(FxPayload.HOLD, held.entity().getId(), 0, 0, 0));
        return held.entity();
    }

    private static void throwHeld(ServerPlayer player) {
        Entity e = release(player);
        if (e == null || e.level() != player.level()) return;
        e.setDeltaMovement(player.getLookAngle().scale(2.8));
        e.hurtMarked = true;
        sound(player, SoundEvents.WARDEN_SONIC_BOOM, 0.5f, 1.7f);
    }

    private static void smite(ServerPlayer player) {
        BlockHitResult block = blockHit(player, 128);
        EntityHitResult target = entityHit(player, 128);
        if (target == null && block.getType() == HitResult.Type.MISS) return;
        Vec3 at = target != null ? target.getEntity().position() : block.getLocation();
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(player.serverLevel());
        if (bolt == null) return;
        bolt.moveTo(at);
        bolt.setCause(player);
        player.serverLevel().addFreshEntity(bolt);
    }

    private static void shockwave(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(10),
                e -> e != player && !e.isSpectator())) {
            Vec3 away = e.position().subtract(player.position()).normalize();
            e.hurt(level.damageSources().playerAttack(player), 10f);
            e.setDeltaMovement(away.x * 2, 0.8, away.z * 2);
            e.hurtMarked = true;
        }
        ring(player, player.position());
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, player.getX(), player.getY() + 1, player.getZ(), 1, 0, 0, 0, 0);
        sound(player, SoundEvents.WARDEN_SONIC_BOOM, 1.5f, 0.8f);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
