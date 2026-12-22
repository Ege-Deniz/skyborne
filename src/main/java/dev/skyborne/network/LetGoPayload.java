package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.world.Somewhere;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client to server: nobody's hands are on anything ({@code true}), or they are again. */
public record LetGoPayload(boolean loose) implements CustomPacketPayload {
    public static final Type<LetGoPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "let_go"));
    public static final StreamCodec<ByteBuf, LetGoPayload> CODEC = ByteBufCodecs.BOOL.map(LetGoPayload::new, LetGoPayload::loose);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(LetGoPayload msg, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer p)) return;
        if (!msg.loose()) Somewhere.taken(p);
        else if (p.getVehicle() instanceof DragonEntity d && d.getControllingPassenger() == p && d.isFlyingNow()) Somewhere.lead(p, d);
    }
}
