package dev.skyborne.world;

import com.mojang.serialization.MapCodec;

import dev.skyborne.Skyborne;
import dev.skyborne.block.UpdraftVentBlock;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.Personality;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootTable;

/** Builds the {@link Skerries}, chunk by chunk, last of all, on whatever sea bed there is. */
public record SkerryFeature() implements Feature {
    public static final MapCodec<SkerryFeature> CODEC = MapCodec.unit(SkerryFeature::new);
    /** Inside the ring: warm, green, and nothing in it that wants to eat you. */
    public static final ResourceKey<Biome> WARM_VALLEY = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(Skyborne.MODID, "warm_valley"));
    private static final ResourceKey<LootTable> WRECK = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Skyborne.MODID, "chests/trapper_camp"));
    private static final ResourceKey<LootTable> LANDING = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Skyborne.MODID, "chests/sky_ruin"));

    @Override
    public MapCodec<SkerryFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        if (level.getLevel().dimension() != Level.OVERWORLD) return false;
        int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4, x = (chunkX << 4) + 8, z = (chunkZ << 4) + 8;
        // most of the world is nowhere near one: don't ask any more than that of it
        Skerries.Spot spot = Skerries.spot(level.getSeed(), Math.floorDiv(x, Skerries.CELL), Math.floorDiv(z, Skerries.CELL));
        if (spot == null || Math.abs(spot.x() - x) > Skerries.REACH + 24 || Math.abs(spot.z() - z) > Skerries.REACH + 24) return false;
        Skerries.Place p = Seaward.in(level.getLevel(), x, z);
        if (p == null) return false;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean[] any = {false};
        Skerries.fill(p, chunkX, chunkZ, (bx, bz) -> level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, bx, bz) - 1, (bx, by, bz, mat) -> {
            any[0] = true;
            put(level, random, at.set(bx, by, bz), mat, p);
        });
        if (p.kind() == Skerries.Kind.KETTLE && Math.hypot(p.x() - x, p.z() - z) < Skerries.REACH) warm(level, level.getChunk(chunkX, chunkZ), p);
        return any[0];
    }

    private static void warm(WorldGenLevel level, ChunkAccess chunk, Skerries.Place p) {
        Holder<Biome> valley = level.registryAccess().lookupOrThrow(Registries.BIOME).get(WARM_VALLEY).orElse(null);
        if (valley == null) return;
        chunk.fillBiomesFromNoise((x, y, z) -> (y << 2) > p.sea() - 40 && Skerries.within(p, (x << 2) + 2, (z << 2) + 2) ? valley : chunk.getNoiseBiome(x, y, z));
    }

    private static void put(WorldGenLevel level, RandomSource random, BlockPos pos, Skerries.Mat mat, Skerries.Place p) {
        switch (mat) {
            case AIR, CLEAR -> {
                if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
            case WATER -> {
                if (!level.getBlockState(pos).is(Blocks.WATER)) level.setBlock(pos, Blocks.WATER.defaultBlockState(), 2);
            }
            case FALL -> {
                level.setBlock(pos, Blocks.WATER.defaultBlockState(), 2);
                level.scheduleTick(pos, Fluids.WATER, 0);
            }
            case CHEST -> {
                level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
                RandomizableContainer.setBlockEntityLootTable(level, random, pos, p.kind() == Skerries.Kind.KETTLE ? LANDING : WRECK);
            }
            case DRAGON -> dragon(level, random, pos, p);
            case GRASS, FLOWER, FERN, BUSH, REED, VINE, VINE_TIP, LEAVES, LEAVES_BLOOM -> {
                if (level.getBlockState(pos).isAir()) level.setBlock(pos, state(mat, p.look(), random), 2);
            }
            default -> level.setBlock(pos, state(mat, p.look(), random), 2);
        }
    }

    /** Two of a kind, and two of another. They were here first. */
    private static void dragon(WorldGenLevel level, RandomSource random, BlockPos pos, Skerries.Place p) {
        DragonEntity d = ModEntities.DRAGON.get().create(level.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
        if (d == null) return;
        DragonSpecies[] all = DragonSpecies.values();
        d.setSpecies(all[(int) Math.floorMod(Isles.mix(p.seed(), random.nextInt(2), 7), (long) all.length)]);
        d.setGenes(Coat.wild(random));
        d.setPersonality(Personality.byId(random.nextInt(Personality.values().length)));
        d.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        d.setPersistenceRequired();
        level.addFreshEntity(d);
    }

    private static BlockState state(Skerries.Mat mat, Skerries.Look look, RandomSource r) {
        return switch (mat) {
            case ROCK -> (switch (look) {
                case GREY -> Blocks.STONE;
                case PALE -> Blocks.CALCITE;
                case DARK -> Blocks.SMOOTH_BASALT;
            }).defaultBlockState();
            case ROCK_B -> (switch (look) {
                case GREY -> Blocks.ANDESITE;
                case PALE -> Blocks.DIORITE;
                case DARK -> Blocks.DEEPSLATE;
            }).defaultBlockState();
            case ROCK_C -> (switch (look) {
                case GREY -> Blocks.TUFF;
                case PALE -> Blocks.SMOOTH_SANDSTONE;
                case DARK -> Blocks.BLACKSTONE;
            }).defaultBlockState();
            case MOSSY -> (look == Skerries.Look.DARK ? Blocks.COBBLED_DEEPSLATE : Blocks.MOSSY_COBBLESTONE).defaultBlockState();
            case TURF -> Blocks.GRASS_BLOCK.defaultBlockState();
            case MOSS -> Blocks.MOSS_BLOCK.defaultBlockState();
            case SOIL -> Blocks.DIRT.defaultBlockState();
            case SNOW -> Blocks.SNOW_BLOCK.defaultBlockState();
            case SAND -> Blocks.SAND.defaultBlockState();
            case GRAVEL -> Blocks.GRAVEL.defaultBlockState();
            case CLAY -> Blocks.CLAY.defaultBlockState();
            case GRASS -> Blocks.SHORT_GRASS.defaultBlockState();
            case FERN -> Blocks.FERN.defaultBlockState();
            case FLOWER -> (switch (r.nextInt(5)) {
                case 0 -> Blocks.ORANGE_TULIP;
                case 1 -> Blocks.AZURE_BLUET;
                case 2 -> Blocks.CORNFLOWER;
                default -> Blocks.OXEYE_DAISY;
            }).defaultBlockState();
            case REED -> (r.nextInt(3) == 0 ? Blocks.FIREFLY_BUSH : Blocks.SHORT_GRASS).defaultBlockState();
            case BUSH, LEAVES -> Blocks.AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            case LEAVES_BLOOM -> Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            case LOG -> Blocks.OAK_WOOD.defaultBlockState();
            case VINE -> Blocks.CAVE_VINES_PLANT.defaultBlockState().setValue(BlockStateProperties.BERRIES, r.nextInt(9) == 0);
            case VINE_TIP -> Blocks.CAVE_VINES.defaultBlockState().setValue(CaveVinesBlock.AGE, 25).setValue(BlockStateProperties.BERRIES, r.nextInt(3) == 0);
            case MAGMA -> Blocks.MAGMA_BLOCK.defaultBlockState();
            case VENT -> ModBlocks.UPDRAFT_VENT.get().defaultBlockState().setValue(UpdraftVentBlock.LIT, true);
            case PLANK -> Blocks.SPRUCE_PLANKS.defaultBlockState();
            case PLANK_DARK -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
            case POST -> Blocks.SPRUCE_LOG.defaultBlockState();
            case LANTERN -> Blocks.LANTERN.defaultBlockState();
            case ROOST -> ModBlocks.ROOST.get().defaultBlockState();
            case SAIL -> Blocks.WOOL.pick(DyeColor.RED).defaultBlockState();
            case SAIL_DARK -> Blocks.WOOL.pick(DyeColor.BROWN).defaultBlockState();
            case WATER, FALL -> Blocks.WATER.defaultBlockState();
            case AIR, CLEAR, CHEST, DRAGON -> Blocks.AIR.defaultBlockState();
        };
    }
}
