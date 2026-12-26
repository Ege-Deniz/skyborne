package dev.skyborne.haven;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.skyborne.block.DragonEggBlock;
import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.Personality;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import dev.skyborne.world.Isles;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Puts Haven up. A dragon the size of a hill lay down here one night, put its wing over some people who were cold, and never
 * got up again; everything they've built since, they've built in its bones.
 *
 * <pre>
 *                  the great hall, under its ribs
 *       bare ribs you can fly in through     bare ribs, and something to breathe fire at
 *     its shoulder                                  its hip, and the water that comes off it
 *       its wing, and the market under it    the green, the bell, the houses along its tail
 *         its head, and the forge in it      the harbour, and the tree with the lanterns in
 *                  the way out to sea, between its nose and its tail
 * </pre>
 *
 * What goes where is in {@link HavenPlan}. This turns it to face the sea, sets it down in small pieces, eases the land up to it,
 * and moves people in. The one you find out in the world ({@link dev.skyborne.world.HavenSite}) is lived in by somebody else:
 * the dragons there are nobody's, four of the homes are standing empty, and there's no fortune lying about.
 */
public final class HavenBuilder {
    /** From the middle to the furthest part of it, and to the end of what's done to the land around it. */
    public static final int RADIUS = 74, EDGE = 14;
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private static final DyeColor[] SPECIES_DYE = {
            DyeColor.BLUE, DyeColor.ORANGE, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.YELLOW, DyeColor.LIME, DyeColor.RED, DyeColor.GREEN, DyeColor.PINK};
    private static final String[] DRAGON_NAMES = {"Umbra", "Kettle", "Brine", "Hush", "Static", "Bramble", "Sirocco", "Fen", "Wick"};
    private static final DragonSpecies[] EGGS = {DragonSpecies.NIGHTGLIDE, DragonSpecies.RIMEBACK, DragonSpecies.TWINSTORM, DragonSpecies.TIDEWYRM};

    private final HavenPlan plan = HavenPlan.get();
    private final ServerLevel level;
    private final BlockPos origin;
    private final Rotation turn;
    /** Out in the world, with people already living in it. */
    private final boolean found;
    private final BlockState[] states;
    /** The things that join up with whatever is next to them, once everything's there to join up with. */
    private final List<BlockPos> joins = new ArrayList<>();
    /** How high the ground turned out, for the land outside to be eased up to. */
    private final int[] settled;

    /** The five who live there, and who they fly with. Isla's, Tobb's and Pip's are the ones you meet at the goat run. */
    private enum Resident {
        GANNET("Gannet", DragonSpecies.TIDEWYRM, HavenFolkEntity.Who.ISLA, Personality.byId(0)),
        ANVIL("Anvil", DragonSpecies.CINDERHORN, HavenFolkEntity.Who.TOBB, Personality.byId(1)),
        BISCUIT("Biscuit", DragonSpecies.THORNQUILL, HavenFolkEntity.Who.PIP, Personality.byId(2)),
        HUSH("Hush", DragonSpecies.RIMEBACK, HavenFolkEntity.Who.MAREN, Personality.byId(3)),
        FEN("Fen", DragonSpecies.MIREHOOD, HavenFolkEntity.Who.OREN, Personality.byId(4));

        final String called;
        final DragonSpecies species;
        final HavenFolkEntity.Who with;
        final Personality nature;

        Resident(String called, DragonSpecies species, HavenFolkEntity.Who with, Personality nature) {
            this.called = called;
            this.species = species;
            this.with = with;
            this.nature = nature;
        }

        static @Nullable Resident of(int species) {
            for (Resident r : values()) if (r.species.ordinal() == species) return r;
            return null;
        }
    }

    private HavenBuilder(ServerLevel level, BlockPos origin, int turn, boolean found) {
        this.level = level;
        this.origin = origin;
        this.turn = Rotation.values()[turn & 3];
        this.found = found;
        this.states = new BlockState[this.plan.palette.length];
        for (int i = 1; i < this.states.length; i++) this.states[i] = this.read(this.plan.palette[i]);
        this.settled = new int[this.plan.kind.length];
    }

