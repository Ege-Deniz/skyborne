package dev.skyborne.flight;

import java.util.List;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Warm air going up, wide enough to turn round in. It's over sunny country, over cliffs that stand in the wind, and over hot
 * springs, and there are always birds in it, which is how anybody ever knows. {@code client.Birds} keeps this up to date for the
 * country round you; {@link FlightPhysics} only asks.
 */
public final class RisingAir {
    /** From {@code base} up to {@code top}. {@code strong} is 1 for the best there is. */
    public record Column(double x, double z, double base, double top, double radius, float strong) {
        float at(double px, double py, double pz) {
            double dx = px - this.x, dz = pz - this.z, d = Math.sqrt(dx * dx + dz * dz) / this.radius;
            if (d >= 1 || py < this.base - 4 || py > this.top) return 0;
            double soft = 1 - d * d * d * d, up = Math.min(1, (this.top - py) / 22), in = Math.min(1, (py - this.base + 4) / 8);
            return (float) (this.strong * soft * up * in);
        }
    }

    /** A hole in a rock, big enough. {@code turn} is which way the rock runs, so you go through across it. */
    public record Eye(double x, double y, double z, double turn, double half, double tall) {
        /** Where you're going, moved over a little so that you go through instead of into. Only if you nearly were already. */
        Vec3 help(Vec3 at, Vec3 v) {
            double c = Math.cos(this.turn), n = Math.sin(this.turn), off = -(at.x - this.x) * n + (at.z - this.z) * c, to = -v.x * n + v.z * c;
            if (Math.abs(to) < 0.25 || off * to > 0 && Math.abs(off) > 9) return v;
            double t = Math.max(1, -off / to);
            if (t > 34) return v;
            double a = (at.x + v.x * t - this.x) * c + (at.z + v.z * t - this.z) * n, up = at.y + v.y * t - this.y, far = Math.hypot(a / this.half, up / this.tall);
            if (far < 0.42 || far > 1.75) return v;
            double k = (0.42 / far - 1) / Math.max(t, 4) * 0.7, da = Mth.clamp(a * k, -0.16, 0.16), du = Mth.clamp(up * k, -0.2, 0.2);
            return v.add(c * da, du, n * da);
        }
    }

    public static volatile List<Column> near = List.of();
    public static volatile List<Eye> eyes = List.of();

    private RisingAir() {}

    static Vec3 throughTheEye(Vec3 at, Vec3 v) {
        for (Eye e : eyes) v = e.help(at, v);
        return v;
    }

    /** Up it goes. Lean into a turn and it carries you round as well, so that you don't fall out of the side of it. */
    static Vec3 carry(Vec3 at, Vec3 v, float lean) {
        Column in = null;
        float much = 0;
        for (Column c : near) {
            float m = c.at(at.x, at.y, at.z);
            if (m > much) {
                much = m;
                in = c;
            }
        }
        if (in == null) return v;
        double dx = in.x - at.x, dz = in.z - at.z, far = Math.hypot(dx, dz), pull = far < 3 ? 0 : 0.11 * Math.min(1, Math.abs(lean) / 25) * Math.min(1, far / in.radius * 1.4) / far;
        return v.add(dx * pull, 0.1 * much, dz * pull);
    }

    public static float at(double x, double y, double z) {
        float best = 0;
        for (Column c : near) best = Math.max(best, c.at(x, y, z));
        return best;
    }
}
