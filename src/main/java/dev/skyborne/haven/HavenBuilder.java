package dev.skyborne.haven;

import dev.skyborne.block.DragonEggBlock;
import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.block.FishTrapBlock;
import dev.skyborne.block.GaleRingBlock;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.block.UpdraftVentBlock;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jspecify.annotations.Nullable;

/**
 * Builds a Haven: a whole Viking-style dragon village around a point, and moves in a tamed, saddled dragon of
 * every species, each with its own stable.
 *
 * <pre>
 *            N   great hall (feast tables, long hearth, hatchery, throne, supply chests)
 *    W stables ┃ plaza (updraft vent bonfire, perch pillars)   E stables     (five on the west side, four on the east)
 *              ┃ watchtower, arena (training dummies, targets)  fish pond + traps
 *            S   palisade wall with four gates; a gale-ring course circles the sky outside it
 * </pre>
 *
 * Everything is placed relative to the centre at ground level {@code y0} (the block the player stands in).
 *
 * The one you find out in the world ({@link dev.skyborne.world.HavenSite}) is the same village, lived in by somebody else: the
 * dragons there are nobody's, four of the stables are standing empty, there's no fortune lying about, and the land runs up to
 * the fence instead of stopping at it.
 */
public final class HavenBuilder {
    public static final int RADIUS = 34;
    private static final int CLEAR_HEIGHT = 36;

    private static final DyeColor[] SPECIES_DYE = {
            DyeColor.BLUE, DyeColor.ORANGE, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.RED, DyeColor.GREEN, DyeColor.PINK};
    private static final String[] DRAGON_NAMES = {"Umbra", "Kettle", "Brine", "Hush", "Static", "Bramble", "Sirocco", "Fen", "Wick"};

    private final ServerLevel level;
    private final BlockPos origin;
    private final int y0;
    private final List<BlockPos> roosts = new ArrayList<>();
    /** Out in the world, with people already living in it. */
    private final boolean found;

    /** The five who live there, and who they fly with. Isla's, Tobb's and Pip's are the ones you meet at the goat run. */
    private enum Resident {
        GANNET("Gannet", DragonSpecies.TIDEWYRM, HavenFolkEntity.Who.ISLA, dev.skyborne.entity.Personality.byId(0)),
        ANVIL("Anvil", DragonSpecies.CINDERHORN, HavenFolkEntity.Who.TOBB, dev.skyborne.entity.Personality.byId(1)),
        BISCUIT("Biscuit", DragonSpecies.THORNQUILL, HavenFolkEntity.Who.PIP, dev.skyborne.entity.Personality.byId(2)),
        HUSH("Hush", DragonSpecies.RIMEBACK, HavenFolkEntity.Who.MAREN, dev.skyborne.entity.Personality.byId(3)),
        FEN("Fen", DragonSpecies.MIREHOOD, HavenFolkEntity.Who.OREN, dev.skyborne.entity.Personality.byId(4));

        final String called;
        final DragonSpecies species;
        final HavenFolkEntity.Who with;
        final dev.skyborne.entity.Personality nature;

        Resident(String called, DragonSpecies species, HavenFolkEntity.Who with, dev.skyborne.entity.Personality nature) {
            this.called = called;
            this.species = species;
            this.with = with;
            this.nature = nature;
        }

        static @Nullable Resident of(DragonSpecies species) {
            for (Resident r : values()) if (r.species == species) return r;
            return null;
        }
    }

    private HavenBuilder(ServerLevel level, BlockPos origin, boolean found) {
        this.level = level;
        this.origin = origin;
        this.y0 = origin.getY();
        this.found = found;
    }

    /**
     * The one that's out there, in small pieces, so that it can go up over a few seconds without anybody's game stopping for it.
     * Run them in order. The people come last, so a village that was interrupted can simply be started again.
     */
    public static java.util.ArrayDeque<Runnable> found(ServerLevel level, BlockPos center) {
        HavenBuilder b = new HavenBuilder(level, center, true);
        java.util.ArrayDeque<Runnable> todo = new java.util.ArrayDeque<>();
        todo.add(b::clearOut);
        for (int x = -RADIUS; x <= RADIUS; x++) {
            int row = x;
            todo.add(() -> b.terrain(row));
        }
        for (int x = -RADIUS - EDGE; x <= RADIUS + EDGE; x++) {
            int row = x;
            todo.add(() -> b.edge(row));
        }
        todo.add(b::palisade);
        todo.add(b::plaza);
        todo.add(b::paths);
        todo.add(b::greatHall);
        todo.add(b::smithy);
        for (int i = 0; i < DragonSpecies.values().length; i++) {
            int n = i;
            todo.add(() -> b.stable(n));
        }
        todo.add(b::arena);
        todo.add(b::goatRun);
        todo.add(b::watchtower);
        todo.add(b::fishPond);
        todo.add(b::galeRingCourse);
        todo.add(b::residents);
        todo.add(b::villagers);
        return todo;
    }

