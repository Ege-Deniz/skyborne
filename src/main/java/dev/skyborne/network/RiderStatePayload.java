package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightPose;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Rider's client to server: "my dragon is flying / landed, and its wings are doing this". */
public record RiderStatePayload(int entityId, boolean flying, byte pose) implements CustomPacketPayload {
    public static final Type<RiderStatePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "rider_state"));
    public static final StreamCodec<ByteBuf, RiderStatePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RiderStatePayload::entityId,
            ByteBufCodecs.BOOL, RiderStatePayload::flying,
            ByteBufCodecs.BYTE, RiderStatePayload::pose,
            RiderStatePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RiderStatePayload msg, IPayloadContext context) {
        var player = context.player();
        if (player.getVehicle() instanceof DragonEntity dragon && dragon.getId() == msg.entityId() && dragon.getControllingPassenger() == player) {
            dragon.setServerFlight(msg.flying(), FlightPose.byId(msg.pose()));
        }
    }
}
