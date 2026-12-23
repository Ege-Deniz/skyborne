package dev.skyborne.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jspecify.annotations.Nullable;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Somewhere to lie down, for something forty-four blocks long. It doesn't have to be flat: it lies the way the ground lies, up a hillside
 * or with its tail in the shallows, and a tree at its elbow doesn't bother it. It won't lie on anything anybody has built, and it won't
 * lie a long way off where nobody in the house would ever see it.
 *
 * All it asks about is one column of land at a time, so it can be tried out on land that somebody has made up.
 */
final class RoomToLie {
    /** Where it touches the ground: how far ahead of its middle, how far to its right, and how wide. Measured off the model; the last is its tail when it stands up. */
    static final double[][] BODY = {{0, 0, 5.5}, {-12.5, -7, 4}, {15.5, 2, 4}, {6, 0, 5}, {-5, 0, 5.5}, {11, -0.5, 5}, {-9, -1, 5.5}, {-14, -11, 3}, {19, 3.6, 3.2}, {-20.5, 1, 3}};
    /** How steep it may be, lengthways and across. */
    private static final double UP = 0.3, OVER = 0.22;
    /** How far from the bed, and up to where it doesn't matter if you'd have to go round a corner to see it. */
    private static final int LEAST = 25, NEAR = 60, MOST = 120;
    /** How deep it settles into the grass. */
    private static final double SETTLES = 0.7;

    private static final int BUILT = 1 << 30, NOWHERE = -1;

    interface Land {
        /** What {@link #column} or {@link #built} makes of it, or {@link #nowhere}. Asked once for each. */
        int at(int x, int z);

        /** Whether anything could happen there: the world is awake, and nobody's lying in the way. */
        boolean isFree(Spot s);
    }

    /** @param ground the first free block above the land itself, @param top above the leaves, @param deep how much water there is on it */
    static int column(int ground, int top, int deep, boolean trunk) {
        return Mth.clamp(ground + 1024, 0, 4095) << 12 | Mth.clamp(top - ground - deep, 0, 127) << 5 | Math.min(deep, 15) << 1 | (trunk ? 1 : 0);
    }

    static int built(int top) {
        return column(top, top, 0, false) | BUILT;
    }

    static int nowhere() {
        return NOWHERE;
    }

    private static int ground(int c) {
        return (c >> 12 & 4095) - 1024;
    }

    /** How far up there are leaves. */
    private static int cover(int c) {
        return c >> 5 & 127;
    }

    private static int deep(int c) {
        return c >> 1 & 15;
    }

    /** The middle of it, which way its head is, and how the ground rises towards its head and to its right. */
    record Spot(Vec3 at, float yaw, float up, float over) {
        Vec3 part(double ahead, double side) {
            Vec3 f = Vec3.directionFromRotation(0, this.yaw);
            return this.at.add(f.x * ahead - f.z * side, this.up * ahead + this.over * side, f.z * ahead + f.x * side);
        }
    }

    /** Points under it, and how near the edge each of them is: up to 1 is it, and after that it's the grass next to it. */
    private static final class Under {
        final float[] ahead, side, edge;
        final double midAhead, midSide, aa, ss, as;
        final int count;

        Under(double step, double margin) {
            List<float[]> all = new ArrayList<>();
            for (double i = -27; i <= 27; i += step) for (double j = -18; j <= 12; j += step) {
                double edge = 9;
                boolean in = false;
                for (double[] b : BODY) {
                    double d = Math.hypot(i - b[0], j - b[1]);
                    edge = Math.min(edge, d / b[2]);
                    in |= d <= b[2] + margin;
                }
                if (in) all.add(new float[] {(float) i, (float) j, (float) edge});
            }
            this.ahead = new float[all.size()];
            this.side = new float[all.size()];
            this.edge = new float[all.size()];
            double ma = 0, ms = 0, n = 0, aa = 0, ss = 0, as = 0;
            for (int i = 0; i < all.size(); i++) {
                this.ahead[i] = all.get(i)[0];
                this.side[i] = all.get(i)[1];
                this.edge[i] = all.get(i)[2];
                if (this.edge[i] > 1) continue;
                ma += this.ahead[i];
                ms += this.side[i];
                n++;
            }
            this.count = (int) n;
            this.midAhead = ma / n;
            this.midSide = ms / n;
            for (int i = 0; i < all.size(); i++) {
                if (this.edge[i] > 1) continue;
                double a = this.ahead[i] - this.midAhead, s = this.side[i] - this.midSide;
                aa += a * a;
                ss += s * s;
                as += a * s;
            }
            this.aa = aa;
            this.ss = ss;
            this.as = as;
        }
    }

