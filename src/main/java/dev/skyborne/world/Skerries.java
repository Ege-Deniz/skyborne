package dev.skyborne.world;

import java.util.ArrayList;
import java.util.List;

import dev.skyborne.world.Isles.Rng;
import org.jspecify.annotations.Nullable;

/**
 * What stands out of the sea a long way from anywhere: needles of rock with holes and arches to fly through, and now and then a ring
 * of cliffs with something green inside it. Plain maths with no Minecraft in it, like {@link Isles}, so that it can be drawn on its
 * own (tools/preview_skerries.py). Whether a place is really there, with sea all round it, is up to {@link Seaward}.
 */
public final class Skerries {
    public static final int CELL = 640, REACH = 152;
    private static final double CHANCE = 0.8, KETTLES = 0.36;

    public enum Kind { NEEDLES, KETTLE }

    /** What it's made of, which goes by how warm the water is. */
    public enum Look { GREY, PALE, DARK }

    public enum Mat {
        ROCK, ROCK_B, ROCK_C, MOSSY, TURF, MOSS, SOIL, SNOW, SAND, GRAVEL, CLAY,
        GRASS, FLOWER, FERN, BUSH, LOG, LEAVES, LEAVES_BLOOM, VINE, VINE_TIP,
        WATER, FALL, AIR, MAGMA, VENT, PLANK, PLANK_DARK, POST, LANTERN, ROOST, CHEST, SAIL, SAIL_DARK, DRAGON, REED, CLEAR
    }

    public interface Sink {
        void set(int x, int y, int z, Mat mat);
    }

    /** How deep it is here: the highest solid block. */
    public interface Bed {
        int at(int x, int z);
    }

    /** One needle. {@code ra} along {@code turn}, {@code rb} across it. An {@code eye} is a hole right through the thin way. */
    public record Stack(double x, double z, double ra, double rb, double turn, int top, double leanX, double leanZ, boolean eye, long seed) {
        /** How far out it goes, about. */
        public double round() {
            return Math.max(this.ra, this.rb);
        }

        int shape() {
            return this.eye ? 1 : (int) Math.floorMod(this.seed >> 8, 3L);
        }
    }

    /** From one needle to the next, {@code y} where it leaves them and {@code rise} more in the middle. */
    public record Arch(Stack a, Stack b, int y, double rise) {}

    /** {@code turn} is which way the needles run, or where the way in is. */
    public record Place(Kind kind, Look look, long seed, double x, double z, double turn, double radius, int sea, List<Stack> stacks, List<Arch> arches) {
        /** The tallest there is, for birds to go round. */
        public Stack tallest() {
            Stack best = this.stacks.get(0);
            for (Stack s : this.stacks) if (s.top() > best.top()) best = s;
            return best;
        }
    }

    private Skerries() {}

    // ================================================================ where they might be

    /** Whether a cell has anything in it, if there's sea there: the middle of it, and which kind. Cheap. */
    public record Spot(Kind kind, long seed, double x, double z) {}

    public static @Nullable Spot spot(long worldSeed, int cellX, int cellZ) {
        Rng r = new Rng(Isles.mix(worldSeed ^ 0x5CE441E5L, cellX, cellZ));
        if (r.next() > CHANCE) return null;
        Kind kind = r.next() < KETTLES ? Kind.KETTLE : Kind.NEEDLES;
        double x = (cellX + 0.5) * CELL + (r.next() - 0.5) * (CELL - 2 * REACH - 48), z = (cellZ + 0.5) * CELL + (r.next() - 0.5) * (CELL - 2 * REACH - 48);
        return new Spot(kind, r.bits(), x, z);
    }

