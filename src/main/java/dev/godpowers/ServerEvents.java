package dev.godpowers;

import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = GodPowers.MODID)
public final class ServerEvents {
    @SubscribeEvent
    static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("god")
                .requires(source -> source.hasPermission(2))
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    boolean on = !Powers.isGod(player);
                    Powers.setGod(player, on);
                    context.getSource().sendSuccess(() -> Component.translatable(
                            on ? "message.godpowers.on" : "message.godpowers.off"), false);
                    return 1;
                }));
    }

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) Powers.tick(player);
    }

    /** Sandevistan: everything except players ticks five times slower. */
    @SubscribeEvent
    static void slow(EntityTickEvent.Pre event) {
        var e = event.getEntity();
        boolean client = e.level().isClientSide;
        if ((client ? ClientFx.timeMode : Powers.timeMode) != 1 || e instanceof Player
                || e.hasPassenger(p -> p instanceof Player)) return;
        if (client ? ClientFx.HELD.containsKey(e.getId()) : Powers.isHeld(e)) return;
        if (e.level().getGameTime() % 5 != 0) event.setCanceled(true);
    }

    @SubscribeEvent
    static void sync(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 10 == 0) Powers.syncTime(event.getServer());
    }

    @SubscribeEvent
    static void damage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && Powers.isGod(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Powers.stop(player);
    }

    @SubscribeEvent
    static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Powers.stop(player);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        Powers.clearAll();
    }
}
