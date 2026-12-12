package dev.godpowers;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: ability number, LASER_OFF or THROW. */
public record ActionPayload(int action) implements CustomPacketPayload {
    public static final int LASER = 0, GRAB = 1, SMITE = 2, SHOCKWAVE = 3, STOP = 4, SLOW = 5,
            FAST = 6, BLINK = 7, METEOR = 8, HEAL = 9, COUNT = 10, LASER_OFF = 20, THROW = 21;

    public static final Type<ActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GodPowers.MODID, "action"));
    public static final StreamCodec<ByteBuf, ActionPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ActionPayload::action, ActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
