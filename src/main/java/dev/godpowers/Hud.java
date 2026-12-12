package dev.godpowers;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Animated ability bar and time effects. */
final class Hud {
    private static final Item[] ICONS = {Items.REDSTONE, Items.ENDER_PEARL, Items.LIGHTNING_ROD, Items.WIND_CHARGE,
            Items.CLOCK, Items.COBWEB, Items.SUGAR, Items.CHORUS_FRUIT, Items.FIRE_CHARGE, Items.GOLDEN_APPLE};
    static long picked;
    private static float cursor, shown;
    private static long last;

    static void draw(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        shown += ((ClientFx.god ? 1 : 0) - shown) * Math.min(1, dt * 8);
        if (mc.player == null || mc.options.hideGui || shown < 0.02f) return;

        int w = g.guiWidth(), h = g.guiHeight();
        time(g, mc, w, h, now);

        int left = w / 2 - ICONS.length * 11;
        int top = (int) (-40 + 46 * shown);
        cursor += (ClientEvents.selected - cursor) * Math.min(1, dt * 14);
        g.fill(left - 3, top - 3, left + ICONS.length * 22 + 3, top + 23, 0x90000000);
        int glow = 160 + (int) (60 * Math.sin(now / 180.0));
        int x = left + Math.round(cursor * 22);
        g.fill(x, top, x + 22, top + 22, glow << 24 | 0xFFC93C);
        for (int i = 0; i < ICONS.length; i++) {
            float pop = i == ClientEvents.selected ? 1.15f + 0.35f * Math.max(0, 1 - (now - picked) / 200f) : 0.9f;
            float bob = i == ClientEvents.selected ? (float) Math.sin(now / 200.0) : 0;
            g.pose().pushPose();
            g.pose().translate(left + i * 22 + 11, top + 11 + bob, 0);
            g.pose().scale(pop, pop, 1);
            g.renderItem(new ItemStack(ICONS[i]), -8, -8);
            g.pose().popPose();
        }
        g.drawCenteredString(mc.font, Component.translatable("ability.godpowers." + ClientEvents.selected), w / 2, top + 28, 0xFFFFE08A);
    }

    private static void time(GuiGraphics g, Minecraft mc, int w, int h, long now) {
        var clock = mc.level.tickRateManager();
        boolean frozen = clock.isFrozen();
        float rate = clock.tickrate();
        if (!frozen && rate == 20) return;
        int color = frozen ? 0x7FA8FF : rate < 20 ? 0xB070FF : 0xFFB040;
        int alpha = 30 + (int) (12 * Math.sin(now / 300.0));
        g.fill(0, 0, w, h, alpha << 24 | color);
        for (int i = 0; i < 12; i++) {
            int a = 60 + i * 9;
            // A turning dial around the crosshair; it stands still when time is stopped.
            double angle = i * Math.PI / 6 + (frozen ? 0 : now / 1000.0 * rate / 20);
            int x = w / 2 + (int) (Math.cos(angle) * 28), y = h / 2 + (int) (Math.sin(angle) * 28);
            g.fill(x - 1, y - 1, x + 1, y + 1, a << 24 | color);
        }
    }
}