    /** Builds the whole Haven around {@code center} and gives {@code owner} a dragon of every species. */
    public static void build(ServerLevel level, BlockPos center, Player owner) {
        HavenBuilder b = new HavenBuilder(level, center, false);
        for (int x = -RADIUS; x <= RADIUS; x++) b.terrain(x);
        b.palisade();
        b.plaza();
        b.paths();
        b.greatHall();
        b.smithy();
        for (int i = 0; i < DragonSpecies.values().length; i++) b.stable(i);
        b.arena();
        b.goatRun();
        b.watchtower();
        b.fishPond();
        b.galeRingCourse();
        b.moveIn(owner);
        b.villagers();
        dev.skyborne.world.HavenSite.raised(level, center);

        level.playSound(null, center, dev.skyborne.registry.ModSounds.ROARS.get(DragonSpecies.CINDERHORN).get(), SoundSource.NEUTRAL, 2.0F, 1.1F);
        level.playSound(null, center, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.0F);
        owner.sendSystemMessage(Component.literal("✦ A Haven rises. ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("Nine dragons have moved into their stables and they are yours: ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(String.join(", ", DRAGON_NAMES)).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(". Ride the plaza updraft, fly the ring course, and talk to people: they know things.").withStyle(ChatFormatting.GRAY)));
    }

    // ================================================================ helpers

    private BlockPos at(int dx, int dy, int dz) {
        return new BlockPos(this.origin.getX() + dx, this.y0 + dy, this.origin.getZ() + dz);
    }

    private void set(int dx, int dy, int dz, BlockState state) {
        this.level.setBlock(this.at(dx, dy, dz), state, Block.UPDATE_CLIENTS);
    }

