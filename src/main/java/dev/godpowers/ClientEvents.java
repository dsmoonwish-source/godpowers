package dev.godpowers;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = GodPowers.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private static boolean laser;

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().player == null) {
            laser = false;
            return;
        }
        boolean down = Keys.LASER.isDown();
        if (down != laser) {
            laser = down;
            send(down ? ActionPayload.LASER_ON : ActionPayload.LASER_OFF);
        }
        press(Keys.GRAB, ActionPayload.GRAB);
        press(Keys.THROW, ActionPayload.THROW);
        press(Keys.SMITE, ActionPayload.SMITE);
        press(Keys.SHOCKWAVE, ActionPayload.SHOCKWAVE);
    }

    private static void press(KeyMapping key, int action) {
        while (key.consumeClick()) send(action);
    }

    private static void send(int action) {
        PacketDistributor.sendToServer(new ActionPayload(action));
    }
}