    /** All of it. {@code sea} is the highest block of water. */
    public static Place place(Spot spot, Look look, int sea) {
        Rng r = new Rng(spot.seed);
        double turn = r.next() * Math.PI * 2;
        List<Stack> stacks = new ArrayList<>();
        List<Arch> arches = new ArrayList<>();
        if (spot.kind == Kind.KETTLE) {
            double radius = 64 + r.next() * 10;
            Place ring = new Place(spot.kind, look, spot.seed, spot.x, spot.z, turn, radius, sea, stacks, arches);
            for (int i = 0, n = 9 + r.below(5); i < n; i++) { // pieces of it standing about in the water, but not in the doorway
                double a = turn + 0.55 + (i + r.next()) / n * (Math.PI * 2 - 1.1), rad = r.next() < 0.35 ? 5.5 + r.next() * 3.5 : 2.4 + r.next() * 3, d = radius;
                while (d < REACH && height(ring, spot.x + Math.cos(a) * d, spot.z + Math.sin(a) * d) > sea) d++;
                d += rad + 2 + r.next() * 14;
                if (d + rad > REACH - 4) continue;
                stacks.add(new Stack(spot.x + Math.cos(a) * d, spot.z + Math.sin(a) * d, rad, rad * (0.7 + r.next() * 0.4), r.next() * Math.PI, sea + 5 + (int) (rad * (2 + r.next() * 3)), (r.next() - 0.5) * 4, (r.next() - 0.5) * 4, false, r.bits()));
            }
            return ring;
        }

        double ux = Math.cos(turn), uz = Math.sin(turn), along = -(REACH - 26), side = 0, before = 0;
        int eye = 1 + r.below(3), n = 0;
        Stack last = null;
        while (true) {
            boolean fin = n == eye;
            double ra = fin ? 20 + r.next() * 4 : 6.5 + r.next() * 5.5, rb = fin ? 6.5 + r.next() * 1.5 : ra * (0.75 + r.next() * 0.35);
            // the fins stand across the way the others run, so the hole in them looks along the line
            double t = fin ? turn + Math.PI / 2 + (r.next() - 0.5) * 0.5 : r.next() * Math.PI, wide = fin ? rb + 3 : ra;
            if (n > 0) along += before + wide + 15 + r.next() * 11;
            if (along + wide > REACH - 14) break;
            side = side * 0.55 + (r.next() - 0.5) * 40;
            double mid = 1 - Math.abs(along) / REACH;
            int top = sea + (int) (fin ? 56 + r.next() * 14 : 22 + mid * 34 + r.next() * r.next() * 34);
            Stack s = new Stack(spot.x + ux * along - uz * side, spot.z + uz * along + ux * side, ra, rb, t, top, (r.next() - 0.5) * 9, (r.next() - 0.5) * 9, fin, r.bits());
            if (last != null && !fin && !last.eye && Math.min(top, last.top) > sea + 36 && r.next() < 0.75) {
                arches.add(new Arch(last, s, Math.min(Math.min(top, last.top) - 9, sea + 30 + r.below(9)), 5 + r.next() * 4));
            }
            stacks.add(s);
            last = s;
            before = wide;
            n++;
        }
        // and what has already fallen off them
        for (int i = 0, chips = 7 + r.below(6); i < chips; i++) {
            Stack by = stacks.get(r.below(n));
            double a = r.next() * Math.PI * 2, d = by.round() + 9 + r.next() * 22, rad = 2.2 + r.next() * 3.2;
            double x = by.x + Math.cos(a) * d, z = by.z + Math.sin(a) * d;
            if (Math.hypot(x - spot.x, z - spot.z) > REACH - 8) continue;
            stacks.add(new Stack(x, z, rad, rad * (0.7 + r.next() * 0.5), r.next() * Math.PI, sea + 3 + r.below(15), 0, 0, false, r.bits()));
        }
        return new Place(spot.kind, look, spot.seed, spot.x, spot.z, turn, REACH, sea, stacks, arches);
    }

    // ================================================================ building it

    /** Everything that belongs in one chunk. */
    public static void fill(Place p, int chunkX, int chunkZ, Bed bed, Sink out) {
        int x0 = chunkX << 4, z0 = chunkZ << 4;
        if (Math.abs(p.x - x0 - 8) > REACH + 24 || Math.abs(p.z - z0 - 8) > REACH + 24) return;
        Sink clipped = (x, y, z, m) -> {
            if (x >> 4 == chunkX && z >> 4 == chunkZ) out.set(x, y, z, m);
        };
        needles(p, x0, z0, bed, clipped);
        if (p.kind == Kind.KETTLE) kettle(p, x0, z0, bed, clipped);
    }

    /** Layers, all tipped the same way, so that a whole row of needles looks like it was one thing once. */
    private static Mat rock(Place p, int x, int y, int z) {
        double tip = (x - p.x) * 0.09 + (z - p.z) * 0.05 + Isles.noise(x / 13.0, z / 13.0, p.seed + 5) * 5;
        int layer = (int) Math.floor((y + tip) / 3.0);
        double h = Isles.hash(layer, 11, p.seed), fleck = Isles.hash(x * 31L + y, z, p.seed + 6);
        if (y <= p.sea + 2 && y > p.sea - 7 && fleck < 0.4) return Mat.MOSSY;
        if (fleck > 0.975) return Mat.ROCK_C;
        return h < 0.55 ? Mat.ROCK : h < 0.87 ? Mat.ROCK_B : Mat.ROCK_C;
    }

    // ---------------------------------------------------------------- needles

    private static boolean inStack(Stack s, int x, int y, int z, int sea) {
        double t = (y - sea) / (double) (s.top - sea);
        if (y > s.top) return false;
        double dx = x - s.x - s.leanX * t, dz = z - s.z - s.leanZ * t;
        double far = s.round() * 1.75;
        if (dx * dx + dz * dz > far * far) return false;
        double up = y - sea, k;
        if (up < 0) k = 1.02 + Math.min(0.55, -up / 42.0);
        else if (up < 5) k = 0.8 + up * 0.035; // where the waves have been at it
        else k = switch (s.shape()) {
            case 0 -> 1.12 - 0.86 * Math.pow(t, 1.25); // a tooth
            case 1 -> 0.98 + 0.14 * Math.sin(Math.PI * Math.min(1, t * 1.15)) - 0.24 * t * t; // a finger
            default -> 0.96 - 0.3 * Math.sin(Math.PI * Math.min(1, t * 1.25)) + 0.2 * t * t; // an anvil
        };
        if (up >= 0) k += (Isles.hash((long) Math.floor((y + s.seed % 5) / 5.0), 3, s.seed) - 0.5) * 0.17;
        double head = s.shape() == 1 ? 34 : 60, over = y - (s.top - 5);
        if (over > 0) k *= Math.sqrt(Math.max(0, 1 - over * over / head));
        double c = Math.cos(s.turn), n = Math.sin(s.turn), a = (dx * c + dz * n), b = (-dx * n + dz * c);
        if (s.eye) {
            double ea = a / 9.2, eb = (y - (sea + 27)) / 14.0;
            if (ea * ea + eb * eb < 1 + (Isles.noise(a / 4, y / 4.0, s.seed + 9) - 0.5) * 0.25) return false;
        }
        double d = Math.hypot(a / s.ra, b / s.rb), ang = Math.atan2(b / s.rb, a / s.ra);
        double warp = (Isles.noise(Math.cos(ang) * 2.1 + 7, Math.sin(ang) * 2.1 + y / 11.0, s.seed) - 0.5) * 0.5
                + (Isles.noise(Math.cos(ang) * 5 + 17, Math.sin(ang) * 5 + y / 34.0, s.seed + 1) - 0.5) * (s.shape() == 0 ? 0.55 : 0.3);
        return d < k * (1 + warp);
    }

