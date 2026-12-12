package dev.godpowers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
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
    private static final Map<String, Integer> COOLDOWN = new HashMap<>();
    private static UUID timeOwner;
    static int timeMode;
    private static final List<Cast> CASTS = new ArrayList<>();

    private static final class Cast {
        final UUID owner; final int type; final Vec3 pos; int age;
        Cast(ServerPlayer p, int type, Vec3 pos) { owner = p.getUUID(); this.type = type; this.pos = pos; }
    }

    static boolean isHeld(Entity e) {
        return HELD.values().stream().anyMatch(h -> h.entity() == e);
    }

    private record Held(Entity entity, double distance) {}
    private record Heat(BlockPos pos, int ticks) {}

    public static boolean isGod(ServerPlayer player) {
        return player.getPersistentData().getCompound(ServerPlayer.PERSISTED_NBT_TAG).getBoolean(TAG);
    }

    public static void setGod(ServerPlayer player, boolean on) {
        var data = player.getPersistentData().getCompound(ServerPlayer.PERSISTED_NBT_TAG);
        data.putBoolean(TAG, on);
        player.getPersistentData().put(ServerPlayer.PERSISTED_NBT_TAG, data);
        around(player, new FxPayload(FxPayload.GOD, player.getId(), on ? 1 : 0, 0, 0));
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
        CASTS.removeIf(c -> c.owner.equals(player.getUUID()));
        if (player.getUUID().equals(timeOwner)) time(player, 0);
    }

    public static void clearAll() {
        LASERS.clear();
        HELD.clear();
        HEAT.clear();
        COOLDOWN.clear();
        timeOwner = null;
        timeMode = 0;
        CASTS.clear();
    }

    public static void handle(ActionPayload msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (!isGod(player) || player.isSpectator() || !player.isAlive()) return;
        int action = msg.action();
        switch (action) {
            case ActionPayload.LASER -> LASERS.add(player.getUUID());
            case ActionPayload.LASER_OFF -> laserOff(player);
            case ActionPayload.THROW -> { player.swing(InteractionHand.MAIN_HAND, true); throwHeld(player); }
            default -> {
                if (!ready(player, action)) return;
                player.swing(InteractionHand.MAIN_HAND, true);
                switch (action) {
                    case ActionPayload.GRAB -> { if (HELD.containsKey(player.getUUID())) release(player); else grab(player); }
                    case ActionPayload.PUSH -> push(player);
                    case ActionPayload.PULL -> pull(player);
                    case ActionPayload.VORTEX -> cast(player, action, player.position(), SoundEvents.EVOKER_CAST_SPELL);
                    case ActionPayload.SLAM -> cast(player, action, player.position(), SoundEvents.ILLUSIONER_CAST_SPELL);
                    case ActionPayload.SHIELD -> cast(player, action, player.position(), SoundEvents.CONDUIT_ACTIVATE);
                    case ActionPayload.HOLE -> {
                        Vec3 at = blockHit(player, 40).getLocation().add(0, 2, 0);
                        cast(player, action, at, SoundEvents.ENDER_DRAGON_GROWL);
                    }
                    case ActionPayload.SLOW -> time(player, timeMode == 1 ? 0 : 1);
                    case ActionPayload.FAST -> time(player, timeMode == 2 ? 0 : 2);
                    case ActionPayload.STOP -> time(player, timeMode == 3 ? 0 : 3);
                    // Sneaking turns lightning into a storm and a meteor into a rain.
                    case ActionPayload.SMITE -> { for (int i = 0; i < (player.isShiftKeyDown() ? 8 : 1); i++) smite(player, i); }
                    case ActionPayload.METEOR -> { for (int i = 0; i < (player.isShiftKeyDown() ? 6 : 1); i++) meteor(player, i); }
                    case ActionPayload.SHOCKWAVE -> shockwave(player);
                    case ActionPayload.BLINK -> blink(player);
                    case ActionPayload.HEAL -> heal(player);
                    default -> {}
                }
            }
        }
    }

    private static List<Entity> near(ServerPlayer god, Vec3 center, double r) {
        return god.level().getEntities(god, AABB.ofSize(center, r * 2, r * 2, r * 2),
                e -> !e.isSpectator() && (e instanceof LivingEntity || e instanceof ItemEntity || e instanceof Projectile));
    }

    private static void move(Entity e, Vec3 velocity) {
        e.setDeltaMovement(velocity);
        e.hurtMarked = true;
        e.fallDistance = 0;
    }

    private static void puff(ServerPlayer p, ParticleOptions type, Vec3 at, int count, double spread, double speed) {
        p.serverLevel().sendParticles(type, at.x, at.y, at.z, count, spread, spread, spread, speed);
    }

    private static void push(ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        for (Entity e : near(player, player.position(), 14)) {
            Vec3 to = e.position().subtract(player.position()).normalize();
            if (to.dot(look) < 0.5) continue;
            move(e, to.scale(2.6).add(0, 0.5, 0));
            puff(player, ParticleTypes.CLOUD, e.position(), 10, 0.3, 0.1);
        }
        for (int i = 2; i <= 10; i += 4) puff(player, ParticleTypes.SONIC_BOOM, player.getEyePosition().add(look.scale(i)), 1, 0, 0);
        ring(player, player.position(), 0x66CCFF);
        sound(player, SoundEvents.ENDER_DRAGON_FLAP, 1.5f, 0.7f);
    }

    private static void pull(ServerPlayer player) {
        for (Entity e : near(player, player.position(), 20)) {
            Vec3 to = player.position().subtract(e.position());
            move(e, to.scale(0.16).add(0, 0.35, 0));
            puff(player, ParticleTypes.REVERSE_PORTAL, e.position().add(0, 0.5, 0), 20, 0.2, 0.05);
        }
        ring(player, player.position(), 0xAA55FF);
        sound(player, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.5f, 0.6f);
    }

    private static void cast(ServerPlayer player, int type, Vec3 pos, SoundEvent sound) {
        CASTS.removeIf(c -> c.owner.equals(player.getUUID()) && c.type == type);
        CASTS.add(new Cast(player, type, pos));
        ring(player, pos, 0xCC66FF);
        sound(player, sound, 1f, 1f);
    }

    private static void casts(ServerPlayer player) {
        CASTS.removeIf(c -> {
            if (!c.owner.equals(player.getUUID())) return false;
            int age = ++c.age;
            boolean follows = c.type == ActionPayload.SHIELD || c.type == ActionPayload.VORTEX;
            Vec3 center = follows ? player.position() : c.pos;
            if (age % 4 == 0 && (c.type == ActionPayload.SHIELD || c.type == ActionPayload.HOLE)) {
                around(player, new FxPayload(FxPayload.AURA, c.type, center.x, center.y, center.z));
            }
            switch (c.type) {
                case ActionPayload.VORTEX -> {
                    int i = 0;
                    for (Entity e : near(player, center, 10)) {
                        double a = age * 0.12 + i++ * 1.3;
                        Vec3 goal = center.add(Math.cos(a) * 5, 2 + Math.sin(a * 2), Math.sin(a) * 5);
                        move(e, goal.subtract(e.position()).scale(0.25));
                        puff(player, ParticleTypes.END_ROD, e.position(), 1, 0.1, 0);
                    }
                    puff(player, ParticleTypes.ENCHANT, center.add(0, 1, 0), 15, 2, 0.5);
                    return age > 120;
                }
                case ActionPayload.SLAM -> {
                    for (Entity e : near(player, center, 10)) {
                        move(e, new Vec3(0, age < 30 ? 0.25 : -3, 0));
                        puff(player, ParticleTypes.WITCH, e.position(), 2, 0.3, 0);
                        if (age == 34 && e instanceof LivingEntity) e.hurt(player.damageSources().playerAttack(player), 12f);
                    }
                    if (age == 34) {
                        ring(player, center, 0xFF5522);
                        puff(player, ParticleTypes.EXPLOSION, center, 25, 5, 0);
                        sound(player, SoundEvents.ANVIL_LAND, 1.5f, 0.5f);
                    }
                    return age > 34;
                }
                case ActionPayload.SHIELD -> {
                    for (Entity e : near(player, center, 4)) {
                        Vec3 away = e.position().subtract(center).normalize();
                        move(e, away.scale(e instanceof Projectile ? 1.2 : 0.6));
                        puff(player, ParticleTypes.ELECTRIC_SPARK, e.position(), 8, 0.2, 0.2);
                    }
                    return age > 200;
                }
                default -> {
                    for (Entity e : near(player, center, 14)) {
                        Vec3 to = center.subtract(e.position());
                        move(e, e.getDeltaMovement().scale(0.8).add(to.normalize().scale(0.22)));
                        if (to.length() < 2 && e instanceof LivingEntity) e.hurt(player.damageSources().playerAttack(player), 4f);
                    }
                    puff(player, ParticleTypes.SQUID_INK, center, 12, 0.3, 0.02);
                    puff(player, ParticleTypes.DRAGON_BREATH, center, 10, 1.5, 0.05);
                    if (age % 20 == 1) sound(player, SoundEvents.BEACON_DEACTIVATE, 1.5f, 0.5f);
                    if (age > 100) {
                        for (Entity e : near(player, center, 8)) move(e, e.position().subtract(center).normalize().scale(2));
                        ring(player, center, 0xFFFFFF);
                        puff(player, ParticleTypes.FLASH, center, 3, 0.5, 0);
                    }
                    return age > 100;
                }
            }
        });
    }

    public static void tick(ServerPlayer player) {
        if (!isGod(player)) return;
        if (player.tickCount % 10 == 0) around(player, new FxPayload(FxPayload.GOD, player.getId(), 1, 0, 0));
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
        casts(player);
        if (timeMode == 1 && player.getUUID().equals(timeOwner)) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 10, 2, false, false, false));
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 10, 2, false, false, false));
            if (player.tickCount % 20 == 0) sound(player, SoundEvents.WARDEN_HEARTBEAT, 1f, 0.8f);
            puff(player, ParticleTypes.ELECTRIC_SPARK, player.position().add(0, 1, 0), 2, 0.4, 0.05);
        }
    }

    private static void around(Entity source, FxPayload payload) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(source, payload);
    }

    private static void ring(ServerPlayer player, Vec3 at, int color) {
        around(player, new FxPayload(FxPayload.RING, color, at.x, at.y, at.z));
    }

    private static void laserOff(ServerPlayer player) {
        HEAT.remove(player.getUUID());
        if (LASERS.remove(player.getUUID())) around(player, new FxPayload(FxPayload.LASER, player.getId(), 0, 0, 0));
    }

    /** 0 normal, 1 sandevistan (only the world slows), 2 fast, 3 stopped. */
    private static void time(ServerPlayer player, int mode) {
        var clock = player.server.tickRateManager();
        clock.setFrozen(mode == 3);
        clock.setTickRate(mode == 2 ? 60 : 20);
        timeMode = mode;
        timeOwner = mode == 0 ? null : player.getUUID();
        syncTime(player.server);
        ring(player, player.position(), new int[] {0xFFFFFF, 0x33FF99, 0xFFAA33, 0x5599FF}[mode]);
        SoundEvent s = mode == 1 ? SoundEvents.RESPAWN_ANCHOR_CHARGE : mode == 3 ? SoundEvents.BELL_RESONATE
                : mode == 2 ? SoundEvents.BEACON_POWER_SELECT : SoundEvents.BEACON_DEACTIVATE;
        sound(player, s, 1.5f, mode == 1 ? 1.8f : 1f);
    }

    static void syncTime(MinecraftServer server) {
        var owner = timeOwner == null ? null : server.getPlayerList().getPlayer(timeOwner);
        PacketDistributor.sendToAllPlayers(new FxPayload(FxPayload.TIME, timeMode, owner == null ? -1 : owner.getId(), 0, 0));
    }

    private static boolean ready(ServerPlayer player, int action) {
        // Player ticks keep counting while the world is frozen.
        int now = player.tickCount;
        var key = player.getUUID() + ":" + action;
        Integer last = COOLDOWN.get(key);
        if (last != null && now >= last && now - last < 8) return false;
        COOLDOWN.put(key, now);
        return true;
    }

    private static void blink(ServerPlayer player) {
        BlockHitResult hit = blockHit(player, 48);
        Vec3 to = hit.getLocation();
        if (hit.getType() == HitResult.Type.BLOCK) {
            to = Vec3.atBottomCenterOf(hit.getBlockPos().relative(hit.getDirection()));
        }
        if (!player.level().noCollision(player, player.getBoundingBox().move(to.subtract(player.position())))) return;
        ring(player, player.position(), 0xAA55FF);
        puff(player, ParticleTypes.REVERSE_PORTAL, player.position(), 60, 0.5, 0.1);
        player.stopRiding();
        player.teleportTo(to.x, to.y, to.z);
        player.fallDistance = 0;
        ring(player, to, 0xAA55FF);
        sound(player, SoundEvents.ENDERMAN_TELEPORT, 1f, 1.2f);
    }

    private static void meteor(ServerPlayer player, int i) {
        BlockHitResult hit = blockHit(player, 128);
        if (hit.getType() == HitResult.Type.MISS) return;
        Vec3 at = hit.getLocation();
        LargeFireball ball = new LargeFireball(player.level(), player, new Vec3(0, -1, 0), 4);
        ball.moveTo(at.x + Math.sin(i * 2.4) * i * 1.5, at.y + 30 + i * 6, at.z + Math.cos(i * 2.4) * i * 1.5);
        player.level().addFreshEntity(ball);
        ring(player, at, 0xFF6622);
        sound(player, SoundEvents.WITHER_SHOOT, 1f, 0.6f);
    }

    private static void heal(ServerPlayer player) {
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.clearFire();
        player.removeAllEffects();
        ring(player, player.position(), 0x66FF66);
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

    private static void smite(ServerPlayer player, int i) {
        BlockHitResult block = blockHit(player, 128);
        EntityHitResult target = entityHit(player, 128);
        if (target == null && block.getType() == HitResult.Type.MISS) return;
        Vec3 at = target != null ? target.getEntity().position() : block.getLocation();
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(player.serverLevel());
        if (bolt == null) return;
        bolt.moveTo(at.add(Math.sin(i * 2.4) * i, 0, Math.cos(i * 2.4) * i));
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
        ring(player, player.position(), 0xFFCC55);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, player.getX(), player.getY() + 1, player.getZ(), 1, 0, 0, 0, 0);
        sound(player, SoundEvents.WARDEN_SONIC_BOOM, 1.5f, 0.8f);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
