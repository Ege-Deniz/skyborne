package dev.skyborne.world;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * The shape of the sky isles: islands that hang above the clouds. This class is plain maths with no Minecraft in it, so
 * the same code that builds them in the world can be drawn on its own (tools/preview_isles.py).
 *
 * The world is divided into cells. A cell may hold one cluster: a big isle and a handful of small ones around it, all of
 * one kind. Everything about a cluster follows from the world seed and its cell, so each chunk can work out its own slice
 * without asking its neighbours, and an isle can be as large as it likes without seams.
 */
public final class Isles {
    public static final int CELL = 448;
    private static final int REACH = 130;
    private static final double CHANCE = 0.62;

    public enum Kind {
        /** Grass, blossom trees and a pond that pours off the edge, all the way down to the ground. */
        GARDEN(28),
        /** One enormous old tree. */
        GROVE(20),
        /** What the first riders left behind: a tower, pillars, a long jetty to land on. */
        RUIN(22),
        /** Spires of amethyst, lit from inside. */
        CRYSTAL(14),
        /** Where something very large lay down, a very long time ago. */
        REST(8),
        /** A nest no one can walk to. */
        NEST(8);

        final int weight;

        Kind(int weight) {
            this.weight = weight;
        }
    }

    public enum Mat {
        GRASS, DIRT, STONE, TUFF, MOSS, CALCITE, CLAY, GRAVEL,
        WATER, FALL, SHORT_GRASS, FLOWER_A, FLOWER_B, PETALS,
        LOG, LEAVES, GLOW, CHAIN, VINE, VINE_TIP,
        BRICK, BRICK_MOSSY, BRICK_CRACKED, BRICK_SLAB, FLOOR, PLANK, FENCE, LANTERN, ROOST, CHEST_RUIN,
        AMETHYST, BUDDING, CRYSTAL_GLOW, CLUSTER,
        BONE_X, BONE_Y, BONE_Z, SKULL_EYE,
        NEST_WALL, NEST_BED, EGG, CHEST_NEST, MOTHER,
        GALE_X, GALE_Z
    }

    public interface Sink {
        void set(int x, int y, int z, Mat mat);
    }

    public record Isle(double x, int y, double z, double radius, double depth, double hill, long seed) {}

    public record Cluster(Kind kind, long seed, List<Isle> isles) {
        public Isle main() {
            return this.isles.get(0);
        }
    }

    private Isles() {}

    // ================================================================ where they are

    public static @Nullable Cluster cluster(long worldSeed, int cellX, int cellZ) {
        Rng r = new Rng(mix(worldSeed ^ 0x51CEB0A7L, cellX, cellZ));
        if (r.next() > CHANCE) return null;
        int roll = r.below(100);
        Kind kind = Kind.GARDEN;
        for (Kind k : Kind.values()) {
            roll -= k.weight;
            if (roll < 0) {
                kind = k;
                break;
            }
        }
        double cx = (cellX + 0.5) * CELL + (r.next() - 0.5) * (CELL - 2 * REACH);
        double cz = (cellZ + 0.5) * CELL + (r.next() - 0.5) * (CELL - 2 * REACH);
        int y = 214 + r.below(22);
        double size = switch (kind) {
            case GARDEN -> 34 + r.next() * 14;
            case GROVE -> 27 + r.next() * 8;
            case RUIN -> 32 + r.next() * 10;
            case CRYSTAL -> 25 + r.next() * 10;
            case REST -> 34 + r.next() * 6;
            case NEST -> 17 + r.next() * 4;
        };
        List<Isle> isles = new ArrayList<>();
        isles.add(new Isle(cx, y, cz, size, size * (0.85 + r.next() * 0.35), 2.5 + r.next() * 3, r.bits()));
        int small = 4 + r.below(5);
        double a = r.next() * Math.PI * 2;
        for (int i = 0; i < small; i++) {
            a += Math.PI * 2 / small + (r.next() - 0.5) * 0.7;
            double rad = 5 + r.next() * r.next() * 13;
            double d = size + rad + 9 + r.next() * 30;
            if (d + rad > REACH - 6) d = REACH - 6 - rad;
            int sy = Math.max(204, y - 16 + r.below(40));
            isles.add(new Isle(cx + Math.cos(a) * d, sy, cz + Math.sin(a) * d, rad, rad * (0.9 + r.next() * 0.6), 1.2, r.bits()));
        }
        return new Cluster(kind, r.bits(), isles);
    }

