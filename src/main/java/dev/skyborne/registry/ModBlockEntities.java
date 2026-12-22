package dev.skyborne.registry;

import java.util.function.Supplier;

import dev.skyborne.Skyborne;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.block.WindBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Skyborne.MODID);

    public static final Supplier<BlockEntityType<RoostBlockEntity>> ROOST = BLOCK_ENTITIES.register("roost",
            () -> new BlockEntityType<>(RoostBlockEntity::new, ModBlocks.ROOST.get()));
    public static final Supplier<BlockEntityType<WindBlockEntity>> UPDRAFT_VENT = BLOCK_ENTITIES.register("updraft_vent",
            () -> new BlockEntityType<>((pos, state) -> new WindBlockEntity(ModBlockEntities.UPDRAFT_VENT.get(), pos, state), ModBlocks.UPDRAFT_VENT.get()));
    public static final Supplier<BlockEntityType<WindBlockEntity>> GALE_RING = BLOCK_ENTITIES.register("gale_ring",
            () -> new BlockEntityType<>((pos, state) -> new WindBlockEntity(ModBlockEntities.GALE_RING.get(), pos, state), ModBlocks.GALE_RING.get()));

    public static final Supplier<BlockEntityType<dev.skyborne.block.DragonEggBlockEntity>> DRAGON_EGG = BLOCK_ENTITIES.register("dragon_egg",
            () -> new BlockEntityType<>(dev.skyborne.block.DragonEggBlockEntity::new, ModBlocks.DRAGON_EGG.get()));

    private ModBlockEntities() {}
}
