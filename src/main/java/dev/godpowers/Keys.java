package dev.godpowers;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

@EventBusSubscriber(modid = GodPowers.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class Keys {
    static final KeyMapping LASER = key("laser", GLFW.GLFW_KEY_R);
    static final KeyMapping GRAB = key("grab", GLFW.GLFW_KEY_G);
    static final KeyMapping THROW = key("throw", GLFW.GLFW_KEY_V);
    static final KeyMapping SMITE = key("smite", GLFW.GLFW_KEY_B);
    static final KeyMapping SHOCKWAVE = key("shockwave", GLFW.GLFW_KEY_N);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.godpowers." + name, KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM, code, "key.categories.godpowers");
    }

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(LASER);
        event.register(GRAB);
        event.register(THROW);
        event.register(SMITE);
        event.register(SHOCKWAVE);
    }
}
