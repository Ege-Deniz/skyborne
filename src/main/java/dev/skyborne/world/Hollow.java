package dev.skyborne.world;

import java.util.ArrayList;
import java.util.List;

/**
 * The shape of the Hollow: one enormous cavern under the world where dragons went when there was nowhere else to go. Like
 * {@link Isles} this is plain maths with no Minecraft in it, so tools/preview_hollow.py can draw it on its own.
 *
 * It is the same place in every world. A lake, a crystal as thick as a tower standing in the middle of it, islands that
 * hang in the air on nothing, falls that come off them, nine ledges for nine kinds of dragon, and one hole in the roof that
 * lets the day in. Y runs from 0 to 255; the middle of everything is x 0, z 0.
 */
public final class Hollow {
    public static final int HEIGHT = 256, LAKE = 48, RADIUS = 186;
    /** Where the day comes in. */
    public static final int SHAFT_X = 92, SHAFT_Z = -72, SHAFT_R = 13;
    /** Where you arrive, looking down the old causeway at the crystal. */
    public static final int GATE_X = 0, GATE_Z = 132, GATE_Y = 61;
    /** A ring of stone at the back of the meadow, and home on the other side of it. */
    public static final int ARCH_Z = 145, ARCH_Y = 68;
    /** The shore of the middle island, where something has been lying for a very long time. */
    public static final int LAIR_X = 0, LAIR_Z = 28, LAIR_Y = 53;
    /** It lies along the shore with its back to the crystal, so this is the way it faces. */
    public static final float LAIR_YAW = -90F;
    private static final long SEED = 0x5C1BE7L;

    public enum Mat {
        AIR, BEDROCK, ROCK, ROCK_PALE, SKYSTONE, MOSS, TURF, SOIL, SAND, WATER, FALL,
        CRYSTAL, CORE, STAR, SPIKE, VINE, VINE_LIT, ROOT, SPORE, GRASS, FERN, FLOWER, FLOWER_LIT, LILY, REED,
        STEM, CAP, CAP_LIT, LOG, LEAF, PETALS, BRICK, BRICK_OLD, SLAB, LANTERN, NEST, BED, BONE
    }

    private record Isle(double x, double z, double y, double r, double depth, boolean fall) {}

    /** A thick line from a to b, tapering; or, when a and b are the same, a squashed ball. */
    private record Limb(double ax, double ay, double az, double bx, double by, double bz, double ra, double rb, double squash, Mat mat, Mat inside) {}

    private static final List<Isle> ISLES = new ArrayList<>();
    private static final List<Limb> LIMBS = new ArrayList<>();
    /** Nine ledges, in the order of the species. */
    private static final double[][] LEDGES = new double[9][];