    /** Whether somebody going from one of these to the other has just gone through the hole in one of them. */
    public static boolean throughEye(Place p, double x0, double y0, double z0, double x1, double y1, double z1) {
        for (Stack s : p.stacks) {
            if (!s.eye) continue;
            double t = 27.0 / (s.top - p.sea), cx = s.x + s.leanX * t, cz = s.z + s.leanZ * t, c = Math.cos(s.turn), n = Math.sin(s.turn);
            double b0 = -(x0 - cx) * n + (z0 - cz) * c, b1 = -(x1 - cx) * n + (z1 - cz) * c;
            if (b0 < 0 == b1 < 0 || Math.abs(b0) > 12) continue;
            double k = b0 / (b0 - b1), a = ((x0 + (x1 - x0) * k) - cx) * c + ((z0 + (z1 - z0) * k) - cz) * n, up = y0 + (y1 - y0) * k - (p.sea + 27);
            if (a * a / (10.0 * 10) + up * up / (15.0 * 15) < 1) return true;
        }
        return false;
    }

    private static boolean inArch(Arch h, int x, int y, int z) {
        double ax = h.b.x - h.a.x, az = h.b.z - h.a.z, len = Math.hypot(ax, az), s = ((x - h.a.x) * ax + (z - h.a.z) * az) / (len * len);
        if (s < 0 || s > 1) return false;
        double wide = ((x - h.a.x) * az - (z - h.a.z) * ax) / len, thick = 2.1 + 6.5 * Math.pow(Math.abs(2 * s - 1), 2.4);
        double rough = (Isles.noise(x / 4.0 + y, z / 4.0, h.a.seed + 3) - 0.5) * 1.3;
        double u = wide / (thick * 1.25 + rough), v = (y - (h.y + h.rise * Math.sin(Math.PI * s))) / (thick + rough);
        return u * u + v * v < 1;
    }

