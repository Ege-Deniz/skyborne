package dev.skyborne.block;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What an egg inherited: its coats (see {@link dev.skyborne.entity.Coat}) and the names of its parents. */
public record EggLineage(int genes, String mother, String father) {
    public static final Codec<EggLineage> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("genes").forGetter(EggLineage::genes),
            Codec.STRING.optionalFieldOf("mother", "").forGetter(EggLineage::mother),
            Codec.STRING.optionalFieldOf("father", "").forGetter(EggLineage::father)
    ).apply(i, EggLineage::new));

    public static final StreamCodec<ByteBuf, EggLineage> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, EggLineage::genes,
            ByteBufCodecs.STRING_UTF8, EggLineage::mother,
            ByteBufCodecs.STRING_UTF8, EggLineage::father,
            EggLineage::new);
}
