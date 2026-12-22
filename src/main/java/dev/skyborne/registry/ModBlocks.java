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

    /** The stuff of the sky isles. Solid underfoot, but daylight goes through it. */
    public static final DeferredBlock<dev.skyborne.block.SkystoneBlock> SKYSTONE = BLOCKS.registerBlock("skystone", dev.skyborne.block.SkystoneBlock::new,
            p -> p.mapColor(MapColor.COLOR_LIGHT_BLUE).strength(1.2F, 5.0F).sound(SoundType.CALCITE));
    public static final DeferredBlock<dev.skyborne.block.SkystoneBlock> SKYSTONE_BRICKS = BLOCKS.registerBlock("skystone_bricks", dev.skyborne.block.SkystoneBlock::new,
            p -> p.mapColor(MapColor.COLOR_LIGHT_BLUE).strength(1.4F, 6.0F).sound(SoundType.CALCITE));
    public static final DeferredBlock<dev.skyborne.block.SkystoneBlock> SKY_SOIL = BLOCKS.registerBlock("sky_soil", dev.skyborne.block.SkystoneBlock::new,
            p -> p.mapColor(MapColor.DIRT).strength(0.5F).sound(SoundType.GRAVEL));
    public static final DeferredBlock<dev.skyborne.block.SkystoneBlock> SKY_TURF = BLOCKS.registerBlock("sky_turf", dev.skyborne.block.SkystoneBlock::new,
            p -> p.mapColor(MapColor.GRASS).strength(0.6F).sound(SoundType.GRASS));
    public static final DeferredBlock<dev.skyborne.block.StarLanternBlock> STAR_LANTERN = BLOCKS.registerBlock("star_lantern", dev.skyborne.block.StarLanternBlock::new,
            p -> p.mapColor(MapColor.GOLD).strength(1.0F).sound(SoundType.LANTERN).noOcclusion().lightLevel(s -> 15));

    /** The great crystal of the Hollow. Dim until somebody does something about it. */
    public static final DeferredBlock<dev.skyborne.block.HollowCrystalBlock> HOLLOW_CRYSTAL = BLOCKS.registerBlock("hollow_crystal", dev.skyborne.block.HollowCrystalBlock::new,
            p -> p.mapColor(MapColor.DIAMOND).strength(2.0F, 12.0F).sound(SoundType.AMETHYST).lightLevel(s -> s.getValue(dev.skyborne.block.HollowCrystalBlock.LIT) ? 15 : 6));

    /** Nearly three blocks across. For goats. */
    public static final DeferredBlock<dev.skyborne.block.GoatBasketBlock> GOAT_BASKET = BLOCKS.registerBlock("goat_basket", dev.skyborne.block.GoatBasketBlock::new,
            p -> p.mapColor(MapColor.WOOD).strength(1.0F).sound(SoundType.BAMBOO_WOOD).noOcclusion());

    private ModBlocks() {}
}
