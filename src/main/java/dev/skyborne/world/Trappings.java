package dev.skyborne.world;

/**
 * What the trappers build: the snares they leave in the woods, the camps they work from, and the ships they came in. Plain
 * maths again, drawn around 0, 0, 0 (the ground, or the deck of a ship), so tools/preview_trappings.py can show them.
 */
public final class Trappings {
    public enum Mat {
        AIR, PLANK, PLANK_DARK, LOG_X, LOG_Y, LOG_Z, FENCE, SLAB, TRAPDOOR, WOOL, WOOL_DARK, WOOL_LIGHT, CARPET, ROPE, BARS, LANTERN, LANTERN_HUNG, FIRE, STONE,
        BARREL, CHEST, HAY, PATH, CRATE, ANVIL, BURNER, LADDER, SPIKE,
        /** Somebody stands here. */
        TRAPPER, CAPTAIN,
        /** Somebody is tied down here. */
        DRAGON
    }

    public interface Sink {
        void set(int x, int y, int z, Mat mat);
    }

    private Trappings() {}

    private static void box(int x0, int y0, int z0, int x1, int y1, int z1, Mat m, Sink out) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) out.set(x, y, z, m);
    }

    // ================================================================ a snare in the woods

    /** Three stakes, a cut clearing, a net gone tight, and something very unhappy in the middle. */
    public static void snare(long seed, Sink out) {
        Isles.Rng r = new Isles.Rng(seed);
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            double d = Math.hypot(x, z);
            if (d > 5.3) continue;
            for (int y = 0; y <= 5; y++) out.set(x, y, z, Mat.AIR);
            if (r.next() < 0.75 - d * 0.1) out.set(x, -1, z, Mat.PATH);
        }
        double turn = r.next() * Math.PI;
        for (int i = 0; i < 4; i++) {
            double a = turn + i * Math.PI / 2;
            int x = (int) Math.round(Math.cos(a) * 4.4), z = (int) Math.round(Math.sin(a) * 4.4);
            box(x, 0, z, x, 2, z, Mat.LOG_Y, out);
            out.set(x, 3, z, Mat.FENCE);
            // the rope runs from the top of the stake down towards the middle
            for (int k = 1; k <= 2; k++) out.set((int) Math.round(Math.cos(a) * (4.4 - k)), 3 - k, (int) Math.round(Math.sin(a) * (4.4 - k)), Mat.ROPE);
        }
        double a = turn + 0.8;
        out.set((int) Math.round(Math.cos(a) * 4.6), 0, (int) Math.round(Math.sin(a) * 4.6), Mat.CRATE);
        out.set(0, 0, 0, Mat.DRAGON);
    }

    // ================================================================ a camp

    public static void camp(long seed, Sink out) {
        Isles.Rng r = new Isles.Rng(seed);
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            double d = Math.hypot(x, z), edge = 13.2 + Isles.noise(x * 0.3, z * 0.3, seed) * 1.6;
            if (d > edge) continue;
            for (int y = 0; y <= 9; y++) out.set(x, y, z, Mat.AIR);
            if (Isles.hash(x, z, seed) < 0.8 - d * 0.035) out.set(x, -1, z, Mat.PATH);
            // a ring of sharpened stakes, leaning out, with a gap to walk in by
            if (d > edge - 1.1 && Math.abs(Math.atan2(z, x)) > 0.35 && Isles.hash(x, z, seed + 1) < 0.62) {
                box(x, 0, z, x, 1 + (int) (Isles.hash(x, z, seed + 2) * 3), z, Mat.LOG_Y, out);
            }
        }
        out.set(0, 0, 0, Mat.FIRE);
        for (int[] p : new int[][] {{2, 0}, {-2, 0}, {0, 2}, {0, -2}}) out.set(p[0], 0, p[1], r.next() < 0.7 ? Mat.LOG_X : Mat.HAY);
        tent(-7, 6, true, Mat.WOOL, out);
        tent(-7, -7, true, Mat.WOOL_DARK, out);
        cage(5, -8, 3, out);
        out.set(5, 0, -8, Mat.DRAGON);
        if (r.next() < 0.5) {
            cage(5, 8, 3, out);
            out.set(5, 0, 8, Mat.DRAGON);
        } else {
            box(4, 0, 7, 6, 0, 8, Mat.CRATE, out);
            box(4, 1, 7, 5, 1, 7, Mat.BARREL, out);
        }
        // a lookout
        for (int[] p : new int[][] {{8, -2}, {11, -2}, {8, 1}, {11, 1}}) box(p[0], 0, p[1], p[0], 6, p[1], Mat.LOG_Y, out);
        box(8, 6, -2, 11, 6, 1, Mat.PLANK, out);
        box(8, 7, -2, 11, 7, 1, Mat.FENCE, out);
        box(9, 7, -1, 10, 7, 0, Mat.AIR, out);
        for (int y = 0; y <= 6; y++) out.set(9, y, 2, Mat.LADDER);
        out.set(9, 7, 1, Mat.AIR);
        out.set(8, 8, -2, Mat.LANTERN);
        out.set(10, 7, 0, Mat.TRAPPER);
        out.set(-4, 0, 0, Mat.CHEST);
        out.set(-4, 0, 1, Mat.BARREL);
        out.set(-3, 0, -3, Mat.ANVIL);
        out.set(2, 0, 4, Mat.TRAPPER);
        out.set(-3, 0, 3, Mat.TRAPPER);
        if (r.next() < 0.6) out.set(3, 0, -4, Mat.TRAPPER);
    }

    private static void tent(int cx, int cz, boolean alongX, Mat cloth, Sink out) {
        for (int i = -3; i <= 3; i++) for (int k = 0; k <= 3; k++) {
            int y = 3 - k;
            for (int s = -1; s <= 1; s += 2) out.set(alongX ? cx + i : cx + s * k, y, alongX ? cz + s * k : cz + i, k == 0 ? Mat.LOG_X : i % 3 == 0 ? Mat.WOOL_LIGHT : cloth);
        }
        out.set(cx - 2, 0, cz, Mat.HAY);
        out.set(cx - 1, 0, cz, Mat.CARPET);
        out.set(cx - 3, 0, cz, Mat.CRATE);
        out.set(cx, 2, cz, Mat.LANTERN_HUNG);
    }

    private static void cage(int cx, int cz, int r, Sink out) {
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            boolean edge = Math.abs(x) == r || Math.abs(z) == r, corner = Math.abs(x) == r && Math.abs(z) == r;
            if (edge) for (int y = 0; y <= 3; y++) out.set(cx + x, y, cz + z, corner ? Mat.LOG_Y : Mat.BARS);
            out.set(cx + x, -1, cz + z, Mat.HAY);
            if (corner || x == 0 || z == 0) out.set(cx + x, 4, cz + z, edge ? Mat.PLANK_DARK : Mat.FENCE);
        }
        out.set(cx, 0, cz - r, Mat.AIR); // the door's been left open; the ropes are what hold it
        out.set(cx, 1, cz - r, Mat.AIR);
        out.set(cx, 2, cz - r, Mat.AIR);
        out.set(cx - 1, 0, cz - r, Mat.AIR);
        out.set(cx - 1, 1, cz - r, Mat.AIR);
        out.set(cx - 1, 2, cz - r, Mat.AIR);
    }

    // ================================================================ a ship that hangs from the sky

    /** Half the width of the hull at some point along it (-20 is the stern, 21 the bow). */
    private static double beam(double x) {
        double t = (x + 20) / 41;
        return t < 0.5 ? 3.6 + 1.9 * Math.sin(t * Math.PI) : 5.5 * Math.pow(Math.max(0, 1 - Math.pow((t - 0.5) * 2, 2.4)), 0.75);
    }

    /** Up to 42 long and 17 wide. Zero is the middle of the main deck; the keel is seven below, the envelope tops out near forty. */
    public static void ship(long seed, Sink out) {
        // ---- the hull
        for (int x = -20; x <= 21; x++) {
            double half = beam(x), t = (x + 20) / 41.0;
            int sheer = (int) Math.round(3.2 * Math.pow(Math.abs(t - 0.45) * 1.9, 2.2)); // it sweeps up at both ends
            for (int y = -7; y <= 0; y++) {
                double k = (y + 7) / 7.0, w = half * Math.pow(k * 0.94 + 0.06, 0.55);
                int yy = y + sheer;
                for (int z = -7; z <= 7; z++) {
                    double a = Math.abs(z);
                    if (a > w + 0.2) continue;
                    boolean skin = a > w - 1.0 || y == -7 || x == -20 || beam(x + 1) * Math.pow(k * 0.94 + 0.06, 0.55) < a;
                    if (y == 0) out.set(x, yy, z, skin ? Mat.PLANK_DARK : Mat.PLANK);
                    else if (skin) out.set(x, yy, z, y == -1 || y == -4 ? Mat.PLANK_DARK : Mat.PLANK);
                    else out.set(x, yy, z, Mat.AIR);
                }
            }
            // rails, and a keel
            int rail = (int) Math.floor(half + 0.2);
            if (half > 0.8) for (int s = -1; s <= 1; s += 2) out.set(x, 1 + sheer, s * rail, (x + 20) % 5 == 0 ? Mat.LOG_Y : Mat.FENCE);
            out.set(x, -8 + sheer, 0, Mat.LOG_X);
        }
        for (int i = 0; i < 3; i++) out.set(22 + i, 5 + i / 2, 0, Mat.LOG_X); // bowsprit: no longer than this, or it leaves the ground worldgen may touch
        out.set(24, 5, 0, Mat.LANTERN_HUNG);

        // ---- the cabin aft, with the wheel on its roof
        box(-19, 2, -3, -13, 5, 3, Mat.PLANK, out);
        box(-18, 2, -2, -14, 4, 2, Mat.AIR, out);
        box(-19, 6, -4, -12, 6, 4, Mat.PLANK_DARK, out);
        for (int x = -19; x <= -12; x++) for (int s = -4; s <= 4; s += 8) out.set(x, 7, s, Mat.FENCE);
        for (int z = -4; z <= 4; z++) out.set(-19, 7, z, Mat.FENCE);
        out.set(-13, 2, 0, Mat.AIR);
        out.set(-13, 3, 0, Mat.AIR);
        out.set(-17, 2, -2, Mat.CHEST);
        out.set(-17, 2, 2, Mat.BARREL);
        out.set(-16, 4, 0, Mat.LANTERN_HUNG);
        out.set(-14, 7, 0, Mat.FENCE);
        out.set(-14, 8, 0, Mat.TRAPDOOR);
        for (int y = 1; y <= 6; y++) out.set(-12, y, 3, Mat.LADDER);
        out.set(-16, 7, 0, Mat.CAPTAIN);

        // ---- what it's for: two pens on deck, a hatch, crates
        for (int cx : new int[] {-6, 8}) {
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                boolean edge = Math.abs(x) == 3 || Math.abs(z) == 3, corner = Math.abs(x) == 3 && Math.abs(z) == 3;
                if (edge && !(Math.abs(z) == 3 && Math.abs(x) <= 1)) for (int y = 1; y <= 3; y++) out.set(cx + x, y, z, corner ? Mat.LOG_Y : Mat.BARS);
                if (corner) out.set(cx + x, 4, z, Mat.LANTERN);
            }
            out.set(cx, 1, 0, Mat.DRAGON);
        }
        out.set(1, 1, -3, Mat.CRATE);
        out.set(1, 1, 3, Mat.BARREL);
        out.set(2, 1, 3, Mat.BARREL);
        out.set(2, 2, 3, Mat.CRATE);
        out.set(1, 1, 0, Mat.TRAPPER);
        out.set(14, 2, 0, Mat.TRAPPER);
        out.set(-10, 1, 3, Mat.TRAPPER);

        // ---- the burner, the ropes and the great patched envelope
        box(0, 11, -1, 2, 11, 1, Mat.PLANK_DARK, out);
        out.set(1, 12, 0, Mat.BURNER);
        for (int[] p : new int[][] {{-11, 5}, {-1, 5}, {5, 5}, {14, 4}}) for (int s = -1; s <= 1; s += 2) {
            int y0 = 2, y1 = 19;
            for (int y = y0; y <= y1; y++) {
                double f = (y - y0) / (double) (y1 - y0);
                out.set((int) Math.round(p[0] + (1 - p[0]) * f * 0.12), y, s * (int) Math.round(p[1] + f * 2), Mat.ROPE);
            }
        }
        double cy = 27, rx = 20.5, ry = 10.5, rz = 8.4;
        for (int x = -21; x <= 23; x++) for (int y = 15; y <= 39; y++) for (int z = -9; z <= 9; z++) {
            double ex = (x - 1) / rx, ey = (y - cy) / (y < cy ? ry + 1.5 : ry), ez = z / rz, d = ex * ex + ey * ey + ez * ez;
            if (d > 1) continue;
            double ix = (x - 1) / (rx - 1.1), iy = (y - cy) / (y < cy ? ry + 0.4 : ry - 1.1), iz = z / (rz - 1.1);
            if (ix * ix + iy * iy + iz * iz <= 1) continue;
            if (y < 17 && Math.abs(x - 1) < 3 && Math.abs(z) < 3) continue; // the mouth over the burner
            int gore = Math.floorMod((int) Math.floor(Math.atan2(y - cy, z) / Math.PI * 7 + 20), 2);
            boolean band = Math.floorMod(x - 1, 9) == 4, patch = Isles.noise(x * 0.4, y * 0.4 + z * 0.2, seed) > 0.86;
            out.set(x, y, z, band ? Mat.WOOL_DARK : patch ? Mat.WOOL_LIGHT : gore == 0 ? Mat.WOOL : Mat.WOOL_DARK);
        }
        // fins at the back, like something that wanted to be a fish
        for (int i = 0; i < 8; i++) for (int k = 0; k <= i / 2 + 1; k++) {
            out.set(-15 - i, 27 + 6 + k - i / 3, 0, Mat.WOOL_LIGHT);
            out.set(-15 - i, 27 - i / 6, 5 + k, Mat.WOOL_LIGHT);
            out.set(-15 - i, 27 - i / 6, -5 - k, Mat.WOOL_LIGHT);
        }
        // the mooring lines, down to wherever the ground is
        for (int s = -1; s <= 1; s += 2) for (int y = -8; y >= -46; y--) out.set(s * 13, y, s * 2, Mat.ROPE);
    }
}
