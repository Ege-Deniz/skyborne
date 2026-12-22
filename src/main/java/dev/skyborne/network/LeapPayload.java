package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: the leap key. In the saddle it means "I'm jumping"; in free fall it means "catch me now". */
public record LeapPayload() implements CustomPacketPayload {
    public static final LeapPayload INSTANCE = new LeapPayload();
    public static final Type<LeapPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "leap"));
    public static final StreamCodec<ByteBuf, LeapPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(LeapPayload msg, IPayloadContext context) {
        var player = context.player();
        if (!(player.level() instanceof ServerLevel level)) return;
        if (player.getVehicle() instanceof DragonEntity dragon && dragon.getControllingPassenger() == player && dragon.isOwnedBy(player)) {
            dragon.riderLeap(level, player);
        } else if (!player.isPassenger() && !player.onGround()) {
            DragonEntity.catchNow(level, player);
        }
    }
}
