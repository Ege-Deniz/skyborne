package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: "I just rolled". Everybody else sees it, a net comes looser, and nobody can snatch what you're carrying. */
public record RollPayload(boolean left) implements CustomPacketPayload {
    public static final Type<RollPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "roll"));
    public static final StreamCodec<ByteBuf, RollPayload> CODEC = ByteBufCodecs.BOOL.map(RollPayload::new, RollPayload::left);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RollPayload msg, IPayloadContext context) {
        var player = context.player();
        if (player.level() instanceof ServerLevel level && player.getVehicle() instanceof DragonEntity dragon && dragon.getControllingPassenger() == player) {
            dragon.roll(level, msg.left ? 1 : -1);
        }
    }
}