    /** The cluster nearest to a point, looking at its cell and the eight around it. */
    public static @Nullable Cluster nearest(long worldSeed, double x, double z) {
        int cx = Math.floorDiv((int) Math.floor(x), CELL), cz = Math.floorDiv((int) Math.floor(z), CELL);
        Cluster best = null;
        double bestD = Double.MAX_VALUE;
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                Cluster c = cluster(worldSeed, cx + i, cz + j);
                if (c == null) continue;
                double d = Math.hypot(c.main().x() - x, c.main().z() - z);
                if (d < bestD) {
                    bestD = d;
                    best = c;
                }
            }
        }
        return best;
    }

    /** True if some isle covers this column. */
    public static boolean covers(long worldSeed, int x, int z) {
        Cluster c = cluster(worldSeed, Math.floorDiv(x, CELL), Math.floorDiv(z, CELL));
        if (c == null) return false;
        for (Isle isle : c.isles()) if (edge(isle, x, z) < 1) return true;
        return false;
    }

    // ================================================================ what they look like

    /** Everything that belongs in one chunk. */
    public static void fill(long worldSeed, int chunkX, int chunkZ, Sink out) {
        int x0 = chunkX << 4, z0 = chunkZ << 4;
        Cluster c = cluster(worldSeed, Math.floorDiv(x0, CELL), Math.floorDiv(z0, CELL));
        if (c == null || Math.abs(c.main().x() - x0 - 8) > REACH + 24 || Math.abs(c.main().z() - z0 - 8) > REACH + 24) return;
        Sink clipped = (x, y, z, m) -> {
            if (x >> 4 == chunkX && z >> 4 == chunkZ && y < 318) out.set(x, y, z, m);
        };
        for (int i = 0; i < c.isles().size(); i++) ground(c, c.isles().get(i), i == 0, x0, z0, clipped);
        for (int i = 0; i < c.isles().size(); i++) dress(c, c.isles().get(i), i, clipped);
    }

    /** 0 in the middle, 1 at the edge. The outline wanders so no two isles are round. */
    private static double edge(Isle isle, double x, double z) {
        double d = Math.hypot(x - isle.x(), z - isle.z());
        if (d > isle.radius() * 1.45) return 2;
        double warp = (noise(x / 21, z / 21, isle.seed()) - 0.5) * 0.7 + (noise(x / 8, z / 8, isle.seed() + 1) - 0.5) * 0.25;
        return d / (isle.radius() * (1 + warp));
    }

    /** The highest solid block of an isle in this column. Only meaningful where {@link #edge} is below 1. */
    private static int top(Isle isle, double x, double z) {
        double t = Math.min(1, edge(isle, x, z));
        double hill = noise(x / 17, z / 17, isle.seed() + 2) * isle.hill() * 2;
        return isle.y() + (int) Math.round(hill * (1 - t * t) - 2.2 * Math.pow(t, 6));
    }

    private static void ground(Cluster c, Isle isle, boolean main, int x0, int z0, Sink out) {
        if (isle.x() + isle.radius() * 1.5 < x0 || isle.x() - isle.radius() * 1.5 > x0 + 16
                || isle.z() + isle.radius() * 1.5 < z0 || isle.z() - isle.radius() * 1.5 > z0 + 16) return;
        boolean pale = c.kind() == Kind.CRYSTAL;
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                double t = edge(isle, x, z);
                if (t >= 1) continue;
                int top = top(isle, x, z);
                // a hanging cone, broken into roots and teeth
                double teeth = 0.55 + noise(x / 6.0, z / 6.0, isle.seed() + 3) * 0.75;
                double fang = Math.max(0, noise(x / 3.2, z / 3.2, isle.seed() + 4) - 0.72) * 2.2;
                int bottom = isle.y() - 2 - (int) Math.round(isle.depth() * Math.pow(1 - t, 0.85) * (teeth + fang));
                for (int y = bottom; y <= top; y++) {
                    int under = top - y;
                    Mat m;
                    if (under == 0) {
                        double patch = noise(x / 9.0, z / 9.0, isle.seed() + 5);
                        m = pale ? (patch > 0.55 ? Mat.MOSS : patch > 0.3 ? Mat.CALCITE : Mat.GRASS)
                                : c.kind() == Kind.REST ? (patch > 0.6 ? Mat.GRAVEL : patch > 0.35 ? Mat.MOSS : Mat.GRASS)
                                : patch > 0.74 ? Mat.MOSS : Mat.GRASS;
                    } else if (under < 4) {
                        m = pale && noise(x / 5.0, z / 5.0, isle.seed() + 6) > 0.5 ? Mat.CALCITE : Mat.DIRT;
                    } else {
                        double band = noise(x / 7.0, (z + y * 1.7) / 7.0, isle.seed() + 7);
                        m = pale && band > 0.62 ? Mat.CALCITE : band > 0.6 ? Mat.TUFF : band < 0.2 && under < 9 ? Mat.MOSS : Mat.STONE;
                    }
                    out.set(x, y, z, m);
                }
                // green strands trailing off the rim
                if (t > 0.72 && hash(x, z, isle.seed() + 8) < 0.11) {
                    int len = 2 + (int) (hash(z, x, isle.seed() + 9) * 7);
                    for (int i = 1; i <= len; i++) out.set(x, bottom - i, z, i == len ? Mat.VINE_TIP : Mat.VINE);
                }
            }
        }
    }

    private static void dress(Cluster c, Isle isle, int index, Sink out) {
        Rng r = new Rng(isle.seed() ^ 0x77E5L);
        if (index > 0) {
            small(c, isle, r, out);
            gate(c, isle, r, out);
            return;
        }
        switch (c.kind()) {
            case GARDEN -> garden(isle, r, out);
            case GROVE -> grove(isle, r, out);
            case RUIN -> ruin(isle, r, out);
            case CRYSTAL -> crystals(isle, r, out);
            case REST -> rest(isle, r, out);
            case NEST -> nest(isle, r, out);
        }
    }

    // ---------------------------------------------------------------- the small ones

    private static void small(Cluster c, Isle isle, Rng r, Sink out) {
        int x = (int) Math.floor(isle.x()), z = (int) Math.floor(isle.z());
        if (c.kind() == Kind.CRYSTAL) {
            for (int i = 0; i < 1 + (int) (isle.radius() / 5); i++) spire(isle, x + r.between(-3, 3), z + r.between(-3, 3), 4 + r.next() * isle.radius() * 0.7, r, out);
        } else if (isle.radius() > 6.5) {
            tree(isle, x, z, 4 + r.below(3), 2.4 + r.next() * 1.2, r, out);
        }
        plants(isle, c.kind() == Kind.CRYSTAL ? 0.05 : 0.3, r.bits(), null, out);
    }

    /** A gale ring hung in the gap between a small isle and the big one, so there's a line to fly. */
    private static void gate(Cluster c, Isle isle, Rng r, Sink out) {
        if (r.next() > 0.6) return;
        Isle m = c.main();
        double d = Math.hypot(isle.x() - m.x(), isle.z() - m.z());
        double mid = (m.radius() * 1.25 + (d - isle.radius())) / 2 / d;
        if (d - isle.radius() - m.radius() * 1.25 < 5) return;
        double x = m.x() + (isle.x() - m.x()) * mid, z = m.z() + (isle.z() - m.z()) * mid;
        // facing around the big isle, not at it
        boolean alongX = Math.abs(isle.z() - m.z()) > Math.abs(isle.x() - m.x());
        out.set((int) Math.floor(x), (isle.y() + m.y()) / 2 + 5, (int) Math.floor(z), alongX ? Mat.GALE_X : Mat.GALE_Z);
    }

    // ---------------------------------------------------------------- growing things

    private interface Keep {
        boolean clear(int x, int z);
    }

    private static void plants(Isle isle, double density, long seed, @Nullable Keep keep, Sink out) {
        int rr = (int) (isle.radius() * 1.45);
        for (int dx = -rr; dx <= rr; dx++) {
            for (int dz = -rr; dz <= rr; dz++) {
                int x = (int) Math.floor(isle.x()) + dx, z = (int) Math.floor(isle.z()) + dz;
                double h = hash(x, z, seed);
                if (h > density || edge(isle, x, z) > 0.95 || keep != null && !keep.clear(x, z)) continue;
                double meadow = noise(x / 7.0, z / 7.0, seed);
                Mat m = h < density * 0.4 * Math.max(0, meadow - 0.35) ? (noise(x / 11.0, z / 11.0, seed + 1) > 0.5 ? Mat.FLOWER_A : Mat.FLOWER_B) : Mat.SHORT_GRASS;
                out.set(x, top(isle, x, z) + 1, z, m);
            }
        }
    }

    private static void blob(double cx, double cy, double cz, double rx, double ry, long seed, Mat m, Sink out) {
        for (int x = (int) Math.floor(cx - rx); x <= cx + rx; x++) {
            for (int y = (int) Math.floor(cy - ry); y <= cy + ry; y++) {
                for (int z = (int) Math.floor(cz - rx); z <= cz + rx; z++) {
                    double dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry, dz = (z + 0.5 - cz) / rx;
                    double d = dx * dx + dy * dy + dz * dz;
                    if (d < 0.72 || d < 1 && hash(x * 31 + y, z, seed) < 0.6) out.set(x, y, z, m);
                }
            }
        }
    }

    /** The top of the land, given the top of everything: not of an island that happens to hang over it, or the water coming off one. */
    public static int landUnder(net.minecraft.world.level.BlockGetter level, int x, int z, int surface) {
        if (surface < 184) return surface;
        var m = new net.minecraft.core.BlockPos.MutableBlockPos(x, surface, z);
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

    private static void line(double x0, double y0, double z0, double x1, double y1, double z1, double r0, double r1, Mat m, Sink out) {
        int n = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0))) * 1.5) + 1;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, cx = x0 + (x1 - x0) * t, cy = y0 + (y1 - y0) * t, cz = z0 + (z1 - z0) * t, rad = r0 + (r1 - r0) * t;
            int k = (int) Math.ceil(rad);
            for (int dx = -k; dx <= k; dx++) {
                for (int dy = -k; dy <= k; dy++) {
                    for (int dz = -k; dz <= k; dz++) {
                        if (dx * dx + dy * dy + dz * dz <= rad * rad + 0.3) out.set((int) Math.floor(cx) + dx, (int) Math.floor(cy) + dy, (int) Math.floor(cz) + dz, m);
                    }
                }
            }
        }
    }

    /** A leaning trunk with two or three clouds of leaves. */
    private static void tree(Isle isle, int x, int z, int height, double crown, Rng r, Sink out) {
        int y = top(isle, x, z) + 1;
        double lx = (r.next() - 0.5) * 3, lz = (r.next() - 0.5) * 3;
        long s = r.bits();
        blob(x + 0.5 + lx, y + height + 0.6, z + 0.5 + lz, crown, crown * 0.62, s, Mat.LEAVES, out);
        double a = r.next() * Math.PI * 2;
        for (int i = 0; i < 2; i++) {
            a += 2.2 + r.next();
            double bx = x + 0.5 + lx * 0.6 + Math.cos(a) * crown * 0.8, bz = z + 0.5 + lz * 0.6 + Math.sin(a) * crown * 0.8, by = y + height - 1 - r.next();
            blob(bx, by, bz, crown * 0.72, crown * 0.5, s + i + 1, Mat.LEAVES, out);
            line(x + lx * 0.4, y + height * 0.55, z + lz * 0.4, bx, by, bz, 0, 0, Mat.LOG, out);
        }
        line(x, y, z, x + lx, y + height, z + lz, 0, 0, Mat.LOG, out);
        // fallen petals
        for (int i = 0; i < 9; i++) {
            int px = x + r.between(-3, 3), pz = z + r.between(-3, 3);
            if ((px != x || pz != z) && edge(isle, px, pz) < 0.92) out.set(px, top(isle, px, pz) + 1, pz, Mat.PETALS);
        }
    }

    private static void garden(Isle isle, Rng r, Sink out) {
        // the pond sits off-centre, and a stream runs from it to the nearest edge
        double a = r.next() * Math.PI * 2;
        double px = isle.x() + Math.cos(a) * isle.radius() * 0.3, pz = isle.z() + Math.sin(a) * isle.radius() * 0.3;
        double pr = 5 + r.next() * 2.5;
        int level = Integer.MAX_VALUE;
        for (int i = 0; i < 24; i++) {
            double b = i * Math.PI / 12;
            level = Math.min(level, top(isle, px + Math.cos(b) * (pr + 1), pz + Math.sin(b) * (pr + 1)));
        }
        double dirX = Math.cos(a), dirZ = Math.sin(a);
        double end = 0;
        while (end < isle.radius() * 1.6 && edge(isle, px + dirX * end, pz + dirZ * end) < 1) end += 0.5;
        final int water = level;
        final double streamEnd = end;
        final double fpx = px, fpz = pz;
        double wob = r.next() * 6;
        Keep wet = (x, z) -> {
            double dx = x + 0.5 - fpx, dz = z + 0.5 - fpz;
            if (Math.hypot(dx, dz) < pr + 2.5) return false;
            double along = dx * dirX + dz * dirZ, off = dx * -dirZ + dz * dirX;
            return along < 0 || Math.abs(off - bend(along, wob, streamEnd)) > 3.5;
        };
        plants(isle, 0.42, r.bits(), wet, out);
        int trees = 5 + (int) (isle.radius() / 8);
        for (int i = 0; i < trees * 3 && trees > 0; i++) {
            double b = r.next() * Math.PI * 2, d = isle.radius() * (0.25 + 0.6 * r.next());
            int x = (int) Math.floor(isle.x() + Math.cos(b) * d), z = (int) Math.floor(isle.z() + Math.sin(b) * d);
            int h = 5 + r.below(4);
            double crown = 3 + r.next() * 1.6;
            if (edge(isle, x, z) > 0.86 || !wet.clear(x, z)) continue;
            tree(isle, x, z, h, crown, r, out);
            trees--;
        }
        int rr = (int) Math.ceil(isle.radius() * 1.6);
        for (int dx = -rr; dx <= rr; dx++) {
            for (int dz = -rr; dz <= rr; dz++) {
                int x = (int) Math.floor(px) + dx, z = (int) Math.floor(pz) + dz;
                double ox = x + 0.5 - px, oz = z + 0.5 - pz;
                double pond = Math.hypot(ox, oz) + (noise(x / 3.0, z / 3.0, isle.seed()) - 0.5) * 2;
                double along = ox * dirX + oz * dirZ, off = Math.abs(ox * -dirZ + oz * dirX - bend(along, wob, end));
                boolean inPond = pond < pr, inStream = along > 0 && along <= end + 0.6 && off < 1.3;
                boolean bank = !inPond && !inStream && (pond < pr + 1.6 || along > 0 && along <= end + 0.6 && off < 2.6);
                if (!inPond && !inStream && !bank) continue;
                boolean solid = edge(isle, x, z) < 1;
                int top = solid ? top(isle, x, z) : water - 1;
                if (bank) { // hold the water in where the ground dips
                    for (int y = top + 1; y <= water; y++) out.set(x, y, z, y == water ? Mat.GRASS : Mat.DIRT);
                    continue;
                }
                int deep = inPond ? 1 + (int) Math.round(2.2 * (1 - pond / pr)) : 1;
                for (int y = water + 1; y <= top + 1; y++) out.set(x, y, z, null);
                for (int y = water; y > water - deep; y--) out.set(x, y, z, Mat.WATER);
                out.set(x, water - deep, z, inPond ? Mat.CLAY : Mat.GRAVEL);
                for (int y = top; y < water - deep; y++) out.set(x, y, z, Mat.DIRT);
            }
        }
        // and over it goes
        int fx = (int) Math.floor(px + dirX * (end + 1.6)), fz = (int) Math.floor(pz + dirZ * (end + 1.6));
        for (int s = -1; s <= 1; s++) {
            out.set(fx + (int) Math.round(-dirZ * s), water, fz + (int) Math.round(dirX * s), Mat.FALL);
        }
    }

    /** The stream wanders in the middle and runs straight at both ends. */
    private static double bend(double along, double phase, double end) {
        if (along <= 0 || along >= end) return 0;
        return Math.sin(along * 0.28 + phase) * 2.4 * Math.sin(along / end * Math.PI);
    }

    private static void grove(Isle isle, Rng r, Sink out) {
        int x = (int) Math.floor(isle.x()), z = (int) Math.floor(isle.z()), y = top(isle, x, z);
        plants(isle, 0.35, r.bits(), (px, pz) -> Math.hypot(px - x, pz - z) > 5, out);
        double h = 27 + r.next() * 8;
        long s = r.bits();
        double lean = (r.next() - 0.5) * 5;
        // roots that grip the isle
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 + r.next() * 0.5, len = 6 + r.next() * 7;
            double ex = x + Math.cos(a) * len, ez = z + Math.sin(a) * len;
            double ey = edge(isle, ex, ez) < 1 ? top(isle, ex, ez) : y - 6;
            line(x + Math.cos(a) * 1.5, y + 4, z + Math.sin(a) * 1.5, ex, ey, ez, 1.2, 0.5, Mat.LOG, out);
        }
        // branches first, crowns after, so the leaves close over the wood
        double[][] tips = new double[9][];
        for (int i = 0; i < tips.length; i++) {
            double a = i * 2.4 + r.next() * 0.6, up = 0.5 + 0.5 * i / tips.length;
            double len = (15 - 7 * up) * (0.8 + r.next() * 0.45);
            tips[i] = new double[] {x + lean * up + Math.cos(a) * len, y + h * (up * 0.86 + 0.16), z + Math.sin(a) * len, 5.2 + r.next() * 2.6 - up};
        }
        for (int i = 0; i < tips.length; i++) blob(tips[i][0], tips[i][1], tips[i][2], tips[i][3], tips[i][3] * 0.55, s + i, Mat.LEAVES, out);
        blob(x + lean, y + h + 3, z, 7.5, 4.6, s + 40, Mat.LEAVES, out);
        for (int i = 0; i < tips.length; i++) {
            double up = 0.5 + 0.5 * i / tips.length;
            line(x + lean * up * 0.8, y + h * up * 0.8, z, tips[i][0], tips[i][1], tips[i][2], 1.0, 0.2, Mat.LOG, out);
            // a warm light in the heart of every crown, and one hanging below it
            out.set((int) Math.floor(tips[i][0]), (int) Math.floor(tips[i][1]) - 1, (int) Math.floor(tips[i][2]), Mat.GLOW);
            int gx = (int) Math.floor(tips[i][0]) + r.between(-2, 2), gz = (int) Math.floor(tips[i][2]) + r.between(-2, 2), gy = (int) Math.floor(tips[i][1] - tips[i][3] * 0.55);
            int drop = 2 + r.below(4);
            for (int k = -1; k < drop; k++) out.set(gx, gy - k, gz, Mat.CHAIN);
            out.set(gx, gy - drop, gz, Mat.GLOW);
        }
        line(x, y - 1, z, x + lean, y + h, z, 2.6, 1.0, Mat.LOG, out);
        // a hollow at the foot of the tree, big enough for a dragon to sleep in front of
        double a = r.next() * Math.PI * 2;
        int hx = (int) Math.round(x + Math.cos(a) * 6), hz = (int) Math.round(z + Math.sin(a) * 6);
        out.set(hx, top(isle, hx, hz) + 1, hz, null);
        out.set(hx, top(isle, hx, hz), hz, Mat.ROOST);
    }

    private static Mat brick(int x, int y, int z, long seed) {
        double h = hash(x * 7 + y * 13, z, seed);
        return h < 0.3 ? Mat.BRICK_MOSSY : h < 0.5 ? Mat.BRICK_CRACKED : Mat.BRICK;
    }

    private static void ruin(Isle isle, Rng r, Sink out) {
        int x = (int) Math.floor(isle.x()), z = (int) Math.floor(isle.z());
        int y = top(isle, x, z);
        long s = r.bits();
        plants(isle, 0.34, r.bits(), (px, pz) -> Math.hypot(px - x, pz - z) > 9, out);
        // the tower: a ring wall, fallen in on one side
        double fallen = r.next() * Math.PI * 2, door = fallen + Math.PI;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > 8.3) continue;
                for (int k = top(isle, x + dx, z + dz) + 1; k <= y; k++) out.set(x + dx, k, z + dz, Mat.STONE);
                out.set(x + dx, y, z + dz, d < 7 ? Mat.FLOOR : brick(x + dx, y, z + dz, s));
                for (int k = y + 1; k <= y + 5; k++) out.set(x + dx, k, z + dz, null);
                if (d < 6.7) continue;
                double ang = Math.atan2(dz, dx), away = Math.abs(wrap(ang - fallen)) / Math.PI;
                int tall = (int) Math.round(2 + 17 * away * away + noise(ang * 3 + 9, 0, s) * 5);
                boolean doorway = Math.abs(wrap(ang - door)) < 0.3;
                for (int k = 1; k <= tall; k++) {
                    if (doorway && k <= 4) continue;
                    boolean window = k % 6 == 4 && (int) Math.floor((ang + Math.PI) * 2.6) % 2 == 0;
                    if (!window) out.set(x + dx, y + k, z + dz, brick(x + dx, y + k, z + dz, s));
                }
                if (hash(x + dx, z + dz, s + 1) < 0.35) out.set(x + dx, y + tall + 1, z + dz, Mat.BRICK_SLAB);
            }
        }
        // half a floor still hangs on, with somebody's roost and their chest
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double d = Math.hypot(dx, dz), away = Math.abs(wrap(Math.atan2(dz, dx) - fallen)) / Math.PI;
                if (d < 6.7 && d > 1.5 && away > 0.55 + hash(x + dx, z + dz, s + 2) * 0.12) out.set(x + dx, y + 9, z + dz, Mat.PLANK);
            }
        }
        double inX = Math.cos(door), inZ = Math.sin(door);
        out.set((int) Math.round(x + inX * 4), y + 9, (int) Math.round(z + inZ * 4), Mat.ROOST);
        out.set((int) Math.round(x + inX * 4 - inZ * 3), y + 10, (int) Math.round(z + inZ * 4 + inX * 3), Mat.CHEST_RUIN);
        out.set((int) Math.round(x + inX * 4 + inZ * 3), y + 10, (int) Math.round(z + inZ * 4 - inX * 3), Mat.LANTERN);
        out.set(x + 2, y + 1, z, Mat.CHEST_RUIN);
        // a ring of pillars, some down, some still holding a beam
        int n = 10;
        double pr = Math.min(15, isle.radius() * 0.55);
        int[][] pillar = new int[n][];
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n + door + Math.PI / n;
            int px = (int) Math.round(x + Math.cos(a) * pr), pz = (int) Math.round(z + Math.sin(a) * pr);
            boolean stands = r.next() < 0.72;
            int tall = stands ? 7 : 1 + r.below(4);
            pillar[i] = new int[] {px, pz, stands ? y + 7 : -1};
            if (edge(isle, px, pz) > 0.95) {
                pillar[i][2] = -1;
                continue;
            }
            for (int k = Math.min(y, top(isle, px, pz)); k <= y + tall; k++) out.set(px, k, pz, brick(px, k, pz, s));
        }
        for (int i = 0; i < n; i++) {
            int[] p = pillar[i], q = pillar[(i + 1) % n];
            if (p[2] < 0 || q[2] < 0) continue;
            line(p[0], y + 8, p[1], q[0], y + 8, q[1], 0, 0, Mat.BRICK, out);
        }
        // the jetty: long, narrow, straight out over nothing
        double end = 0;
        while (edge(isle, x + inX * end, z + inZ * end) < 1) end += 0.5;
        int from = 9, to = (int) end + 15;
        for (int i = from; i <= to; i++) {
            for (int w = -2; w <= 2; w++) {
                int jx = (int) Math.round(x + inX * i - inZ * w), jz = (int) Math.round(z + inZ * i + inX * w);
                boolean lost = i > to - 7 && hash(jx, jz, s + 3) < 0.25;
                for (int k = 1; k <= 4; k++) out.set(jx, y + k, jz, null);
                if (!lost) out.set(jx, y, jz, Math.abs(w) == 2 ? brick(jx, y, jz, s) : Mat.PLANK);
                if (Math.abs(w) == 2 && (i - from) % 7 == 3 && !lost) {
                    out.set(jx, y + 1, jz, Mat.FENCE);
                    out.set(jx, y + 2, jz, Mat.LANTERN);
                }
            }
            if ((i - from) % 7 == 3 && i > end) line(x + inX * i, y - 1, z + inZ * i, x + inX * (end - 4), y - 9, z + inZ * (end - 4), 0, 0, Mat.FENCE, out);
        }
        for (int i = 0; i < 3; i++) {
            double d = to + 14 + i * 16;
            out.set((int) Math.round(x + inX * d), y + 4 + i * 3, (int) Math.round(z + inZ * d), Math.abs(inX) > Math.abs(inZ) ? Mat.GALE_X : Mat.GALE_Z);
        }
    }

    private static double wrap(double a) {
        while (a > Math.PI) a -= Math.PI * 2;
        while (a < -Math.PI) a += Math.PI * 2;
        return a;
    }

    /** A tilted, tapering crystal with a lit core and little ones growing on it. */
    private static void spire(Isle isle, int x, int z, double height, Rng r, Sink out) {
        if (edge(isle, x, z) > 0.9) return;
        int y = top(isle, x, z);
        double tilt = 0.25 + r.next() * 0.3, a = r.next() * Math.PI * 2, base = 0.9 + height * 0.11;
        double tx = Math.cos(a) * height * tilt, tz = Math.sin(a) * height * tilt;
        long s = r.bits();
        int n = (int) (height * 1.6) + 3;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, cx = x + tx * t, cy = y - 2 + (height + 2) * t, cz = z + tz * t;
            double rad = base * (t < 0.62 ? 1 : 1 - (t - 0.62) / 0.38);
            int k = (int) Math.ceil(rad);
            for (int dx = -k; dx <= k; dx++) {
                for (int dz = -k; dz <= k; dz++) {
                    double d = Math.abs(dx) * 0.86 + Math.abs(dz) * 0.86; // six-ish sided, not round
                    if (Math.max(d * 0.8, Math.max(Math.abs(dx), Math.abs(dz))) > rad + 0.2) continue;
                    int bx = (int) Math.floor(cx) + dx, by = (int) Math.floor(cy), bz = (int) Math.floor(cz) + dz;
                    double h = hash(bx * 5 + by * 17, bz, s);
                    out.set(bx, by, bz, h < 0.1 ? Mat.CRYSTAL_GLOW : h < 0.16 ? Mat.BUDDING : Mat.AMETHYST);
                }
            }
        }
    }

    private static void crystals(Isle isle, Rng r, Sink out) {
        plants(isle, 0.08, r.bits(), null, out);
        int x = (int) Math.floor(isle.x()), z = (int) Math.floor(isle.z());
        for (int i = 0; i < 46; i++) {
            double a = r.next() * Math.PI * 2, d = isle.radius() * Math.sqrt(r.next()) * 0.9;
            int px = (int) Math.floor(isle.x() + Math.cos(a) * d), pz = (int) Math.floor(isle.z() + Math.sin(a) * d);
            if (edge(isle, px, pz) < 0.9) out.set(px, top(isle, px, pz) + 1, pz, Mat.CLUSTER);
        }
        spire(isle, x, z, 20 + r.next() * 8, r, out);
        int n = 8 + r.below(5);
        for (int i = 0; i < n; i++) {
            double a = i * 2.4 + r.next(), d = 5 + isle.radius() * 0.7 * r.next();
            spire(isle, (int) (x + Math.cos(a) * d), (int) (z + Math.sin(a) * d), 5 + r.next() * 11, r, out);
        }
        // and some growing out of the underside
        for (int i = 0; i < 7; i++) {
            double a = r.next() * Math.PI * 2, d = isle.radius() * 0.6 * r.next(), h = 6 + r.next() * 8;
            double bx = isle.x() + Math.cos(a) * d, bz = isle.z() + Math.sin(a) * d, by = isle.y() - isle.depth() * Math.pow(Math.max(0, 1 - d / isle.radius()), 0.85) * 0.8;
            line(bx, by, bz, bx + Math.cos(a) * h * 0.4, by - h, bz + Math.sin(a) * h * 0.4, 1.5, 0.1, i % 3 == 0 ? Mat.CRYSTAL_GLOW : Mat.AMETHYST, out);
        }
    }

    /**
     * Something very large lay down here, on its back, a very long time ago. The spine is half sunk in the ground and the
     * ribs stand up from it and curl over: a hall you can fly down, from the tail to the skull at the far end.
     */
    private static void rest(Isle isle, Rng r, Sink out) {
        plants(isle, 0.3, r.bits(), null, out);
        double a = r.next() * Math.PI * 2, dx = Math.cos(a), dz = Math.sin(a), sx = -dz, sz = dx;
        Mat along = Math.abs(dx) > Math.abs(dz) ? Mat.BONE_X : Mat.BONE_Z;
        double len = isle.radius() * 0.86;
        double lastX = 0, lastZ = 0, lastY = 0;
        for (int i = 0; i <= 80; i++) {
            double t = i / 80.0, p = (t - 0.5) * 2 * len;
            double curve = Math.sin(t * t * Math.PI * 1.3) * 9; // the tail curls round
            double cx = isle.x() + dx * p + sx * curve, cz = isle.z() + dz * p + sz * curve;
            double cy = edge(isle, cx, cz) < 1 ? top(isle, cx, cz) + 0.6 : lastY - 0.6;
            if (i > 0) {
                double thick = 1.15 - t;
                line(lastX, lastY, lastZ, cx, cy, cz, Math.max(0.1, thick), Math.max(0.1, thick), along, out);
            }
            lastX = cx;
            lastY = cy;
            lastZ = cz;
            if (i >= 11 && i <= 54 && i % 7 == 4) {
                double big = 4.5 + 7.5 * Math.sin((i - 6) / 52.0 * Math.PI);
                for (int side = -1; side <= 1; side += 2) {
                    boolean broken = r.next() < 0.18;
                    double qx = cx, qy = cy, qz = cz;
                    for (int k = 1; k <= (broken ? 6 : 12); k++) {
                        double b = k / 12.0 * Math.PI * 0.86;
                        double ox = Math.sin(b) * big, oy = (1 - Math.cos(b)) * big * 0.72;
                        double nx = cx + sx * ox * side, nz = cz + sz * ox * side, ny = cy + oy;
                        line(qx, qy, qz, nx, ny, nz, 0.6 - k * 0.05, 0.55 - k * 0.05, Mat.BONE_Y, out);
                        qx = nx;
                        qy = ny;
                        qz = nz;
                    }
                }
            }
        }
        // the skull, resting on its jaw and looking outwards: a long snout, a heavy brow, two horns swept back
        double hx = isle.x() - dx * (len - 1), hz = isle.z() - dz * (len - 1);
        double hy = isle.y() + 1;
        for (int f = -11; f <= 5; f++) { // f runs from the nose (-11) to the back of the skull (5)
            double t = (f + 11) / 16.0;
            double wide = 1.6 + 3.2 * Math.pow(Math.min(1, t * 1.25), 1.4), tall = 1.7 + 4.2 * Math.pow(Math.min(1, t * 1.15), 1.8);
            for (int w = -5; w <= 5; w++) {
                for (int h = -2; h <= 6; h++) {
                    if (Math.abs(w) > wide || h > tall || Math.abs(w) > wide - 1 && h > tall - 1) continue;
                    boolean mouth = h == 0 && f < 1;
                    boolean tooth = mouth && Math.abs(w) > wide - 1 && f % 2 == 0;
                    boolean hollow = f > -1 && f < 5 && h > 0 && h < tall - 1.2 && Math.abs(w) < wide - 1;
                    boolean eye = f >= 0 && f <= 2 && h >= 2 && h <= 4 && Math.abs(w) > wide - 1.6;
                    boolean nostril = f == -9 && h > tall - 1 && Math.abs(w) == 1;
                    if (mouth && !tooth || hollow || eye || nostril) continue;
                    out.set((int) Math.round(hx + dx * f + sx * w), (int) Math.round(hy + h), (int) Math.round(hz + dz * f + sz * w), along);
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) { // and still a pale light behind the eyes
            line(hx + dx * 3 + sx * 3.4 * side, hy + 5, hz + dz * 3 + sz * 3.4 * side, hx + dx * 9 + sx * 6.5 * side, hy + 9, hz + dz * 9 + sz * 6.5 * side, 1.1, 0.6, along, out);
            line(hx + dx * 9 + sx * 6.5 * side, hy + 9, hz + dz * 9 + sz * 6.5 * side, hx + dx * 14 + sx * 6 * side, hy + 14, hz + dz * 14 + sz * 6 * side, 0.6, 0.1, along, out);
            out.set((int) Math.round(hx + dx * 1.5 + sx * 2 * side), (int) Math.round(hy + 2.5), (int) Math.round(hz + dz * 1.5 + sz * 2 * side), Mat.SKULL_EYE);
        }
        int cx = (int) Math.round(isle.x() + sx * 5), cz = (int) Math.round(isle.z() + sz * 5);
        out.set(cx, top(isle, cx, cz) + 1, cz, Mat.CHEST_RUIN);
    }

    private static void nest(Isle isle, Rng r, Sink out) {
        int x = (int) Math.floor(isle.x()), z = (int) Math.floor(isle.z()), y = top(isle, x, z);
        long s = r.bits();
        plants(isle, 0.25, r.bits(), (px, pz) -> Math.hypot(px - x, pz - z) > 8, out);
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                double d = Math.hypot(dx, dz);
                if (d > 7.6) continue;
                for (int k = top(isle, x + dx, z + dz) + 1; k < y; k++) out.set(x + dx, k, z + dz, Mat.DIRT);
                for (int k = y + 1; k <= y + 5; k++) out.set(x + dx, k, z + dz, null);
                out.set(x + dx, y, z + dz, d < 4.6 ? Mat.NEST_BED : Mat.NEST_WALL);
                if (d < 5) continue;
                int tall = 1 + (int) (hash(x + dx, z + dz, s) * 2.4) + (d > 6 ? 1 : 0);
                for (int k = 1; k <= tall; k++) out.set(x + dx, y + k, z + dz, Mat.NEST_WALL);
            }
        }
        // long branches sticking out of the weave
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + r.next() * 0.4, l = 3 + r.next() * 4;
            line(x + Math.cos(a) * 6, y + 1 + r.next() * 2, z + Math.sin(a) * 6, x + Math.cos(a + 0.5) * (6 + l), y + 2 + r.next() * 4, z + Math.sin(a + 0.5) * (6 + l), 0, 0, Mat.NEST_WALL, out);
        }
        out.set(x, y + 1, z, Mat.EGG);
        out.set(x + 1, y + 1, z + 1, Mat.EGG);
        if (r.next() < 0.5) out.set(x - 1, y + 1, z + 1, Mat.EGG);
        out.set(x - 3, y + 1, z - 1, Mat.CHEST_NEST);
        out.set(x + 3, y + 1, z - 2, Mat.MOTHER);
        tree(isle, x - (int) (isle.radius() * 0.7), z, 5, 3, r, out);
    }

    // ================================================================ dice and noise

    static long mix(long s, long a, long b) {
        long h = s * 0x9E3779B97F4A7C15L + a * 0xC2B2AE3D27D4EB4FL + b * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 32)) * 0xD6E8FEB86659FD93L;
        h = (h ^ (h >>> 32)) * 0xD6E8FEB86659FD93L;
        return h ^ (h >>> 32);
    }

    static double hash(long x, long z, long seed) {
        return (mix(seed, x, z) >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise, 0 to 1. */
    static double noise(double x, double z, long seed) {
        long xi = (long) Math.floor(x), zi = (long) Math.floor(z);
        double fx = x - xi, fz = z - zi;
        fx = fx * fx * (3 - 2 * fx);
        fz = fz * fz * (3 - 2 * fz);
        double a = hash(xi, zi, seed), b = hash(xi + 1, zi, seed), c = hash(xi, zi + 1, seed), d = hash(xi + 1, zi + 1, seed);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    /** A tiny random number generator, the same on every machine and every Java. */
    static final class Rng {
        private long state;

        Rng(long seed) {
            this.state = seed;
        }

        long bits() {
            return mix(this.state += 0x9E3779B97F4A7C15L, 1, 2);
        }

        double next() {
            return (this.bits() >>> 11) * 0x1.0p-53;
        }

        int below(int n) {
            return (int) (this.next() * n);
        }

        int between(int lo, int hi) {
            return lo + this.below(hi - lo + 1);
        }
    }
}
