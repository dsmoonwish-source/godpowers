package dev.godpowers;

import java.util.HashMap;
import java.util.Map;

import org.joml.Vector3f;

import com.mojang.math.Axis;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = GodPowers.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    static int selected;
    private static boolean laser;
    /** villager id -> ticks spent bowing */
    private static final Map<Integer, Integer> BOWS = new HashMap<>();

    static boolean god() {
        var player = Minecraft.getInstance().player;
        return player != null && ClientFx.GODS.getOrDefault(player.getId(), 0L) > System.currentTimeMillis();
    }

    /** Runs before vanilla reads its keys, so drop and inventory can be taken over by time control. */
    @SubscribeEvent
    static void before(ClientTickEvent.Pre event) {
        var mc = Minecraft.getInstance();
        if (!god() || mc.screen != null || selected != ActionPayload.TIME) return;
        while (mc.options.keyDrop.consumeClick()) send(ActionPayload.SLOW);
        while (mc.options.keyInventory.consumeClick()) send(ActionPayload.FAST);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        villagers(mc);
        ghosts(mc);
        if (!god()) {
            laser = false;
            return;
        }
        while (Keys.WHEEL.consumeClick()) mc.setScreen(new WheelScreen());
        while (Keys.STOP.consumeClick()) send(ActionPayload.STOP);
        while (Keys.THROW.consumeClick()) send(ActionPayload.THROW);
        boolean down = selected == ActionPayload.LASER && Keys.USE.isDown();
        if (down != laser) {
            laser = down;
            send(down ? ActionPayload.LASER : ActionPayload.LASER_OFF);
        }
        while (Keys.USE.consumeClick()) {
            if (selected != ActionPayload.LASER) send(selected == ActionPayload.TIME ? ActionPayload.SLOW : selected);
        }
    }

    private static void villagers(Minecraft mc) {
        long now = System.currentTimeMillis();
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof AbstractVillager v)) continue;
            boolean sees = false;
            for (Player p : mc.level.players()) {
                if (ClientFx.GODS.getOrDefault(p.getId(), 0L) < now || v.distanceToSqr(p) > 144) continue;
                var to = p.getEyePosition().subtract(v.getEyePosition()).normalize();
                var look = net.minecraft.world.phys.Vec3.directionFromRotation(0, v.yHeadRot);
                if (look.dot(to) > 0.35 && v.hasLineOfSight(p)) sees = true;
            }
            int age = BOWS.getOrDefault(v.getId(), 0);
            // A started bow is always finished, even if the villager looks away.
            if (!sees && age % 60 == 0) {
                BOWS.remove(v.getId());
                continue;
            }
            if (age % 60 == 0) {
                mc.level.playLocalSound(v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1f, 1f, false);
                for (int i = 0; i < 5; i++) {
                    mc.level.addParticle(ParticleTypes.HAPPY_VILLAGER, v.getRandomX(1), v.getY() + 2, v.getRandomZ(1), 0, 0, 0);
                }
            }
            BOWS.put(v.getId(), age + 1);
        }
    }

    private static void ghosts(Minecraft mc) {
        if (ClientFx.timeMode == 1 && mc.level.getEntity(ClientFx.timeOwner) instanceof Player p
                && p.distanceToSqr(p.xOld, p.yOld, p.zOld) > 0.002 && p.tickCount % 2 == 0) {
            WorldFx.GHOSTS.add(new WorldFx.Ghost(p.position(), p.yBodyRot, System.currentTimeMillis()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void bow(RenderLivingEvent.Pre<?, ?> event) {
        if (!(event.getEntity() instanceof AbstractVillager v)) return;
        var pose = event.getPoseStack();
        pose.pushPose();
        float age = BOWS.getOrDefault(v.getId(), 0) % 60 + event.getPartialTick();
        if (!BOWS.containsKey(v.getId()) || age > 40) return;
        float yaw = v.yBodyRot * (float) Math.PI / 180;
        pose.mulPose(Axis.of(new Vector3f((float) Math.cos(yaw), 0, (float) Math.sin(yaw)))
                .rotationDegrees(45 * (float) Math.sin(age / 40 * Math.PI)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void unbow(RenderLivingEvent.Post<?, ?> event) {
        if (event.getEntity() instanceof AbstractVillager) event.getPoseStack().popPose();
    }

    @SubscribeEvent
    static void shake(ViewportEvent.ComputeCameraAngles event) {
        long left = ClientFx.shake - System.currentTimeMillis();
        if (left > 0) event.setRoll(event.getRoll() + (float) Math.sin(left / 18.0) * left / 140f);
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientFx.clear();
        BOWS.clear();
        WorldFx.GHOSTS.clear();
    }

    static void click(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }

    private static void send(int action) {
        PacketDistributor.sendToServer(new ActionPayload(action));
    }
}