    /** The second is close enough together that no block gets missed, whichever way it's turned. */
    private static final Under ROUGHLY = new Under(3, 0), EXACTLY = new Under(0.7, 1.5);

    private record Maybe(Spot spot, double worse, double far) {}

    private final Land land;
    private final int fromX, fromZ;
    /** Every column looked at so far. Nought is one that hasn't been. */
    private final int[] known;
    private static final int WIDE = (MOST + 32) * 2;

    private RoomToLie(Land land, int hx, int hz) {
        this.land = land;
        this.fromX = hx - WIDE / 2;
        this.fromZ = hz - WIDE / 2;
        this.known = new int[WIDE * WIDE];
    }

    private int at(int x, int z) {
        int i = x - this.fromX, j = z - this.fromZ;
        if (i < 0 || j < 0 || i >= WIDE || j >= WIDE) return NOWHERE;
        int c = this.known[i * WIDE + j];
        return c != 0 ? c : (this.known[i * WIDE + j] = this.land.at(x, z));
    }

    /** The best place there is, for somebody who lives there. Nothing if there isn't one. */
    static @Nullable Spot find(Land land, double hx, double hz, RandomSource r) {
        RoomToLie room = new RoomToLie(land, Mth.floor(hx), Mth.floor(hz));
        double turn = r.nextDouble() * Math.PI * 2;
        List<Maybe> all = new ArrayList<>();
        for (int far = LEAST; far <= MOST; far += 5) {
            int round = Math.max(16, (int) (far * 0.8));
            for (int i = 0; i < round; i++) {
                double a = turn + i * Math.PI * 2 / round, x = hx + Math.cos(a) * far, z = hz + Math.sin(a) * far;
                for (int way = 0; way < 8; way++) { // along the side of the house rather than nose first
                    Maybe m = room.lie(x, z, (float) Math.toDegrees(a) + way * 45F, ROUGHLY, far);
                    if (m != null) all.add(new Maybe(m.spot, m.worse + (way % 4 == 0 ? 0 : way % 2 == 0 ? 1.2 : 0.6) + r.nextDouble(), far));
                }
            }
        }
        all.sort(Comparator.comparingDouble(Maybe::worse));
        Spot behind = null;
        int level = ground(room.at(Mth.floor(hx), Mth.floor(hz)));
        int tries = 0;
        for (Maybe m : all) {
            if (behind != null && m.far > NEAR || ++tries > 400) continue;
            Maybe sure = room.lie(m.spot.at.x, m.spot.at.z, m.spot.yaw, EXACTLY, m.far);
            if (sure == null) continue;
            boolean seen = room.isSeen(hx, hz, sure.spot);
            if (!seen && (behind != null || m.far > NEAR || Math.abs(sure.spot.at.y - level) > 24) || !land.isFree(sure.spot)) continue;
            if (seen) return sure.spot;
            behind = sure.spot;
        }
        return behind;
    }

