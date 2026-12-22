package dev.skyborne.world;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.skyborne.block.HollowCrystalBlock;
import dev.skyborne.registry.ModBlocks;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.jspecify.annotations.Nullable;

/** Turns {@link Hollow} into blocks. There is nothing random about it: everybody's Hollow is the same Hollow. */
public class HollowGenerator extends ChunkGenerator {
    public static final MapCodec<HollowGenerator> CODEC = RecordCodecBuilder.mapCodec(
            i -> i.group(Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome)).apply(i, i.stable(HollowGenerator::new)));
    private final Holder<Biome> biome;

    public HollowGenerator(Holder<Biome> biome) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structureManager,
                                                       BiomeManager biomeManager, @Nullable WorldGenRegion carverBiomeRegion, Set<Holder<Biome>> possibleBiomes) {
        Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Hollow.Mat[] column = new Hollow.Mat[Hollow.HEIGHT];
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        RandomSource random = RandomSource.create(x0 * 341873128712L + z0 * 132897987541L);
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                Hollow.column(x0 + dx, z0 + dz, column);
                for (int y = 0; y < Hollow.HEIGHT; y++) {
                    Hollow.Mat m = column[y];
                    if (m == Hollow.Mat.AIR) continue;
                    BlockState state = state(m, y > 0 ? column[y - 1] : m, random);
                    chunk.setBlockState(pos.set(dx, y, dz), state);
                    oceanFloor.update(dx, y, dz, state);
                    surface.update(dx, y, dz, state);
                }
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    static BlockState state(Hollow.Mat m, Hollow.Mat below, RandomSource r) {
        return switch (m) {
            case AIR -> Blocks.AIR.defaultBlockState();
            case BEDROCK -> Blocks.BEDROCK.defaultBlockState();
            case ROCK -> Blocks.DEEPSLATE.defaultBlockState();
            case ROCK_PALE -> Blocks.TUFF.defaultBlockState();
            case SKYSTONE -> ModBlocks.SKYSTONE.get().defaultBlockState();
            case MOSS -> Blocks.MOSS_BLOCK.defaultBlockState();
            case TURF -> ModBlocks.SKY_TURF.get().defaultBlockState();
            case SOIL -> ModBlocks.SKY_SOIL.get().defaultBlockState();
            case SAND -> (r.nextInt(5) == 0 ? Blocks.GRAVEL : Blocks.CLAY).defaultBlockState();
            case WATER -> Blocks.WATER.defaultBlockState();
            case FALL -> Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 8);
            case CRYSTAL -> ModBlocks.HOLLOW_CRYSTAL.get().defaultBlockState().setValue(HollowCrystalBlock.LIT, false);
            case CORE -> Blocks.AMETHYST_BLOCK.defaultBlockState();
            case STAR -> Blocks.SHROOMLIGHT.defaultBlockState();
            case SPIKE -> Blocks.SMOOTH_BASALT.defaultBlockState();
            case VINE, VINE_LIT -> {
                boolean lit = m == Hollow.Mat.VINE_LIT;
                yield below == Hollow.Mat.VINE || below == Hollow.Mat.VINE_LIT ? Blocks.CAVE_VINES_PLANT.defaultBlockState().setValue(BlockStateProperties.BERRIES, lit)
                        : Blocks.CAVE_VINES.defaultBlockState().setValue(CaveVinesBlock.AGE, 25).setValue(BlockStateProperties.BERRIES, lit);
            }
            case ROOT -> Blocks.HANGING_ROOTS.defaultBlockState();
            case SPORE -> Blocks.SPORE_BLOSSOM.defaultBlockState();
            case GRASS -> Blocks.SHORT_GRASS.defaultBlockState();
            case FERN -> Blocks.FERN.defaultBlockState();
            case FLOWER -> (r.nextInt(3) == 0 ? Blocks.BLUE_ORCHID : r.nextBoolean() ? Blocks.ALLIUM : Blocks.AZURE_BLUET).defaultBlockState();
            case FLOWER_LIT -> Blocks.TORCHFLOWER.defaultBlockState();
            case LILY -> Blocks.LILY_PAD.defaultBlockState();
            case REED -> Blocks.SUGAR_CANE.defaultBlockState();
            case STEM -> Blocks.MUSHROOM_STEM.defaultBlockState();
            case CAP -> Blocks.WARPED_WART_BLOCK.defaultBlockState();
            case CAP_LIT -> Blocks.SHROOMLIGHT.defaultBlockState();
            case LOG -> Blocks.CHERRY_WOOD.defaultBlockState();
            case LEAF -> Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            case PETALS -> Blocks.PINK_PETALS.defaultBlockState().setValue(BlockStateProperties.FLOWER_AMOUNT, 1 + r.nextInt(4))
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.Plane.HORIZONTAL.getRandomDirection(r));
            case BRICK -> ModBlocks.SKYSTONE_BRICKS.get().defaultBlockState();
            case BRICK_OLD -> Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
            case SLAB -> Blocks.STONE_BRICK_SLAB.defaultBlockState();
            case LANTERN -> Blocks.SOUL_LANTERN.defaultBlockState();
            case NEST -> Blocks.CHERRY_LOG.defaultBlockState();
            case BED -> Blocks.HAY_BLOCK.defaultBlockState();
            case BONE -> Blocks.BONE_BLOCK.defaultBlockState();
        };
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heightAccessor, RandomState randomState) {
        return Hollow.HEIGHT;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heightAccessor, RandomState randomState) {
        Hollow.Mat[] column = new Hollow.Mat[Hollow.HEIGHT];
        Hollow.column(x, z, column);
        BlockState[] states = new BlockState[Hollow.HEIGHT];
        RandomSource random = RandomSource.create(0);
        for (int y = 0; y < states.length; y++) states[y] = state(column[y], y > 0 ? column[y - 1] : column[y], random);
        return new NoiseColumn(0, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> result, RandomState randomState, BlockPos feetPos, SamplerContext samplerContext) {}

    @Override
    public void spawnOriginalMobs(WorldGenRegion worldGenRegion) {}

    @Override
    public int getMinY() {
        return 0;
    }

    @Override
    public int getGenDepth() {
        return Hollow.HEIGHT;
    }

    @Override
    public int getSeaLevel() {
        return Hollow.LAKE;
    }
}
