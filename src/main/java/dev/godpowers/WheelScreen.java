package dev.godpowers;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Hold the key, point with the mouse, release to choose. */
final class WheelScreen extends Screen {
    private final long opened = System.currentTimeMillis();
    private int hover = ClientEvents.selected;

    WheelScreen() {
        super(Component.translatable("key.godpowers.wheel"));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int cx = width / 2, cy = height / 2;
        float open = Math.min(1, (System.currentTimeMillis() - opened) / 180f);
        open = 1 - (1 - open) * (1 - open);
        int radius = (int) (Math.min(95, height / 2 - 22) * open);
        double dx = mouseX - cx, dy = mouseY - cy;
        if (dx * dx + dy * dy > 400) {
            double angle = Math.atan2(dy, dx) + Math.PI / 2;
            int now = Math.floorMod((int) Math.round(angle / (Math.PI * 2) * ActionPayload.COUNT), ActionPayload.COUNT);
            if (now != hover) ClientEvents.click(1.6f);
            hover = now;
        }
        disc(g, cx, cy, radius + 22, 0x80101020);
        disc(g, cx, cy, radius - 22, 0x90000000);
        for (int i = 0; i < ActionPayload.COUNT; i++) {
            double a = i * Math.PI * 2 / ActionPayload.COUNT - Math.PI / 2 + (1 - open);
            int x = cx + (int) (Math.cos(a) * radius), y = cy + (int) (Math.sin(a) * radius);
            float scale = i == hover ? 1.45f + 0.08f * (float) Math.sin(System.currentTimeMillis() / 120.0) : 1f;
            disc(g, x, y, (int) (12 * scale), i == hover ? 0xE0FFC93C : 0xC0303040);
            g.pose().pushPose();
            g.pose().translate(x, y, 0);
            g.pose().scale(scale, scale, 1);
            g.renderItem(new ItemStack(Hud.ICONS[i]), -8, -8);
            g.pose().popPose();
        }
        g.drawCenteredString(font, Component.translatable("ability.godpowers." + hover), cx, cy - 4, 0xFFFFE08A);
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int y = -r; y <= r; y++) {
            int half = (int) Math.sqrt(r * r - y * y);
            g.fill(cx - half, cy + y, cx + half, cy + y + 1, color);
        }
    }

    private void choose() {
        ClientEvents.selected = hover;
        ClientEvents.click(1f);
        onClose();
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (Keys.WHEEL.matches(key, scan)) choose();
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        choose();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
