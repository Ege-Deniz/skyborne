package dev.skyborne.aerie;

import java.util.ArrayList;
import java.util.List;

import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * How good a dragon's home is. A roost looks at what you built around it for seven things dragons care about. A dragon with a
 * good home is stronger in the air and sleeps better, and in a very good one it brings you things. Nobody is ever shown the
 * numbers: ask the roost, and it tells you what its dragon likes and what it keeps looking at.
 *
 * <pre>
 *  SPACE    room to stretch: open air around and above the roost          20
 *  LAUNCH   open sky to take off into                                     15
 *  WARMTH   campfires, magma, lava, fire nearby                           15
 *  BEDDING  hay, wool and moss to sleep on                                15
 *  HOARD    gold, emerald, diamond, netherite blocks nearby               25
 *  HEIGHT   dragons like to sleep high up                                 10
 *  PANTRY   a stocked feeding trough close by                             10
 * </pre>
 *
 * On top of that each kind has a {@link Taste} of its own. Those only ever add to a home: one that was good enough yesterday is
 * good enough today. {@code tastes} has a bit for each of its three likes, and a fourth for the thing it can't stand.
 */
public record AerieScore(int space, int launch, int warmth, int bedding, int hoard, int height, int pantry, int tastes, @Nullable DragonSpecies kind) {
    public static final AerieScore NONE = new AerieScore(0, 0, 0, 0, 0, 0, 0);
    public static final int[] MAX = {20, 15, 15, 15, 25, 10, 10};
    private static final String[] PARTS = {"space", "launch", "warmth", "bedding", "hoard", "height", "pantry"};
    private static final int TO_ITS_TASTE = 7;

    public AerieScore(int space, int launch, int warmth, int bedding, int hoard, int height, int pantry) {
        this(space, launch, warmth, bedding, hoard, height, pantry, 0, null);
    }

    public int total() {
        int sum = this.space + this.launch + this.warmth + this.bedding + this.hoard + this.height + this.pantry;
        return Math.min(100, Math.round((sum + this.likes() * TO_ITS_TASTE) * 100F / 110F));
    }

    public int tier() {
        int t = this.total();
        return t >= 80 ? 4 : t >= 60 ? 3 : t >= 40 ? 2 : t >= 20 ? 1 : 0;
    }

    public int[] parts() {
        return new int[] {this.space, this.launch, this.warmth, this.bedding, this.hoard, this.height, this.pantry};
    }

    /** How many of its three likes are here. */
    public int likes() {
        return Integer.bitCount(this.tastes & 7);
    }

    /** The one thing it can't stand is here too. */
    public boolean spoilt() {
        return (this.tastes & 8) != 0;
    }

    // ------------------------------------------------------------------ scanning

    public static AerieScore scan(Level level, BlockPos roost) {
        return scan(level, roost, null);
    }

