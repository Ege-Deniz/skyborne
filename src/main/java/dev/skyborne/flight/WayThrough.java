package dev.skyborne.flight;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

import dev.skyborne.entity.DragonEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How a dragon with nobody on it gets from here to there when there's something in between. It flies straight as long as it can see
 * its way. When it can't, it works out a way through: over the roof, round the cliff, out between the ribs and in at the stable door.
 */
public final class WayThrough {
    /** Only so many steps of thinking: this is for getting out of a corner, not for crossing the map. */
    private static final int REACH = 22, MOST = 900;

    private final DragonEntity d;
    private final Deque<Vec3> route = new ArrayDeque<>();
    private @Nullable Vec3 goal, lastSeen;
    private int wait, stuck;

    public WayThrough(DragonEntity d) {
        this.d = d;
    }

    /** Server, every tick in the air. The next thing to fly at: the target itself, or the next corner on the way to it. */
    public Vec3 next(ServerLevel level, Vec3 target) {
        Vec3 at = this.d.position();
        double far = at.distanceTo(target);
        if (this.d.tickCount % 20 == 0) {
            this.stuck = far < 3 || this.lastSeen == null || at.distanceToSqr(this.lastSeen) > 1.5 ? Math.max(0, this.stuck - 1) : this.stuck + 1;
            this.lastSeen = at;
        }
        if (this.goal != null && this.goal.distanceToSqr(target) > 5 * 5) this.forget();
        if (!this.route.isEmpty()) {
            if (at.distanceToSqr(this.route.peek()) < 1.6 * 1.6) this.route.poll();
            else if (this.d.tickCount % 5 == 0 && this.route.size() > 1) { // cut the corner, if it's clear
                Vec3 first = this.route.poll(), second = this.route.peek();
                if (!this.clear(level, at, second)) this.route.push(first);
            }
            if (!this.route.isEmpty()) {
                if (--this.wait > 0) return this.route.peek();
                this.forget(); // it's taking too long: think again
            }
        }
        if (far < 3 || --this.wait > 0) return target;
        this.wait = 6;
        if (this.clear(level, at, far > 14 ? at.add(target.subtract(at).scale(14 / far)) : target)) return target;
        this.wait = 25;
        if (this.plan(level, at, target, 2) || far < 14 && this.plan(level, at, target, 1)) { // in big steps, or squeezing
            this.goal = target;
            this.wait = 40 + this.route.size() * 12;
            return this.route.peek();
        }
        return target;
    }

    /** It has tried for a good while, and it's still where it was. */
    public boolean hopeless() {
        return this.stuck > 9;
    }

    public void forget() {
        this.route.clear();
        this.goal = null;
        this.wait = 0;
    }

    public void reset() {
        this.forget();
        this.stuck = 0;
        this.lastSeen = null;
    }

    /** Whether it could fly straight there with its shoulders on. */
    private boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 way = to.subtract(from);
        double w = this.d.getBbWidth() * 0.5 + 0.15, h = this.d.getBbHeight();
        for (int i = 0; i < 5; i++) {
            Vec3 off = i == 4 ? new Vec3(0, h + 0.1, 0) : new Vec3((i & 1) == 0 ? w : -w, 0.35, (i & 2) == 0 ? w : -w);
            Vec3 a = from.add(off);
            BlockHitResult hit = level.clip(new ClipContext(a, a.add(way), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.d));
            if (hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceToSqr(a.add(way)) > 1.6 * 1.6) return false;
        }
        return true;
    }

    private record Node(int x, int y, int z, @Nullable Node from, double cost, double guess) {
        long key() {
            return key(this.x, this.y, this.z);
        }

        static long key(int x, int y, int z) {
            return (x + 512L) << 40 | (y + 512L) << 20 | z + 512L;
        }
    }

    private boolean plan(ServerLevel level, Vec3 start, Vec3 target, int step) {
        double w = this.d.getBbWidth() * 0.5 - 0.05, h = this.d.getBbHeight() - 0.05;
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.cost + a.guess * 1.3, b.cost + b.guess * 1.3));
        Map<Long, Double> best = new HashMap<>();
        Map<Long, Boolean> free = new HashMap<>();
        Node first = new Node(0, 0, 0, null, 0, start.distanceTo(target)), nearest = first;
        open.add(first);
        best.put(first.key(), 0.0);
        for (int n = 0; n < MOST && !open.isEmpty(); n++) {
            Node at = open.poll();
            if (at.cost > best.getOrDefault(at.key(), 1.0E9)) continue;
            if (at.guess < nearest.guess) nearest = at;
            Vec3 here = start.add(at.x * step, at.y * step, at.z * step);
            if (at.from != null && (at.guess < 2.5 || at.guess < 13 && this.clear(level, here, target))) {
                nearest = at;
                break;
            }
            if (Math.max(Math.abs(at.x), Math.abs(at.z)) >= REACH / step) continue; // far enough to see from there
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) for (int k = -1; k <= 1; k++) {
                if (i == 0 && j == 0 && k == 0) continue;
                int x = at.x + i, y = at.y + j, z = at.z + k;
                long key = Node.key(x, y, z);
                double cost = at.cost + step * Math.sqrt(i * i + j * j + k * k);
                if (cost >= best.getOrDefault(key, 1.0E9)) continue;
                Vec3 to = start.add(x * step, y * step, z * step);
                if (!free.computeIfAbsent(key, q -> level.isLoaded(net.minecraft.core.BlockPos.containing(to))
                        && level.noCollision(this.d, new AABB(to.x - w, to.y + 0.05, to.z - w, to.x + w, to.y + h, to.z + w)))) continue;
                best.put(key, cost);
                open.add(new Node(x, y, z, at, cost, to.distanceTo(target)));
            }
        }
        // no way there that it can see: the closest it can get will do, if that's any better than here
        if (nearest.from == null || nearest.guess > first.guess - 2 && Math.max(Math.abs(nearest.x), Math.abs(nearest.z)) < REACH / step) return false;
        this.route.clear();
        for (Node q = nearest; q.from != null; q = q.from) this.route.push(start.add(q.x * step, q.y * step, q.z * step));
        return true;
    }
}
