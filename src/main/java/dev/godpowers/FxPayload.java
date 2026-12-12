package dev.godpowers;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to client: visual effects and state. */
public record FxPayload(int kind, int id, double x, double y, double z) implements CustomPacketPayload {
    public static final int GOD = 0, LASER = 1, HOLD = 2, RING = 3, TIME = 4, AURA = 5;

    public static final Type<FxPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GodPowers.MODID, "fx"));
    public static final StreamCodec<ByteBuf, FxPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FxPayload::kind, ByteBufCodecs.INT, FxPayload::id,
            ByteBufCodecs.DOUBLE, FxPayload::x, ByteBufCodecs.DOUBLE, FxPayload::y,
            ByteBufCodecs.DOUBLE, FxPayload::z, FxPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
