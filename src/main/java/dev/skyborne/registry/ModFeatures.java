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

    private ModFeatures() {}
}
