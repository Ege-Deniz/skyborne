package dev.skyborne.network;

import java.util.List;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Memory;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server to client: open this dragon's page. Its looks and temperament are already known to the client; this carries
 * the rest. {@code favorite} is an item's translation key, or empty while you haven't found out.
 */
public record StoryPayload(int dragon, String favorite, String mother, String father, List<Memory> memories) implements CustomPacketPayload {
    public static final Type<StoryPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "story"));
    public static final StreamCodec<ByteBuf, StoryPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, StoryPayload::dragon,
            ByteBufCodecs.STRING_UTF8, StoryPayload::favorite,
            ByteBufCodecs.STRING_UTF8, StoryPayload::mother,
            ByteBufCodecs.STRING_UTF8, StoryPayload::father,
            Memory.STREAM_CODEC.apply(ByteBufCodecs.list(128)), StoryPayload::memories,
            StoryPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