    /**
     * All of it, in small pieces, so that it can go up over a few seconds without anybody's game stopping for it. Run them in
     * order. The people come last, so one that was interrupted can simply be started again.
     *
     * @param turn  quarter turns clockwise from its mouth being in the south
     * @param owner whose it is, and whose dragons they are; nobody's, if it's the one that has always been there
     */
    public static ArrayDeque<Runnable> pieces(ServerLevel level, BlockPos center, int turn, @Nullable Player owner) {
        HavenBuilder b = new HavenBuilder(level, center, turn, owner == null);
        ArrayDeque<Runnable> todo = new ArrayDeque<>();
        if (owner == null) todo.add(b::clearOut);
        // from the middle outwards, so that anybody standing there is on top of it before it gets to them
        int far = b.plan.reach + b.plan.edge, side = far * 2 + 1;
        long[] order = new long[side * side];
        for (int i = 0; i < order.length; i++) {
            int x = i / side - far, z = i % side - far;
            boolean ours = b.onLand(x, z);
            order[i] = (ours ? 0L : 1L << 62) | (long) (x * x + z * z) << 32 | i;
        }
        Arrays.sort(order);
        for (int from = 0; from < order.length; from += 48) {
            int a = from, n = from / 48;
            todo.add(() -> {
                for (int k = a; k < Math.min(a + 48, order.length); k++) {
                    int i = (int) order[k], x = i / side - far, z = i % side - far;
                    if (b.onLand(x, z)) b.column(x, z);
                    else b.outside(x, z);
                    if (b.kind(x, z) == HavenPlan.OVER) b.hang(x, z);
                }
                if (n < 40 || n % 16 == 0) b.lift();
            });
        }
        for (int x = -far; x <= far; x += 12) {
            int a = x;
            todo.add(() -> b.plug(a, Math.min(a + 12, far + 1), far));
        }
        todo.add(b::joinUp);
        todo.add(b::lift);
        todo.add(b::chests);
        todo.add(b::dummies);
        todo.add(owner == null ? b::residents : () -> b.moveIn(owner));
        todo.add(b::people);
        todo.add(b::sweep);
        return todo;
    }

    /** Where something in the plan has ended up. */
    public static BlockPos spot(BlockPos center, int turn, String what) {
        HavenPlan.Note n = HavenPlan.get().note(what);
        return center.offset(new BlockPos(n.x(), n.y(), n.z()).rotate(Rotation.values()[turn & 3]));
    }

    /** Somewhere in the village, and the number that goes with it: which way a dragon lies, or how far somebody roams. */
    public record Place(BlockPos pos, int more, float yaw) {}

    /** One particular thing in the plan. */
    public static @Nullable Place place(BlockPos center, int turn, String kind, String name) {
        for (HavenPlan.Note n : HavenPlan.get().notes) {
            if (n.kind().equals(kind) && n.name().equals(name)) return new Place(center.offset(new BlockPos(n.x(), n.y(), n.z()).rotate(Rotation.values()[turn & 3])), n.more(), Mth.wrapDegrees(n.more() + (turn & 3) * 90F));
        }
        return null;
    }

    // ================================================================ the plan, and where it is

    private byte kind(int x, int z) {
        int i = this.plan.column(x, z);
        return i < 0 ? HavenPlan.NOT_OURS : this.plan.kind[i];
    }

    private boolean onLand(int x, int z) {
        byte k = this.kind(x, z);
        return k == HavenPlan.OURS || k == HavenPlan.SKIRT;
    }

    private BlockPos at(int x, int y, int z) {
        return this.origin.offset(new BlockPos(x, y, z).rotate(this.turn));
    }