    private void set(int dx, int dy, int dz, Block block) {
        this.set(dx, dy, dz, block.defaultBlockState());
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++)
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++)
                    this.set(x, y, z, state);
    }

    private void fill(int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
        this.fill(x1, y1, z1, x2, y2, z2, block.defaultBlockState());
    }

    /** A stable per-position pseudo random, so the same Haven always looks the same. */
    private int hash(int x, int z) {
        int h = x * 73856093 ^ z * 19349663;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        return (h ^ h >>> 15) & 0x7fffffff;
    }

    private BlockState stoneMix(int x, int z) {
        int h = this.hash(x, z) % 10;
        return (h < 5 ? Blocks.STONE_BRICKS : h < 7 ? Blocks.MOSSY_STONE_BRICKS : h < 9 ? Blocks.CRACKED_STONE_BRICKS : Blocks.COBBLESTONE).defaultBlockState();
    }

    private static BlockState stairs(Block block, Direction facing) {
        return block.defaultBlockState().setValue(StairBlock.FACING, facing);
    }

    private static BlockState log(Block block, Direction.Axis axis) {
        return block.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
    }

    private void lanternPost(int x, int z) {
        this.set(x, 0, z, Blocks.SPRUCE_FENCE);
        this.set(x, 1, z, Blocks.SPRUCE_FENCE);
        this.set(x, 2, z, Blocks.LANTERN);
    }

    private @Nullable ChestBlockEntity chest(int x, int y, int z, Direction facing) {
        this.set(x, y, z, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing));
        BlockEntity be = this.level.getBlockEntity(this.at(x, y, z));
        return be instanceof ChestBlockEntity c ? c : null;
    }

    // ================================================================ terrain

    /** Levels a square of land: grass on top, dirt beneath down to the old ground, open air above. */
    private void terrain(int x) {
        for (int z = -RADIUS; z <= RADIUS; z++) {
            for (int y = 0; y <= CLEAR_HEIGHT; y++) {
                if (!this.level.getBlockState(this.at(x, y, z)).isAir()) this.set(x, y, z, Blocks.AIR);
            }
            this.set(x, -1, z, Blocks.GRASS_BLOCK);
            for (int y = -2; y >= -16; y--) {
                BlockState s = this.level.getBlockState(this.at(x, y, z));
                if (y <= -4 && s.isSolid() && s.getFluidState().isEmpty()) break;
                this.set(x, y, z, y >= -3 ? Blocks.DIRT : Blocks.STONE);
            }
        }
    }

    /** How far outside the fence the land is eased up or down to meet it. */
    public static final int EDGE = 16;

    /** One row of the ground outside the fence: a slope, not a step, and no half trees. */
    private void edge(int x) {
        for (int z = -RADIUS - EDGE; z <= RADIUS + EDGE; z++) {
            double far = Math.hypot(Math.max(0, Math.abs(x) - RADIUS), Math.max(0, Math.abs(z) - RADIUS)) + (this.hash(x, z) % 100) / 100.0 - 0.5;
            if (Math.abs(x) <= RADIUS && Math.abs(z) <= RADIUS || far >= EDGE) continue;
            BlockPos here = this.at(x, 0, z);
            int was = dev.skyborne.world.TrappingsFeature.ground(this.level, here.getX(), here.getZ()) - this.y0; // the first free block, from ours
            if (was < -24) continue; // over a cliff, and that's all right
            double t = Mth.clamp(far / EDGE, 0, 1), smooth = t * t * (3 - 2 * t);
            int now = (int) Math.round(was * smooth);
            BlockState top = this.level.getBlockState(this.at(x, was - 1, z));
            boolean wet = !top.getFluidState().isEmpty();
            if (now != was) {
                for (int y = now; y < was; y++) this.set(x, y, z, Blocks.AIR);
                for (int y = was - (wet ? 6 : 0); y < now - 1; y++) this.set(x, y, z, y < now - 3 ? Blocks.STONE : Blocks.DIRT);
                this.set(x, now - 1, z, wet || !top.is(net.minecraft.tags.BlockTags.DIRT) && !top.is(Blocks.GRASS_BLOCK) ? Blocks.GRASS_BLOCK.defaultBlockState() : top);
            }
            // whatever was growing where the ground has moved, or right against the fence
            for (int y = Math.max(now, was); y <= CLEAR_HEIGHT; y++) {
                BlockState s = this.level.getBlockState(this.at(x, y, z));
                boolean grown = s.is(net.minecraft.tags.BlockTags.LOGS) || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.canBeReplaced() || !s.isSolid();
                if (!s.isAir() && grown && s.getFluidState().isEmpty() && (now != was || far < 5)) this.set(x, y, z, Blocks.AIR);
            }
        }
    }

    /**
     * Whatever was grazing here goes and grazes somewhere else. Not if it has a name, or belongs to somebody, or is just passing
     * through. The village's own go as well: that only happens if it's being put up a second time because the first was cut short.
     */
    private void clearOut() {
        for (net.minecraft.world.entity.Mob m : this.level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                net.minecraft.world.phys.AABB.encapsulatingFullBlocks(this.at(-RADIUS, -20, -RADIUS), this.at(RADIUS, CLEAR_HEIGHT, RADIUS)))) {
            if (m instanceof HavenFolkEntity || m instanceof DragonEntity d && d.getKeeper() != null) {
                m.discard();
                continue;
            }
            if (m.isLeashed() || m.isVehicle() || m.isPassenger() || m instanceof net.minecraft.world.entity.npc.villager.AbstractVillager || m.hasCustomName() || m.isPersistenceRequired() || m instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()) continue;
            m.discard();
        }
    }

    /** A log palisade with sharpened tops and a gate on each side. */
    private void palisade() {
        int r = RADIUS - 1;
        for (int i = -r; i <= r; i++) {
            for (int[] p : new int[][] {{i, -r}, {i, r}, {-r, i}, {r, i}}) {
                if (Math.abs(i) <= 2) continue; // gate
                for (int y = 0; y <= 3; y++) this.set(p[0], y, p[1], log(Blocks.SPRUCE_LOG, Direction.Axis.Y));
                this.set(p[0], 4, p[1], (Math.abs(i) % 2 == 0 ? Blocks.SPRUCE_FENCE : Blocks.SPRUCE_SLAB).defaultBlockState());
            }
        }
        for (int[] g : new int[][] {{-3, -r}, {3, -r}, {-3, r}, {3, r}, {-r, -3}, {-r, 3}, {r, -3}, {r, 3}}) {
            for (int y = 0; y <= 5; y++) this.set(g[0], y, g[1], log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
            this.set(g[0], 6, g[1], Blocks.CAMPFIRE);
        }
        // lintels over the gates
        for (int i = -3; i <= 3; i++) {
            this.set(i, 5, -r, log(Blocks.SPRUCE_LOG, Direction.Axis.X));
            this.set(i, 5, r, log(Blocks.SPRUCE_LOG, Direction.Axis.X));
            this.set(-r, 5, i, log(Blocks.SPRUCE_LOG, Direction.Axis.Z));
            this.set(r, 5, i, log(Blocks.SPRUCE_LOG, Direction.Axis.Z));
        }
    }

    // ================================================================ plaza and paths

    private void plaza() {
        for (int x = -7; x <= 7; x++)
            for (int z = -7; z <= 7; z++)
                if (x * x + z * z <= 50) this.set(x, -1, z, this.stoneMix(x, z));
        // the bonfire: a campfire under an updraft vent. Fly over it and the hot air throws you upward.
        this.fill(-1, -1, -1, 1, -1, 1, Blocks.CHISELED_STONE_BRICKS);
        for (int[] c : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
            this.set(c[0], 0, c[1], Blocks.STONE_BRICK_WALL);
            this.set(c[0], 1, c[1], Blocks.LANTERN);
        }
        this.set(0, 0, 0, Blocks.CAMPFIRE);
        this.set(0, 1, 0, ModBlocks.UPDRAFT_VENT.get().defaultBlockState().setValue(UpdraftVentBlock.LIT, true));
        // perch pillars on the diagonals
        for (int[] c : new int[][] {{-7, -7}, {7, -7}, {-7, 7}, {7, 7}}) {
            for (int y = 0; y <= 5; y++) this.set(c[0], y, c[1], y == 5 ? Blocks.CHISELED_STONE_BRICKS.defaultBlockState() : this.stoneMix(c[0], c[1] + y));
            this.set(c[0], 6, c[1], Blocks.CAMPFIRE);
        }
    }

    private void paths() {
        for (int d = 8; d <= RADIUS; d++) {
            for (int w = -1; w <= 1; w++) {
                for (int[] p : new int[][] {{w, -d}, {w, d}, {-d, w}, {d, w}}) {
                    this.set(p[0], -1, p[1], (this.hash(p[0], p[1]) % 7 == 0 ? Blocks.GRAVEL : Blocks.DIRT_PATH).defaultBlockState());
                }
            }
            // lantern posts, kept clear of the hall, arena and stables the paths run into
            if (d == 10) {
                this.lanternPost(3, -d);
                this.lanternPost(-3, -d);
                this.lanternPost(3, d);
                this.lanternPost(-3, d);
            }
            if (d == 10 || d == 17) {
                this.lanternPost(-d, 3);
                this.lanternPost(d, 3);
                this.lanternPost(-d, -3);
                this.lanternPost(d, -3);
            }
        }
    }

    // ================================================================ great hall

    /** A longhouse: feast tables, a long hearth, an egg hatchery, a throne and the supply chests. */
    private void greatHall() {
        int x1 = -8, x2 = 8, zs = -13, zn = -31;
        this.fill(x1, -1, zn, x2, -1, zs, Blocks.SPRUCE_PLANKS);
        for (int x = x1; x <= x2; x++) {
            for (int z = zn; z <= zs; z++) {
                boolean wall = x == x1 || x == x2 || z == zn || z == zs;
                if (!wall) continue;
                boolean pillar = (x == x1 || x == x2) && (z - zn) % 4 == 0 || (z == zn || z == zs) && (x % 4 == 0);
                for (int y = 0; y <= 4; y++) {
                    BlockState s = pillar ? log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y)
                            : y == 0 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.SPRUCE_PLANKS.defaultBlockState();
                    boolean window = !pillar && (y == 2 || y == 3) && (x == x1 || x == x2) && (z - zn) % 4 == 2;
                    this.set(x, y, z, window ? Blocks.GLASS_PANE.defaultBlockState() : s);
                }
            }
        }
        // door
        this.fill(-1, 0, zs, 1, 2, zs, Blocks.AIR);
        this.set(-2, 2, zs + 1, Blocks.LANTERN);
        this.set(2, 2, zs + 1, Blocks.LANTERN);
        // A-frame roof with overhang, gables at both ends, and carved prows
        for (int k = 0; k <= 9; k++) {
            int y = 5 + k, xl = -9 + k, xr = 9 - k;
            for (int z = zn - 1; z <= zs + 1; z++) {
                if (xl < xr) {
                    this.set(xl, y, z, stairs(Blocks.DARK_OAK_STAIRS, Direction.EAST));
                    this.set(xr, y, z, stairs(Blocks.DARK_OAK_STAIRS, Direction.WEST));
                } else {
                    this.set(0, y, z, Blocks.DARK_OAK_PLANKS);
                }
            }
            for (int x = xl + 1; x < xr; x++) {
                this.set(x, y, zn, Blocks.SPRUCE_PLANKS);
                this.set(x, y, zs, Blocks.SPRUCE_PLANKS);
            }
        }
        for (int z : new int[] {zn - 2, zn - 3, zs + 2, zs + 3}) this.set(0, 14, z, log(Blocks.DARK_OAK_LOG, Direction.Axis.Z));
        this.set(0, 15, zn - 3, Blocks.DARK_OAK_FENCE);
        this.set(0, 15, zs + 3, Blocks.DARK_OAK_FENCE);

        // long hearth down the middle
        this.fill(-1, -1, -27, 1, -1, -17, Blocks.STONE_BRICKS);
        for (int z = -27; z <= -17; z++) {
            this.set(-1, 0, z, Blocks.STONE_BRICK_SLAB);
            this.set(1, 0, z, Blocks.STONE_BRICK_SLAB);
        }
        for (int z : new int[] {-26, -22, -18}) this.set(0, 0, z, Blocks.CAMPFIRE);
        // the hatchery: an egg of four species in hay nests beside the hearth. They hatch to whoever is near.
        int[][] nests = {{-2, -25}, {2, -25}, {-2, -19}, {2, -19}};
        int kept = this.hash(this.origin.getX(), this.origin.getZ()) % nests.length; // out in the world there's only ever the one
        DragonSpecies[] eggs = {DragonSpecies.NIGHTGLIDE, DragonSpecies.RIMEBACK, DragonSpecies.TWINSTORM, DragonSpecies.TIDEWYRM};
        for (int i = 0; i < nests.length; i++) {
            this.set(nests[i][0], -1, nests[i][1], Blocks.HAY_BLOCK);
            if (this.found && i != kept) continue;
            this.set(nests[i][0], 0, nests[i][1], ModBlocks.DRAGON_EGG.get().defaultBlockState().setValue(DragonEggBlock.SPECIES, eggs[i].ordinal()));
        }
        // feast tables and benches
        for (int side : new int[] {-1, 1}) {
            for (int z = -28; z <= -16; z++) {
                this.set(4 * side, 0, z, Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
                this.set(3 * side, 0, z, stairs(Blocks.SPRUCE_STAIRS, side < 0 ? Direction.EAST : Direction.WEST));
                this.set(5 * side, 0, z, stairs(Blocks.SPRUCE_STAIRS, side < 0 ? Direction.WEST : Direction.EAST));
                if ((z + 28) % 4 == 0) this.set(4 * side, 1, z, Blocks.LANTERN);
            }
        }
        // throne
        this.fill(-2, -1, -30, 2, -1, -29, Blocks.DARK_OAK_PLANKS);
        this.set(0, 0, -30, stairs(Blocks.DARK_OAK_STAIRS, Direction.NORTH));
        this.set(-1, 0, -30, this.found ? Blocks.CHISELED_STONE_BRICKS : Blocks.GOLD_BLOCK);
        this.set(1, 0, -30, this.found ? Blocks.CHISELED_STONE_BRICKS : Blocks.GOLD_BLOCK);
        this.set(-1, 1, -30, Blocks.LANTERN);
        this.set(1, 1, -30, Blocks.LANTERN);
        // the colours of all nine behind the throne: four stripes each side, and one hung high in the middle
        for (int i = 0; i < SPECIES_DYE.length; i++) {
            int x = i == 8 ? 0 : i < 4 ? -7 + i : i, y1 = i == 8 ? 3 : 1;
            for (int y = y1; y <= y1 + 2; y++) this.set(x, y, zn + 1, Blocks.WOOL.pick(SPECIES_DYE[i]));
        }
        // supplies
        if (this.found) {
            this.larder();
            return;
        }
        ChestBlockEntity c1 = this.chest(-6, 0, -29, Direction.SOUTH);
        if (c1 != null) {
            c1.setItem(0, new ItemStack(ModItems.DRAGON_WHISTLE.get()));
            c1.setItem(1, new ItemStack(Items.COD, 64));
            c1.setItem(2, new ItemStack(Items.SALMON, 64));
            c1.setItem(3, new ItemStack(Items.TROPICAL_FISH, 32));
            c1.setItem(4, new ItemStack(ModItems.DRAGON_SADDLE.get(), 2));
            c1.setItem(5, new ItemStack(ModBlocks.ROOST.asItem(), 4));
            c1.setItem(6, new ItemStack(ModBlocks.FEEDING_TROUGH.asItem(), 4));
            c1.setItem(7, new ItemStack(ModBlocks.GALE_RING.asItem(), 16));
            c1.setItem(8, new ItemStack(ModBlocks.UPDRAFT_VENT.asItem(), 4));
        }
        ChestBlockEntity c2 = this.chest(6, 0, -29, Direction.SOUTH);
        if (c2 != null) {
            DragonSpecies[] all = DragonSpecies.values();
            for (int i = 0; i < all.length; i++) c2.setItem(i, DragonEggBlock.eggStack(all[i]));
            c2.setItem(9, new ItemStack(Items.CAMPFIRE, 8));
            c2.setItem(10, new ItemStack(Items.HAY_BLOCK, 32));
            c2.setItem(11, new ItemStack(Items.GOLD_BLOCK, 8));
        }
    }

    /** What people who live somewhere have in their chests. Enough to furnish a stable with. */
    private void larder() {
        ChestBlockEntity food = this.chest(-6, 0, -29, Direction.SOUTH), gear = this.chest(6, 0, -29, Direction.SOUTH);
        if (food != null) {
            food.setItem(3, new ItemStack(Items.COD, 14));
            food.setItem(11, new ItemStack(Items.SALMON, 9));
            food.setItem(14, new ItemStack(Items.BREAD, 6));
            food.setItem(22, new ItemStack(Items.SWEET_BERRIES, 11));
        }
        if (gear != null) {
            gear.setItem(4, new ItemStack(ModItems.DRAGON_WHISTLE.get()));
            gear.setItem(10, new ItemStack(Items.HAY_BLOCK, 8));
            gear.setItem(13, new ItemStack(Items.CAMPFIRE, 2));
            gear.setItem(16, new ItemStack(ModBlocks.FEEDING_TROUGH.asItem(), 1));
            gear.setItem(20, new ItemStack(ModItems.SKY_LANTERN.get(), 3));
        }
    }

    /** The saddle-maker's lean-to off the plaza. */
    private void smithy() {
        int xa = 11, xb = 16, za = -12, zb = -7;
        this.fill(xa, -1, za, xb, -1, zb, Blocks.COBBLESTONE);
        for (int[] p : new int[][] {{xa, za}, {xb, za}, {xa, zb}, {xb, zb}}) {
            for (int y = 0; y <= 3; y++) this.set(p[0], y, p[1], log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
        }
        this.fill(xa, 4, za, xb, 4, zb, Blocks.SPRUCE_SLAB);
        this.fill(xa + 1, 0, za, xb - 1, 2, za, Blocks.SPRUCE_PLANKS);
        this.set(xa + 1, 0, za + 1, Blocks.ANVIL);
        this.set(xa + 2, 0, za + 1, Blocks.SMITHING_TABLE);
        this.set(xa + 3, 0, za + 1, Blocks.BLAST_FURNACE);
        this.set(xa + 4, 0, za + 1, Blocks.GRINDSTONE);
        this.set(xb - 1, 0, zb - 1, Blocks.BARREL);
        this.set(xa + 1, 3, za + 1, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        ChestBlockEntity c = this.chest(xa + 2, 0, zb - 1, Direction.NORTH);
        if (c != null && this.found) {
            c.setItem(2, new ItemStack(Items.LEATHER, 7));
            c.setItem(12, new ItemStack(Items.IRON_INGOT, 5));
            c.setItem(15, new ItemStack(Items.STRING, 6));
        } else if (c != null) {
            c.setItem(0, new ItemStack(Items.LEATHER, 32));
            c.setItem(1, new ItemStack(Items.IRON_INGOT, 32));
            c.setItem(2, new ItemStack(Items.STRING, 16));
            c.setItem(3, new ItemStack(ModItems.DRAGON_SADDLE.get(), 1));
        }
    }

    // ================================================================ stables

    /** The first six face each other across the plaza; the next two take the north corners and the last one the southwest. */
    private void stable(int i) {
        this.stable(i < 3 || i == 6 || i == 8 ? -1 : 1, i < 6 ? (i % 3 - 1) * 12 : i < 8 ? -24 : 24, DragonSpecies.values()[i]);
    }

    /**
     * One stable, open toward the plaza and open to the sky over the roost so the dragon can launch straight up.
     * Hay bedding, warm campfires, a gold-and-diamond hoard and a full feeding trough: it scores as a top-tier aerie.
     *
     * @param side -1 for the west row, 1 for the east row
     * @param zc   the stable's centre on the z axis
     */
    private void stable(int side, int zc, DragonSpecies species) {
        boolean empty = this.found && Resident.of(species) == null;
        Block dye = empty ? Blocks.SPRUCE_PLANKS : Blocks.WOOL.pick(SPECIES_DYE[species.ordinal()]);
        Block hoard = this.found ? Blocks.AMETHYST_BLOCK : Blocks.GOLD_BLOCK, best = this.found ? Blocks.AMETHYST_BLOCK : Blocks.DIAMOND_BLOCK;
        int back = 31 * side, front = 19 * side;
        // floor
        for (int l = 19; l <= 31; l++) {
            for (int z = zc - 5; z <= zc + 5; z++) {
                int x = l * side;
                this.set(x, -1, z, (this.hash(x, z) % 3 == 0 ? Blocks.PODZOL : Blocks.COARSE_DIRT).defaultBlockState());
            }
        }
        // low side walls: stone footing and a fence rail, low enough not to block the dragon's take-off
        for (int l = 19; l <= 31; l++) {
            int x = l * side;
            for (int z : new int[] {zc - 5, zc + 5}) {
                this.set(x, 0, z, this.stoneMix(x, z));
                this.set(x, 1, z, Blocks.SPRUCE_FENCE);
            }
        }
        this.set(front, 2, zc - 5, Blocks.LANTERN);
        this.set(front, 2, zc + 5, Blocks.LANTERN);
        // tall back wall with the species' colours
        for (int z = zc - 5; z <= zc + 5; z++) {
            boolean pillar = (z - zc) % 5 == 0;
            for (int y = 0; y <= 5; y++) {
                BlockState s = pillar ? log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y)
                        : y == 0 ? this.stoneMix(back, z) : Blocks.SPRUCE_PLANKS.defaultBlockState();
                this.set(back, y, z, s);
            }
            this.set(back, 6, z, dye);
        }
        for (int y = 1; y <= 4; y++) {
            this.set(back, y, zc - 2, dye);
            this.set(back, y, zc + 2, dye);
        }
        // lean-to canopy over the bedding at the back
        for (int l = 28; l <= 30; l++) {
            for (int z = zc - 5; z <= zc + 5; z++) this.set(l * side, 5, z, Blocks.SPRUCE_SLAB);
        }
        for (int z : new int[] {zc - 4, zc + 4}) {
            for (int y = 2; y <= 4; y++) this.set(28 * side, y, z, Blocks.SPRUCE_FENCE);
        }
        if (empty) {
            // swept, and waiting: a roost, a trough with nothing in it, and room for whatever yours likes
            this.set(25 * side, 0, zc + 2, ModBlocks.FEEDING_TROUGH.get().defaultBlockState());
            this.set(30 * side, 0, zc + 4, Blocks.HAY_BLOCK);
            this.set(26 * side, 0, zc, ModBlocks.ROOST.get());
            this.roosts.add(this.at(26 * side, 0, zc));
            return;
        }
        // hay bedding
        for (int l = 29; l <= 30; l++) {
            for (int dz = 1; dz <= 3; dz++) {
                this.set(l * side, 0, zc - dz, Blocks.HAY_BLOCK);
                this.set(l * side, 0, zc + dz, Blocks.HAY_BLOCK);
            }
        }
        this.set(30 * side, 1, zc - 2, Blocks.HAY_BLOCK);
        this.set(30 * side, 1, zc + 2, Blocks.HAY_BLOCK);
        // hoard in the corners and the middle
        for (int z : new int[] {zc - 4, zc + 4}) {
            this.set(30 * side, 0, z, hoard);
            this.set(29 * side, 0, z, hoard);
        }
        this.set(30 * side, 0, zc, hoard);
        this.set(30 * side, 1, zc, best);
        // warmth
        for (int z : new int[] {zc - 3, zc + 3}) this.set(27 * side, 0, z, Blocks.CAMPFIRE);
        this.set(28 * side, 0, zc, Blocks.CAMPFIRE);
        // food
        this.set(25 * side, 0, zc + 2, ModBlocks.FEEDING_TROUGH.get().defaultBlockState().setValue(FeedingTroughBlock.FOOD, FeedingTroughBlock.MAX_FOOD));
        this.set(25 * side, 0, zc - 2, ModBlocks.FEEDING_TROUGH.get().defaultBlockState().setValue(FeedingTroughBlock.FOOD, FeedingTroughBlock.MAX_FOOD));
        // the roost, out under the open sky
        int rx = 26 * side;
        this.set(rx, 0, zc, ModBlocks.ROOST.get());
        this.roosts.add(this.at(rx, 0, zc));
    }

    // ================================================================ arena

    /** A walled training ring with targets and straw dummies to breathe fire at. */
    private void arena() {
        int xa = -11, xb = 11, za = 15, zb = 31;
        for (int x = xa; x <= xb; x++) {
            for (int z = za; z <= zb; z++) {
                this.set(x, -1, z, (this.hash(x, z) % 4 == 0 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState());
                boolean edge = x == xa || x == xb || z == za || z == zb;
                if (!edge || z == za && Math.abs(x) <= 2) continue;
                for (int y = 0; y <= 2; y++) this.set(x, y, z, this.stoneMix(x, z + y));
                this.set(x, 3, z, (x + z) % 2 == 0 ? Blocks.IRON_BARS : Blocks.STONE_BRICK_WALL);
            }
        }
        for (int[] c : new int[][] {{xa, za}, {xb, za}, {xa, zb}, {xb, zb}, {-3, za}, {3, za}}) {
            this.set(c[0], 3, c[1], Blocks.CHISELED_STONE_BRICKS);
            this.set(c[0], 4, c[1], Blocks.CAMPFIRE);
        }
        for (int[] t : new int[][] {{-7, 27}, {0, 29}, {7, 27}}) {
            this.set(t[0], 0, t[1], Blocks.HAY_BLOCK);
            this.set(t[0], 1, t[1], Blocks.TARGET);
        }
        for (int[] d : new int[][] {{-6, 21}, {-2, 24}, {2, 24}, {6, 21}}) {
            ArmorStand stand = EntityTypes.ARMOR_STAND.create(this.level, EntitySpawnReason.STRUCTURE);
            if (stand == null) continue;
            BlockPos p = this.at(d[0], 0, d[1]);
            stand.snapTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 180F, 0F);
            stand.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            stand.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
            this.level.addFreshEntity(stand);
        }
    }

    /** Four baskets on tall posts over the ring, and the bell that gets the goats let out. */
    private void goatRun() {
        int[][] posts = {{0, 22}, {-9, 29}, {9, 29}, {9, 17}}; // gold in the middle, then Isla, Tobb and Pip
        for (int team = 0; team < posts.length; team++) {
            int x = posts[team][0], z = posts[team][1], top = team == 0 ? 6 : 7;
            for (int y = 0; y < top; y++) this.set(x, y, z, log(y == top - 1 ? Blocks.STRIPPED_SPRUCE_LOG : Blocks.SPRUCE_LOG, Direction.Axis.Y));
            this.set(x, top, z, ModBlocks.GOAT_BASKET.get().defaultBlockState().setValue(dev.skyborne.block.GoatBasketBlock.TEAM, team));
        }
        this.set(-5, 0, 11, this.stoneMix(-5, 11));
        this.set(-5, 1, 11, Blocks.BELL.defaultBlockState().setValue(net.minecraft.world.level.block.BellBlock.FACING, Direction.NORTH));
    }

    // ================================================================ watchtower

    /** A lookout with a ladder inside, and a bonfire-and-vent on top to throw you into the sky. */
    private void watchtower() {
        int xa = -16, xb = -12, za = 22, zb = 26, top = 16;
        for (int x = xa; x <= xb; x++) {
            for (int z = za; z <= zb; z++) {
                boolean wall = x == xa || x == xb || z == za || z == zb;
                boolean corner = (x == xa || x == xb) && (z == za || z == zb);
                for (int y = 0; y < top; y++) {
                    if (corner) this.set(x, y, z, log(Blocks.SPRUCE_LOG, Direction.Axis.Y));
                    else if (wall) this.set(x, y, z, y < 4 ? this.stoneMix(x, z + y) : Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
            }
        }
        this.fill(-14, 0, zb, -14, 1, zb, Blocks.AIR); // doorway facing the plaza side
        for (int y = 0; y < top; y++) this.set(-14, y, za + 1, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
        // platform with overhang and railing
        for (int x = xa - 1; x <= xb + 1; x++) {
            for (int z = za - 1; z <= zb + 1; z++) {
                if (x == -14 && z == za + 1) continue; // ladder hole
                this.set(x, top, z, Blocks.SPRUCE_PLANKS);
                boolean edge = x == xa - 1 || x == xb + 1 || z == za - 1 || z == zb + 1;
                if (edge) this.set(x, top + 1, z, Blocks.SPRUCE_FENCE);
            }
        }
        for (int[] c : new int[][] {{xa - 1, za - 1}, {xb + 1, za - 1}, {xa - 1, zb + 1}, {xb + 1, zb + 1}}) {
            this.set(c[0], top + 2, c[1], Blocks.LANTERN);
        }
        this.set(-14, top + 1, 25, Blocks.CAMPFIRE);
        this.set(-14, top + 2, 25, ModBlocks.UPDRAFT_VENT.get().defaultBlockState().setValue(UpdraftVentBlock.LIT, true));
    }

    // ================================================================ fish pond

    /** A pond with fish traps that keep the troughs on its bank stocked, and a little pier. */
    private void fishPond() {
        int cx = 24, cz = 26;
        for (int x = cx - 7; x <= cx + 7; x++) {
            for (int z = cz - 5; z <= cz + 5; z++) {
                float e = ((x - cx) * (x - cx)) / 49F + ((z - cz) * (z - cz)) / 25F;
                if (e <= 1.0F) {
                    this.set(x, -3, z, (this.hash(x, z) % 3 == 0 ? Blocks.CLAY : Blocks.SAND).defaultBlockState());
                    this.set(x, -2, z, Blocks.WATER);
                    this.set(x, -1, z, Blocks.WATER);
                    if (this.hash(z, x) % 17 == 0) this.set(x, 0, z, Blocks.LILY_PAD);
                } else if (e <= 1.5F) {
                    this.set(x, -1, z, Blocks.SAND);
                }
            }
        }
        // three traps along the north shore, each feeding the trough on the bank above it
        for (int x : new int[] {cx - 3, cx, cx + 3}) {
            this.set(x, -1, cz - 3, ModBlocks.FISH_TRAP.get().defaultBlockState().setValue(FishTrapBlock.WATERLOGGED, true));
            this.set(x, 0, cz - 4, ModBlocks.FEEDING_TROUGH.get().defaultBlockState().setValue(FeedingTroughBlock.FOOD, 4));
        }
        // pier
        for (int z = cz + 1; z <= cz + 7; z++) {
            this.set(cx - 5, 0, z, Blocks.SPRUCE_SLAB);
            if (z == cz + 1) this.lanternPost(cx - 6, z);
        }
    }

    // ================================================================ sky

    /** Twelve gale rings in a rising loop around the village, set to be flown counter-clockwise. */
    private void galeRingCourse() {
        int n = 12, r = RADIUS + 10;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            int x = Mth.floor(Math.cos(a) * r), z = Mth.floor(Math.sin(a) * r);
            int y = 22 + (int) Math.round(Math.sin(a * 2) * 5);
            while (y < 60 && !this.level.getBlockState(this.at(x, y, z)).isAir()) y++;
            Direction facing = Direction.getApproximateNearest(-Math.sin(a), 0, Math.cos(a));
            this.set(x, y, z, ModBlocks.GALE_RING.get().defaultBlockState().setValue(GaleRingBlock.FACING, facing));
        }
    }

    // ================================================================ residents

    private void moveIn(Player owner) {
        DragonSpecies[] all = DragonSpecies.values();
        for (int i = 0; i < this.roosts.size() && i < all.length; i++) {
            BlockPos roostPos = this.roosts.get(i);
            DragonEntity dragon = ModEntities.DRAGON.get().create(this.level, EntitySpawnReason.COMMAND);
            if (dragon == null) continue;
            dragon.setSpecies(all[i]);
            dragon.snapTo(roostPos.getX() + 0.5, roostPos.getY() + 1, roostPos.getZ() + 0.5, roostPos.getX() < this.origin.getX() ? -90F : 90F, 0F);
            dragon.tame(owner);
            dragon.setTrust(DragonEntity.TRUST_MAX); // Haven dragons are fully bonded
            dragon.setPersonality(dev.skyborne.entity.Personality.byId(i));
            // every Haven dragon quietly carries its kind's rarest coat, so the hatchery has surprises in it
            dragon.setGenes(dev.skyborne.entity.Coat.pack(this.level.getRandom().nextInt(4), dev.skyborne.entity.Coat.RARE));
            dragon.remember("haven");
            dragon.setDragonSaddled(true);
            dragon.setCustomName(Component.literal(DRAGON_NAMES[i]));
            dragon.setPersistenceRequired();
            this.level.addFreshEntity(dragon);
            if (this.level.getBlockEntity(roostPos) instanceof RoostBlockEntity roost) {
                roost.setDragon(dragon.getUUID());
                dragon.setDragonHome(roostPos, roost.rescan().tier());
            }
            this.level.sendParticles(ParticleTypes.CLOUD, dragon.getX(), dragon.getY() + 1, dragon.getZ(), 30, 1.2, 0.8, 1.2, 0.05);
        }
    }

    /** Nobody's dragons, in the stables they've picked. They can be ridden by nobody but the person they fly with. */
    private void residents() {
        DragonSpecies[] all = DragonSpecies.values();
        for (int i = 0; i < this.roosts.size() && i < all.length; i++) {
            Resident who = Resident.of(all[i]);
            DragonEntity dragon = who == null ? null : ModEntities.DRAGON.get().create(this.level, EntitySpawnReason.STRUCTURE);
            if (dragon == null) continue;
            BlockPos at = this.roosts.get(i);
            dragon.setSpecies(who.species);
            dragon.snapTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, at.getX() < this.origin.getX() ? -90F : 90F, 0F);
            dragon.setKeeper(who.with);
            dragon.setPersonality(who.nature);
            int coat = 1 + who.ordinal() % 3;
            dragon.setGenes(dev.skyborne.entity.Coat.pack(coat, coat));
            dragon.setDragonSaddled(true);
            dragon.setCustomName(Component.literal(who.called));
            this.level.addFreshEntity(dragon);
            if (this.level.getBlockEntity(at) instanceof RoostBlockEntity roost) {
                roost.setDragon(dragon.getUUID());
                dragon.setDragonHome(at, roost.rescan().tier());
            }
        }
    }

    private void villagers() {
        for (int[] p : new int[][] {{-6, -22}, {6, -22}}) {
            Villager v = EntityTypes.VILLAGER.create(this.level, EntitySpawnReason.STRUCTURE);
            if (v == null) continue;
            BlockPos pos = this.at(p[0], 0, p[1]);
            v.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0F, 0F);
            v.setPersistenceRequired();
            this.level.addFreshEntity(v);
        }
        this.settle(HavenFolkEntity.Who.MAREN, 3, -10, 14);
        this.settle(HavenFolkEntity.Who.TOBB, 13, -6, 5);
        this.settle(HavenFolkEntity.Who.ISLA, -14, 29, 7);
        this.settle(HavenFolkEntity.Who.OREN, 17, 24, 7);
        this.settle(HavenFolkEntity.Who.PIP, 5, 6, 24);
    }

    private void settle(HavenFolkEntity.Who who, int x, int z, int roam) {
        HavenFolkEntity f = ModEntities.HAVEN_FOLK.get().create(this.level, EntitySpawnReason.STRUCTURE);
        if (f == null) return;
        BlockPos pos = this.at(x, 0, z);
        f.setWho(who);
        f.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0F, 0F);
        f.setHomeTo(pos, roam);
        this.level.addFreshEntity(f);
    }
}