    public static AerieScore scan(Level level, BlockPos roost, @Nullable DragonSpecies kind) {
        Taste[] tastes = kind == null ? new Taste[0] : Taste.of(kind);
        int[] found = new int[tastes.length];
        int warmth = 0, bedding = 0, hoard = 0, airAround = 0, cells = 0, pantry = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int r = 8;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -3; dy <= 8; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    m.set(roost.getX() + dx, roost.getY() + dy, roost.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    int dist2 = dx * dx + dz * dz;
                    if (dist2 <= 36 && dy >= 0 && dy <= 5) {
                        cells++;
                        if (s.isAir()) airAround++;
                    }
                    if (s.isAir()) continue;
                    for (int i = 0; i < tastes.length; i++) if (tastes[i].in(level, m, s, dist2 + dy * dy)) found[i]++;
                    warmth += warmthOf(s);
                    if (dist2 <= 25 && dy <= 3) bedding += beddingOf(s);
                    hoard += hoardOf(s);
                    if (dist2 <= 100 && s.getBlock() instanceof FeedingTroughBlock) {
                        int food = s.getValue(FeedingTroughBlock.FOOD);
                        pantry = Math.max(pantry, food >= 4 ? 10 : food > 0 ? 6 : 2);
                    }
                }
            }
        }
        int space = Math.round(20F * Mth.clamp((airAround / (float) Math.max(1, cells) - 0.35F) / 0.55F, 0F, 1F));

        // launch: open sky straight up, plus clear flight lines out of the roost in the four directions
        int launch = 0;
        int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, roost.getX(), roost.getZ());
        if (topY <= roost.getY() + 1) launch += 7;
        BlockPos eye = roost.above(2);
        for (int[] dir : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            boolean clear = true;
            for (int i = 1; i <= 12 && clear; i++) {
                if (!level.getBlockState(eye.offset(dir[0] * i, 0, dir[1] * i)).isAir()) clear = false;
            }
            if (clear) launch += 2;
        }

        int height = Mth.clamp((roost.getY() - 64) / 12, 0, 10);
        int likes = 0;
        for (int i = 0; i < tastes.length; i++) if (tastes[i].enough == 0 ? tastes[i].at(level, roost) : found[i] >= tastes[i].enough) likes |= 1 << i;
        return new AerieScore(space, Math.min(launch, 15), Math.min(warmth, 15), Math.min(bedding, 15), Math.min(hoard, 25), height, pantry, likes, kind);
    }

    private static int warmthOf(BlockState s) {
        Block b = s.getBlock();
        if (b instanceof CampfireBlock) return s.getValue(BlockStateProperties.LIT) ? 4 : 0;
        if (b == Blocks.LAVA) return 3;
        if (b == Blocks.MAGMA_BLOCK) return 2;
        if (s.is(BlockTags.FIRE)) return 2;
        if ((b == Blocks.FURNACE || b == Blocks.BLAST_FURNACE || b == Blocks.SMOKER) && s.getValue(BlockStateProperties.LIT)) return 1;
        return 0;
    }

    private static int beddingOf(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.HAY_BLOCK) return 2;
        if (s.is(BlockTags.WOOL) || s.is(BlockTags.WOOL_CARPETS)) return 1;
        if (b == Blocks.MOSS_BLOCK || b == Blocks.MOSS_CARPET || b == Blocks.DRIED_KELP_BLOCK) return 1;
        return 0;
    }

    private static int hoardOf(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.NETHERITE_BLOCK) return 10;
        if (b == Blocks.DIAMOND_BLOCK) return 6;
        if (b == Blocks.EMERALD_BLOCK) return 4;
        if (b == dev.skyborne.registry.ModBlocks.STAR_LANTERN.get()) return 4; // it is, after all, a star
        if (b == Blocks.GOLD_BLOCK) return 3;
        if (b == Blocks.RAW_GOLD_BLOCK || b == Blocks.AMETHYST_BLOCK || b == Blocks.LAPIS_BLOCK) return 1;
        return 0;
    }

    // ------------------------------------------------------------------ having a look round

    /** Likes that weren't there the last time anybody looked: things, that is, and not the view. */
    public static int fresh(AerieScore before, AerieScore now) {
        if (now.kind == null || before.kind != now.kind) return 0;
        int fresh = now.tastes & ~before.tastes & 7;
        for (int i = 0; i < 3; i++) if (Taste.of(now.kind)[i].enough == 0) fresh &= ~(1 << i);
        return fresh;
    }

    /** Something in the place worth walking over to, and what it makes of it. */
    public record Sight(BlockPos at, boolean good) {}

    /** The things a dragon goes and looks at when it is shown its new home: its own likes first, and what spoils it last. */
    public static List<Sight> sights(Level level, BlockPos roost, AerieScore score, int most, boolean onlyItsOwn) {
        if (score.kind == null) return List.of();
        Taste[] tastes = Taste.of(score.kind);
        BlockPos[] nearest = new BlockPos[8];
        double[] far = new double[8];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -8; dx <= 8; dx++) for (int dy = -2; dy <= 5; dy++) for (int dz = -8; dz <= 8; dz++) {
            int flat = dx * dx + dz * dz;
            if (flat < 4 || flat > 64) continue; // what it's standing on it has seen
            m.set(roost.getX() + dx, roost.getY() + dy, roost.getZ() + dz);
            BlockState s = level.getBlockState(m);
            if (s.isAir()) continue;
            for (int i = 0; i < (onlyItsOwn ? 3 : 8); i++) {
                boolean is = switch (i) {
                    case 0, 1, 2, 3 -> (score.tastes & 1 << i) != 0 && tastes[i].enough > 0 && tastes[i].in(level, m, s, flat + dy * dy);
                    case 4 -> hoardOf(s) > 0;
                    case 5 -> warmthOf(s) > 0 && tastes[3] != Taste.FIRE_CLOSE;
                    case 6 -> beddingOf(s) > 0;
                    default -> s.getBlock() instanceof FeedingTroughBlock;
                };
                double d = flat + dy * dy * 3;
                if (!is || nearest[i] != null && far[i] <= d) continue;
                nearest[i] = m.immutable();
                far[i] = d;
            }
        }
        List<Sight> out = new ArrayList<>();
        int room = nearest[3] != null ? most - 1 : most;
        for (int i : new int[] {0, 1, 2, 4, 5, 6, 7}) {
            BlockPos at = nearest[i];
            if (at == null || out.size() >= room || out.stream().anyMatch(o -> o.at.closerThan(at, 2.5))) continue;
            out.add(new Sight(at, true));
        }
        if (nearest[3] != null && most > 0) out.add(new Sight(nearest[3], false));
        return out;
    }

    /** Whether some other spot near its home would suit it: how many of its likes are to be had right there. */
    public static int suits(Level level, BlockPos at, DragonSpecies kind) {
        Taste[] tastes = Taste.of(kind);
        int[] found = new int[4];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) for (int dy = -1; dy <= 2; dy++) for (int dz = -3; dz <= 3; dz++) {
            BlockState s = level.getBlockState(m.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz));
            if (s.isAir()) continue;
            for (int i = 0; i < 4; i++) if (tastes[i].in(level, m, s, dx * dx + dy * dy + dz * dz)) found[i]++;
        }
        int likes = 0;
        for (int i = 0; i < 4; i++) {
            boolean here = tastes[i].enough == 0 ? tastes[i].at(level, at) : found[i] >= Math.min(3, tastes[i].enough);
            if (here) likes += i < 3 ? 1 : -3;
        }
        return likes;
    }

    // ------------------------------------------------------------------ what it thinks of the place

    /** Two things, in words: what it likes best about where it sleeps, and what it would like next. */
    public Component inWords() {
        return this.inWords(0);
    }

    /** The same, and with {@code turn} it needn't always be the same like it talks about. */
    public Component inWords(int turn) {
        return Component.empty().append(this.praise(turn)).append(" ").append(this.wish(turn));
    }

    /** What it likes about the place. What its own kind likes comes before what anybody would. */
    public Component praise(int turn) {
        Taste liked = this.pick(true, turn);
        if (liked != null) return Component.translatable("roost.skyborne.taste.like." + liked.id());
        int[] p = this.parts();
        int best = 0;
        for (int i = 1; i < p.length; i++) if (p[i] / (float) MAX[i] > p[best] / (float) MAX[best]) best = i;
        return Component.translatable(p[best] * 3 < MAX[best] ? "roost.skyborne.likes.nothing" : "roost.skyborne.likes." + PARTS[best]);
    }

    /** One wish, and never more than one: what it can't stand, or what its kind is missing, or else what any of them would like. */
    public Component wish(int turn) {
        if (this.kind != null && this.spoilt()) return Component.translatable("roost.skyborne.taste.not." + Taste.of(this.kind)[3].id());
        if (this.kind != null && this.likes() < 2) return Component.translatable("roost.skyborne.taste.want." + this.pick(false, turn).id());
        int[] p = this.parts();
        int worst = -1;
        for (int i = 0; i < p.length; i++) {
            if (!this.minds(i) && (worst < 0 || p[i] / (float) MAX[i] < p[worst] / (float) MAX[worst])) worst = i;
        }
        return Component.translatable(p[worst] * 4 >= MAX[worst] * 3 ? "roost.skyborne.wants.nothing" : "roost.skyborne.wants." + PARTS[worst]);
    }

    /** One of its likes that is here, or one that isn't. */
    private @Nullable Taste pick(boolean here, int turn) {
        if (this.kind == null) return null;
        List<Taste> some = new ArrayList<>();
        for (int i = 0; i < 3; i++) if ((this.tastes & 1 << i) != 0 == here) some.add(Taste.of(this.kind)[i]);
        return some.isEmpty() ? null : some.get(Math.floorMod(turn, some.size()));
    }

    /** What the others would like and this kind would thank you not to: a fire for a Rimeback, or a hole in the roof over somebody who wants it dark. */
    private boolean minds(int part) {
        if (this.kind == null) return false;
        Taste[] t = Taste.of(this.kind);
        if (part == 2) return t[3] == Taste.FIRE_CLOSE;
        boolean roofed = t[0] == Taste.DARK || t[2] == Taste.SHADE;
        return roofed && (part == 1 || part == 5);
    }
}
