package dev.skyborne.network;

import dev.skyborne.Skyborne;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server to client: you have fallen asleep under a wing, or woken up again. {@code dream} is the translation key of what you
 * dream about; on waking it is "morning" if you slept through.
 */
public record NightPayload(boolean asleep, String dream, String dragon) implements CustomPacketPayload {
    public static final Type<NightPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "night"));
    public static final StreamCodec<ByteBuf, NightPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, NightPayload::asleep,
            ByteBufCodecs.STRING_UTF8, NightPayload::dream,
            ByteBufCodecs.STRING_UTF8, NightPayload::dragon,
            NightPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
