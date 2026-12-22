package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: "I just rolled". A net that was hanging on comes a good deal looser. */
public record ShakeOffPayload() implements CustomPacketPayload {
    public static final ShakeOffPayload INSTANCE = new ShakeOffPayload();
    public static final Type<ShakeOffPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "shake_off"));
    public static final StreamCodec<ByteBuf, ShakeOffPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ShakeOffPayload msg, IPayloadContext context) {
        var player = context.player();
        if (player.level() instanceof ServerLevel level && player.getVehicle() instanceof DragonEntity dragon && dragon.getControllingPassenger() == player) {
            dragon.shakeOffNet(level);
        }
    }
}
