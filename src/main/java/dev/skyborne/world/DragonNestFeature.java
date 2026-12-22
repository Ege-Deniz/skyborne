package dev.skyborne.world;

import com.mojang.serialization.MapCodec;
import dev.skyborne.Skyborne;
import dev.skyborne.block.DragonEggBlock;
import dev.skyborne.block.DragonEggBlockEntity;
import dev.skyborne.block.EggLineage;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * A wild dragon's nest: a bowl of whatever its kind builds with, one or two eggs on bedding, a little hoard, and
 * the mother nearby. Take an egg and she will come for you.
 */
public record DragonNestFeature() implements Feature {
    public static final MapCodec<DragonNestFeature> CODEC = MapCodec.unit(DragonNestFeature::new);
    public static final ResourceKey<LootTable> HOARD = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Skyborne.MODID, "chests/dragon_nest"));

    @Override
    public MapCodec<DragonNestFeature> codec() {
        return CODEC;
    }

    /** Floor, wall, bedding and the odd decoration for each kind. */
    private record Style(Block floor, Block wall, Block bedding, Block accent) {}

    private static Style style(DragonSpecies sp) {
        return switch (sp) {
            case NIGHTGLIDE -> new Style(Blocks.COARSE_DIRT, Blocks.DARK_OAK_LOG, Blocks.HAY_BLOCK, Blocks.BONE_BLOCK);
            case CINDERHORN -> new Style(Blocks.BLACKSTONE, Blocks.BASALT, Blocks.MAGMA_BLOCK, Blocks.BONE_BLOCK);
            case TIDEWYRM -> new Style(Blocks.GRAVEL, Blocks.STRIPPED_OAK_LOG, Blocks.DRIED_KELP_BLOCK, Blocks.PRISMARINE);
            case RIMEBACK -> new Style(Blocks.SNOW_BLOCK, Blocks.PACKED_ICE, Blocks.SNOW_BLOCK, Blocks.BLUE_ICE);
            case TWINSTORM -> new Style(Blocks.STONE, Blocks.COBBLESTONE, Blocks.HAY_BLOCK, Blocks.ANDESITE);
            case THORNQUILL -> new Style(Blocks.MOSS_BLOCK, Blocks.HAY_BLOCK, Blocks.MOSS_BLOCK, Blocks.FLOWERING_AZALEA_LEAVES);
            case DUNESKATE -> new Style(Blocks.SMOOTH_SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SAND, Blocks.BONE_BLOCK);
            case MIREHOOD -> new Style(Blocks.PACKED_MUD, Blocks.MANGROVE_LOG, Blocks.MOSS_BLOCK, Blocks.SHROOMLIGHT);
            case LUMENMOTH -> new Style(Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), Blocks.OCHRE_FROGLIGHT);
        };
    }

    /** The first solid, non-leaf block going down, plus one. */
    private static int surfaceY(WorldGenLevel level, int x, int z, int fromY) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, fromY, z);
        for (int i = 0; i < 24; i++, m.move(0, -1, 0)) {
            BlockState s = level.getBlockState(m);
            if (s.isSolid() && !s.is(net.minecraft.tags.BlockTags.LEAVES) && !s.is(net.minecraft.tags.BlockTags.LOGS)) return m.getY() + 1;
        }
        return fromY - 24;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos origin) {
        if (origin.getY() < level.getSeaLevel()) return false;
        BlockState ground = level.getBlockState(origin.below());
        if (!ground.isSolid() || !level.getFluidState(origin).isEmpty() || !level.getFluidState(origin.below()).isEmpty()) return false;
        // only on fairly level ground
        int lo = origin.getY(), hi = origin.getY();
        for (int[] c : new int[][] {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
            int y = surfaceY(level, origin.getX() + c[0], origin.getZ() + c[1], origin.getY() + 6);
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        if (hi - lo > 2) return false;

        DragonSpecies species = DragonSpecies.forBiome(level, origin, random);
        Style st = style(species);
        int y0 = origin.getY();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                double r = Math.sqrt(dx * dx + dz * dz);
                if (r > 3.8) continue;
                BlockPos col = new BlockPos(origin.getX() + dx, y0, origin.getZ() + dz);
                for (int up = 0; up <= 3; up++) level.setBlock(col.above(up), Blocks.AIR.defaultBlockState(), 2);
                for (int down = 1; down <= 3; down++) { // fill under the bowl so it never floats
                    if (!level.getBlockState(col.below(down)).isSolid()) level.setBlock(col.below(down), st.floor().defaultBlockState(), 2);
                }
                level.setBlock(col.below(), (r < 2.0 ? st.bedding() : st.floor()).defaultBlockState(), 2);
                if (r >= 2.6) {
                    level.setBlock(col, st.wall().defaultBlockState(), 2);
                    if (random.nextInt(3) == 0) level.setBlock(col.above(), st.wall().defaultBlockState(), 2);
                } else if (r >= 2.0 && random.nextInt(5) == 0) {
                    level.setBlock(col, st.accent().defaultBlockState(), 2);
                }
            }
        }
        // eggs
        BlockState egg = ModBlocks.DRAGON_EGG.get().defaultBlockState().setValue(DragonEggBlock.SPECIES, species.ordinal());
        level.setBlock(origin, egg, 2);
        if (random.nextInt(3) == 0) level.setBlock(origin.offset(random.nextBoolean() ? 1 : -1, 0, 0), egg, 2);
        // the eggs really are hers: they carry her coats, and whatever their father had
        int motherGenes = Coat.wild(random);
        for (int dx = -1; dx <= 1; dx++) {
            if (level.getBlockEntity(origin.offset(dx, 0, 0)) instanceof DragonEggBlockEntity be) {
                be.setLineage(new EggLineage(Coat.child(motherGenes, Coat.wild(random), random), "", ""));
            }
        }
        // the hoard, tucked against the wall
        BlockPos chest = origin.offset(0, 0, random.nextBoolean() ? 2 : -2);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 2);
        RandomizableContainer.setBlockEntityLootTable(level, random, chest, HOARD);

        // and the mother
        DragonEntity mother = ModEntities.DRAGON.get().create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
        if (mother != null) {
            mother.setSpecies(species);
            mother.setGenes(motherGenes);
            mother.snapTo(origin.getX() + 0.5 + (random.nextBoolean() ? 5.5 : -5.5), y0, origin.getZ() + 0.5, random.nextFloat() * 360F, 0F);
            mother.guardNest(origin);
            level.addFreshEntity(mother);
        }
        return true;
    }
}