    static {
        Isles.Rng r = new Isles.Rng(SEED);
        // ---- islands on nothing, in a loose spiral up towards the light
        for (int i = 0; i < 13; i++) {
            double a = i * 2.2 + r.next() * 0.5, d = 66 + (i * 37 % 60) + r.next() * 8, y = 84 + i * 7.6 + r.next() * 6;
            if (Math.hypot(Math.cos(a) * d - SHAFT_X, Math.sin(a) * d - SHAFT_Z) < 34) d -= 40;
            double size = 9 + r.next() * 9;
            ISLES.add(new Isle(Math.cos(a) * d, Math.sin(a) * d, y, size, size * (0.9 + r.next() * 0.6), i % 2 == 0));
        }
        // ---- the crystal, and the smaller ones leaning on it
        limb(0, 38, 0, 0, 146, 0, 12.5, 10, Mat.CRYSTAL, Mat.CORE);
        limb(0, 146, 0, 0, 240, 0, 10, 17, Mat.CRYSTAL, Mat.CORE);
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI * 2 / 9 + r.next() * 0.4, lean = 0.3 + r.next() * 0.75, len = 26 + r.next() * 42;
            if (Math.sin(a) > 0.55) len *= 0.45; // leave room for the one who sleeps there
            limb(Math.cos(a) * 9, 42, Math.sin(a) * 9, Math.cos(a) * (9 + len * lean), 42 + len, Math.sin(a) * (9 + len * lean), 5.2, 0.6, Mat.CRYSTAL, Mat.CORE);
        }
        for (int i = 0; i < 26; i++) { // and more of it hanging from the roof
            double a = r.next() * Math.PI * 2, d = 24 + r.next() * 130;
            if (Math.hypot(Math.cos(a) * d - SHAFT_X, Math.sin(a) * d - SHAFT_Z) < SHAFT_R + 9) continue;
            double top = roof(Math.cos(a) * d, Math.sin(a) * d) + 4, len = 12 + r.next() * 26;
            limb(Math.cos(a) * d, top, Math.sin(a) * d, Math.cos(a) * d + (r.next() - 0.5) * 10, top - len, Math.sin(a) * d + (r.next() - 0.5) * 10, 3.4, 0.5,
                    i % 3 == 0 ? Mat.CRYSTAL : Mat.SPIKE, i % 3 == 0 ? Mat.CORE : Mat.SPIKE);
        }
        // ---- one very old blossom tree, standing in the only sunlight there is
        double ty = floor(SHAFT_X, SHAFT_Z);
        limb(SHAFT_X, ty - 3, SHAFT_Z, SHAFT_X - 2, ty + 15, SHAFT_Z + 1, 2.6, 1.7, Mat.LOG, Mat.LOG);
        for (int i = 0; i < 7; i++) {
            double a = i * 0.9 + r.next() * 0.4, len = 8 + r.next() * 6, up = 5 + r.next() * 8;
            double ex = SHAFT_X - 2 + Math.cos(a) * len, ez = SHAFT_Z + 1 + Math.sin(a) * len, ey = ty + 13 + up;
            limb(SHAFT_X - 2, ty + 11 + r.next() * 4, SHAFT_Z + 1, ex, ey, ez, 1.2, 0.7, Mat.LOG, Mat.LOG);
            ball(ex, ey + 1.5, ez, 5.5 + r.next() * 2, 0.62, Mat.LEAF);
        }
        // ---- giant glowing caps along the shore, and some on the islands
        for (int i = 0; i < 34; i++) {
            double a = r.next() * Math.PI * 2, d = 128 + r.next() * 42, x = Math.cos(a) * d, z = Math.sin(a) * d;
            if (Math.abs(x) < 20 && z > 0 || Math.hypot(x - SHAFT_X, z - SHAFT_Z) < 24) continue;
            cap(r, x, floor(x, z), z, 7 + r.next() * 15);
        }
        for (Isle isle : ISLES) {
            if (r.next() < 0.6) cap(r, isle.x + (r.next() - 0.5) * isle.r * 0.7, isle.y + 1, isle.z + (r.next() - 0.5) * isle.r * 0.7, 5 + r.next() * 7);
        }
        // ---- nine ledges in the wall
        for (int i = 0; i < 9; i++) {
            double a = Math.PI / 2 + (i + 0.5) * Math.PI * 2 / 9, y = 74 + (i * 4 % 9) * 8;
            double d = wall(a, y) + 3;
            LEDGES[i] = new double[] {Math.cos(a) * d, y, Math.sin(a) * d};
        }
        // ---- the bones of somebody who never left
        for (int i = 0; i < 8; i++) {
            double x = -84 - i * 4.2, z = 92 - i * 1.6, y = floor(x, z) - 1, h = 9 - Math.abs(i - 3) * 1.3;
            for (int s = -1; s <= 1; s += 2) {
                limb(x, y, z + s * 5.5, x, y + h, z + s * 4.6, 0.8, 0.7, Mat.BONE, Mat.BONE);
                limb(x, y + h, z + s * 4.6, x, y + h + 2, z, 0.7, 0.7, Mat.BONE, Mat.BONE);
            }
        }
    }

    private Hollow() {}

    private static void limb(double ax, double ay, double az, double bx, double by, double bz, double ra, double rb, Mat mat, Mat inside) {
        LIMBS.add(new Limb(ax, ay, az, bx, by, bz, ra, rb, 1, mat, inside));
    }

    private static void ball(double x, double y, double z, double r, double squash, Mat mat) {
        LIMBS.add(new Limb(x, y, z, x, y, z, r, r, squash, mat, mat));
    }

    private static void cap(Isles.Rng r, double x, double y, double z, double tall) {
        double bend = (r.next() - 0.5) * tall * 0.3, width = tall * 0.42 + 1.5;
        limb(x, y - 2, z, x + bend, y + tall, z, tall * 0.07 + 0.6, tall * 0.05 + 0.5, Mat.STEM, Mat.STEM);
        ball(x + bend, y + tall + 0.5, z, width, 0.42, Mat.CAP);
    }

    // ================================================================ the cavern

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    /** How far the wall is from the middle, in some direction. It leans in towards the roof. */
    private static double wall(double angle, double y) {
        double u = (Math.cos(angle) + 2) * 3, v = (Math.sin(angle) + 2) * 3;
        double base = RADIUS - 20 + Isles.noise(u, v, SEED + 1) * 34;
        double k = Math.max(0, (y - 70) / (236 - 70));
        double strata = (Isles.noise(y * 0.13, angle * 3, SEED + 2) - 0.5) * 9;
        return base * Math.sqrt(Math.max(0, 1 - k * k)) + strata;
    }

    private static double roof(double x, double z) {
        double d = Math.hypot(x, z) / (RADIUS + 6);
        return 60 + 176 * Math.sqrt(Math.max(0, 1 - d * d)) + (Isles.noise(x * 0.06, z * 0.06, SEED + 3) - 0.5) * 16 + (Isles.noise(x * 0.2, z * 0.2, SEED + 4) - 0.5) * 6;
    }

    /** The ground: lake bed, shore, the island in the middle, the meadow you arrive on, and the garden under the light. */
    static double floor(double x, double z) {
        double d = Math.hypot(x, z);
        double bed = 34 + Isles.noise(x * 0.05, z * 0.05, SEED + 5) * 9;
        double shore = bed + 26 * smooth((d - 108) / 34) + Math.max(0, d - 140) * 0.42 + (Isles.noise(x * 0.04, z * 0.04, SEED + 6) - 0.4) * 9 * smooth((d - 116) / 20);
        double y = shore;
        y = Math.max(y, 54.5 - 19 * smooth((Math.hypot(x, (z - 9) * 0.86) - 22) / 24)); // the middle island
        y = blend(y, GATE_Y - 0.5 + (Isles.noise(x * 0.09, z * 0.09, SEED + 7) - 0.5) * 1.6, 1 - smooth((Math.hypot(x, z - GATE_Z) - 15) / 18));
        y = blend(y, 60.5 + (Isles.noise(x * 0.1, z * 0.1, SEED + 8) - 0.5) * 2, 1 - smooth((Math.hypot(x - SHAFT_X, z - SHAFT_Z) - 17) / 16));
        return y;
    }

    private static double blend(double a, double b, double k) {
        return a + (b - a) * k;
    }

    public static double[] ledge(int species) {
        return LEDGES[Math.floorMod(species, 9)];
    }

    /** True where there is open air to fly in. */
    public static boolean open(double x, double y, double z) {
        return Math.hypot(x, z) < wall(Math.atan2(z, x), y) - 4 && y < roof(x, z) - 4 && y > Math.max(LAKE, floor(x, z)) + 2;
    }

    /** One column of the world, from bedrock up. {@code out} must be 256 long. */
    public static void column(int x, int z, Mat[] out) {
        double d = Math.hypot(x, z), angle = Math.atan2(z, x);
        double floor = floor(x, z), roof = roof(x, z);
        int ground = (int) Math.floor(floor);
        boolean shaft = Math.hypot(x - SHAFT_X, z - SHAFT_Z) < SHAFT_R + (Isles.noise(x * 0.25, z * 0.25, SEED + 9) - 0.5) * 4;
        double deep = Isles.noise(x * 0.03, z * 0.03, SEED + 10);
        for (int y = 0; y < HEIGHT; y++) {
            boolean inside = d < RADIUS + 40 && d < wall(angle, y) && y < roof;
            if (shaft && y > 90) inside = true;
            Mat m;
            if (y == 0 || y == HEIGHT - 1 && !shaft) m = Mat.BEDROCK;
            else if (!inside || y <= ground) {
                double band = Isles.noise(y * 0.21 + deep * 7, 3, SEED + 11);
                m = band > 0.74 ? Mat.SKYSTONE : band > 0.42 ? Mat.ROCK_PALE : Mat.ROCK;
                if (inside) {
                    boolean wet = ground <= LAKE + 1;
                    if (y == ground) m = wet ? Mat.SAND : Isles.noise(x * 0.11, z * 0.11, SEED + 12) > 0.42 ? Mat.MOSS : Mat.TURF;
                    else if (y > ground - 3) m = wet ? Mat.SAND : Mat.SOIL;
                }
            } else m = y <= LAKE ? Mat.WATER : Mat.AIR;
            out[y] = m;
        }
        if (d > RADIUS + 40) return;

        for (Isle isle : ISLES) isle(isle, x, z, out);
        for (Limb l : LIMBS) limb(l, x, z, out);
        ledges(x, z, out);
        causeway(x, z, out);
        arch(x, z, out);
        dress(x, z, ground, out);
    }

    private static void isle(Isle isle, int x, int z, Mat[] out) {
        double dx = x - isle.x, dz = z - isle.z, d = Math.hypot(dx, dz);
        double edge = isle.r * (0.78 + 0.44 * Isles.noise(Math.atan2(dz, dx) * 1.5 + 9, isle.y, SEED + 13));
        if (d < edge) {
            double t = d / edge;
            int top = (int) Math.floor(isle.y + (1 - t) * 1.8 + Isles.noise(x * 0.2, z * 0.2, SEED + 14) * 1.4);
            int low = (int) Math.floor(isle.y - isle.depth * Math.pow(1 - t, 0.65) - Isles.noise(x * 0.35, z * 0.35, SEED + 15) * 5 * (1 - t) - 1);
            for (int y = Math.max(1, low); y <= Math.min(HEIGHT - 2, top); y++) out[y] = y == top ? Mat.TURF : y > top - 3 ? Mat.SOIL : Isles.hash(x * 31L + y, z, SEED) > 0.7 ? Mat.ROCK_PALE : Mat.SKYSTONE;
        }
        // a fall off the side that faces the middle, all the way down to the lake
        if (!isle.fall) return;
        double a = Math.atan2(-isle.z, -isle.x);
        int fx = (int) Math.round(isle.x + Math.cos(a) * isle.r * 1.12), fz = (int) Math.round(isle.z + Math.sin(a) * isle.r * 1.12);
        if (Math.abs(x - fx) > (isle.r > 13 ? 1 : 0) || Math.abs(z - fz) > (isle.r > 13 ? 1 : 0)) return;
        int from = (int) Math.floor(isle.y);
        for (int y = Math.min(HEIGHT - 2, from); y > LAKE && (out[y] == Mat.AIR || y > from - 2); y--) out[y] = y == from ? Mat.WATER : Mat.FALL;
    }

    private static void limb(Limb l, int x, int z, Mat[] out) {
        double grow = Math.max(l.ra, l.rb) + 1;
        if (x < Math.min(l.ax, l.bx) - grow || x > Math.max(l.ax, l.bx) + grow || z < Math.min(l.az, l.bz) - grow || z > Math.max(l.az, l.bz) + grow) return;
        int lo = Math.max(1, (int) Math.floor(Math.min(l.ay, l.by) - grow)), hi = Math.min(HEIGHT - 2, (int) Math.ceil(Math.max(l.ay, l.by) + grow));
        double vx = l.bx - l.ax, vy = l.by - l.ay, vz = l.bz - l.az, len = vx * vx + vy * vy + vz * vz;
        for (int y = lo; y <= hi; y++) {
            double px = x - l.ax, py = (y - l.ay) / l.squash, pz = z - l.az, t = len == 0 ? 0 : Math.max(0, Math.min(1, (px * vx + py * vy + pz * vz) / len));
            double dx = px - vx * t, dy = py - vy * t, dz = pz - vz * t, r = l.ra + (l.rb - l.ra) * t;
            double dist;
            if (l.mat == Mat.CRYSTAL && len > 0) { // six-sided, not round
                double b = Math.atan2(dz, dx), k = Math.cos(Math.floorMod((int) Math.floor(b / (Math.PI / 3)), 6) * Math.PI / 3 + Math.PI / 6 - b);
                dist = Math.hypot(Math.hypot(dx, dz) * k * 1.08, dy);
            } else dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > r) continue;
            if (l.mat == Mat.LEAF && (dist > r - 1.4 && Isles.hash(x * 7L + y * 131L, z, SEED) < 0.35 || out[y] == Mat.LOG)) continue;
            if (l.mat == Mat.CAP) { // a dome: hollow underneath, lit from below
                if (y < l.ay - 0.5) continue;
                out[y] = y < l.ay + 0.6 && dist < r - 1.2 && Isles.hash(x, z * 17L, SEED) < 0.5 ? Mat.CAP_LIT : Mat.CAP;
                continue;
            }
            boolean vein = l.mat == Mat.CRYSTAL && Isles.noise(x * 0.35 + y * 0.09, z * 0.35 - y * 0.05, SEED + 30) > 0.8;
            out[y] = dist > r - 1.3 && !vein ? l.mat : l.inside;
        }
    }

    private static void ledges(int x, int z, Mat[] out) {
        for (double[] at : LEDGES) {
            double d = Math.hypot(x - at[0], z - at[2]);
            if (d > 11) continue;
            int y0 = (int) at[1];
            for (int y = y0; y < y0 + 11; y++) if (Math.hypot(d, (y - y0) * 1.05) < 10.6 + Isles.noise(x * 0.4, y * 0.4 + z * 0.3, SEED + 16)) out[y] = Mat.AIR;
            if (d < 8.8) {
                for (int y = y0 - 1; y > y0 - 6 && d < 9.5 - (y0 - y) * 1.1; y--) out[y] = y == y0 - 1 ? d < 3.4 ? Mat.BED : Mat.MOSS : Mat.SKYSTONE;
                if (d >= 3.4 && d < 4.5) out[y0] = Mat.NEST;
                if (d >= 7.6 && Isles.hash(x, z, SEED + 17) < 0.12) out[y0] = Mat.CRYSTAL;
            }
        }
    }

    /** The road the first riders built out to the crystal. Not all of it is still there. */
    private static void causeway(int x, int z, Mat[] out) {
        int ax = Math.abs(x);
        if (ax > 4 || z < 40 || z > 122) return;
        int y = z > 106 ? 52 + (z - 106) / 2 : 52;
        double gone = Isles.noise(z * 0.14, 7, SEED + 18) + (ax == 3 ? 0.1 : 0) + Isles.hash(x, z, SEED + 19) * 0.12;
        boolean pier = z % 12 < 3 && ax <= 2;
        if (gone < 0.79 && ax <= 3) {
            for (int up = 1; up <= 6; up++) if (out[y + up] != Mat.AIR) out[y + up] = Mat.AIR;
            out[y] = ax == 3 ? Mat.BRICK : Isles.hash(x, z, SEED + 20) < 0.45 ? Mat.BRICK_OLD : Mat.BRICK;
            out[y - 1] = Mat.BRICK;
            if (ax == 3 && z % 12 == 1) {
                out[y + 1] = Mat.BRICK;
                out[y + 2] = Mat.BRICK_OLD;
                if (Isles.hash(x, z, SEED + 21) < 0.6) out[y + 3] = Mat.LANTERN;
            } else if (ax == 3 && Isles.hash(x, z, SEED + 22) < 0.5) out[y + 1] = Mat.SLAB;
        }
        if (pier) for (int d = y - 1; d > 2 && (out[d] == Mat.WATER || out[d] == Mat.AIR || d == y - 1); d--) out[d] = Isles.hash(x + d, z, SEED) < 0.4 ? Mat.BRICK_OLD : Mat.BRICK;
    }

    /** The way home: a ring of old stone standing at the back of the meadow. */
    private static void arch(int x, int z, Mat[] out) {
        if (Math.abs(z - ARCH_Z) > 1 || Math.abs(x) > 11) return;
        for (int y = ARCH_Y - 11; y <= ARCH_Y + 11; y++) {
            double d = Math.hypot(x, y - ARCH_Y);
            if (d >= 7.6 && d < 9.8) out[y] = Isles.hash(x * 13L + y, z, SEED + 31) < 0.4 ? Mat.BRICK_OLD : Mat.BRICK;
            else if (d < 7.6 && y > GATE_Y) out[y] = Mat.AIR;
        }
        if (Math.abs(x) == 0 && z == ARCH_Z) out[ARCH_Y + 10] = Mat.CRYSTAL;
    }

    /** Everything small: what grows on top of things and what hangs underneath them. */
    private static void dress(int x, int z, int ground, Mat[] out) {
        double wild = Isles.noise(x * 0.07, z * 0.07, SEED + 23);
        for (int y = 2; y < HEIGHT - 2; y++) {
            Mat m = out[y];
            if (out[y + 1] == Mat.AIR && (m == Mat.TURF || m == Mat.MOSS)) {
                double h = Isles.hash(x, z * 3L + y, SEED + 24);
                boolean light = Math.hypot(x - SHAFT_X, z - SHAFT_Z) < 21;
                if (light && h < 0.34) out[y + 1] = Mat.PETALS;
                else if (h < 0.10 + wild * 0.16) out[y + 1] = Mat.GRASS;
                else if (h < 0.16 + wild * 0.18) out[y + 1] = Mat.FERN;
                else if (h > 0.985) out[y + 1] = Mat.FLOWER_LIT;
                else if (h > 0.95) out[y + 1] = Mat.FLOWER;
            }
            if (m == Mat.WATER && y == LAKE && out[y + 1] == Mat.AIR) {
                double h = Isles.hash(x, z, SEED + 25);
                if (ground > LAKE - 7 && h < 0.05) out[y + 1] = Mat.LILY;
            }
            // under a roof or an island
            if (m == Mat.AIR && out[y + 1] != Mat.AIR && out[y + 1] != Mat.WATER && out[y + 1] != Mat.FALL && y > LAKE + 6) {
                Mat above = out[y + 1];
                boolean rock = above == Mat.ROCK || above == Mat.ROCK_PALE || above == Mat.SKYSTONE;
                double h = Isles.hash(x * 5L + y, z, SEED + 26);
                if (rock && h < 0.007) out[y + 1] = Mat.STAR; // the stars down here
                else if (rock && h < 0.010 + 0.34 * Math.max(0, Isles.noise(x * 0.09, z * 0.09 + y * 0.01, SEED + 29) - 0.66) || above == Mat.LEAF && h < 0.06) { // in curtains
                    int len = 3 + (int) (Isles.hash(x, z + 9L * y, SEED + 27) * (rock ? 17 : 6));
                    for (int k = 0; k < len && out[y - k] == Mat.AIR && y - k > LAKE + 3; k++) out[y - k] = Isles.hash(x + k, z, SEED + 28) < 0.16 || k == len - 1 ? Mat.VINE_LIT : Mat.VINE;
                    // whichever was last is the tip; the block states sort that out
                } else if (rock && h > 0.996) out[y] = Mat.SPORE;
                else if (rock && h > 0.985) {
                    for (int k = 0; k < 2 + (int) (h * 1000) % 4 && out[y - k] == Mat.AIR; k++) out[y - k] = Mat.ROOT;
                }
            }
        }
    }
}
