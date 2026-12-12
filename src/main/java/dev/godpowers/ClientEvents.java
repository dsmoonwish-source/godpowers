package dev.godpowers;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = GodPowers.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    static int selected;
    private static boolean laser;

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().player == null || !ClientFx.god) {
            laser = false;
            return;
        }
        while (Keys.NEXT.consumeClick()) select(1);
        boolean down = selected == ActionPayload.LASER && Keys.USE.isDown();
        if (down != laser) {
            laser = down;
            send(down ? ActionPayload.LASER : ActionPayload.LASER_OFF);
        }
        while (Keys.USE.consumeClick()) {
            if (selected != ActionPayload.LASER) send(selected);
        }
        while (Keys.THROW.consumeClick()) send(ActionPayload.THROW);
    }

    /** Alt + mouse wheel moves along the ability bar. */
    @SubscribeEvent
    static void scroll(InputEvent.MouseScrollingEvent event) {
        if (ClientFx.god && Minecraft.getInstance().screen == null && Screen.hasAltDown() && event.getScrollDeltaY() != 0) {
            select(event.getScrollDeltaY() > 0 ? -1 : 1);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientFx.clear();
    }

    private static void select(int step) {
        selected = Math.floorMod(selected + step, ActionPayload.COUNT);
        Hud.picked = System.currentTimeMillis();
    }

    private static void send(int action) {
        PacketDistributor.sendToServer(new ActionPayload(action));
    }
}
