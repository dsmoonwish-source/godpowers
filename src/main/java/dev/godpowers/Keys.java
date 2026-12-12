package dev.godpowers;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

@EventBusSubscriber(modid = GodPowers.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class Keys {
    static final KeyMapping USE = key("use", GLFW.GLFW_KEY_R);
    static final KeyMapping WHEEL = key("wheel", GLFW.GLFW_KEY_X);
    static final KeyMapping STOP = key("stop", GLFW.GLFW_KEY_J);
    static final KeyMapping THROW = key("throw", GLFW.GLFW_KEY_V);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.godpowers." + name, KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM, code, "key.categories.godpowers");
    }

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(USE);
        event.register(WHEEL);
        event.register(STOP);
        event.register(THROW);
    }

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(GodPowers.MODID, "hud"), Hud::draw);
    }
}
