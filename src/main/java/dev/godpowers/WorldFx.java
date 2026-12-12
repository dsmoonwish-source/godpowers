package dev.godpowers;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import org.joml.Matrix4f;

/** Laser beams, telekinesis orbits and shock rings drawn as glowing geometry. */
@EventBusSubscriber(modid = GodPowers.MODID, value = Dist.CLIENT)
public final class WorldFx {
    @SubscribeEvent
    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = System.currentTimeMillis();
        ClientFx.LASERS.values().removeIf(end -> end < now);
        ClientFx.HELD.values().removeIf(end -> end < now);
        ClientFx.RINGS.removeIf(r -> now - r.start() > 800);

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f m = pose.last().pose();
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = buffers.getBuffer(RenderType.lightning());

        for (int id : ClientFx.LASERS.keySet()) {
            if (mc.level.getEntity(id) instanceof Player player) laser(out, m, cam, player, partial, now);
        }
        for (int id : ClientFx.HELD.keySet()) {
            Entity e = mc.level.getEntity(id);
            if (e == null) continue;
            Vec3 c = e.getPosition(partial).add(0, e.getBbHeight() / 2, 0);
            double r = e.getBbWidth() * 0.8 + 0.3;
            for (int i = 0; i < 3; i++) {
                double y = Math.sin(now / 300.0 + i * 2.1) * e.getBbHeight() / 2;
                circle(out, m, c.add(0, y, 0), r, 0.05, now / 250.0 * (i + 1), 4.5, 170, 90, 255, 180);
            }
        }
        for (ClientFx.Ring ring : ClientFx.RINGS) {
            float t = (now - ring.start()) / 800f;
            Vec3 c = new Vec3(ring.x(), ring.y() + 0.15, ring.z());
            circle(out, m, c, t * 10, 0.6 * (1 - t), 0, Math.PI * 2, ring.color() >> 16 & 255, ring.color() >> 8 & 255,
                    ring.color() & 255, (int) (220 * (1 - t)));
            circle(out, m, c.add(0, t * 2, 0), t * 4, 0.2 * (1 - t), 0, Math.PI * 2, 255, 255, 255, (int) (180 * (1 - t)));
        }
        ClientFx.AURAS.values().removeIf(a -> a.end() < now);
        ClientFx.AURAS.forEach((type, a) -> {
            Vec3 c = new Vec3(a.x(), a.y(), a.z());
            if (type == ActionPayload.SHIELD) {
                for (int i = 0; i <= 6; i++) {
                    double h = i * 0.45, r = 3 * Math.cos(h / 3.0 * Math.PI / 2);
                    circle(out, m, c.add(0, h, 0), r, 0.05, now / 500.0, Math.PI * 2, 80, 200, 255, 120);
                }
            } else {
                for (int i = 0; i < 6; i++) {
                    double t = 1 - (now / 900.0 + i / 6.0) % 1;
                    circle(out, m, c.add(0, Math.sin(now / 200.0 + i) * 0.4, 0), 0.5 + t * 6, 0.12,
                            now / 150.0 + i, 4, 150, 40, 255, (int) (220 * (1 - t)));
                }
            }
        });
        GHOSTS.removeIf(g -> now - g.time() > 900);
        for (Ghost g : GHOSTS) {
            int alpha = (int) (70 * (1 - (now - g.time()) / 900f));
            int color = java.awt.Color.HSBtoRGB((g.time() % 1200) / 1200f, 0.9f, 1f);
            // head, body, two arms, two legs: {x, y, width, height}
            for (double[] p : new double[][] {{0, 1.4, .5, .5}, {0, .7, .5, .7}, {-.37, .7, .22, .7},
                    {.37, .7, .22, .7}, {-.13, 0, .24, .7}, {.13, 0, .24, .7}}) {
                box(out, m, g, p[0], p[1], p[2], p[3], color, alpha);
            }
        }
        buffers.endBatch(RenderType.lightning());
        pose.popPose();
    }

    record Ghost(Vec3 pos, float yaw, long time) {}
    static final java.util.List<Ghost> GHOSTS = new java.util.ArrayList<>();

    private static void box(VertexConsumer out, Matrix4f m, Ghost g, double x, double y, double w, double h,
            int color, int alpha) {
        Vec3 right = Vec3.directionFromRotation(0, g.yaw() + 90), front = Vec3.directionFromRotation(0, g.yaw());
        Vec3 c = g.pos().add(right.scale(x)).add(0, y, 0);
        Vec3 a = right.scale(w / 2), d = front.scale(0.12), up = new Vec3(0, h, 0);
        Vec3[] base = {c.add(a).add(d), c.add(a).subtract(d), c.subtract(a).subtract(d), c.subtract(a).add(d)};
        int r = color >> 16 & 255, gr = color >> 8 & 255, b = color & 255;
        for (int i = 0; i < 4; i++) {
            Vec3 p = base[i], q = base[(i + 1) % 4];
            quad(out, m, p, q, q.add(up), p.add(up), r, gr, b, alpha);
        }
    }

    private static void laser(VertexConsumer out, Matrix4f m, Vec3 cam, Player player, float partial, long now) {
        Vec3 eye = player.getEyePosition(partial);
        Vec3 look = player.getViewVector(partial);
        Vec3 end = player.level().clip(new ClipContext(eye, eye.add(look.scale(64)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player.level(), player, eye, end,
                player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
                e -> e != player && !e.isSpectator() && e.isPickable());
        if (hit != null) end = hit.getLocation();

        Vec3 right = Vec3.directionFromRotation(0, player.getViewYRot(partial) + 90);
        Vec3 up = right.cross(look).normalize();
        float pulse = 1 + 0.25f * (float) Math.sin(now / 40.0);
        for (int side = -1; side <= 1; side += 2) {
            // Start slightly below and ahead of the eyes so the beams do not cover the screen.
            Vec3 from = eye.add(right.scale(side * 0.16)).add(look.scale(0.35)).add(up.scale(-0.08));
            beam(out, m, cam, from, end, 0.09 * pulse, 255, 0, 0, 70);
            beam(out, m, cam, from, end, 0.045 * pulse, 255, 30, 20, 170);
            beam(out, m, cam, from, end, 0.016, 255, 210, 190, 255);
            // Energy pulses running along the beam.
            Vec3 line = end.subtract(from);
            for (int i = 0; i < 6; i++) {
                double t = (now / 400.0 + i / 6.0) % 1;
                beam(out, m, cam, from.add(line.scale(t)), from.add(line.scale(Math.min(1, t + 0.03))), 0.07, 255, 120, 60, 200);
            }
        }
        for (int i = 0; i < 6; i++) {
            double a = now / 120.0 + i * Math.PI / 3;
            Vec3 ray = right.scale(Math.cos(a)).add(up.scale(Math.sin(a))).scale(0.45 * pulse);
            beam(out, m, cam, end, end.add(ray), 0.03, 255, 160, 40, 220);
        }
    }

    /** A flat strip from a to b that always faces the camera. */
    private static void beam(VertexConsumer out, Matrix4f m, Vec3 cam, Vec3 a, Vec3 b, double width,
            int r, int g, int bl, int alpha) {
        Vec3 s = b.subtract(a).cross(cam.subtract(a)).normalize().scale(width);
        quad(out, m, a.add(s), a.subtract(s), b.subtract(s), b.add(s), r, g, bl, alpha);
    }

    private static void circle(VertexConsumer out, Matrix4f m, Vec3 c, double radius, double width, double from,
            double sweep, int r, int g, int b, int alpha) {
        for (int i = 0; i < 40; i++) {
            double a1 = from + sweep * i / 40, a2 = from + sweep * (i + 1) / 40;
            Vec3 p = new Vec3(Math.cos(a1), 0, Math.sin(a1)), q = new Vec3(Math.cos(a2), 0, Math.sin(a2));
            quad(out, m, c.add(p.scale(radius)), c.add(p.scale(radius + width)),
                    c.add(q.scale(radius + width)), c.add(q.scale(radius)), r, g, b, alpha);
        }
    }

    private static void quad(VertexConsumer out, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
            int r, int g, int bl, int alpha) {
        // Both windings, so the quad is visible from either side.
        for (Vec3 v : new Vec3[] {a, b, c, d, d, c, b, a}) {
            out.addVertex(m, (float) v.x, (float) v.y, (float) v.z).setColor(r, g, bl, alpha);
        }
    }
}
