package dev.skyborne.aerie;

import java.util.Locale;

import dev.skyborne.entity.DragonSpecies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * What one kind of dragon wants from a home and another couldn't care less about. Three things each that it would ask for if it
 * could, and one it can't stand. Having them only ever makes a home better; nobody loses anything by not knowing.
 */
public enum Taste {
    // to be had
    DARK(0), CRYSTAL(2), OLD_STONE(8), FIRE(3), SOOT(8), OVEN(1), WATER(6), SEA_STONE(6), WEED(3), SNOW(8), HIGH(0), COLD(0), COPPER(4), ROD(1),
    GREEN(8), BERRIES(2), CROPS(4), SAND(8), SUN(0), SANDSTONE(6), MUD(4), PUDDLE(4), SHADE(0), FLOWERS(5), WOOL(3), SOFT_LIGHT(2),
    // to be put up with
    GLARE(6), DAMP(3), HEAT(1), FIRE_CLOSE(1), ROOF(0), FROST(6), DRY(12), GLOOM(0);

    /** How many blocks of it make a difference. None: it's about the place, not about what's in it. */
    final int enough;

    Taste(int enough) {
        this.enough = enough;
    }

    public String id() {
        return this.name().toLowerCase(Locale.ROOT);
    }

    /** Three likes, and last of all the one it can't stand. */
    static Taste[] of(DragonSpecies kind) {
        return TABLE[kind.ordinal()];
    }

    private static final Taste[][] TABLE = new Taste[DragonSpecies.values().length][];

    static {
        for (DragonSpecies kind : DragonSpecies.values()) {
            TABLE[kind.ordinal()] = switch (kind) {
                case NIGHTGLIDE -> new Taste[] {DARK, CRYSTAL, OLD_STONE, GLARE};
                case CINDERHORN -> new Taste[] {FIRE, OVEN, SOOT, DAMP};
                case TIDEWYRM -> new Taste[] {WATER, WEED, SEA_STONE, HEAT};
                case RIMEBACK -> new Taste[] {HIGH, SNOW, COLD, FIRE_CLOSE};
                case TWINSTORM -> new Taste[] {ROD, HIGH, COPPER, ROOF};
                case THORNQUILL -> new Taste[] {GREEN, CROPS, BERRIES, FROST};
                case DUNESKATE -> new Taste[] {SAND, SUN, SANDSTONE, DAMP};
                case MIREHOOD -> new Taste[] {MUD, PUDDLE, SHADE, DRY};
                case LUMENMOTH -> new Taste[] {FLOWERS, SOFT_LIGHT, WOOL, GLOOM};
            };
        }
    }

    // ------------------------------------------------------------------ is there any of it here?

    /** Whether this block is some of it. {@code far} is how far from the bed it is, squared, up and down included. */
    boolean in(Level level, BlockPos pos, BlockState s, int far) {
        return switch (this) {
            case CRYSTAL -> named(s, "amethyst");
            case OLD_STONE -> named(s, "deepslate") || named(s, "obsidian") || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.TUFF);
            case FIRE -> fire(s);
            case FIRE_CLOSE -> far <= 16 && fire(s);
            case HEAT -> far <= 25 && (s.is(Blocks.MAGMA_BLOCK) || s.getFluidState().is(FluidTags.LAVA));
            case SOOT -> named(s, "blackstone") || named(s, "basalt") || named(s, "nether_brick") || s.is(Blocks.NETHERRACK) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.COAL_BLOCK);
            case OVEN -> s.getBlock() instanceof AbstractFurnaceBlock;
            case WATER -> far <= 45 && water(s) && water(level.getBlockState(pos.below())); // over its knees, at least
            case PUDDLE -> far <= 45 && water(s);
            case DAMP -> far <= 20 && water(s);
            case SEA_STONE -> named(s, "prismarine") || s.is(Blocks.SEA_LANTERN);
            case WEED -> named(s, "kelp") || named(s, "seagrass") || named(s, "coral") || s.is(Blocks.SEA_PICKLE);
            case SNOW, FROST -> s.is(BlockTags.SNOW) || s.is(BlockTags.ICE);
            case COPPER -> named(s, "copper") && !named(s, "_ore");
            case ROD -> s.is(BlockTags.LIGHTNING_RODS);
            case GREEN -> s.is(BlockTags.LEAVES) || s.is(BlockTags.MOSS_BLOCKS) || s.is(Blocks.MOSS_CARPET) || named(s, "azalea") || named(s, "vine");
            case BERRIES -> s.is(Blocks.SWEET_BERRY_BUSH) || named(s, "cave_vines") || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON);
            case CROPS -> s.is(BlockTags.CROPS);
            case SAND -> s.is(BlockTags.SAND) && !level.getBlockState(pos.below()).isAir();
            case DRY -> s.is(BlockTags.SAND);
            case SANDSTONE -> named(s, "sandstone") || named(s, "terracotta");
            case MUD -> named(s, "mud") || s.is(Blocks.CLAY);
            case FLOWERS -> s.is(BlockTags.FLOWERS);
            case WOOL -> s.is(BlockTags.WOOL) || s.is(BlockTags.WOOL_CARPETS);
            case SOFT_LIGHT -> s.is(BlockTags.LANTERNS) || s.is(BlockTags.CANDLES) || named(s, "froglight") || s.is(Blocks.SHROOMLIGHT) || s.is(Blocks.FIREFLY_BUSH)
                    || s.is(dev.skyborne.registry.ModBlocks.STAR_LANTERN.get());
            case GLARE -> s.getLightEmission(level, pos) >= 14 && !fire(s);
            case DARK, HIGH, COLD, SUN, SHADE, ROOF, GLOOM -> false;
        };
    }

    /** The ones that are about the place itself. */
    boolean at(Level level, BlockPos bed) {
        BlockPos over = bed.above();
        return switch (this) {
            case DARK -> level.getBrightness(LightLayer.BLOCK, over) <= 4 && level.getBrightness(LightLayer.SKY, over) <= 6;
            case GLOOM -> level.getBrightness(LightLayer.BLOCK, over) <= 4 && level.getBrightness(LightLayer.SKY, over) <= 4;
            case SUN -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, bed.getX(), bed.getZ()) <= bed.getY() + 1;
            case SHADE, ROOF -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, bed.getX(), bed.getZ()) > bed.getY() + 1;
            case COLD -> level.getBiome(bed).value().coldEnoughToSnow(bed, level.getSeaLevel());
            case HIGH -> high(level, bed);
            default -> false;
        };
    }

    /** Up a mountain, or up a tower: either will do, as long as most of what's round about is well below. */
    private static boolean high(Level level, BlockPos bed) {
        if (bed.getY() >= level.getSeaLevel() + 50) return true;
        int below = 0;
        for (int[] way : new int[][] {{13, 0}, {-13, 0}, {0, 13}, {0, -13}}) {
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, bed.getX() + way[0], bed.getZ() + way[1]) <= bed.getY() - 8) below++;
        }
        return below >= 3;
    }

    private static boolean water(BlockState s) {
        return s.getFluidState().is(FluidTags.WATER);
    }

    static boolean fire(BlockState s) {
        return s.getBlock() instanceof CampfireBlock ? s.getValue(BlockStateProperties.LIT) : s.is(BlockTags.FIRE) || s.is(Blocks.MAGMA_BLOCK) || s.getFluidState().is(FluidTags.LAVA);
    }

    /** By name, so that the stairs and the slabs count as much as the blocks they were cut from. */
    private static boolean named(BlockState s, String part) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().contains(part);
    }
}
