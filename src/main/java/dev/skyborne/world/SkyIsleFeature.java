package dev.skyborne.world;

import com.mojang.serialization.MapCodec;
import dev.skyborne.Skyborne;
import dev.skyborne.block.DragonEggBlock;
import dev.skyborne.block.DragonEggBlockEntity;
import dev.skyborne.block.EggLineage;
import dev.skyborne.block.GaleRingBlock;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * Builds the sky isles. {@link Isles} decides the shape; this turns it into blocks, chunk by chunk. It runs in the very
 * last generation step so that trees and villages below still find the real ground.
 */
public record SkyIsleFeature() implements Feature {
    public static final MapCodec<SkyIsleFeature> CODEC = MapCodec.unit(SkyIsleFeature::new);
    private static final ResourceKey<LootTable> RUIN = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Skyborne.MODID, "chests/sky_ruin"));

    @Override
    public MapCodec<SkyIsleFeature> codec() {
        return CODEC;
    }

    /** True for a block that stands on (or in) a sky isle. */
    public static boolean isIsle(ServerLevel level, BlockPos pos) {
        return level.dimension() == Level.OVERWORLD && pos.getY() > 195 && Isles.covers(level.getSeed(), pos.getX(), pos.getZ());
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator, RandomSource random, BlockPos origin) {
        if (level.getMaxY() < 300) return false;
        int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4;
        boolean[] any = {false};
        Isles.fill(level.getSeed(), chunkX, chunkZ, (x, y, z, mat) -> {
            any[0] = true;
            this.put(level, random, new BlockPos(x, y, z), mat);
        });
        return any[0];
    }

    private void put(WorldGenLevel level, RandomSource random, BlockPos pos, Isles.@Nullable Mat mat) {
        if (mat == null) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            return;
        }
        switch (mat) {
            case FALL -> {
                level.setBlock(pos, Blocks.WATER.defaultBlockState(), 2);
                level.scheduleTick(pos, Fluids.WATER, 0); // and gravity does the rest
            }
            case CHEST_RUIN, CHEST_NEST -> {
                level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
                RandomizableContainer.setBlockEntityLootTable(level, random, pos, mat == Isles.Mat.CHEST_NEST ? DragonNestFeature.HOARD : RUIN);
            }
            case EGG -> this.egg(level, random, pos);
            case MOTHER -> this.mother(level, random, pos);
            default -> level.setBlock(pos, state(mat, random), 2);
        }
    }

    /** All the eggs of one high nest are the same kind, and good coats are common up here. */
    private static DragonSpecies nestSpecies(WorldGenLevel level, BlockPos pos) {
        long h = Isles.mix(level.getSeed(), Math.floorDiv(pos.getX(), Isles.CELL), Math.floorDiv(pos.getZ(), Isles.CELL));
        DragonSpecies[] all = DragonSpecies.values();
        return all[(int) Math.floorMod(h, (long) all.length)];
    }

    private void egg(WorldGenLevel level, RandomSource random, BlockPos pos) {
        level.setBlock(pos, ModBlocks.DRAGON_EGG.get().defaultBlockState().setValue(DragonEggBlock.SPECIES, nestSpecies(level, pos).ordinal()), 2);
        if (level.getBlockEntity(pos) instanceof DragonEggBlockEntity be) {
            be.setLineage(new EggLineage(Coat.pack(random.nextInt(3) == 0 ? Coat.RARE : random.nextInt(Coat.COUNT), Coat.RARE), "", ""));
        }
    }

    private void mother(WorldGenLevel level, RandomSource random, BlockPos pos) {
        DragonEntity mother = ModEntities.DRAGON.get().create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
        if (mother == null) return;
        mother.setSpecies(nestSpecies(level, pos));
        mother.setGenes(Coat.pack(Coat.RARE, random.nextInt(Coat.COUNT)));
        mother.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        mother.guardNest(pos);
        level.addFreshEntity(mother);
    }

    private static BlockState state(Isles.Mat mat, RandomSource r) {
        return switch (mat) {
            case GRASS, MOSS -> ModBlocks.SKY_TURF.get().defaultBlockState();
            case DIRT -> ModBlocks.SKY_SOIL.get().defaultBlockState();
            case STONE, TUFF, CALCITE, GRAVEL -> ModBlocks.SKYSTONE.get().defaultBlockState();
            case CLAY -> Blocks.CLAY.defaultBlockState();
            case WATER -> Blocks.WATER.defaultBlockState();
            case SHORT_GRASS -> r.nextInt(9) == 0 ? Blocks.FERN.defaultBlockState() : Blocks.SHORT_GRASS.defaultBlockState();
            case FLOWER_A -> (r.nextInt(3) == 0 ? Blocks.ALLIUM : Blocks.PINK_TULIP).defaultBlockState();
            case FLOWER_B -> (r.nextInt(3) == 0 ? Blocks.OXEYE_DAISY : Blocks.DANDELION).defaultBlockState();
            case PETALS -> Blocks.PINK_PETALS.defaultBlockState().setValue(BlockStateProperties.FLOWER_AMOUNT, 1 + r.nextInt(4))
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.Plane.HORIZONTAL.getRandomDirection(r));
            case LOG -> Blocks.CHERRY_LOG.defaultBlockState();
            case LEAVES -> Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            case GLOW -> Blocks.SHROOMLIGHT.defaultBlockState();
            case CHAIN -> Blocks.IRON_CHAIN.defaultBlockState();
            case VINE -> Blocks.CAVE_VINES_PLANT.defaultBlockState().setValue(BlockStateProperties.BERRIES, r.nextInt(6) == 0);
            case VINE_TIP -> Blocks.CAVE_VINES.defaultBlockState().setValue(CaveVinesBlock.AGE, 25).setValue(BlockStateProperties.BERRIES, r.nextInt(3) != 0);
            case BRICK, FLOOR -> ModBlocks.SKYSTONE_BRICKS.get().defaultBlockState();
            case BRICK_MOSSY -> Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
            case BRICK_CRACKED -> Blocks.CRACKED_STONE_BRICKS.defaultBlockState();
            case BRICK_SLAB -> Blocks.STONE_BRICK_SLAB.defaultBlockState();
            case PLANK -> Blocks.SPRUCE_PLANKS.defaultBlockState();
            case FENCE -> Blocks.SPRUCE_FENCE.defaultBlockState();
            case LANTERN -> Blocks.LANTERN.defaultBlockState();
            case ROOST -> ModBlocks.ROOST.get().defaultBlockState();
            case AMETHYST -> Blocks.AMETHYST_BLOCK.defaultBlockState();
            case BUDDING -> Blocks.BUDDING_AMETHYST.defaultBlockState();
            case CRYSTAL_GLOW -> Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState();
            case CLUSTER -> (r.nextInt(3) == 0 ? Blocks.MEDIUM_AMETHYST_BUD : Blocks.AMETHYST_CLUSTER).defaultBlockState();
            case BONE_X -> bone(Direction.Axis.X);
            case BONE_Y -> bone(Direction.Axis.Y);
            case BONE_Z -> bone(Direction.Axis.Z);
            case SKULL_EYE -> Blocks.SEA_LANTERN.defaultBlockState();
            case NEST_WALL -> Blocks.CHERRY_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, r.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z);
            case NEST_BED -> Blocks.HAY_BLOCK.defaultBlockState();
            case GALE_X -> ModBlocks.GALE_RING.get().defaultBlockState().setValue(GaleRingBlock.FACING, Direction.EAST);
            case GALE_Z -> ModBlocks.GALE_RING.get().defaultBlockState().setValue(GaleRingBlock.FACING, Direction.SOUTH);
            case FALL, CHEST_RUIN, CHEST_NEST, EGG, MOTHER -> Blocks.AIR.defaultBlockState(); // handled in put()
        };
    }

    private static BlockState bone(Direction.Axis axis) {
        return Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
    }
}
