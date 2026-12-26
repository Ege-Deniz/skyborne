package dev.skyborne.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.TrapperEntity;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/** Puts the trappers' work into the world: {@code what} is "snare", "camp" or "ship". {@link Trappings} has the shapes. */
public record TrappingsFeature(String what) implements Feature {
    public static final MapCodec<TrappingsFeature> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(Codec.STRING.fieldOf("what").forGetter(TrappingsFeature::what)).apply(i, TrappingsFeature::new));
    private static final ResourceKey<LootTable> CAMP = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Skyborne.MODID, "chests/trapper_camp"));

    @Override
    public MapCodec<TrappingsFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        if (this.what.equals("ship")) {
            // it rides at anchor well above whatever is underneath, in the middle of its chunk so all of it fits
            BlockPos mid = new BlockPos((origin.getX() >> 4 << 4) + 7, 0, (origin.getZ() >> 4 << 4) + 8);
            int ground = Math.max(level.getSeaLevel(), level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, mid.getX(), mid.getZ()));
            if (ground > 150) return false;
            build(level, random, new BlockPos(mid.getX(), ground + 46, mid.getZ()), "ship", null);
            return true;
        }
        if (origin.getY() < level.getSeaLevel() || !level.getBlockState(origin.below()).isSolid() || !level.getFluidState(origin).isEmpty()) return false;
        int r = this.what.equals("camp") ? 11 : 4, lo = origin.getY(), hi = lo;
        BlockPos at = this.what.equals("camp") ? new BlockPos((origin.getX() >> 4 << 4) + 8, 0, (origin.getZ() >> 4 << 4) + 8) : origin;
        for (int[] c : new int[][] {{0, 0}, {-r, -r}, {r, -r}, {-r, r}, {r, r}}) {
            int y = ground(level, at.getX() + c[0], at.getZ() + c[1]);
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
        }
        if (hi - lo > (r > 4 ? 5 : 3)) return false;
        build(level, random, new BlockPos(at.getX(), ground(level, at.getX(), at.getZ()), at.getZ()), this.what, null);
        return true;
    }

    /** The first real ground going down: not leaves, not trunks. */
    public static int ground(WorldGenLevel level, int x, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, level instanceof net.minecraft.server.level.ServerLevel
                ? landUnder(level, x, z, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z)) : level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z), z);
        for (int i = 0; i < 40; i++, m.move(0, -1, 0)) {
            BlockState s = level.getBlockState(m);
            if (s.isSolid() && !s.is(net.minecraft.tags.BlockTags.LEAVES) && !s.is(net.minecraft.tags.BlockTags.LOGS) || !s.getFluidState().isEmpty()) return m.getY() + 1;
        }
        return m.getY();
    }

    /** The top of the land, given the top of everything: not of an island that happens to hang over it, or the water coming off one. */
    public static int landUnder(BlockGetter level, int x, int z, int surface) {
        if (surface < 184) return surface;
        var m = new BlockPos.MutableBlockPos(x, surface, z);
        int land = surface, open = 0;
        for (int y = surface - 1; y > 40; y--) {
            var s = level.getBlockState(m.setY(y));
            if (s.isAir() || !s.getFluidState().isEmpty() && !s.getFluidState().isSource()) {
                if (open++ == 0 && y < 130) break; // only a cave
                continue;
            }
            if (open >= 24) land = y + 1;
            if (y < 130) break;
            open = 0;
        }
        return land;
    }

    /** Build one here. {@code kind} decides who is caught in it, or null to let the land decide. */
    public static void build(WorldGenLevel level, RandomSource random, BlockPos at, String what, @Nullable DragonSpecies kind) {
        long seed = Isles.mix(level.getSeed(), at.getX(), at.getZ());
        boolean onGround = !what.equals("ship");
        java.util.List<BlockPos> joins = new java.util.ArrayList<>(); // fences and bars, to be joined up once everything is standing
        Trappings.Sink sink = (dx, dy, dz, m) -> {
            BlockPos pos = at.offset(dx, dy, dz);
            switch (m) {
                case DRAGON -> captive(level, random, pos, kind);
                case TRAPPER, CAPTAIN -> trapper(level, random, pos, m == Trappings.Mat.CAPTAIN);
                case CHEST -> {
                    level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
                    RandomizableContainer.setBlockEntityLootTable(level, random, pos, CAMP);
                }
                case AIR -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                case ROPE -> { // the mooring lines stop where they meet the ground
                    if (onGround || dy > -8 || level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.IRON_CHAIN.defaultBlockState(), 2);
                }
                case PATH -> { // trodden earth, where there's earth. Sand, snow and rock don't keep a path
                    if (level.getBlockState(pos).is(net.minecraft.tags.BlockTags.SUBSTRATE_OVERWORLD)) level.setBlock(pos, (random.nextInt(3) == 0 ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH).defaultBlockState(), 2);
                }
                default -> {
                    BlockState s = state(m);
                    level.setBlock(pos, s, 2);
                    // stakes, tents and cages stand on something, even where the ground dips
                    if (onGround && dy == 0 && s.isSolid()) for (int k = 1; k <= 4 && !level.getBlockState(pos.below(k)).isSolid(); k++) level.setBlock(pos.below(k), Blocks.COARSE_DIRT.defaultBlockState(), 2);
                    if (s.getBlock() instanceof net.minecraft.world.level.block.CrossCollisionBlock) joins.add(pos);
                }
            }
        };
        switch (what) {
            case "snare" -> Trappings.snare(seed, sink);
            case "camp" -> Trappings.camp(seed, sink);
            default -> Trappings.ship(seed, sink);
        }
        for (BlockPos pos : joins) {
            BlockState s = level.getBlockState(pos), joined = net.minecraft.world.level.block.Block.updateFromNeighbourShapes(s, level, pos);
            if (joined != s && !joined.isAir()) level.setBlock(pos, joined, 2 | 16);
        }
    }

    private static void captive(WorldGenLevel level, RandomSource random, BlockPos pos, @Nullable DragonSpecies kind) {
        DragonEntity d = ModEntities.DRAGON.get().create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
        if (d == null) return;
        d.setSpecies(kind != null ? kind : random.nextInt(3) == 0 ? DragonSpecies.values()[random.nextInt(DragonSpecies.values().length)] : DragonSpecies.forBiome(level, pos, random));
        d.setGenes(Coat.wild(random));
        d.setPersonality(dev.skyborne.entity.Personality.byId(random.nextInt(dev.skyborne.entity.Personality.values().length)));
        d.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        d.rope(3);
        level.addFreshEntity(d);
    }

    private static void trapper(WorldGenLevel level, RandomSource random, BlockPos pos, boolean captain) {
        TrapperEntity t = ModEntities.TRAPPER.get().create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
        if (t == null) return;
        t.setLook(captain ? TrapperEntity.CAPTAIN : random.nextInt(TrapperEntity.CAPTAIN));
        t.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        t.setHomeTo(pos, 14);
        t.setPersistenceRequired();
        level.addFreshEntity(t);
    }

    private static BlockState state(Trappings.Mat m) {
        return switch (m) {
            case PLANK, CRATE -> Blocks.SPRUCE_PLANKS.defaultBlockState();
            case PLANK_DARK -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
            case LOG_X -> Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            case LOG_Y, SPIKE -> Blocks.SPRUCE_LOG.defaultBlockState();
            case LOG_Z -> Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z);
            case FENCE -> Blocks.SPRUCE_FENCE.defaultBlockState();
            case SLAB -> Blocks.SPRUCE_SLAB.defaultBlockState();
            case TRAPDOOR -> Blocks.SPRUCE_TRAPDOOR.defaultBlockState();
            case WOOL -> Blocks.WOOL.pick(DyeColor.RED).defaultBlockState();
            case WOOL_DARK -> Blocks.WOOL.pick(DyeColor.BROWN).defaultBlockState();
            case WOOL_LIGHT -> Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState();
            case CARPET -> Blocks.CARPET.pick(DyeColor.RED).defaultBlockState();
            case BARS -> Blocks.IRON_BARS.defaultBlockState();
            case LANTERN -> Blocks.LANTERN.defaultBlockState();
            case LANTERN_HUNG -> Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true);
            case FIRE, BURNER -> Blocks.CAMPFIRE.defaultBlockState();
            case STONE -> Blocks.COBBLESTONE.defaultBlockState();
            case BARREL -> Blocks.BARREL.defaultBlockState();
            case HAY -> Blocks.HAY_BLOCK.defaultBlockState();
            case ANVIL -> Blocks.ANVIL.defaultBlockState();
            case LADDER -> Blocks.LADDER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            default -> Blocks.AIR.defaultBlockState();
        };
    }
}
