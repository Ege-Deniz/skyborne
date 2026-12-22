package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Carry;
import dev.skyborne.entity.Claws;
import dev.skyborne.entity.DragonEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: the claw key. Grab it, let go of it, or on the ground, "climb on". On your own two feet it picks up a hatchling. */
public record ClawPayload() implements CustomPacketPayload {
    public static final ClawPayload INSTANCE = new ClawPayload();
    public static final Type<ClawPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "claws"));
    public static final StreamCodec<ByteBuf, ClawPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ClawPayload msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) return;
        if (player.getVehicle() instanceof DragonEntity dragon) {
            if (dragon.getControllingPassenger() == player) Claws.press(dragon, level, player);
        } else {
            Carry.press(player, level);
        }
    }
}
