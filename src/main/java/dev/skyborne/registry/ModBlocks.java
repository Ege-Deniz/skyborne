package dev.skyborne.registry;

import dev.skyborne.Skyborne;
import dev.skyborne.block.DragonEggBlock;
import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.block.FishTrapBlock;
import dev.skyborne.block.GaleRingBlock;
import dev.skyborne.block.RoostBlock;
import dev.skyborne.block.UpdraftVentBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The aerie: blocks you build your dragons' home out of. */
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Skyborne.MODID);

    public static final DeferredBlock<RoostBlock> ROOST = BLOCKS.registerBlock("roost", RoostBlock::new,
            p -> p.mapColor(MapColor.COLOR_BROWN).strength(0.8F).sound(SoundType.GRASS));
    public static final DeferredBlock<FeedingTroughBlock> FEEDING_TROUGH = BLOCKS.registerBlock("feeding_trough", FeedingTroughBlock::new,
            p -> p.mapColor(MapColor.WOOD).strength(1.5F).sound(SoundType.WOOD));
    public static final DeferredBlock<FishTrapBlock> FISH_TRAP = BLOCKS.registerBlock("fish_trap", FishTrapBlock::new,
            p -> p.mapColor(MapColor.WOOD).strength(1.0F).sound(SoundType.WOOD).noOcclusion());
    public static final DeferredBlock<UpdraftVentBlock> UPDRAFT_VENT = BLOCKS.registerBlock("updraft_vent", UpdraftVentBlock::new,
            p -> p.mapColor(MapColor.COLOR_ORANGE).strength(3.0F).sound(SoundType.COPPER).requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(UpdraftVentBlock.LIT) ? 9 : 0));
    public static final DeferredBlock<GaleRingBlock> GALE_RING = BLOCKS.registerBlock("gale_ring", GaleRingBlock::new,
            p -> p.mapColor(MapColor.QUARTZ).strength(1.5F).sound(SoundType.AMETHYST).noCollision().noOcclusion().lightLevel(s -> 12));

    public static final DeferredBlock<DragonEggBlock> DRAGON_EGG = BLOCKS.registerBlock("dragon_egg", DragonEggBlock::new,
            p -> p.mapColor(MapColor.COLOR_BLACK).strength(1.0F).sound(SoundType.METAL).noOcclusion());

    private ModBlocks() {}
}
