package dev.skyborne.registry;

import com.mojang.serialization.Codec;
import dev.skyborne.Skyborne;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, Skyborne.MODID);

    /** The species a Dragon Codex has recorded, one bit per species. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> CODEX_SEEN = COMPONENTS.registerComponentType("codex_seen",
            b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    private ModDataComponents() {}
}
