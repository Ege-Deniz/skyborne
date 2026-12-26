package dev.skyborne.registry;

import com.mojang.serialization.MapCodec;
import dev.skyborne.Skyborne;
import dev.skyborne.world.DragonNestFeature;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModFeatures {
    public static final DeferredRegister<MapCodec<? extends Feature>> FEATURE_TYPES = DeferredRegister.create(Registries.FEATURE_TYPE, Skyborne.MODID);

    /** A wild dragon's nest with eggs, a hoard and the mother. */
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<DragonNestFeature>> DRAGON_NEST = FEATURE_TYPES.register("dragon_nest", () -> DragonNestFeature.CODEC);

    /** Islands above the clouds. Runs once for every chunk and draws whatever part of an isle belongs in it. */
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<dev.skyborne.world.SkyIsleFeature>> SKY_ISLE = FEATURE_TYPES.register("sky_isle", () -> dev.skyborne.world.SkyIsleFeature.CODEC);

    /** What stands out in the open sea, a chunk at a time. */
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<dev.skyborne.world.SkerryFeature>> SKERRY = FEATURE_TYPES.register("skerry", () -> dev.skyborne.world.SkerryFeature.CODEC);

    /** What the trappers leave in the world: snares, camps and ships. */
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<dev.skyborne.world.TrappingsFeature>> TRAPPINGS = FEATURE_TYPES.register("trappings", () -> dev.skyborne.world.TrappingsFeature.CODEC);

    public static final DeferredRegister<MapCodec<? extends net.minecraft.world.level.chunk.ChunkGenerator>> GENERATORS = DeferredRegister.create(Registries.CHUNK_GENERATOR, Skyborne.MODID);

    /** The Hollow, all of it. */
    public static final DeferredHolder<MapCodec<? extends net.minecraft.world.level.chunk.ChunkGenerator>, MapCodec<dev.skyborne.world.HollowGenerator>> HOLLOW = GENERATORS.register("hollow", () -> dev.skyborne.world.HollowGenerator.CODEC);

    private ModFeatures() {}
}