    private static void needles(Place p, int x0, int z0, Bed bed, Sink out) {
        List<Stack> near = new ArrayList<>();
        for (Stack s : p.stacks) if (Math.abs(s.x - x0 - 8) < s.round() * 1.75 + 14 && Math.abs(s.z - z0 - 8) < s.round() * 1.75 + 14) near.add(s);
        List<Arch> over = new ArrayList<>();
        for (Arch h : p.arches) {
            double mx = (h.a.x + h.b.x) / 2, mz = (h.a.z + h.b.z) / 2, half = Math.hypot(h.a.x - h.b.x, h.a.z - h.b.z) / 2 + 20;
            if (Math.abs(mx - x0 - 8) < half && Math.abs(mz - z0 - 8) < half) over.add(h);
        }
        if (near.isEmpty() && over.isEmpty()) return;
        int most = p.sea;
        for (Stack s : near) most = Math.max(most, s.top);
        for (Arch h : over) most = Math.max(most, (int) (h.y + h.rise + 4));
        boolean[] in = new boolean[most + 2 - Math.min(p.sea, 0) + 80];
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            int floor = Math.min(p.sea, bed.at(x, z)), low = Math.max(floor - 1, p.sea - 60);
            boolean any = false;
            for (int y = low; y <= most + 1; y++) {
                boolean solid = false;
                for (Stack s : near) if (inStack(s, x, y, z, p.sea)) {
                    solid = true;
                    break;
                }
                if (!solid && y > p.sea) for (Arch h : over) solid |= inArch(h, x, y, z);
                in[y - low] = solid;
                any |= solid;
            }
            if (!any) continue;
            for (int y = low; y <= most; y++) {
                if (!in[y - low]) {
                    if (y <= p.sea && y > low) out.set(x, y, z, Mat.WATER); // no weed left hanging over new rock
                    continue;
                }
                boolean open = !in[y + 1 - low], high = y > p.sea + 6;
                int under = open ? 1 : y + 2 - low < in.length && y + 1 <= most && !in[y + 2 - low] ? 2 : 3;
                boolean holds = Isles.noise(x / 5.0 + y / 7.0, z / 5.0, p.seed + 19) > (p.look == Look.DARK ? 0.84 : y > p.sea + 20 ? 0.4 : 0.55);
                boolean cap = high && under <= 2 && y + 4 > most(near, over, x, z);
                if (high && under == 1 && (holds || cap)) {
                    if (p.look == Look.DARK && (cap || y > p.sea + 26)) {
                        out.set(x, y, z, Mat.SNOW);
                    } else {
                        boolean lip = !solidBeside(near, over, x, y, z, p.sea);
                        out.set(x, y, z, lip && Isles.hash(x, z, p.seed + 23) < 0.62 ? Mat.MOSS : Mat.TURF);
                        double h = Isles.hash(x, z, p.seed + 20 + y);
                        if (h < 0.4) out.set(x, y + 1, z, h < 0.06 ? Mat.FLOWER : h < 0.14 ? Mat.FERN : Mat.GRASS);
                        else if (h > 0.965) {
                            out.set(x, y + 1, z, Mat.BUSH);
                            if (h > 0.985) out.set(x, y + 2, z, Mat.BUSH);
                        }
                    }
                } else {
                    out.set(x, y, z, rock(p, x, y, z));
                }
                // things hang off the undersides
                if (p.look != Look.DARK && y > p.sea + 12 && y - 1 >= low && !in[y - 1 - low] && Isles.hash(x, z, p.seed + 40) < 0.2) {
                    int hang = 2 + (int) (Isles.hash(x, z, p.seed + 41) * 7);
                    for (int i = 1; i <= hang && y - i > p.sea + 3 && !in[y - i - low]; i++) {
                        boolean end = i == hang || y - i - 1 <= p.sea + 3 || in[y - i - 1 - low];
                        out.set(x, y - i, z, end ? Mat.VINE_TIP : Mat.VINE);
                    }
                }
            }
        }
        wreck(p, x0, z0, out);
    }

    /** The top of the tallest thing over this column, near enough. */
    private static int most(List<Stack> near, List<Arch> over, int x, int z) {
        int best = 0;
        for (Stack s : near) if (Math.hypot(x - s.x - s.leanX, z - s.z - s.leanZ) < s.round()) best = Math.max(best, s.top);
        return best;
    }

    /** The two needles a ship is stuck between, if there is one: whoever steered it had seen dragons do this. */
    public static @Nullable Arch wreckAt(Place p) {
        if (p.kind != Kind.NEEDLES || Isles.hash(3, 9, p.seed) > 0.6) return null;
        for (int i = p.stacks.size() - 1; i > 0; i--) {
            Stack a = p.stacks.get(i - 1), b = p.stacks.get(i);
            if (b.top < p.sea + 26 || a.top < p.sea + 26 || a.eye || b.eye || b.round() < 6 || a.round() < 6) continue;
            boolean arched = false;
            for (Arch h : p.arches) arched |= h.a == a && h.b == b;
            if (!arched) return new Arch(a, b, p.sea + 13, 0);
        }
        return null;
    }

    /** Broken in two on the way in, nose up on one side and tail down on the other. */
    private static void wreck(Place p, int x0, int z0, Sink out) {
        Arch at = wreckAt(p);
        if (at == null || Math.abs((at.a.x + at.b.x) / 2 - x0 - 8) > 36 || Math.abs((at.a.z + at.b.z) / 2 - z0 - 8) > 36) return;
        double mx = (at.a.x + at.b.x) / 2, mz = (at.a.z + at.b.z) / 2;
        boolean alongX = Math.abs(at.a.x - at.b.x) > Math.abs(at.a.z - at.b.z);
        int cx = (int) Math.round(mx), cz = (int) Math.round(mz);
        Trappings.ship(p.seed, (dx, dy, dz, m) -> {
            Mat mat = switch (m) {
                case PLANK, CRATE, SLAB, TRAPDOOR -> Mat.PLANK;
                case PLANK_DARK -> Mat.PLANK_DARK;
                case LOG_X, LOG_Y, LOG_Z, FENCE -> Mat.POST;
                case CHEST -> Mat.CHEST;
                case WOOL, WOOL_DARK, WOOL_LIGHT -> m == Trappings.Mat.WOOL_DARK ? Mat.SAIL_DARK : Mat.SAIL;
                default -> null;
            };
            if (mat == null) return;
            boolean tail = dx < 1;
            if (dy > 9) { // the envelope came down over everything: rags of it, a long way below where it was
                if (Isles.noise(dx * 0.23 + 4, dz * 0.31, p.seed + 60) < 0.7 || dy > 24) return;
                dy = dy - 17 + (int) (Math.abs(dz) * -0.6);
            } else {
                if (Math.abs(dx - 1 - dz * 0.4) < 2.2 + Isles.noise(dy * 0.6, dz * 0.6, p.seed + 61) * 3) return; // where it broke
                if (mat != Mat.CHEST && Isles.noise(dx * 0.33 + dy * 0.2, dz * 0.4 + dy * 0.31, p.seed + 62) > 0.69) return;
            }
            int sag = tail ? (int) Math.round(dx * 0.34) - 1 : (int) Math.round(dx * 0.3) - 3;
            int y = at.y + dy + sag, x = cx + (alongX ? dx : -dz), z = cz + (alongX ? dz + (tail ? 1 : -1) : dx);
            out.set(x, y, z, mat);
        });
    }

    // ---------------------------------------------------------------- the ring, and what it keeps warm

    private static double wrap(double a) {
        a %= Math.PI * 2;
        return a > Math.PI ? a - Math.PI * 2 : a < -Math.PI ? a + Math.PI * 2 : a;
    }

    private static double smooth(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static final double OUTER = 19, INNER = 25, POOL = 16;

    /** Where the hot spring is: off the middle, away from the door. */
    public static double poolX(Place p) {
        return p.x - Math.cos(p.turn) * 9;
    }

    public static double poolZ(Place p) {
        return p.z - Math.sin(p.turn) * 9;
    }

    /** How far out you are, with the ring at {@code radius} whatever its real outline does. */
    private static double out(Place p, double x, double z) {
        double dx = x - p.x, dz = z - p.z, d = Math.hypot(dx, dz), c = d < 1 ? 1 : dx / d, s = d < 1 ? 0 : dz / d;
        double warp = (Isles.noise(c * 1.5 + 9, s * 1.5 + 9, p.seed) - 0.5) * 0.42 + (Isles.noise(c * 5 + 29, s * 5 + 9, p.seed + 1) - 0.5) * 0.13;
        return d / (1 + warp);
    }

    /** The floor of the valley, before anything is dug out of it. */
    private static double valley(Place p, double x, double z) {
        double d = Math.hypot(x - poolX(p), z - poolZ(p));
        return p.sea + 1.6 + Isles.noise(x / 19, z / 19, p.seed + 7) * 2.6 + 5.5 * smooth((d - POOL) / 34);
    }

    /** The height of the rim, all the way round: jagged, with one low place to come in over. */
    private static double crest(Place p, double x, double z) {
        double ang = Math.atan2(z - p.z, x - p.x), c = Math.cos(ang), s = Math.sin(ang);
        double h = 20 + 58 * Isles.noise(c * 2.1 + 5, s * 2.1 + 5, p.seed + 2) + 20 * (Isles.noise(c * 7 + 5, s * 7 + 5, p.seed + 3) - 0.35);
        double saddle = wrap(ang - p.turn - 2.5) / 0.3;
        return p.sea + h * (1 - 0.66 * Math.exp(-saddle * saddle));
    }

    /** How high the ground is, or far below the sea where there isn't any. */
    static double height(Place p, double x, double z) {
        double u = out(p, x, z) - p.radius;
        if (u > OUTER * 1.9) return p.sea - 90;
        double top = crest(p, x, z), rough = (Isles.noise(x / 5, z / 5, p.seed + 4) - 0.5) * 5;
        if (u >= 0) {
            // gullies down the outside, and shoulders where a piece of it has slid
            double ang = Math.atan2(z - p.z, x - p.x), gully = Isles.noise(ang * 9 + 40, u / 40, p.seed + 14), slid = Isles.noise(ang * 2.6 + 90, 3, p.seed + 15);
            double o = u / (OUTER * (0.72 + 0.75 * slid)) + (0.5 - gully) * 0.5 * smooth(u / 9);
            double h = top - (top - p.sea + 26) * Math.pow(Math.max(0, o), 1.35) + rough, step = 13 + 6 * slid;
            double shelf = Math.floor((h + gully * 9) / step) * step - gully * 9 + step * 0.9 * smooth(((h + gully * 9) / step - Math.floor((h + gully * 9) / step)) / 0.45);
            return h + (shelf - h) * 0.75 * smooth(u / 8);
        }
        double floor = valley(p, x, z), i = -u / INNER;
        if (i >= 1) return floor;
        double h = floor + (top - floor) * Math.pow(1 - i, 2.3) + rough * (1 - i);
        double step = 7, shelf = Math.floor(h / step) * step + step * smooth((h / step - Math.floor(h / step) - 0.55) / 0.45);
        return h + (shelf - h) * 0.8 * smooth(i * 4) * smooth((1 - i) * 5);
    }

    /** Along the way in: x is how far from the spring, y how far to the side. */
    private static double along(Place p, double x, double z) {
        return (x - poolX(p)) * Math.cos(p.turn) + (z - poolZ(p)) * Math.sin(p.turn);
    }

    private static double aside(Place p, double x, double z) {
        double f = along(p, x, z);
        return -(x - poolX(p)) * Math.sin(p.turn) + (z - poolZ(p)) * Math.cos(p.turn) + Math.sin(f / 15 + p.seed % 7) * 3.5 * smooth(f / 30) * smooth((p.radius - 14 - f) / 20);
    }

    private static final int FALLS = 2;

    private static double fallTurn(Place p, int i) {
        return p.turn + (i == 0 ? 1.75 : -1.95);
    }

    /** The water comes down here, and runs to the spring. Zero on the line, or 9 for nowhere near it. */
    private static double brook(Place p, double x, double z) {
        double best = 9;
        for (int i = 0; i < FALLS; i++) {
            double a = fallTurn(p, i), far = p.radius - INNER - 2, fx = p.x + Math.cos(a) * far, fz = p.z + Math.sin(a) * far, px = poolX(p), pz = poolZ(p);
            double lx = px - fx, lz = pz - fz, l2 = lx * lx + lz * lz, s = Math.max(0, Math.min(1, ((x - fx) * lx + (z - fz) * lz) / l2)), len = Math.sqrt(l2);
            double w = Math.sin(s * 9 + i * 2) * 4 * smooth(s * 5) * smooth((1 - s) * 5);
            double qx = fx + lx * s - lz / len * w, qz = fz + lz * s + lx / len * w;
            double d = Math.hypot(x - qx, z - qz);
            best = Math.min(best, s < 0.02 ? d - 3 : d);
        }
        return best;
    }

    /** Whether this is inside the ring of cliffs: where it's warm, and nothing nasty comes. */
    public static boolean within(Place p, double x, double z) {
        return p.kind == Kind.KETTLE && out(p, x, z) < p.radius;
    }

    private static void kettle(Place p, int x0, int z0, Bed bed, Sink out) {
        double px = poolX(p), pz = poolZ(p);
        for (int x = x0; x < x0 + 16; x++) for (int z = z0; z < z0 + 16; z++) {
            double h = height(p, x, z);
            int top = (int) Math.floor(h), floor = Math.min(p.sea, bed.at(x, z));
            double f = along(p, x, z), l = aside(p, x, z), dp = Math.hypot(x - px, z - pz) / (POOL * (1 + (Isles.noise(x / 9.0, z / 9.0, p.seed + 8) - 0.5) * 0.35));
            boolean inside = out(p, x, z) < p.radius, islet = Math.hypot(x - px, z - pz) < 4.6 + Isles.noise(x / 3.0, z / 3.0, p.seed) * 1.2;
            // the way in: a creek across the valley, and a cave through the cliffs
            double half = 6.2 + 3.6 * smooth((f - (p.radius - INNER)) / 18);
            boolean creek = f > 0 && Math.abs(l) < half && f < p.radius + OUTER * 1.7;
            int water = Integer.MIN_VALUE; // the top of whatever is dug out here
            if (dp < 1 && !islet) water = (int) Math.floor(p.sea - 1 - 4 * (1 - dp * dp));
            if (creek) water = Math.min(water == Integer.MIN_VALUE ? p.sea : water, (int) Math.floor(p.sea - 1 - 4.5 * (1 - l * l / (half * half))));
            if (islet) top = p.sea + 1;
            if (top < floor && water == Integer.MIN_VALUE) continue;
            for (int y = top + 1; y <= p.sea; y++) out.set(x, y, z, Mat.WATER);
            if (p.look == Look.DARK) for (int y = Math.max(top, p.sea) + 1; y < p.sea + 50; y++) out.set(x, y, z, Mat.CLEAR); // no icebergs in here
            double roof = p.sea + 18.5 * Math.sqrt(Math.max(0, 1 - Math.pow(l / (half + 1), 2))) + (Isles.noise(x / 5.0, z / 5.0, p.seed + 12) - 0.5) * 3;

            double steep = Math.max(Math.abs(height(p, x + 1, z) - height(p, x - 1, z)), Math.abs(height(p, x, z + 1) - height(p, x, z - 1))) / 2;
            boolean dug = water != Integer.MIN_VALUE;
            double stream = !dug && inside && !islet ? brook(p, x, z) : 9;
            boolean wet = stream < 1.4 && top > p.sea + 1 && steep < 1.6;
            int ground = dug ? water : wet ? top - 1 : top;
            for (int y = Math.max(floor - 1, p.sea - 60); y <= Math.max(top, dug ? p.sea : top); y++) {
                if (dug && y > water) {
                    if (y <= p.sea) out.set(x, y, z, Mat.WATER);
                    else if (creek && y < roof || !creek) out.set(x, y, z, Mat.AIR);
                    else out.set(x, y, z, rock(p, x, y, z));
                    continue;
                }
                if (wet && y == top) {
                    out.set(x, y, z, Mat.WATER);
                    continue;
                }
                out.set(x, y, z, skin(p, x, y, z, ground, inside, steep, dug || wet || dp < 1.18 || stream < 2.6, dug));
            }
            if (islet) {
                double c = Math.hypot(x - px, z - pz);
                boolean vent = c < 1.6;
                out.set(x, p.sea + 1, z, vent ? Mat.MAGMA : Mat.ROCK_C);
                if (vent) out.set(x, p.sea + 2, z, Mat.VENT);
                continue;
            }
            if (dug || wet || !inside && top < p.sea + 7) continue;
            // what grows on it
            double g = Isles.hash(x, z, p.seed + 20), patch = Isles.noise(x / 7.0, z / 7.0, p.seed + 21);
            if (inside && steep < 1.5 && top < p.sea + 40) {
                if (stream < 2.6 || dp < 1.18) {
                    if (g < 0.2) out.set(x, top + 1, z, Mat.REED);
                } else if (g < 0.5) out.set(x, top + 1, z, patch > 0.62 && g < 0.3 ? Mat.FLOWER : g < 0.12 ? Mat.FERN : Mat.GRASS);
                else if (g > 0.985) out.set(x, top + 1, z, Mat.BUSH);
            } else if (steep < 1.3 && p.look != Look.DARK && g < 0.3) out.set(x, top + 1, z, Mat.GRASS);
            else if (inside && g > 0.955 && top < p.sea + 34) { // bushes hanging on to the ledges
                out.set(x, top + 1, z, Mat.BUSH);
                if (g > 0.98) out.set(x, top + 2, z, Mat.BUSH);
            }
        }
        falls(p, out);
        trees(p, x0, z0, out);
        landing(p, out);
        Rng r = new Rng(p.seed + 99);
        for (int i = 0; i < 4; i++) { // nobody has ever chased them here
            double a = p.turn + 0.9 + r.next() * 4.4, d = 24 + r.next() * 12;
            int x = (int) (px + Math.cos(a) * d), z = (int) (pz + Math.sin(a) * d);
            if (brook(p, x, z) > 4 && out(p, x, z) < p.radius - INNER) out.set(x, (int) Math.floor(height(p, x, z)) + 1, z, Mat.DRAGON);
        }
    }

    private static boolean solidBeside(List<Stack> near, List<Arch> over, int x, int y, int z, int sea) {
        for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            boolean solid = false;
            for (Stack s : near) solid |= inStack(s, x + d[0], y, z + d[1], sea);
            if (!solid) for (Arch h : over) solid |= inArch(h, x + d[0], y, z + d[1]);
            if (!solid) return false;
        }
        return true;
    }

    /** What the ground is made of at this depth below its own top. */
    private static Mat skin(Place p, int x, int y, int z, int ground, boolean inside, double steep, boolean shore, boolean dug) {
        int deep = ground - y;
        if (inside) {
            if (deep > 2 || steep > 1.1) return deep < 2 && steep < 3.6 && Isles.noise(x / 4.0, z / 4.0 + y / 6.0, p.seed + 30) > 0.34 ? Mat.MOSS : rock(p, x, y, z);
            if (shore) return Isles.noise(x / 6.0, z / 6.0, p.seed + 32) > 0.66 ? dug ? Mat.CLAY : Mat.TURF : Mat.SAND;
            return deep == 0 ? Mat.TURF : Mat.SOIL;
        }
        if (y > p.sea + 6 && deep <= 1 && steep < 1.9) {
            if (p.look == Look.DARK) return y > p.sea + 20 ? Mat.SNOW : rock(p, x, y, z);
            return deep == 0 ? Mat.TURF : Mat.SOIL;
        }
        if (p.look == Look.DARK && deep == 0 && y > p.sea + 30 && steep < 4) return Mat.SNOW;
        return rock(p, x, y, z);
    }

    /** Down the inside of the cliffs, from a notch near the top. */
    private static void falls(Place p, Sink out) {
        for (int i = 0; i < FALLS; i++) {
            double a = fallTurn(p, i), c = Math.cos(a), s = Math.sin(a);
            int bestX = 0, bestZ = 0, bestY = Integer.MIN_VALUE;
            // walk down the wall until it's just gone over the first real edge
            for (double d = p.radius + 4; d > p.radius - INNER; d -= 0.5) {
                int x = (int) Math.round(p.x + c * d), z = (int) Math.round(p.z + s * d);
                double drop = height(p, x, z) - height(p, p.x + c * (d - 5), p.z + s * (d - 5));
                if (height(p, x, z) < p.sea + 46 && drop > 9) {
                    bestX = x;
                    bestZ = z;
                    bestY = (int) Math.floor(height(p, x, z));
                    break;
                }
            }
            if (bestY == Integer.MIN_VALUE) continue;
            int ox = (int) Math.round(-s), oz = (int) Math.round(c), bx = (int) Math.round(c), bz = (int) Math.round(s);
            for (int k = -2; k <= 2; k++) for (int b = 0; b <= 3; b++) {
                int x = bestX + ox * k + bx * b, z = bestZ + oz * k + bz * b;
                boolean lip = Math.abs(k) == 2 || b == 3; // the edge it comes over
                for (int y = bestY - 1; y <= bestY + (lip ? 2 : 0); y++) out.set(x, y, z, Mat.ROCK_C);
                if (!lip) out.set(x, bestY + 1, z, b == 0 ? Mat.FALL : Mat.WATER);
                if (!lip) out.set(x, bestY + 2, z, Mat.AIR);
            }
        }
    }

    // ---------------------------------------------------------------- trees

    private static void trees(Place p, int x0, int z0, Sink out) {
        int step = 8;
        for (int gx = Math.floorDiv(x0 - 14, step); gx <= Math.floorDiv(x0 + 30, step); gx++) for (int gz = Math.floorDiv(z0 - 14, step); gz <= Math.floorDiv(z0 + 30, step); gz++) {
            Rng r = new Rng(Isles.mix(p.seed + 50, gx, gz));
            double grove = Isles.noise(gx / 2.6, gz / 2.6, p.seed + 51);
            if (r.next() > 0.2 + grove * 0.75) continue;
            int x = gx * step + r.below(step), z = gz * step + r.below(step);
            double u = out(p, x, z);
            if (u > p.radius - 7 || Math.hypot(x - poolX(p), z - poolZ(p)) < POOL + 7 || brook(p, x, z) < 3.5) continue;
            double f = along(p, x, z);
            if (f > 0 && Math.abs(aside(p, x, z)) < 12) continue;
            if (Math.hypot(x - landX(p), z - landZ(p)) < 13) continue;
            double h = height(p, x, z);
            if (Math.abs(height(p, x + 1, z) - h) > 1.4 || Math.abs(height(p, x, z + 1) - h) > 1.4 || h > p.sea + 34) continue;
            tree(x, (int) Math.floor(h) + 1, z, r, u < p.radius - INNER && r.next() < 0.16, out);
        }
    }

    private static void tree(int x, int y, int z, Rng r, boolean old, Sink out) {
        int tall = old ? 13 + r.below(6) : 5 + r.below(5);
        double crown = old ? 6.2 + r.next() * 1.6 : 2.7 + r.next() * 1.3, lx = (r.next() - 0.5) * tall * 0.4, lz = (r.next() - 0.5) * tall * 0.4;
        long s = r.bits();
        cloud(x + lx, y + tall, z + lz, crown, crown * 0.55, s, out);
        double a = r.next() * Math.PI * 2;
        for (int i = 0, n = old ? 4 : 2; i < n; i++) {
            a += Math.PI * 2 / n + (r.next() - 0.5);
            double bx = x + lx * 0.7 + Math.cos(a) * crown * 0.85, bz = z + lz * 0.7 + Math.sin(a) * crown * 0.85, by = y + tall - 1.5 - r.next() * (old ? 4 : 1.5);
            cloud(bx, by, bz, crown * 0.66, crown * 0.42, s + i + 1, out);
            line(x + lx * 0.5, y + tall * 0.55, z + lz * 0.5, bx, by, bz, 0, out);
        }
        line(x, y - 1, z, x + lx, y + tall, z + lz, old ? 1 : 0, out);
    }

    private static void line(double x0, double y0, double z0, double x1, double y1, double z1, int fat, Sink out) {
        int n = (int) Math.ceil(Math.max(Math.abs(y1 - y0), Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0))) * 1.4);
        for (int i = 0; i <= n; i++) {
            double k = i / (double) n;
            int x = (int) Math.floor(x0 + (x1 - x0) * k), y = (int) Math.floor(y0 + (y1 - y0) * k), z = (int) Math.floor(z0 + (z1 - z0) * k);
            for (int dx = 0; dx <= fat; dx++) for (int dz = 0; dz <= fat; dz++) out.set(x + dx, y, z + dz, Mat.LOG);
        }
    }

    private static void cloud(double cx, double cy, double cz, double rx, double ry, long seed, Sink out) {
        boolean bloom = Isles.hash(1, 2, seed) < 0.3;
        for (int x = (int) Math.floor(cx - rx); x <= cx + rx; x++) for (int y = (int) Math.floor(cy - ry); y <= cy + ry; y++) for (int z = (int) Math.floor(cz - rx); z <= cz + rx; z++) {
            double dx = (x - cx) / rx, dy = (y - cy) / ry, dz = (z - cz) / rx, d = dx * dx + dy * dy + dz * dz;
            if (d > 1 - Isles.hash(x * 7L + y, z, seed) * 0.45) continue;
            out.set(x, y, z, Isles.hash(x + y * 5L, z, seed + 1) < (bloom ? 0.55 : 0.08) ? Mat.LEAVES_BLOOM : Mat.LEAVES);
            if (dy < -0.3 && rx > 5 && Isles.hash(x, z, seed + 2) < 0.12) {
                int hang = 1 + (int) (Isles.hash(x, z, seed + 3) * 4);
                for (int i = 1; i <= hang; i++) out.set(x, y - i, z, i == hang ? Mat.VINE_TIP : Mat.VINE);
            }
        }
    }

    // ---------------------------------------------------------------- somebody has been here before

    private static double landX(Place p) {
        return poolX(p) - Math.cos(p.turn) * (POOL + 5);
    }

    private static double landZ(Place p) {
        return poolZ(p) - Math.sin(p.turn) * (POOL + 5);
    }

    /** A jetty on the far side of the spring, facing the way in, and two places for dragons to lie. */
    private static void landing(Place p, Sink out) {
        double c = Math.cos(p.turn), s = Math.sin(p.turn);
        int y = p.sea + 1;
        for (double f = 0; f < 11; f += 0.5) for (double l = -2; l <= 2; l += 0.5) {
            int x = (int) Math.round(landX(p) + c * f - s * l), z = (int) Math.round(landZ(p) + s * f + c * l);
            out.set(x, y, z, Mat.PLANK);
            for (int k = 1; k <= 3; k++) out.set(x, y + k, z, Mat.AIR);
        }
        for (int e = 0; e < 2; e++) for (int side = -1; side <= 1; side += 2) {
            double f = e == 0 ? 0.5 : 10;
            int x = (int) Math.round(landX(p) + c * f - s * side * 2.6), z = (int) Math.round(landZ(p) + s * f + c * side * 2.6);
            for (int k = -5; k <= 2; k++) out.set(x, y + k, z, Mat.POST);
            out.set(x, y + 3, z, Mat.LANTERN);
        }
        for (int side = -1; side <= 1; side += 2) {
            int x = (int) Math.round(landX(p) - c * 4 - s * side * 7), z = (int) Math.round(landZ(p) - s * 4 + c * side * 7);
            out.set(x, (int) Math.floor(height(p, x, z)) + 1, z, Mat.ROOST);
        }
        int x = (int) Math.round(landX(p) - c * 4), z = (int) Math.round(landZ(p) - s * 4);
        out.set(x, (int) Math.floor(height(p, x, z)) + 1, z, Mat.CHEST);
    }
}
