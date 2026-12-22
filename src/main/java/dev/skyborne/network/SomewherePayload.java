package dev.skyborne.network;

import dev.skyborne.Skyborne;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server to client: the dragon you're on knows somewhere, and this is where.
 *
 * @param round how wide to go round it once you're there
 * @param land  and then come down there
 */
public record SomewherePayload(double x, double y, double z, float round, boolean land) implements CustomPacketPayload {
    public static final Type<SomewherePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "somewhere"));
    public static final StreamCodec<ByteBuf, SomewherePayload> CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, SomewherePayload::x, ByteBufCodecs.DOUBLE,
            SomewherePayload::y, ByteBufCodecs.DOUBLE, SomewherePayload::z, ByteBufCodecs.FLOAT, SomewherePayload::round, ByteBufCodecs.BOOL, SomewherePayload::land, SomewherePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
