package dev.skyborne.network;

import dev.skyborne.Skyborne;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Server to client: a goat run is on near you, for at least this many more ticks. The fiddles start. */
public record RunPayload(int ticks) implements CustomPacketPayload {
    public static final Type<RunPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "goat_run"));
    public static final StreamCodec<ByteBuf, RunPayload> CODEC = ByteBufCodecs.VAR_INT.map(RunPayload::new, RunPayload::ticks);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