    /** How it would lie there, and how much there is against it. */
    private @Nullable Maybe lie(double x, double z, float yaw, Under u, double far) {
        double rad = Math.toRadians(yaw), fx = -Math.sin(rad), fz = Math.cos(rad);
        int n = u.ahead.length, wet = 0, leafy = 0, trunks = 0;
        int[] cs = new int[n];
        double sum = 0, sa = 0, ss = 0;
        for (int i = 0; i < n; i++) {
            float a = u.ahead[i], s = u.side[i], edge = u.edge[i];
            int bx = Mth.floor(x + fx * a - fz * s), bz = Mth.floor(z + fz * a + fx * s);
            int c = u == ROUGHLY ? this.at(bx & ~1, bz & ~1) : this.at(bx, bz); // a quarter of the land is enough for a first look
            if (c == NOWHERE || (c & BUILT) != 0) return null;
            cs[i] = c;
            if (edge > 1) continue;
            if (deep(c) > (a > 12 ? 1 : 3) || (c & 1) != 0 && (edge < 0.7 || ++trunks > u.count / 40 + 2)) return null;
            if (deep(c) > 0) wet++;
            if (edge < 0.65 && cover(c) > 0) leafy++;
            int g = ground(c);
            sum += g;
            sa += (a - u.midAhead) * g;
            ss += (s - u.midSide) * g;
        }
        if (wet > u.count * 0.6 || leafy > u.count * 0.14) return null;
        double det = u.aa * u.ss - u.as * u.as;
        double up = Mth.clamp((sa * u.ss - ss * u.as) / det, -UP, UP), over = Mth.clamp((ss * u.aa - sa * u.as) / det, -OVER, OVER);
        double mid = sum / u.count - up * u.midAhead - over * u.midSide, rough = 0;
        int odd = 0;
        for (int i = 0; i < n; i++) {
            if (u.edge[i] > 1) continue;
            double e = ground(cs[i]) - mid - up * u.ahead[i] - over * u.side[i];
            rough += e * e;
            boolean face = u.ahead[i] > 12;
            if (e > (face ? 1.6 : 2.5) || e < -2.5) return null;
            if (e > (face ? 0.9 : 1.5) || e < -1.4) odd++;
        }
        if (odd > u.count * 0.07) return null;
        double worse = far / 25 + (Math.abs(up) + Math.abs(over)) * 4 + Math.sqrt(rough / u.count) * 1.5 + (odd * 8.0 + leafy * 12.0 + wet * 1.5) / u.count + trunks * 0.3;
        return new Maybe(new Spot(new Vec3(x, mid - SETTLES, z), yaw, (float) up, (float) over), worse, far);
    }

    /** Whether you'd see it if you stepped outside: two bits of it at least, from somewhere just round the house. */
    private boolean isSeen(double hx, double hz, Spot s) {
        double way = Math.atan2(s.at.z - hz, s.at.x - hx);
        for (int i = 0; i < 5; i++) {
            double a = way + (i % 2 == 0 ? i : -i - 1) * 0.25;
            for (int out = 4; out < 26; out += 2) {
                double x = hx + Math.cos(a) * out, z = hz + Math.sin(a) * out;
                int c = this.at(Mth.floor(x), Mth.floor(z));
                if (c == NOWHERE) break;
                if ((c & (BUILT | 1)) != 0 || deep(c) > 1) continue;
                double eye = ground(c) + 1.6;
                int bits = 0;
                for (double[] b : new double[][] {{16, 2, 3.5}, {3, 0, 6.5}, {-4, 0, 6}, {-11, -3, 4}}) if (this.isClear(x, eye, z, s.part(b[0], b[1]).add(0, b[2], 0))) bits++;
                if (bits > 1) return true;
                break;
            }
        }
        return false;
    }

    /** Over the hill and under the leaves. */
    private boolean isClear(double x, double y, double z, Vec3 to) {
        double far = Math.hypot(to.x - x, to.z - z);
        for (double d = 1.5; d < far - 5; d++) {
            double k = d / far, h = Mth.lerp(k, y, to.y);
            int c = this.at(Mth.floor(Mth.lerp(k, x, to.x)), Mth.floor(Mth.lerp(k, z, to.z)));
            int on = ground(c) + deep(c);
            if (c == NOWHERE || h < on || cover(c) > 0 && h < on + cover(c) && ((c & 1) != 0 || h > on + 3)) return false;
        }
        return true;
    }
}
