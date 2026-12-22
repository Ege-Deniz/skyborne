package dev.skyborne.entity;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One thing a dragon remembers: what happened, on which day, and the details. Told in words by
 * {@code story.skyborne.<key>}. A detail that starts with "@" is a translation key (a biome, an item, a monster).
 */
public record Memory(String key, int day, List<String> details) {
    public static final Codec<Memory> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("key").forGetter(Memory::key),
            Codec.INT.fieldOf("day").forGetter(Memory::day),
            Codec.STRING.listOf().optionalFieldOf("details", List.of()).forGetter(Memory::details)
    ).apply(i, Memory::new));

    public static final StreamCodec<ByteBuf, Memory> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, Memory::key,
            ByteBufCodecs.VAR_INT, Memory::day,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(8)), Memory::details,
            Memory::new);

    public Component text() {
        Object[] args = this.details.stream()
                .map(d -> d.startsWith("@") ? Component.translatable(d.substring(1)) : Component.literal(d))
                .toArray();
        return Component.translatable("story.skyborne." + this.key, args);
    }
}
