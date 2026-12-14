package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Rider's client to server: "breathe fire where I'm looking". The server checks the shot count and aims. */
public record BreathPayload() implements CustomPacketPayload {
    public static final BreathPayload INSTANCE = new BreathPayload();
    public static final Type<BreathPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "breath"));
    public static final StreamCodec<ByteBuf, BreathPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(BreathPayload msg, IPayloadContext context) {
        var player = context.player();
        if (player.getVehicle() instanceof DragonEntity dragon && dragon.getControllingPassenger() == player
                && dragon.isOwnedBy(player) && player.level() instanceof ServerLevel level) {
            dragon.riderBreath(level, player);
        }
    }
}