    private BlockState read(String what) {
        if (what.charAt(0) == '@') return this.decide(what.charAt(1), what.substring(2));
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, what, false).blockState().rotate(this.turn);
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException("In the plan of Haven: " + what, e);
        }
    }

    /** The things that depend on whose village it is, and on who lives where. */
    private BlockState decide(char what, String which) {
        int i = which.isEmpty() || !Character.isDigit(which.charAt(0)) ? -1 : Integer.parseInt(which);
        boolean empty = this.found && i >= 0 && Resident.of(i) == null;
        BlockState nothing = Blocks.AIR.defaultBlockState();
        return switch (what) {
            case 'D' -> Blocks.WOOL.pick(SPECIES_DYE[i]).defaultBlockState();
            case 'H' -> empty ? nothing : (this.found ? Blocks.AMETHYST_BLOCK : Blocks.GOLD_BLOCK).defaultBlockState();
            case 'B' -> empty ? nothing : (this.found ? Blocks.AMETHYST_BLOCK : Blocks.DIAMOND_BLOCK).defaultBlockState();
            case 'W' -> empty ? nothing : Blocks.CAMPFIRE.defaultBlockState();
            case 'Y' -> empty ? nothing : Blocks.HAY_BLOCK.defaultBlockState();
            case 'F' -> ModBlocks.FEEDING_TROUGH.get().defaultBlockState().setValue(FeedingTroughBlock.FOOD, empty ? 0 : i < 0 ? 4 : FeedingTroughBlock.MAX_FOOD);
            // out in the world there's only ever the one egg
            case 'E' -> this.found && i != Math.floorMod(this.origin.getX() * 31 + this.origin.getZ(), EGGS.length) ? nothing
                    : ModBlocks.DRAGON_EGG.get().defaultBlockState().setValue(DragonEggBlock.SPECIES, EGGS[i].ordinal());
            default -> throw new IllegalStateException("In the plan of Haven: @" + what + which);
        };
    }

    // ================================================================ the land

    private void put(BlockPos pos, BlockState state) {
        if (this.level.getBlockState(pos) == state) return;
        // somebody's chest gives back what was in it; one that's lain here unopened since before anybody came doesn't
        boolean nobodys = this.found || this.level.getBlockEntity(pos) instanceof RandomizableContainer c && c.getLootTable() != null;
        this.level.setBlock(pos, state, nobodys ? QUIET | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS : QUIET);
    }

    /** Just over whatever is highest here, and still part of the land. */
    private int surface(BlockPos p) {
        return dev.skyborne.world.TrappingsFeature.landUnder(this.level, p.getX(), p.getZ(), this.level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()));
    }

    /** How high the land is here, from ours: not the water on it, nor anything growing there. */
    private int land(int x, int z) {
        BlockPos.MutableBlockPos m = this.at(x, 0, z).mutable();
        m.setY(this.surface(m));
        for (int i = 0; i < 90; i++, m.move(0, -1, 0)) {
            BlockState s = this.level.getBlockState(m);
            if (s.isSolid() && !grown(s)) break;
        }
        return m.getY() + 1 - this.origin.getY();
    }

    private static boolean grown(BlockState s) {
        return s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.canBeReplaced() || s.is(Blocks.BAMBOO) || s.is(Blocks.BEE_NEST) || s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK);
    }

    /** One column of it. From the top and quietly: whatever stood here is all going, so nothing has to fall over and lie about. */
    private void column(int x, int z) {
        int i = this.plan.column(x, z), was = this.land(x, z);
        if (this.plan.kind[i] == HavenPlan.SKIRT && was > this.plan.ground[i]) {
            this.settled[i] = Math.min(was, 2);
            this.ease(x, z, was, this.settled[i], true);
            this.fill(x, z, this.settled[i]);
            return;
        }
        this.settled[i] = this.plan.ground[i];
        BlockPos.MutableBlockPos m = this.at(x, 0, z).mutable();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = this.surface(m); y > this.origin.getY() + this.plan.high; y--) this.put(m.setY(y), air);
        int lowest = this.hang(x, z);
        // and down to something that will hold it up
        for (int n = 1; n < 48; n++) {
            BlockState s = this.level.getBlockState(m.setY(lowest - n));
            if (s.isSolid() && s.getFluidState().isEmpty() && !grown(s) || lowest - n <= this.level.getMinY()) break;
            this.put(m, Blocks.STONE.defaultBlockState());
        }
    }

    /** The blocks of one column, from the top down. Gives back the lowest of them. */
    private int hang(int x, int z) {
        int i = this.plan.column(x, z);
        BlockPos.MutableBlockPos m = this.at(x, 0, z).mutable();
        short[] runs = this.plan.runs[i];
        int y = this.origin.getY() + this.plan.high, lowest = y;
        for (int k = runs.length - 2; k >= 0; k -= 2) {
            BlockState s = this.states[runs[k]];
            for (int n = runs[k + 1]; n > 0; n--, y--) {
                if (s == null) continue;
                this.put(m.setY(y), s);
                if (!s.isAir()) lowest = y;
                if (s.getBlock() instanceof CrossCollisionBlock || s.getBlock() instanceof WallBlock || s.getBlock() instanceof StairBlock) this.joins.add(m.immutable());
            }
        }
        return lowest;
    }

    /** The land just outside: a slope and not a step, and no half trees. */
    private void outside(int x, int z) {
        int near = this.plan.nearest(x, z);
        if (near < 0) return;
        int was = this.land(x, z);
        if (was < -56) return; // over a cliff, and that's all right
        if (was < 0 && this.settled[near] < 3 && !this.isSea(x, z)) {
            this.bank(x, z, was, this.settled[near]);
            return;
        }
        double t = Mth.clamp((this.plan.howFar(x, z) + (Math.floorMod(x * 7349 + z * 9151, 100) / 100.0 - 0.5)) / this.plan.edge, 0, 1);
        int from = this.settled[near], now = (int) Math.round(Mth.lerp(t * t * (3 - 2 * t), from, Math.max(was, -26)));
        this.ease(x, z, was, now, t < 0.35);
    }

    /** Whether there's open water here, as high as ours. */
    private boolean isSea(int x, int z) {
        return this.level.getFluidState(this.at(x, -1, z)).isSource();
    }

    /** Where the land falls away from the water: up to a path along the top, all the way round, and down the other side. */
    private void bank(int x, int z, int was, int from) {
        double d = this.plan.howFar(x, z), t = Mth.clamp((d - 6.5) / (this.plan.edge - 6.5), 0, 1);
        int now = (int) Math.round(d < 3 ? Mth.lerp(d / 3, from, 1) : Mth.lerp(t * t * (3 - 2 * t), 1, Math.max(was, -26)));
        this.ease(x, z, was, now, true);
        if (d < 3) this.fill(x, z, now);
    }

    private void fill(int x, int z, int from) {
        BlockPos.MutableBlockPos m = this.at(x, 0, z).mutable();
        for (int y = from; y < 0; y++) this.put(m.setY(this.origin.getY() + y), Blocks.WATER.defaultBlockState());
    }

    /** Takes the land from one height to another, with the same thing on top of it. */
    private void ease(int x, int z, int was, int now, boolean bare) {
        BlockPos.MutableBlockPos m = this.at(x, 0, z).mutable();
        int y0 = this.origin.getY();
        boolean sea = this.isSea(x, z), wet = sea || !this.level.getFluidState(m.setY(y0 + was)).isEmpty(), shore = y0 == this.level.getSeaLevel();
        BlockState air = Blocks.AIR.defaultBlockState(), water = Blocks.WATER.defaultBlockState(), top = this.level.getBlockState(m.setY(y0 + was - 1));
        if (now != was || bare) {
            for (int y = this.surface(m); y >= y0 + Math.max(was, now); y--) {
                BlockState s = this.level.getBlockState(m.setY(y));
                if (!s.isAir() && s.getFluidState().isEmpty()) this.put(m, sea && y < y0 ? water : air);
            }
        }
        if (now == was) return;
        for (int y = was - 1; y >= now; y--) this.put(m.setY(y0 + y), y < 0 ? water : air);
        for (int y = was; y < now - 1; y++) this.put(m.setY(y0 + y), (y < now - 3 ? Blocks.STONE : Blocks.DIRT).defaultBlockState());
        boolean soil = top.is(BlockTags.DIRT) || top.is(Blocks.GRASS_BLOCK) || top.is(BlockTags.SAND);
        this.put(m.setY(y0 + now - 1), now <= 0 && (wet || shore) ? Blocks.GRAVEL.defaultBlockState() : now == 1 && shore ? Blocks.SAND.defaultBlockState() : soil && !top.is(BlockTags.SAND) ? top : Blocks.GRASS_BLOCK.defaultBlockState());
        if (now == 1 && shore && this.level.getBlockState(m.setY(y0 - 1)).isAir()) this.put(m, Blocks.SANDSTONE.defaultBlockState());
    }

    /** Every way out of the harbour, stopped up: caves that were there before, the backs of its own where there's no sea, and leaves, which won't stay. */
    private void plug(int from, int to, int far) {
        BlockPos.MutableBlockPos by = new BlockPos.MutableBlockPos();
        for (int x = from; x < to; x++) {
            for (int z = -far; z <= far; z++) {
                for (int y = this.plan.low; y < 0; y++) {
                    BlockPos pos = this.at(x, y, z);
                    if (!this.level.getFluidState(pos).isSource()) continue;
                    for (Direction d : Direction.values()) {
                        if (d == Direction.UP) continue;
                        BlockState s = this.level.getBlockState(by.setWithOffset(pos, d));
                        // what's under gravel matters too: without it, that's a hole in a moment
                        if (d == Direction.DOWN && s.getBlock() instanceof FallingBlock) s = this.level.getBlockState(by.move(d));
                        if (s.getFluidState().isSource() || !s.isAir() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES)) continue;
                        this.put(by.immutable(), (this.kind(x, z) == HavenPlan.OVER ? Blocks.MOSSY_COBBLESTONE : y < -4 ? Blocks.STONE : Blocks.DIRT).defaultBlockState());
                    }
                }
            }
        }
    }

    private void joinUp() {
        for (BlockPos pos : this.joins) {
            BlockState s = this.level.getBlockState(pos), joined = Block.updateFromNeighbourShapes(s, this.level, pos);
            if (joined != s && !joined.isAir()) this.level.setBlock(pos, joined, QUIET);
        }
    }

    private AABB everything() {
        return new AABB(this.origin).inflate(RADIUS, 0, RADIUS).expandTowards(0, this.plan.high, 0).expandTowards(0, this.plan.low - 50, 0); // and whoever is under it
    }

    /** Anybody who was standing where there's a hill now is standing on the hill. */
    private void lift() {
        for (LivingEntity e : this.level.getEntitiesOfClass(LivingEntity.class, this.everything(), e -> !e.isPassenger() && !e.isSpectator())) {
            BlockPos in = e.blockPosition();
            if (!this.level.getBlockState(in).isSuffocating(this.level, in) && !this.level.getBlockState(in.above()).isSuffocating(this.level, in.above())) continue;
            if (nasty(e)) { // out of a cave: nobody wants that in the great hall
                e.discard();
                continue;
            }
            int top = dev.skyborne.world.TrappingsFeature.landUnder(this.level, in.getX(), in.getZ(), this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, in.getX(), in.getZ()));
            e.teleportTo(e.getX(), top, e.getZ());
        }
    }

    /**
     * Whatever was grazing here goes and grazes somewhere else. Not if it has a name, or belongs to somebody, or is just passing
     * through. The village's own go as well: that only happens if it's being put up a second time because the first was cut short.
     */
    private static boolean nasty(LivingEntity e) {
        return e instanceof Enemy && e instanceof Mob m && !m.hasCustomName() && !m.isPersistenceRequired();
    }

    /** Whatever came up out of the dark while the lamps weren't lit yet. */
    private void sweep() {
        for (Mob m : this.level.getEntitiesOfClass(Mob.class, this.everything(), HavenBuilder::nasty)) {
            if (m.getY() >= this.origin.getY() - 2 && Math.hypot(m.getX() - this.origin.getX(), m.getZ() - this.origin.getZ()) < RADIUS) m.discard();
        }
    }

    private void clearOut() {
        for (Mob m : this.level.getEntitiesOfClass(Mob.class, this.everything())) {
            if (m instanceof HavenFolkEntity || m instanceof DragonEntity d && d.getKeeper() != null) {
                m.discard();
                continue;
            }
            if (m.isLeashed() || m.isVehicle() || m.isPassenger() || m instanceof AbstractVillager || m.hasCustomName() || m.isPersistenceRequired() || m instanceof TamableAnimal t && t.isTame()) continue;
            m.discard();
        }
    }

    // ================================================================ what's in the chests

    private void chests() {
        for (HavenPlan.Note n : this.plan.notes) {
            if (!n.kind().equals("chest")) continue;
            BlockPos pos = this.at(n.x(), n.y(), n.z());
            this.level.setBlock(pos, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, this.turn.rotate(Direction.SOUTH)), Block.UPDATE_CLIENTS);
            if (!(this.level.getBlockEntity(pos) instanceof ChestBlockEntity c)) continue;
            boolean first = n.name().equals("supplies"), forge = n.name().equals("forge");
            if (this.found) {
                // what people who live somewhere have in their chests. Enough to furnish a home with
                if (forge) {
                    c.setItem(2, new ItemStack(Items.LEATHER, 7));
                    c.setItem(12, new ItemStack(Items.IRON_INGOT, 5));
                    c.setItem(15, new ItemStack(Items.STRING, 6));
                } else if (first) {
                    c.setItem(3, new ItemStack(Items.COD, 14));
                    c.setItem(11, new ItemStack(Items.SALMON, 9));
                    c.setItem(14, new ItemStack(Items.BREAD, 6));
                    c.setItem(22, new ItemStack(Items.SWEET_BERRIES, 11));
                } else {
                    c.setItem(4, new ItemStack(ModItems.DRAGON_WHISTLE.get()));
                    c.setItem(10, new ItemStack(Items.HAY_BLOCK, 8));
                    c.setItem(13, new ItemStack(Items.CAMPFIRE, 2));
                    c.setItem(16, new ItemStack(ModBlocks.FEEDING_TROUGH.asItem(), 1));
                    c.setItem(20, new ItemStack(ModItems.SKY_LANTERN.get(), 3));
                }
            } else if (forge) {
                c.setItem(0, new ItemStack(Items.LEATHER, 32));
                c.setItem(1, new ItemStack(Items.IRON_INGOT, 32));
                c.setItem(2, new ItemStack(Items.STRING, 16));
                c.setItem(3, new ItemStack(ModItems.DRAGON_SADDLE.get(), 1));
            } else if (first) {
                c.setItem(0, new ItemStack(ModItems.DRAGON_WHISTLE.get()));
                c.setItem(1, new ItemStack(Items.COD, 64));
                c.setItem(2, new ItemStack(Items.SALMON, 64));
                c.setItem(3, new ItemStack(Items.TROPICAL_FISH, 32));
                c.setItem(4, new ItemStack(ModItems.DRAGON_SADDLE.get(), 2));
                c.setItem(5, new ItemStack(ModBlocks.ROOST.asItem(), 4));
                c.setItem(6, new ItemStack(ModBlocks.FEEDING_TROUGH.asItem(), 4));
                c.setItem(7, new ItemStack(ModBlocks.GALE_RING.asItem(), 16));
                c.setItem(8, new ItemStack(ModBlocks.UPDRAFT_VENT.asItem(), 4));
            } else {
                DragonSpecies[] all = DragonSpecies.values();
                for (int i = 0; i < all.length; i++) c.setItem(i, DragonEggBlock.eggStack(all[i]));
                c.setItem(9, new ItemStack(Items.CAMPFIRE, 8));
                c.setItem(10, new ItemStack(Items.HAY_BLOCK, 32));
                c.setItem(11, new ItemStack(Items.GOLD_BLOCK, 8));
            }
        }
    }

    // ================================================================ who lives there

    private void stand(Entity e, HavenPlan.Note n, double up, float yaw) {
        BlockPos p = this.at(n.x(), n.y(), n.z());
        e.snapTo(p.getX() + 0.5, p.getY() + up, p.getZ() + 0.5, Mth.wrapDegrees(yaw + this.turn.ordinal() * 90F), 0F);
    }

    private void dummies() {
        for (HavenPlan.Note n : this.plan.notes) {
            ArmorStand stand = n.kind().equals("dummy") ? EntityTypes.ARMOR_STAND.create(this.level, EntitySpawnReason.STRUCTURE) : null;
            if (stand == null) continue;
            this.stand(stand, n, 0, n.more());
            stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
            this.level.addFreshEntity(stand);
        }
    }

    private @Nullable DragonEntity dragon(HavenPlan.Note home, DragonSpecies species, String called) {
        DragonEntity dragon = ModEntities.DRAGON.get().create(this.level, this.found ? EntitySpawnReason.STRUCTURE : EntitySpawnReason.COMMAND);
        if (dragon == null) return null;
        dragon.setSpecies(species);
        this.stand(dragon, home, 1, home.more());
        dragon.setDragonSaddled(true);
        dragon.setCustomName(Component.literal(called));
        return dragon;
    }

    private void settleIn(DragonEntity dragon, HavenPlan.Note home) {
        this.level.addFreshEntity(dragon);
        BlockPos roostPos = this.at(home.x(), home.y(), home.z());
        if (this.level.getBlockEntity(roostPos) instanceof RoostBlockEntity roost) {
            roost.setDragon(dragon.getUUID());
            dragon.setDragonHome(roostPos, roost.rescan().tier());
        }
    }

    private void moveIn(Player owner) {
        for (HavenPlan.Note home : this.plan.notes) {
            if (!home.kind().equals("roost")) continue;
            int i = Integer.parseInt(home.name());
            DragonEntity dragon = this.dragon(home, DragonSpecies.values()[i], DRAGON_NAMES[i]);
            if (dragon == null) continue;
            dragon.tame(owner);
            dragon.setTrust(DragonEntity.TRUST_MAX); // Haven dragons are fully bonded
            dragon.setPersonality(Personality.byId(i));
            // every Haven dragon quietly carries its kind's rarest coat, so the hatchery has surprises in it
            dragon.setGenes(Coat.pack(this.level.getRandom().nextInt(4), Coat.RARE));
            dragon.remember("haven");
            dragon.setPersistenceRequired();
            this.settleIn(dragon, home);
            this.level.sendParticles(ParticleTypes.CLOUD, dragon.getX(), dragon.getY() + 1, dragon.getZ(), 30, 1.2, 0.8, 1.2, 0.05);
        }
    }

    /** Nobody's dragons, in the homes they've picked. They can be ridden by nobody but the person they fly with. */
    private void residents() {
        for (HavenPlan.Note home : this.plan.notes) {
            Resident who = home.kind().equals("roost") ? Resident.of(Integer.parseInt(home.name())) : null;
            DragonEntity dragon = who == null ? null : this.dragon(home, who.species, who.called);
            if (dragon == null) continue;
            dragon.setKeeper(who.with);
            dragon.setPersonality(who.nature);
            int coat = 1 + who.ordinal() % 3;
            dragon.setGenes(Coat.pack(coat, coat));
            this.settleIn(dragon, home);
        }
    }

    private void people() {
        for (HavenPlan.Note n : this.plan.notes) {
            if (n.kind().equals("villager")) {
                Villager v = EntityTypes.VILLAGER.create(this.level, EntitySpawnReason.STRUCTURE);
                if (v == null) continue;
                this.stand(v, n, 0, 0F);
                v.setPersistenceRequired();
                this.level.addFreshEntity(v);
            } else if (n.kind().equals("folk")) {
                HavenFolkEntity f = ModEntities.HAVEN_FOLK.get().create(this.level, EntitySpawnReason.STRUCTURE);
                if (f == null) continue;
                f.setWho(HavenFolkEntity.Who.valueOf(n.name().toUpperCase(Locale.ROOT)));
                this.stand(f, n, 0, 0F);
                f.setHomeTo(this.at(n.x(), n.y(), n.z()), n.more());
                this.level.addFreshEntity(f);
            }
        }
    }
}
