package dev.godpowers;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.joml.Vector3f;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** All powers run on the server, so they also work in multiplayer. */
public final class Powers {
    private static final String TAG = "godpowers_god";
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1f, 0.05f, 0.02f), 0.8f);

    private static final Set<UUID> LASERS = new HashSet<>();
    private static final Map<UUID, Held> HELD = new HashMap<>();
    private static final Map<UUID, Heat> HEAT = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();

    private record Held(Entity entity, double distance) {}
    private record Heat(BlockPos pos, int ticks) {}

    public static boolean isGod(ServerPlayer player) {
        return player.getPersistentData().getCompound(ServerPlayer.PERSISTED_NBT_TAG).getBoolean(TAG);
    }

    public static void setGod(ServerPlayer player, boolean on) {
        var data = player.getPersistentData().getCompound(ServerPlayer.PERSISTED_NBT_TAG);
        data.putBoolean(TAG, on);
        player.getPersistentData().put(ServerPlayer.PERSISTED_NBT_TAG, data);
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
        LASERS.remove(player.getUUID());
        HEAT.remove(player.getUUID());
        release(player);
    }

    public static void clearAll() {
        LASERS.clear();
        HELD.clear();
        HEAT.clear();
        COOLDOWN.clear();
    }

    public static void handle(ActionPayload msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!isGod(player) || player.isSpectator() || !player.isAlive()) return;

        switch (msg.action()) {
            case ActionPayload.LASER_ON -> LASERS.add(player.getUUID());
            case ActionPayload.LASER_OFF -> LASERS.remove(player.getUUID());
            case ActionPayload.GRAB -> {
                if (HELD.containsKey(player.getUUID())) release(player);
                else grab(player);
            }
            case ActionPayload.THROW -> throwHeld(player);
            case ActionPayload.SMITE -> { if (ready(player)) smite(player); }
            case ActionPayload.SHOCKWAVE -> { if (ready(player)) shockwave(player); }
            default -> {}
        }
    }

    public static void tick(ServerPlayer player) {
        if (!isGod(player)) return;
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

    private static boolean ready(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        Long last = COOLDOWN.get(player.getUUID());
        if (last != null && now >= last && now - last < 20) return false;
        COOLDOWN.put(player.getUUID(), now);
        return true;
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
        Vec3 look = player.getLookAngle();
        BlockHitResult block = blockHit(player, 64);
        EntityHitResult target = entityHit(player, 64);
        Vec3 end = target != null ? target.getLocation() : block.getLocation();

        Vec3 side = Vec3.directionFromRotation(0, player.getYRot() + 90).scale(0.14);
        for (int eye = -1; eye <= 1; eye += 2) {
            Vec3 from = player.getEyePosition().add(side.scale(eye)).add(look.scale(0.3));
            Vec3 line = end.subtract(from);
            double length = line.length();
            Vec3 dir = line.normalize();
            for (double d = 0.8; d < length; d += 0.4) {
                Vec3 p = from.add(dir.scale(d));
                level.sendParticles(RED, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }
        if (player.tickCount % 6 == 0) sound(player, SoundEvents.BLAZE_SHOOT, 0.4f, 1.8f);

        if (target != null) {
            Entity e = target.getEntity();
            if (e.hurt(level.damageSources().playerAttack(player), 6f)) e.igniteForSeconds(4);
            HEAT.remove(player.getUUID());
        } else if (block.getType() == HitResult.Type.BLOCK) {
            burn(player, block.getBlockPos());
            level.sendParticles(ParticleTypes.FLAME, end.x, end.y, end.z, 3, 0.1, 0.1, 0.1, 0.02);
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
            player.level().destroyBlock(pos, true, player);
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
        player.serverLevel().sendParticles(ParticleTypes.PORTAL, e.getX(), e.getY() + e.getBbHeight() / 2, e.getZ(),
                4, 0.3, 0.3, 0.3, 0.1);
    }

    private static Entity release(ServerPlayer player) {
        Held held = HELD.remove(player.getUUID());
        if (held == null) return null;
        held.entity().setNoGravity(false);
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
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, player.getX(), player.getY() + 1, player.getZ(), 1, 0, 0, 0, 0);
        sound(player, SoundEvents.WARDEN_SONIC_BOOM, 1.5f, 0.8f);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
