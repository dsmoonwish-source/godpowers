package dev.godpowers;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Current ability and screen effects for time control. */
final class Hud {
    static final Item[] ICONS = {Items.REDSTONE, Items.ENDER_PEARL, Items.PISTON, Items.FISHING_ROD, Items.ENDER_EYE,
            Items.ANVIL, Items.CLOCK, Items.LIGHTNING_ROD, Items.WIND_CHARGE, Items.CHORUS_FRUIT, Items.FIRE_CHARGE,
            Items.GOLDEN_APPLE, Items.SHIELD, Items.ECHO_SHARD};

    static void draw(GuiGraphics g, DeltaTracker delta) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        time(g, mc, System.currentTimeMillis());
        if (!ClientEvents.god()) return;
        g.fill(6, 6, 30, 30, 0x90000000);
        g.renderItem(new ItemStack(ICONS[ClientEvents.selected]), 10, 10);
        g.drawString(mc.font, Component.translatable("ability.godpowers." + ClientEvents.selected), 36, 14, 0xFFFFE08A);
    }

    private static void time(GuiGraphics g, Minecraft mc, long now) {
        int mode = ClientFx.timeMode, w = g.guiWidth(), h = g.guiHeight();
        if (mode == 0) return;
        int color = mode == 1 ? 0x20FF90 : mode == 2 ? 0xFFB040 : 0x7FA8FF;
        g.fill(0, 0, w, h, 0x22000000 | color);
        // Soft coloured edges, stronger on each heartbeat.
        int beat = (int) (6 * Math.abs(Math.sin(now / 320.0)));
        for (int i = 0; i < 8; i++) {
            int c = (50 - i * 6 + beat) << 24 | color, t = i * 5;
            g.fill(t, t, w - t, t + 5, c);
            g.fill(t, h - t - 5, w - t, h - t, c);
            g.fill(t, t + 5, t + 5, h - t - 5, mode == 1 ? (50 - i * 6) << 24 | 0xFF2090 : c);
            g.fill(w - t - 5, t + 5, w - t, h - t - 5, mode == 1 ? (50 - i * 6) << 24 | 0x20D0FF : c);
        }
        if (mode != 3) {
            for (int i = 0; i < 14; i++) {
                int y = (int) ((now / (mode == 1 ? 9 : 3) + i * 97) % h);
                int len = 20 + i * 7 % 50;
                g.fill(i % 2 == 0 ? 0 : w - len, y, i % 2 == 0 ? len : w, y + 1, 0x80000000 | color);
            }
        }
    }
}
