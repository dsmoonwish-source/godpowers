package dev.godpowers;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client to server: ability number or one of the extra actions. */
public record ActionPayload(int action) implements CustomPacketPayload {
    public static final int LASER = 0, GRAB = 1, PUSH = 2, PULL = 3, VORTEX = 4, SLAM = 5, TIME = 6,
            SMITE = 7, SHOCKWAVE = 8, BLINK = 9, METEOR = 10, HEAL = 11, SHIELD = 12, HOLE = 13, COUNT = 14,
            LASER_OFF = 20, THROW = 21, SLOW = 22, FAST = 23, STOP = 24;

    public static final Type<ActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GodPowers.MODID, "action"));
    public static final StreamCodec<ByteBuf, ActionPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ActionPayload::action, ActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
