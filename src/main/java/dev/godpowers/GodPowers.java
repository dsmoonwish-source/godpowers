package dev.godpowers;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(GodPowers.MODID)
public class GodPowers {
    public static final String MODID = "godpowers";

    public GodPowers(IEventBus modBus) {
        modBus.addListener(this::registerPayloads);
    }

    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("2")
                .playToServer(ActionPayload.TYPE, ActionPayload.CODEC, Powers::handle)
                .playToClient(FxPayload.TYPE, FxPayload.CODEC, (fx, context) -> ClientFx.handle(fx));
    }
}
