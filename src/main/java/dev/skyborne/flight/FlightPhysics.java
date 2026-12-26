package dev.skyborne.flight;

import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.util.RandomSource;
import java.util.Iterator;

import dev.skyborne.block.GaleRingBlock;
import dev.skyborne.block.UpdraftVentBlock;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSkill;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Skyborne's flight model. Speeds are in blocks per tick (x20 for blocks per second).
 *
 * Built for feel, not realism. The nose follows your view on a critically damped spring, so turns are quick
 * but never twitchy and never overshoot. Speed eases toward a target instead of being pushed by forces, so you
 * can't stall and you never fight the dragon. Diving banks "momentum" that carries through the pull-out, so a
 * dive into a long low swoop over the water feels as big as it looks. The velocity swings toward the nose a
 * little behind it, which gives turns a slight, satisfying drift.
 *
 * The ground is not an enemy. Dive at it with W held and the nose comes up by itself in time for a long low swoop;
 * look down at it with nothing held and the dragon opens its wings and lands there.
 *
 * On top of that sits Flow: fly well (skim, thread gaps, pull out of dives low, roll, hit rings) and the dragon
 * gets faster. When it's full you feel it, and Sprint triggers a Surge. Nothing counts it out for you.
 *
 * Ridden flight runs on the rider's client (that client is authoritative for the vehicle, like a boat),
 * so it feels instant. Unridden flight (whistle calls, flying home, flying in formation) runs on the server.
 */
public final class FlightPhysics {
    // ---- tuning
    static final double CRUISE = 0.95;        // 19 blocks/s with no keys held
    static final double FAST = 1.4;           // x cruise while holding W
    static final double BOOST = 0.85;         // extra while holding Sprint
    static final double SURGE = 1.1;          // extra during a Surge
    static final double MAX_SPEED = 3.4;      // 68 blocks/s, a long boosted dive
    static final double SONIC_SPEED = 2.3;
    static final double GRIP = 0.3;           // how fast the velocity swings onto the nose (lower = more drift)
    static final double SKIM_HEIGHT = 1.8;    // how low a swoop goes by itself
    static final int CROUCH = 3;              // the first wingbeat comes on this tick of a take-off
    static final int CLEAR = 10;              // and from this one on, touching the ground is touching the ground
    private static final int[] NEAR = {4, 8}, FAR = {4, 8, 13, 18}; // how many ticks ahead it looks for rising ground

    /** Set by the client so the physics can tell the server about flying/pose changes without touching client classes here. */
    public static java.util.function.Consumer<DragonEntity> clientSync = d -> {};
    /** Set by the client: tells the server a memorable moment happened, for the advancement tree. */
    public static java.util.function.Consumer<String> clientAchieve = id -> {};
    private static final java.util.Map<String, String> STUNT_MOMENTS = java.util.Map.of(
            "ABOVE THE CLOUDS", "above_clouds", "BREACH", "breach", "SONIC BOOM", "sound_barrier",
            "THREAD THE NEEDLE", "needle", "FLYING WITH THE FLOCK", "slipstream");

    private FlightPhysics() {}

    // ================================================================ ridden

    public static void tickRidden(DragonEntity d, Player rider, Vec3 groundInput, FlightInput in) {
        FlightState f = d.flight;
        if (d.isDown()) in = new FlightInput(0, in.strafe(), false, false, false); // it has just enough left to set you down
        f.tickTimers();
        if (f.frostTicks > 0) f.frostTicks--;
        if (f.voiceIn > 0 && --f.voiceIn == 0) sound(d, d.callSound(), f.voiceLoud, d.getVoicePitch() * 1.08F);
        if (f.flying) {
            air(d, rider, in);
        } else {
            ground(d, rider, groundInput, in);
        }
        sync(d);
    }

    private static void ground(DragonEntity d, Player rider, Vec3 groundInput, FlightInput in) {
        FlightState f = d.flight;
        float yaw = Mth.approachDegrees(d.getYRot(), rider.getYRot(), 14.0F);
        d.setYRot(yaw);
        d.setXRot(0.0F);
        d.yBodyRot = d.yHeadRot = yaw;
        f.visualPitch = 0;
        f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.012F * d.staminaRegen());
        f.pose = FlightPose.GROUNDED;
        f.speed = d.getDeltaMovement().horizontalDistance();
        f.flow = Math.max(0, f.flow - 0.01F);
        f.launch = 0;
        f.settling = false;
        f.lean = 0;

        boolean jumpEdge = in.jump() && !f.jumpWas;
        f.jumpWas = in.jump();
        f.sprintWas = in.sprint();

        if (jumpEdge && (d.onGround() || d.isInWater())) {
            takeOff(d, in.sprint() || f.speed > 0.2);
            return;
        }
        // over the edge of something: it opens its wings when you ask, and by itself if there's a good way to go
        if (!d.onGround() && !d.isInWater() && (jumpEdge || d.getDeltaMovement().y < -0.5 && gapBelow(d.level(), d.position(), 7) > 5)) {
            f.flying = true;
            f.caughtMidair(f.speed);
            f.pose = FlightPose.GLIDE;
            sound(d, dev.skyborne.registry.ModSounds.FLAP.get(), 1.0F, d.getSpecies().flapPitch * 0.9F);
            return;
        }
        d.setSpeed(d.groundSpeed() * (in.sprint() ? 1.5F : 1.0F));
        d.walkTravel(groundInput);
        if (d.isInWater()) afloat(d, groundInput);
    }

    /** Down in the sea with somebody on its back: it comes up and paddles, like a very large duck, and you stay dry from the knees up. */
    private static void afloat(DragonEntity d, Vec3 input) {
        Vec3 v = d.getDeltaMovement(), on = Vec3.directionFromRotation(0, d.getYRot()).scale(input.z * 0.03);
        double under = d.getFluidHeight(FluidTags.WATER) - d.getBbHeight() * 0.45;
        double up = Mth.clamp(under * 0.12, -0.08, 0.3);
        d.setDeltaMovement(v.x + on.x, d.horizontalCollision ? Math.max(v.y, up) : v.y + (up - v.y) * 0.3, v.z + on.z);
        double going = v.horizontalDistance();
        if (under < 0.6 && going > 0.06 && d.tickCount % 3 == 0) {
            Vec3 left = new Vec3(on.z, 0, -on.x).normalize().scale(d.getBbWidth() * 0.55);
            double top = d.getY() + d.getFluidHeight(FluidTags.WATER) + 0.05;
            for (int side = -1; side <= 1; side += 2) {
                d.level().addParticle(ParticleTypes.SPLASH, d.getX() + left.x * side, top, d.getZ() + left.z * side, left.x * side * 0.05, 0.05, left.z * side * 0.05);
            }
        }
    }

    /** Which way along a wall there's more room: 1 is left, -1 is right. */
    private static int roomier(DragonEntity d, Vec3 left) {
        Vec3 flat = new Vec3(left.x, 0, left.z).normalize(), from = d.position().add(0, d.getBbHeight() / 2, 0);
        double[] room = new double[2];
        for (int i = 0; i < 2; i++) {
            Vec3 to = from.add(flat.scale(i == 0 ? 24 : -24));
            room[i] = d.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d)).getLocation().distanceToSqr(from);
        }
        return room[0] > room[1] ? 1 : room[1] > room[0] ? -1 : d.getId() % 2 == 0 ? 1 : -1;
    }

    /** Up the face of whatever it is, with bits coming off it. */
    private static void claws(DragonEntity d, Vec3 fwd) {
        Level level = d.level();
        Vec3 flat = new Vec3(fwd.x, 0, fwd.z).normalize(), at = d.position().add(flat.scale(d.getBbWidth() / 2 + 0.3)).add(0, d.getBbHeight() * 0.4, 0);
        BlockState wall = level.getBlockState(BlockPos.containing(at));
        if (wall.isAir()) return;
        RandomSource r = level.getRandom();
        for (int i = 0; i < 7; i++) {
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, wall), at.x + r.nextGaussian() * 0.5 - flat.x * 0.4, at.y + r.nextGaussian() * 0.4, at.z + r.nextGaussian() * 0.5 - flat.z * 0.4,
                    -flat.x * 0.15, -0.05, -flat.z * 0.15);
        }
        sound(d, wall.getSoundType().getStepSound(), 0.8F, 0.7F + r.nextFloat() * 0.2F);
    }

    /** Going through a treetop. Leaves don't stop a dragon that's flying, but they do make a fuss about it. */
    private static void rustle(DragonEntity d, Vec3 v) {
        Level level = d.level();
        RandomSource r = level.getRandom();
        for (int i = 0; i < 5; i++) {
            BlockPos at = BlockPos.containing(d.getRandomX(0.7), d.getRandomY(), d.getRandomZ(0.7));
            BlockState leaf = level.getBlockState(at);
            if (!(leaf.getBlock() instanceof LeavesBlock)) continue;
            for (int k = 0; k < 8; k++) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, leaf), at.getX() + r.nextDouble(), at.getY() + r.nextDouble(), at.getZ() + r.nextDouble(),
                        v.x * 0.4 + r.nextGaussian() * 0.1, 0.1, v.z * 0.4 + r.nextGaussian() * 0.1);
            }
            sound(d, leaf.getSoundType().getBreakSound(), 0.7F, 0.7F + r.nextFloat() * 0.3F);
            return;
        }
    }

    /** It gathers itself first. The wingbeats that do the lifting come in {@link #launch}. */
    private static void takeOff(DragonEntity d, boolean running) {
        FlightState f = d.flight;
        Vec3 look = Vec3.directionFromRotation(0, d.getYRot());
        boolean wet = d.isInWater();
        double run = running ? 0.6 : 0.25;
        d.setDeltaMovement(look.x * run, 0, look.z * run);
        f.flying = true;
        f.speed = run + 0.3;
        f.momentum = 0;
        f.yawVel = f.pitchVel = 0;
        f.settling = f.diving = false;
        f.running = running;
        f.launch = running || wet ? CROUCH : 1; // at a run, or afloat, there's nothing to push off from
        f.pose = FlightPose.CLIMB;
        if (f.launch < CROUCH) d.act("spring"); // the same bend of the legs, the other way round
    }

    /** One beat of its wings while climbing, in ticks: the climb plays the flying loop a quarter faster. Big wings take their time. */
    private static int beat(DragonEntity d) {
        return Mth.clamp(Math.round(d.getSpecies().flapTicks / 1.25F), 5, 16);
    }

    /** Getting off the ground: down on its haunches, up with the first beat, and a few more to be clear of the trees. */
    private static Vec3 launch(DragonEntity d, Vec3 nv) {
        FlightState f = d.flight;
        int t = f.launch++, beat = beat(d);
        if (t < CROUCH) return new Vec3(nv.x * 0.4, -0.05, nv.z * 0.4);
        if (d.verticalCollision && !d.verticalCollisionBelow && t > CROUCH) { // a roof
            f.launch = 0;
            return nv;
        }
        int since = t - CROUCH, n = since / beat, more = Math.max(2, Math.round(20F / beat)); // small wings need more of them
        if (since >= beat * more + 8) f.launch = 0;
        if (since % beat != 0 || n > more) return nv;
        // each beat after the first does as much as the time it takes
        double up = (n == 0 ? d.isInWater() ? 1.05 : 0.9 : beat * (n == 1 ? 0.037 : 0.026)) * (f.running ? 0.8 : 1);
        double on = (n == 0 ? 0.1 : beat * 0.028) * (f.running ? 1.6 : 1);
        Vec3 look = Vec3.directionFromRotation(0, d.getYRot());
        downbeat(d, n);
        return new Vec3(nv.x + look.x * on, Math.max(nv.y, 0) * 0.5 + up, nv.z + look.z * on);
    }

    /** What a wingbeat does to the ground, for as long as there is ground near enough: a ring of dust, or spray. */
    private static void downbeat(DragonEntity d, int n) {
        FlightState f = d.flight;
        Level level = d.level();
        f.shake = Math.max(f.shake, n == 0 ? 0.6F : 0.3F);
        f.fovKick = Math.max(f.fovKick, n == 0 ? 0.6F : 0.25F);
        sound(d, dev.skyborne.registry.ModSounds.FLAP.get(), n == 0 ? 1.0F : 0.8F, d.getSpecies().flapPitch * (n == 0 ? 0.88F : 0.96F));
        if (n == 0) sound(d, SoundEvents.BREEZE_WHIRL, 0.4F, 1.4F);
        double top = surface(level, d.getX(), d.getY(), d.getZ(), 0, 9, false);
        if (Double.isNaN(top)) return;
        BlockState below = level.getBlockState(BlockPos.containing(d.getX(), top - 0.5, d.getZ()));
        boolean wet = !below.getFluidState().isEmpty();
        int count = n == 0 ? 32 : 18;
        double wide = 2 + Math.min(n, 2) * 1.2;
        for (int i = 0; i < count; i++) {
            double a = i / (double) count * Math.PI * 2;
            double vx = Math.cos(a) * 0.5, vz = Math.sin(a) * 0.5;
            if (wet) level.addParticle(ParticleTypes.SPLASH, d.getX() + vx * wide * 1.5, top + 0.2, d.getZ() + vz * wide * 1.5, vx, 0.3, vz);
            else level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), d.getX() + vx * wide, top + 0.1, d.getZ() + vz * wide, vx, 0.15, vz);
            if (n == 0 && i % 3 == 0) level.addParticle(ParticleTypes.CLOUD, d.getX() + vx * 2.5, top + 0.2, d.getZ() + vz * 2.5, vx * 0.6, 0.02, vz * 0.6);
        }
    }

    // ================================================================ the ground

    private static boolean firm(BlockState s, boolean leaves) {
        return !s.isAir() && (s.isSolid() || !s.getFluidState().isEmpty()) && (leaves || !(s.getBlock() instanceof LeavesBlock));
    }

    /**
     * How high the ground or the water stands under a point, or NaN if there is none within {@code max} blocks. If the point is
     * inside a hill it's the top of the hill, as long as that's no more than {@code rise} up; a wall is not ground, and neither is an arch.
     */
    private static double surface(Level level, double x, double y, double z, int rise, int max, boolean leaves) {
        int bx = Mth.floor(x), by = Mth.floor(y + 0.5), bz = Mth.floor(z);
        int top = level.getHeight(leaves ? Heightmap.Types.MOTION_BLOCKING : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        if (top <= level.getMinY()) return Double.NaN; // nothing at all down there
        if (top <= by) return y - top > max ? Double.NaN : top; // open sky, and most of the time it is
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(bx, by, bz);
        if (firm(level.getBlockState(m), leaves)) {
            if (rise == 0) return by + 1;
            for (int i = 1; i <= rise; i++) {
                if (!firm(level.getBlockState(m.move(Direction.UP)), leaves)) return by + i;
            }
            return Double.NaN;
        }
        for (int i = 1; i <= max; i++) {
            if (firm(level.getBlockState(m.move(Direction.DOWN)), leaves)) return by - i + 1;
        }
        return Double.NaN;
    }

    /**
     * The steepest its nose will go of its own accord, in degrees: less and less as the ground comes up, and upwards if the
     * ground does. This is what turns a dive into a swoop. A dragon that likes what's down there (water, lava) isn't stopped.
     */
    private static float steepest(DragonEntity d, Vec3 v, double s, float look) {
        if (d.getSpecies() == DragonSpecies.THORNQUILL && look > 30) return 90; // it bounces, and it knows it does
        Level level = d.level();
        Vec3 at = d.position();
        double top = surface(level, at.x, at.y, at.z, 0, 56, true), low = Double.isNaN(top) ? 56 : at.y - top;
        if (low < 56 && athome(d, at.x, top, at.z)) return low < 2 && look < 30 ? (float) (20 * low) : 90; // skim it, or go right in
        // the last few blocks are left alone for the time it takes to get its nose up
        double room = Math.max(0, low - SKIM_HEIGHT - Math.max(0, -v.y) * 4);
        double most = Math.toDegrees(Math.asin(Mth.clamp(Math.min(Math.sqrt(0.28 * room), room * 0.1) / Math.max(s, 0.1), 0, 1)));
        double flat = v.horizontalDistance();
        if (flat > 0.3) {
            for (int ticks : low < 24 ? FAR : NEAR) {
                double x = at.x + v.x * ticks, z = at.z + v.z * ticks, there = surface(level, x, at.y, z, 8, 40, false);
                if (Double.isNaN(there) || athome(d, x, there, z)) continue;
                most = Math.min(most, Math.max(-35, Math.toDegrees(Math.atan2(at.y - there - SKIM_HEIGHT * 0.9, flat * ticks))));
            }
        }
        return (float) most;
    }

    /** Water to a Tidewyrm, lava to a Cinderhorn. */
    private static boolean athome(DragonEntity d, double x, double top, double z) {
        var fluid = d.level().getFluidState(BlockPos.containing(x, top - 0.5, z));
        return switch (d.getSpecies()) {
            case TIDEWYRM -> fluid.is(FluidTags.WATER);
            case CINDERHORN -> fluid.is(FluidTags.LAVA);
            default -> false;
        };
    }

    /**
     * Whether it's letting itself down onto the ground. It does when you look well down at it from close by and ask for nothing
     * else, or hold the way down. Ask for something else, or look up, and it's flying again.
     *
     * @return how far it still has to go, or -1 if it isn't landing
     */
    private static double settle(DragonEntity d, Player rider, FlightInput in, Vec3 v, double s, boolean busy) {
        FlightState f = d.flight;
        boolean down = in.descend() && !in.jump() && !in.sprint();
        boolean idle = in.forward() == 0 && !in.jump() && !in.sprint();
        if (busy || in.forward() < 0 || !down && !d.isDown() && (!idle || rider.getXRot() < 15)) {
            f.settling = false;
            return -1;
        }
        boolean spent = d.isDown();
        if (!f.settling && !down && !spent && rider.getXRot() < 35) return -1;
        Level level = d.level();
        Vec3 at = d.position();
        double top = surface(level, at.x, at.y, at.z, 0, spent ? 400 : 40, false);
        if (spent && Double.isNaN(top)) { // nothing down there at all: on, to wherever there is something
            f.settling = false;
            return -1;
        }
        double gap = Double.isNaN(top) ? 40 : Math.max(0, at.y - top);
        if (!f.settling && !spent && gap >= 4 + 8 * s) return -1;
        if (!Double.isNaN(top) && (athome(d, at.x, top, at.z) || level.getFluidState(BlockPos.containing(at.x, top - 0.5, at.z)).is(FluidTags.LAVA))) {
            f.settling = false; // not in there
            return -1;
        }
        if (!f.settling) {
            if (!down && !spent && dev.skyborne.entity.Claws.tempted(d, rider)) return -1; // you're after something down there
            f.settling = true;
            snap(d, s, 0.7F);
        }
        double ahead = surface(level, at.x + v.x * 5, at.y, at.z + v.z * 5, 8, 40, false);
        double left = Double.isNaN(ahead) ? gap : Mth.clamp(at.y - ahead, 0, gap);
        return spent ? Math.min(left, 6) : left; // from high up, it takes its time
    }

    /** The wings opening all at once. */
    private static void snap(DragonEntity d, double s, float loud) {
        FlightState f = d.flight;
        if (s < 0.9 || f.snapRest > 0) return;
        f.snapRest = 15;
        f.wake = Math.max(f.wake, (int) (18 * s));
        f.shake = Math.max(f.shake, (float) Math.min(0.45, s * 0.17));
        sound(d, dev.skyborne.registry.ModSounds.WING_SNAP.get(), loud * (float) Mth.clamp(s * 0.45, 0.4, 1), d.getSpecies().flapPitch);
    }

    private static void air(DragonEntity d, Player rider, FlightInput in) {
        FlightState f = d.flight;
        Level level = d.level();
        Vec3 v = d.getDeltaMovement();
        float yaw = d.getYRot();
        float pitch = d.getXRot();
        double s = f.speed;
        double gap = gapBelow(level, d.position(), 8);

        DragonSpecies species = d.getSpecies();
        boolean underwater = species == DragonSpecies.TIDEWYRM && d.isInWater(); // the Tidewyrm flies on underwater
        boolean hover = in.forward() < 0 && s < 0.45;      // S at low speed: hang in the air
        boolean braking = in.forward() < 0 && !hover;      // S at speed: flare the wings

        // ---------------------------------------------------------- where the nose wants to go
        float targetYaw = rider.getYRot() - (hover ? 0 : in.strafe() * 28.0F); // A/D carve the turn tighter
        float targetPitch = Mth.clamp(rider.getXRot(), -70.0F, 80.0F);
        if (in.jump()) targetPitch = Math.min(targetPitch, hover ? 0 : -32.0F);
        if (in.descend()) targetPitch = Math.max(targetPitch, hover ? 0 : 48.0F);
        if (hover) targetPitch = Mth.clamp(targetPitch, -15.0F, 20.0F);
        if (braking && !in.descend()) targetPitch -= (float) Mth.clamp((s - 0.8) * 16, 0, 16); // chest to the wind
        if (f.launch > 0) targetPitch = Math.min(targetPitch, -14.0F);
        // flown straight into something: it doesn't hang there, it goes up it with its claws until there's sky again
        boolean scrabbling = f.wallTicks > 2 && !hover && !braking && !in.descend() && !f.settling && f.slamTicks == 0;
        boolean busy = scrabbling || underwater || hover || f.launch > 0 || d.isNetted() || f.slamTicks + f.liftTicks + f.blinkTicks > 0;
        double drop = settle(d, rider, in, v, s, busy);
        boolean pullUp = false;
        if (f.settling) {
            // from wherever it was looking to nose up and chest out, by the time it gets there
            targetPitch = (float) Mth.lerp(Mth.clamp(drop / (2 + 4 * s), 0, 1), -14.0, Math.min(targetPitch, 45.0F));
        } else if (!busy && !in.descend() && s > 0.6 && targetPitch > -35.0F) {
            float most = steepest(d, v, s, targetPitch);
            pullUp = targetPitch > most;
            if (pullUp) targetPitch = most;
        }
        if (f.slamTicks > 0) targetPitch = 82.0F;
        if (scrabbling) targetPitch = Math.min(targetPitch, -58.0F);
        f.top.tick(d, rider, in, busy || f.settling || d.isDown());

        // ---------------------------------------------------------- steering on a critically damped spring
        double fastness = Mth.clamp(s / 2.4, 0.0, 1.0);
        float k = (float) Mth.lerp(fastness, 0.12, 0.045);   // stiffer when slow, wide arcs when fast
        float keep = (1.0F - Mth.sqrt(k)) * (1.0F - Mth.sqrt(k));
        float maxTurn = (float) Mth.lerp(fastness, 11.0, 5.5);
        if (hover) {
            k = 0.15F;
            keep = (1.0F - Mth.sqrt(k)) * (1.0F - Mth.sqrt(k));
            maxTurn = 12.0F;
        }
        // nimble species turn tighter, heavy ones carve wider arcs
        float agility = d.agility();
        if (pullUp) k = Math.max(k, 0.13F); // it has seen the ground as well
        k = Math.min(0.2F, k * agility);
        keep = (1.0F - Mth.sqrt(k)) * (1.0F - Mth.sqrt(k));
        maxTurn *= agility;
        f.yawVel = Mth.clamp(f.yawVel * keep + Mth.wrapDegrees(targetYaw - yaw) * k, -maxTurn, maxTurn);
        f.pitchVel = Mth.clamp(f.pitchVel * keep + (targetPitch - pitch) * k, pullUp ? -9.0F : -7.0F, 7.0F);
        // it leans into a turn before it's round it: some for how fast it's turning, some for how far it still wants to
        f.lean = Mth.clamp(f.yawVel * (hover ? 3.0F : 7.0F) + (hover ? 0 : Mth.wrapDegrees(targetYaw - yaw) * 0.4F) - in.strafe() * 10.0F, -78.0F, 78.0F);
        yaw += f.yawVel;
        pitch = Mth.clamp(pitch + f.pitchVel, -75.0F, 85.0F);

        Vec3 fwd = Vec3.directionFromRotation(pitch, yaw);
        Vec3 left = new Vec3(Math.cos(Math.toRadians(yaw)), 0, Math.sin(Math.toRadians(yaw)));
        double noseDown = -fwd.y;

        // ---------------------------------------------------------- speed: ease toward a target, never stall
        float power = d.flapPower();
        double cruise = CRUISE * power * (1.0 + 0.3 * f.flow);
        // beside the Elder you fall in with its pace, unless you're pushing on
        if (withElder(d) != null && in.forward() <= 0) cruise = dev.skyborne.entity.ElderEntity.SPEED;
        double target = hover ? 0.0 : braking ? 0.35 : in.forward() > 0 ? cruise * FAST : cruise;

        f.boosting = in.sprint() && !hover && !braking && f.stamina > 0.02F;
        if (f.boosting && f.surgeTicks == 0) {
            target += BOOST;
            if (f.frostTicks == 0) f.stamina -= 0.0055F;
        } else if (!f.boosting) {
            f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.0035F * d.staminaRegen());
        }
        if (f.surgeTicks > 0) target += SURGE;
        if (d.isNetted()) target *= 0.45;

        // diving banks speed, climbing spends it; it fades slowly once you level out so the dive carries
        f.momentum = Mth.clamp(f.momentum + noseDown * (noseDown > 0 ? 0.05 : 0.035), -0.45, 1.7);
        // (and what a climb cost it, it has back in a second)
        if (Math.abs(noseDown) < 0.25) f.momentum *= f.momentum > 0 ? 0.985 : 0.95;
        if (hover || braking) f.momentum *= 0.9;
        if (f.settling) f.momentum *= 0.8;
        target = Math.max(0.0, target + (hover ? 0 : f.momentum));
        if (f.settling) target = Math.min(target, 0.16 + 0.055 * drop);
        if (f.launch > 0) target = Math.max(target, 0.9);

        s += (target - s) * (f.settling ? 0.14 : target > s ? 0.07 : braking ? 0.12 : 0.035);
        s = Mth.clamp(s, 0.0, MAX_SPEED);
        s = f.top.speed(f, s, target, noseDown);

        // ---------------------------------------------------------- velocity swings onto the nose, a little behind it
        Vec3 desired = fwd.scale(s);
        if (in.jump() && !hover) desired = desired.add(0, 0.12, 0);
        double grip = GRIP;
        if (hover) {
            // nothing with wings hangs quite still
            double vy = in.jump() ? 0.32 : in.descend() ? -0.32 : gap > 1.5 ? 0.035 * Mth.sin(d.tickCount * 0.13F) : 0.0;
            desired = left.scale(in.strafe() * 0.3).add(0, vy, 0);
            grip = 0.2;
        } else if (f.settling) {
            // down more than along, and less of both the nearer it gets
            Vec3 flat = Vec3.directionFromRotation(0, yaw);
            double along = Math.min(desired.horizontalDistance(), 0.1 + 0.06 * drop);
            desired = new Vec3(flat.x * along, -Math.min(0.1 + 0.085 * drop, Math.max(0.35, s * 0.85)), flat.z * along);
            grip = 0.25;
        }
        Vec3 nv = v.add(desired.subtract(v).scale(grip));
        if (f.launch > 0) nv = launch(d, nv);

        if (scrabbling) {
            // no way up either, under a ledge or a roof: along it then, to whichever side is roomier, until it's past
            if (d.verticalCollision && !d.verticalCollisionBelow && f.wallSide == 0) f.wallSide = roomier(d, left);
            Vec3 along = new Vec3(left.x, 0, left.z).normalize().scale(0.42 * f.wallSide);
            nv = new Vec3(Mth.lerp(f.wallSide == 0 ? 0 : 0.35, nv.x, along.x), Math.max(nv.y, f.wallSide == 0 ? 0.34 : 0.05), Mth.lerp(f.wallSide == 0 ? 0 : 0.35, nv.z, along.z));
        }

        // ---------------------------------------------------------- barrel roll (double-tap A or D)
        int rollReq = FlightInput.pendingBarrelRoll;
        if (rollReq != 0) {
            FlightInput.pendingBarrelRoll = 0;
            if (f.barrelTicks == 0 && s > 0.3) {
                f.barrelTicks = 14;
                f.barrelDir = rollReq;
                nv = nv.add(left.scale(rollReq * 0.7));
                sound(d, dev.skyborne.registry.ModSounds.WING_SNAP.get(), 0.8F, species.flapPitch * 1.1F);
                stunt(d, "BARREL ROLL", 0.08F);
                clientRoll.accept(rollReq); // everybody else sees it too, and spinning is how you get out of a net
            }
        }

        // ---------------------------------------------------------- Surge: Sprint when it's all going right
        boolean sprintEdge = in.sprint() && !f.sprintWas;
        if (sprintEdge && f.brim && !hover) {
            f.brim = false;
            f.surgeTicks = 40;
            f.flow = 0.35F;
            f.flowO = 0.35F;
            f.momentum = Math.max(f.momentum, 0.6);
            f.shake = 0.9F;
            f.fovKick = 1.0F;
            nv = nv.add(fwd.scale(0.6));
            surgeFx(d, fwd);
            stunt(d, "SURGE", 0.0F);
        }
        f.sprintWas = in.sprint();
        f.jumpWas = in.jump();

        // ---------------------------------------------------------- free energy: thermals and gale rings
        f.thermal = thermalAt(d);
        if (f.thermal > 0) {
            nv = RisingAir.carry(d.position(), nv.add(0, 0.09 * f.thermal, 0), f.lean);
            f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.01F * f.thermal);
            f.flow = Math.min(1.0F, f.flow + 0.002F);
        }
        nv = galeRings(d, nv, fwd);

        // ---------------------------------------------------------- species skills
        if (f.slamTicks > 0) {
            f.slamTicks--;
            nv = new Vec3(nv.x * 0.85, Math.min(nv.y, -1.7), nv.z * 0.85);
            f.shake = Math.max(f.shake, 0.4F);
        }
        if (f.liftTicks > 0) {
            f.liftTicks--;
            nv = new Vec3(nv.x * 0.9, Math.max(nv.y, 1.35), nv.z * 0.9);
            f.shake = Math.max(f.shake, 0.25F);
        }
        if (d.isNetted()) nv = netted(d, nv);
        if (f.blinkTicks > 0) {
            f.blinkTicks--;
            nv = fwd.scale(3.6);
            s = Math.max(s, 1.7);
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.ELECTRIC_SPARK, d.getX() + (level.getRandom().nextDouble() - 0.5) * 2, d.getY() + 1,
                        d.getZ() + (level.getRandom().nextDouble() - 0.5) * 2, -nv.x * 0.2, 0, -nv.z * 0.2);
            }
        }
        // ---------------------------------------------------------- the world around you
        nv = swimming(d, nv, underwater);
        clouds(d, nv);
        drafting(d);
        if (f.frostTicks > 0 && d.tickCount % 2 == 0) {
            level.addParticle(ParticleTypes.SNOWFLAKE, d.getX(), d.getY() + 0.6, d.getZ(), -nv.x * 0.3, -0.05, -nv.z * 0.3);
        }

        // ---------------------------------------------------------- move
        d.setYRot(yaw);
        d.setXRot(pitch);
        d.yBodyRot = d.yHeadRot = yaw;
        d.setDeltaMovement(nv);
        nv = duck(d, rider, RisingAir.throughTheEye(d.position(), nv));
        d.move(MoverType.SELF, nv);
        d.resetFallDistance();
        if (d.tickCount % 3 == 0) rustle(d, nv);
        // head on, not brushing past
        Vec3 ahead = new Vec3(fwd.x, 0, fwd.z).normalize();
        boolean blocked = d.horizontalCollision && d.getDeltaMovement().dot(ahead) < fwd.scale(s).dot(ahead) * 0.16;
        f.wallTicks = blocked ? Math.min(12, f.wallTicks + 1) : Math.max(0, f.wallTicks - 2);
        if (f.wallTicks == 0) f.wallSide = 0;
        if (scrabbling && blocked && d.tickCount % 4 == 0) claws(d, fwd);

        if (d.horizontalCollision && s > 0.7 && f.wallTicks < 3) {
            // a glancing bump, not a crash: shed speed, shake, carry on
            s *= 0.45;
            f.momentum = Math.min(f.momentum, 0);
            f.shake = 0.8F;
            sound(d, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8F, 0.6F);
        }

        boolean inLava = species == DragonSpecies.CINDERHORN && d.isInLava(); // a Cinderhorn skims lava like water
        boolean touching = (d.onGround() || (d.isInWater() && species != DragonSpecies.TIDEWYRM) || inLava) && (f.launch == 0 || f.launch > CLEAR);
        if (touching && !in.jump()) {
            boolean wantsLand = (in.descend() || s < 0.55 || hover || braking || f.settling || f.slamTicks > 0) && !inLava;
            if (f.slamTicks > 0) {
                f.slamTicks = 0;
                f.shake = 1.4F;
                f.fovKick = 1.0F;
                stunt(d, "MAGMA QUAKE", 0.15F);
            }
            if (wantsLand) {
                land(d, nv);
                return;
            }
            // too fast to land: bounce off the surface and keep skimming
            boolean springy = species == DragonSpecies.THORNQUILL && d.onGround(); // a Thornquill bounces like a ball
            Vec3 bounce = new Vec3(nv.x, Math.max(nv.y, springy ? Math.max(0.6, -nv.y * 0.75) : 0.22), nv.z);
            if (springy && f.stuntTimer < 85) stunt(d, "BOUNCE", 0.05F);
            if (inLava) {
                clientAchieve.accept("lava_skim");
                for (int i = 0; i < 10; i++) {
                    level.addParticle(ParticleTypes.LAVA, d.getX() + (level.getRandom().nextDouble() - 0.5) * 3, d.getY() + 0.3,
                            d.getZ() + (level.getRandom().nextDouble() - 0.5) * 3, 0, 0.3, 0);
                }
            }
            d.setDeltaMovement(bounce);
            f.pitchVel = Math.min(f.pitchVel, -2.0F);
            if (d.isInWater()) {
                for (int i = 0; i < 12; i++) {
                    level.addParticle(ParticleTypes.SPLASH, d.getX() + (level.getRandom().nextDouble() - 0.5) * 3, d.getY() + 0.3,
                            d.getZ() + (level.getRandom().nextDouble() - 0.5) * 3, -nv.x * 0.3, 0.4, -nv.z * 0.3);
                }
            }
        }

        f.stamina = Math.max(0, f.stamina);
        f.speed = s;
        stunts(d, s, pitch, gap, left);
        f.flow = Math.max(0.0F, f.flow - (hover ? 0.004F : 0.0012F));
        sonicBoom(d, nv);
        effects(d, nv, gap);

        // what it still has from a dive it carries on open wings; there's no need to flap
        boolean carried = f.momentum > 0.35 && !f.boosting && f.surgeTicks == 0;
        FlightPose pose;
        if (f.launch > 0) pose = FlightPose.CLIMB;
        else if (hover) pose = FlightPose.HOVER;
        else if (braking || f.settling) pose = FlightPose.BRAKE;
        else if (pitch > 35.0F && s > 1.2) pose = FlightPose.DIVE;
        else if (in.jump() || pitch < -15.0F && !carried) pose = FlightPose.CLIMB;
        else if (in.forward() > 0 && !carried || f.boosting || f.surgeTicks > 0 || s < 0.7) pose = FlightPose.FLAP;
        else pose = FlightPose.GLIDE;
        if (f.top.hanging()) pose = FlightPose.GLIDE;
        if (pose != f.pose) {
            if (f.pose == FlightPose.DIVE) snap(d, s, 1.0F);
            else if (pose == FlightPose.BRAKE) snap(d, s, 0.8F);
        }
        f.pose = pose;
    }

    /** Set by the client: tells the server the rider is rolling out of a net. */
    public static java.util.function.IntConsumer clientRoll = dir -> {};

    /** Ropes over the wings: it sinks, wallows and can barely climb until they come off. */
    /** There's somebody sitting on top. Whatever's over their head, now or in a moment, it goes under with room to spare. */
    private static Vec3 duck(DragonEntity d, Player rider, Vec3 nv) {
        double head = rider.getY() + rider.getBbHeight() + 0.5 - d.getY(), back = d.getBbHeight() * 0.7;
        if (head <= back) return nv;
        double y = nv.y;
        for (int k = 0; k < 4; k++) {
            Vec3 from = d.position().add(nv.x * k * 1.6, back, nv.z * k * 1.6);
            var hit = d.level().clip(new net.minecraft.world.level.ClipContext(from, from.add(0, head - back, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, d));
            if (hit.getType() == HitResult.Type.MISS) continue;
            y = Math.min(y, -(from.y + head - back - hit.getLocation().y) / (1 + k * 1.6));
        }
        return y == nv.y ? nv : new Vec3(nv.x, Math.max(y, -0.9), nv.z);
    }

    private static Vec3 netted(DragonEntity d, Vec3 nv) {
        FlightState f = d.flight;
        f.momentum = Math.min(f.momentum, 0.2);
        f.surgeTicks = 0;
        f.shake = Math.max(f.shake, 0.18F);
        double wallow = Math.sin(d.tickCount * 0.5) * 0.05;
        return new Vec3(nv.x + wallow, Math.min(nv.y, 0.1) - 0.09, nv.z - wallow);
    }

    // ================================================================ flow and stunts

    /** Tidewyrm only: it keeps flying underwater, slower and trailing bubbles, and bursts out in a spray. */
    private static Vec3 swimming(DragonEntity d, Vec3 nv, boolean underwater) {
        FlightState f = d.flight;
        Level level = d.level();
        if (underwater != f.underwaterWas) {
            for (int i = 0; i < 40; i++) {
                double a = level.getRandom().nextDouble() * Math.PI * 2, sp = 0.3 + level.getRandom().nextDouble() * 0.5;
                level.addParticle(ParticleTypes.SPLASH, d.getX() + Math.cos(a) * 1.5, d.getY() + 0.8, d.getZ() + Math.sin(a) * 1.5,
                        Math.cos(a) * sp, 0.5 + level.getRandom().nextDouble() * 0.5, Math.sin(a) * sp);
            }
            sound(d, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.0F, underwater ? 0.8F : 1.1F);
            f.shake = Math.max(f.shake, 0.5F);
            if (!underwater && nv.y > 0.3) stunt(d, "BREACH", 0.12F);
            f.underwaterWas = underwater;
        }
        if (!underwater) return nv;
        for (int i = 0; i < 3; i++) {
            level.addParticle(ParticleTypes.BUBBLE, d.getX() + (level.getRandom().nextDouble() - 0.5) * 2, d.getY() + 0.6,
                    d.getZ() + (level.getRandom().nextDouble() - 0.5) * 2, -nv.x * 0.2, 0.1, -nv.z * 0.2);
        }
        return nv.length() > 1.5 ? nv.scale(0.94) : nv;
    }

    /** Flying through the cloud deck: mist all around and cool air that eases your dragon's breathing. */
    private static void clouds(DragonEntity d, Vec3 nv) {
        FlightState f = d.flight;
        Level level = d.level();
        if (level.dimension() != Level.OVERWORLD) return;
        float deck = level.environmentAttributes().getValue(EnvironmentAttributes.CLOUD_HEIGHT, d.position());
        double dy = d.getY() + 1 - deck;
        if (dy > -1 && dy < 5) {
            for (int i = 0; i < 6; i++) {
                level.addParticle(ParticleTypes.CLOUD, d.getX() + (level.getRandom().nextDouble() - 0.5) * 8, d.getY() + (level.getRandom().nextDouble() - 0.3) * 4,
                        d.getZ() + (level.getRandom().nextDouble() - 0.5) * 8, -nv.x * 0.1, 0, -nv.z * 0.1);
            }
            f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.002F);
            f.shake = Math.max(f.shake, 0.12F);
        }
        boolean above = dy >= 5;
        if (above && !f.aboveCloudsWas && nv.y > 0) stunt(d, "ABOVE THE CLOUDS", 0.15F);
        f.aboveCloudsWas = above;
    }

    /** Flying close to a wild flock: you ride their slipstream, and if you stay with them long enough they notice. */
    /** The Elder, if you are flying beside it. */
    private static dev.skyborne.entity.@org.jspecify.annotations.Nullable ElderEntity withElder(DragonEntity d) {
        for (dev.skyborne.entity.ElderEntity e : d.level().getEntitiesOfClass(dev.skyborne.entity.ElderEntity.class, d.getBoundingBox().inflate(64))) {
            if (!e.isLight() && e.near(d.position())) return e;
        }
        return null;
    }

    private static void drafting(DragonEntity d) {
        FlightState f = d.flight;
        if (withElder(d) != null) { // the air it moves would carry anything
            f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.012F);
            f.flow = Math.min(1.0F, f.flow + 0.003F);
        }
        boolean near = !d.level().getEntitiesOfClass(DragonEntity.class, d.getBoundingBox().inflate(14), o -> o != d && o.isInWildFlock()).isEmpty();
        if (!near) {
            f.flockTicks = Math.max(0, f.flockTicks - 2);
            return;
        }
        f.flockTicks++;
        f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.004F);
        f.flow = Math.min(1.0F, f.flow + 0.0015F);
        if (f.flockTicks == 60) stunt(d, "IN THEIR SLIPSTREAM", 0.05F);
        if (f.flockTicks == 300) stunt(d, "FLYING WITH THE FLOCK", 0.2F);
    }

    /**
     * Rider's client: the skill key was pressed and the dragon agreed. This is the flight half of the skill; the
     * server does the rest when the packet arrives.
     */
    public static void startSkill(DragonEntity d) {
        FlightState f = d.flight;
        DragonSkill skill = d.getSkill();
        switch (skill) {
            case SHADOW_VEIL -> {
                if (f.flying) {
                    f.surgeTicks = Math.max(f.surgeTicks, 30);
                    f.momentum = Math.max(f.momentum, 0.5);
                }
                f.fovKick = 0.8F;
            }
            case MAGMA_QUAKE -> {
                if (f.flying) f.slamTicks = 60;
                else f.shake = 1.2F;
            }
            case STORM_BLINK -> {
                if (f.flying) {
                    f.blinkTicks = 4;
                } else {
                    Vec3 look = Vec3.directionFromRotation(0, d.getYRot());
                    d.setDeltaMovement(look.x * 2.2, 0.6, look.z * 2.2);
                }
                f.fovKick = 1.0F;
            }
            case DUST_DEVIL -> {
                if (f.flying) {
                    f.liftTicks = 26; // straight up, riding its own whirlwind
                } else {
                    d.setDeltaMovement(d.getDeltaMovement().add(0, 1.4, 0));
                }
                f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.25F);
                f.fovKick = 0.8F;
            }
            case WINTERS_WAKE -> {
                f.frostTicks = 200;
                f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.3F);
            }
            default -> {}
        }
        f.shake = Math.max(f.shake, 0.6F);
        stunt(d, "SKILL", 0.1F);
    }

    /**
     * Something worth doing just happened. Nobody keeps score: it flies a little better for it, the air shows it, the diary
     * remembers the big ones, and now and then the dragon has something to say about it.
     */
    static void stunt(DragonEntity d, String name, float flowGain) {
        FlightState f = d.flight;
        String moment = STUNT_MOMENTS.get(name);
        if (moment != null) clientAchieve.accept(moment);
        boolean again = f.stuntTimer > 0 && name.equals(f.stunt); // the same trick twice running is less of a surprise
        f.flow = Math.min(1.0F, f.flow + flowGain * d.getPersonality().flowGain * (again ? 0.35F : 1.25F));
        f.stunt = name;
        f.stuntTimer = 100;
        if (flowGain >= 0.07F) f.wake = Math.max(f.wake, 30);
        if (!again) answer(d, moment != null || name.equals("SURGE") ? 0.2F : flowGain);
    }

    /** Its own call in its own voice, a breath later. Some dragons have something to say about everything. */
    private static void answer(DragonEntity d, float fun) {
        FlightState f = d.flight;
        if (f.voiceRest > 0) return;
        float enough;
        switch (d.getPersonality()) {
            case PLAYFUL -> { enough = 0.05F; f.voiceLoud = 0.9F; }
            case BRAVE -> { enough = 0.08F; f.voiceLoud = 1.0F; }
            case GREEDY -> { enough = 0.1F; f.voiceLoud = 0.8F; }
            case SHY -> { enough = 0.12F; f.voiceLoud = 0.45F; }
            default -> { enough = 0.15F; f.voiceLoud = 0.6F; } // the lazy ones need a reason
        }
        if (fun < enough) return;
        f.voiceIn = 8;
        f.voiceRest = (int) (2400 * enough) + 60;
    }

    private static void stunts(DragonEntity d, double s, float pitch, double gap, Vec3 left) {
        FlightState f = d.flight;
        Level level = d.level();

        // skimming: fast and low over ground or water
        if (gap < 2.5 && s > 1.0) {
            f.skimTicks++;
            f.flow = Math.min(1.0F, f.flow + 0.003F);
            if (f.skimTicks == 12) stunt(d, "SKIM", 0.06F);
            else if (f.skimTicks % 60 == 0) stunt(d, "LONG SKIM", 0.08F);
        } else {
            f.skimTicks = 0;
        }

        // dive and pull-out: the lower you level off, the better
        if (pitch > 40.0F && s > 1.5) f.diving = true;
        if (f.diving && pitch < 8.0F) {
            f.diving = false;
            if (gap < 5) stunt(d, "LOW PULL-OUT", 0.16F);
            else stunt(d, "PULL-OUT", 0.07F);
        }

        // hard turn at speed
        if (Math.abs(f.yawVel) > 5.0F && s > 1.2) {
            if (++f.hardTurnTicks == 20) stunt(d, "HARD TURN", 0.05F);
        } else {
            f.hardTurnTicks = 0;
        }

        // close calls: something solid just off a wingtip
        if (s > 1.2 && f.nearMissCooldown == 0 && d.tickCount % 2 == 0) {
            Vec3 c = d.position().add(0, 0.9, 0);
            double reach = d.getBbWidth() * 0.5 + 2.0;
            boolean l = level.clip(new ClipContext(c, c.add(left.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d)).getType() != HitResult.Type.MISS;
            boolean r = level.clip(new ClipContext(c, c.add(left.scale(-reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d)).getType() != HitResult.Type.MISS;
            if (l && r) {
                stunt(d, "THREAD THE NEEDLE", 0.14F);
                f.nearMissCooldown = 30;
            } else if (l || r) {
                stunt(d, "CLOSE CALL", 0.05F);
                f.nearMissCooldown = 30;
            }
        }
    }

    private static void surgeFx(DragonEntity d, Vec3 fwd) {
        Level level = d.level();
        Vec3 c = d.position().add(0, 1, 0);
        for (int i = 0; i < 48; i++) {
            double a = i / 48.0 * Math.PI * 2;
            Vec3 r = perpendicular(fwd, a);
            level.addParticle(ParticleTypes.CLOUD, c.x + r.x * 1.5, c.y + r.y * 1.5, c.z + r.z * 1.5, r.x * 0.7 - fwd.x * 0.3, r.y * 0.7 - fwd.y * 0.3, r.z * 0.7 - fwd.z * 0.3);
        }
        sound(d, dev.skyborne.registry.ModSounds.FLAP.get(), 1.4F, d.getSpecies().flapPitch * 0.75F);
        sound(d, dev.skyborne.registry.ModSounds.WING_SNAP.get(), 1.0F, d.getSpecies().flapPitch * 0.9F);
        sound(d, SoundEvents.WIND_CHARGE_BURST.value(), 1.2F, 0.6F);
        sound(d, SoundEvents.BREEZE_WHIRL, 1.0F, 0.8F);
    }

    private static void land(DragonEntity d, Vec3 velocity) {
        FlightState f = d.flight;
        Level level = d.level();
        f.flying = false;
        f.pose = FlightPose.GROUNDED;
        f.sonic = false;
        f.diving = false;
        f.settling = false;
        f.launch = 0;
        f.lean = 0;
        f.momentum = 0;
        f.yawVel = f.pitchVel = 0;
        double impact = Math.max(-velocity.y, 0) + velocity.horizontalDistance() * 0.4;
        d.setDeltaMovement(velocity.multiply(0.5, 0, 0.5));
        d.setXRot(0);
        BlockState below = level.getBlockState(d.blockPosition().below());
        int n = (int) Mth.clamp(impact * 40, 8, 50);
        for (int i = 0; i < n; i++) {
            double a = level.getRandom().nextDouble() * Math.PI * 2;
            double sp = 0.2 + level.getRandom().nextDouble() * 0.4 * (1 + impact);
            if (d.isInWater()) {
                level.addParticle(ParticleTypes.SPLASH, d.getX(), d.getY() + 0.3, d.getZ(), Math.cos(a) * sp, 0.4, Math.sin(a) * sp);
            } else if (!below.isAir()) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), d.getX() + Math.cos(a) * 1.5, d.getY() + 0.1, d.getZ() + Math.sin(a) * 1.5, Math.cos(a) * sp, 0.2, Math.sin(a) * sp);
            }
        }
        if (impact > 0.6) {
            f.shake = (float) Math.min(1.0, impact);
            sound(d, below.getSoundType().getFallSound(), 1.2F, 0.6F);
        }
        sound(d, dev.skyborne.registry.ModSounds.FLAP.get(), 0.7F, d.getSpecies().flapPitch * 1.1F);
    }

    // ================================================================ unridden flight (server)

    /**
     * Flies toward the dragon's flight target. Simple but sturdy: hold a cruise height, climb over anything in the way,
     * slow down on approach and land when close.
     */
    /**
     * Server: flies a dragon towards a point, for riders who aren't players. Unlike the autopilot it never means to land, and it
     * keeps its speed through turns. With {@code terrain} it goes over hills instead of into them.
     */
    public static void steer(DragonEntity d, Vec3 target, double speed, boolean terrain) {
        Vec3 pos = d.position(), v = d.getDeltaMovement(), to = target.subtract(pos);
        double hd = to.horizontalDistance();
        double wantY = target.y;
        if (terrain) {
            Vec3 flat = hd > 0.01 ? new Vec3(to.x / hd, 0, to.z / hd) : Vec3.ZERO;
            for (double ahead = 0; ahead <= Math.min(hd, 20); ahead += 5) {
                int ground = d.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, Mth.floor(pos.x + flat.x * ahead), Mth.floor(pos.z + flat.z * ahead));
                wantY = Math.max(wantY, ground + 3.5);
            }
        }
        double near = Math.min(1.0, (hd + Math.abs(wantY - pos.y)) * 0.09 + 0.12);
        Vec3 aim = hd > 0.01 ? new Vec3(to.x / hd, 0, to.z / hd).scale(Math.min(speed * near, hd * 0.25)) : Vec3.ZERO;
        Vec3 nv = v.add(new Vec3(aim.x, Mth.clamp((wantY - pos.y) * 0.14, -0.85, 0.7), aim.z).subtract(v).scale(0.14));
        if (d.horizontalCollision) nv = new Vec3(nv.x, Math.max(nv.y, 0.45), nv.z);
        double flat = nv.horizontalDistance();
        if (flat > 0.06) {
            float yaw = (float) (Mth.atan2(nv.z, nv.x) * Mth.RAD_TO_DEG) - 90.0F;
            d.setYRot(Mth.approachDegrees(d.getYRot(), yaw, 11.0F));
        }
        d.yBodyRot = d.yHeadRot = d.getYRot();
        nose(d, nv, -40, 55, 5.0F);
        d.setDeltaMovement(nv);
        d.move(MoverType.SELF, nv);
        d.resetFallDistance();
        FlightPose pose = flat < 0.3 ? FlightPose.HOVER : nv.y > 0.12 ? FlightPose.CLIMB : nv.y < -0.45 ? FlightPose.DIVE : nv.y < -0.12 ? FlightPose.GLIDE : FlightPose.FLAP;
        d.setServerFlight(true, pose);
    }

    /**
     * Where the nose of a dragon nobody is riding points. The game levels every creature's head once a tick, just before this, so
     * the angle has to be kept here or it never gets past the first few degrees. Slow and hovering means level.
     */
    private static void nose(DragonEntity d, Vec3 v, float up, float down, float step) {
        FlightState f = d.flight;
        if (d.tickCount - f.noseAt > 2) f.nose = 0;
        f.noseAt = d.tickCount;
        double flat = v.horizontalDistance();
        float want = (float) (-Math.toDegrees(Math.atan2(v.y, Math.max(0.12, flat))) * Mth.clamp(flat * 2, 0, 1));
        f.nose = Mth.approach(f.nose, Mth.clamp(want, up, down), step);
        d.setXRot(f.nose);
    }

    /** Somewhere to come down when it has nowhere to be: here, unless here is lava or nothing at all. Then it goes to whoever it belongs to, or on until there's land. */
    private static Vec3 comeDown(DragonEntity d) {
        Vec3 at = d.position();
        double top = surface(d.level(), at.x, at.y, at.z, 0, 400, false);
        boolean lava = !Double.isNaN(top) && d.level().getFluidState(BlockPos.containing(at.x, top - 0.5, at.z)).is(FluidTags.LAVA);
        if (!Double.isNaN(top) && (!lava || d.getSpecies() == DragonSpecies.CINDERHORN)) return new Vec3(at.x, at.y - 20, at.z);
        var owner = d.getOwner();
        return owner != null && owner.level() == d.level() ? owner.position().add(0, 1, 0) : at.add(Vec3.directionFromRotation(0, d.getYRot()).scale(30)).add(0, -7, 0); // the autopilot puts the 7 back: level, then
    }

    public static void tickAutopilot(DragonEntity d) {
        Vec3 target = d.getFlightTarget();
        Vec3 pos = d.position();
        Vec3 v = d.getDeltaMovement();
        if (target == null) {
            target = comeDown(d); // nothing to do: glide down and land
        }
        Vec3 goal = target;
        if (d.getFlightTarget() != null) target = d.wayRound(target);
        boolean round = target != goal;
        Vec3 to = target.subtract(pos);
        double hd = Math.sqrt(to.x * to.x + to.z * to.z);
        boolean formation = d.isInFormation();

        double cruiseY = target.y + (hd > 14 && !formation && !round ? 7 : 0);
        double groundY = pos.y - gapBelow(d.level(), pos, 24);
        if (!round) cruiseY = Math.max(cruiseY, Math.min(groundY + 4, target.y + 4) + (hd > 8 ? 0 : -4));

        Vec3 flat = hd > 1.0E-3 ? new Vec3(to.x / hd, 0, to.z / hd) : Vec3.directionFromRotation(0, d.getYRot());
        Vec3 eye = pos.add(0, 1.0, 0);
        double ahead = Math.min(9, hd); // a cliff behind the nest is no reason not to land on it
        if (ahead > 1.5 && !round) {
            BlockHitResult hit = d.level().clip(new ClipContext(eye, eye.add(flat.scale(ahead)).add(0, -0.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d));
            if (hit.getType() != HitResult.Type.MISS || d.horizontalCollision) cruiseY = Math.max(cruiseY, pos.y + 5);
        }

        double maxSpeed = formation ? 2.0 : 0.95;
        double hSpeed = Math.min(maxSpeed, round ? hd * 0.12 + 0.05 : hd * (formation ? 0.16 : 0.07) + 0.1);
        double vSpeed = Mth.clamp((cruiseY - pos.y) * (round ? 0.15 : 0.08), -0.4, 0.45);
        Vec3 desired = new Vec3(flat.x * hSpeed, vSpeed, flat.z * hSpeed);
        Vec3 nv = v.add(desired.subtract(v).scale(formation ? 0.16 : round ? 0.2 : 0.08));

        float targetYaw = hd > 0.5 ? (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F : d.getYRot();
        if (formation && d.getFormationLeader() != null) {
            targetYaw = d.getFormationLeader().getYRot();
        }
        float yaw = Mth.approachDegrees(d.getYRot(), targetYaw, 8.0F);
        d.setYRot(yaw);
        nose(d, nv, -45, 60, 4.0F);
        d.yBodyRot = d.yHeadRot = yaw;
        d.setDeltaMovement(nv);
        d.move(MoverType.SELF, nv);
        d.resetFallDistance();

        double speed = nv.length();
        FlightPose pose;
        if (nv.y > 0.08 || speed < 0.35) pose = speed < 0.35 ? FlightPose.HOVER : FlightPose.CLIMB;
        else if (nv.y < -0.25) pose = FlightPose.GLIDE;
        else pose = speed > 1.3 ? FlightPose.GLIDE : FlightPose.FLAP;
        d.setServerFlight(true, pose);

        boolean arrived = d.getFlightTarget() == null || !round && (hd < 2.5 && pos.y - target.y < 2.5 && !formation)
                || d.isCalled() && pos.distanceToSqr(goal.x, pos.y, goal.z) < 10 * 10 && pos.y - goal.y >= 2.5; // you're indoors: the roof will do
        if ((d.onGround() || d.isInWater()) && (arrived || d.getFlightTarget() == null)) {
            d.setServerFlight(false, FlightPose.GROUNDED);
            d.onAutopilotLanded();
        }
    }

    // ================================================================ helpers and effects

    /** Air gap below a point, up to max blocks (max if nothing solid or wet is found). */
    public static double gapBelow(Level level, Vec3 pos, int max) {
        BlockPos.MutableBlockPos m = BlockPos.containing(pos).mutable();
        for (int i = 0; i <= max; i++) {
            BlockState s = level.getBlockState(m);
            if (!s.isAir() && (s.isSolid() || !s.getFluidState().isEmpty())) {
                return Math.max(0, pos.y - (m.getY() + 1));
            }
            m.move(0, -1, 0);
        }
        return max;
    }

    private static float thermalAt(DragonEntity d) {
        float best = RisingAir.at(d.getX(), d.getY(), d.getZ());
        Level level = d.level();
        for (Iterator<BlockPos> it = WindMap.VENTS.iterator(); it.hasNext(); ) {
            BlockPos p = it.next();
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof UpdraftVentBlock)) {
                it.remove();
                continue;
            }
            if (!s.getValue(UpdraftVentBlock.LIT)) continue;
            double dx = d.getX() - (p.getX() + 0.5), dz = d.getZ() - (p.getZ() + 0.5);
            double dy = d.getY() - p.getY();
            if (dx * dx + dz * dz < 2.6 && dy > -1 && dy < WindMap.VENT_HEIGHT) {
                best = Math.max(best, (float) (1.0 - dy / WindMap.VENT_HEIGHT * 0.6));
            }
        }
        return best;
    }

    private static Vec3 galeRings(DragonEntity d, Vec3 nv, Vec3 fwd) {
        FlightState f = d.flight;
        Level level = d.level();
        Vec3 c = d.position().add(0, 0.8, 0);
        for (Iterator<BlockPos> it = WindMap.RINGS.iterator(); it.hasNext(); ) {
            BlockPos p = it.next();
            if (!(level.getBlockState(p).getBlock() instanceof GaleRingBlock)) {
                it.remove();
                continue;
            }
            if (f.ringCooldowns.containsKey(p)) continue;
            if (c.distanceToSqr(Vec3.atCenterOf(p)) < WindMap.RING_RADIUS * WindMap.RING_RADIUS) {
                f.ringCooldowns.put(p.immutable(), 40);
                f.ringChain = f.ringChainTimer > 0 ? f.ringChain + 1 : 1;
                f.ringChainTimer = 100;
                double boost = 0.55 + 0.12 * Math.min(f.ringChain - 1, 5);
                f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.25F);
                f.fovKick = 1.0F;
                stunt(d, f.ringChain > 1 ? "RING CHAIN" : "GALE RING", 0.12F);
                f.shake = 0.4F;
                Vec3 dir = nv.lengthSqr() > 1.0E-4 ? nv.normalize() : fwd;
                nv = nv.add(dir.scale(boost));
                Vec3 rc = Vec3.atCenterOf(p);
                for (int i = 0; i < 40; i++) {
                    double a = i / 40.0 * Math.PI * 2;
                    level.addParticle(ParticleTypes.END_ROD, rc.x, rc.y, rc.z, Math.cos(a) * 0.35, Math.sin(a) * 0.35, (level.getRandom().nextDouble() - 0.5) * 0.35);
                }
                sound(d, SoundEvents.WIND_CHARGE_BURST.value(), 1.0F, 1.1F);
                sound(d, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.9F);
            }
        }
        return nv;
    }

    private static void sonicBoom(DragonEntity d, Vec3 nv) {
        FlightState f = d.flight;
        double s = nv.length();
        if (!f.sonic && s > SONIC_SPEED) {
            f.sonic = true;
            f.shake = 1.0F;
            stunt(d, "SONIC BOOM", 0.1F);
            f.fovKick = 1.0F;
            Level level = d.level();
            Vec3 dir = nv.normalize();
            Vec3 c = d.position().add(0, 1, 0);
            for (int i = 0; i < 48; i++) {
                double a = i / 48.0 * Math.PI * 2;
                Vec3 r = perpendicular(dir, a);
                level.addParticle(ParticleTypes.CLOUD, c.x + r.x * 2.2, c.y + r.y * 2.2, c.z + r.z * 2.2, r.x * 0.6, r.y * 0.6, r.z * 0.6);
            }
            sound(d, SoundEvents.WIND_CHARGE_BURST.value(), 1.5F, 0.5F);
            sound(d, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 0.8F, 0.6F);
        } else if (f.sonic && s < 1.9) {
            f.sonic = false;
        }
    }

    /** Spray and dust when skimming low. The vapour off its wingtips is drawn, see FlightClient. */
    private static void effects(DragonEntity d, Vec3 nv, double groundGap) {
        FlightState f = d.flight;
        Level level = d.level();
        double s = nv.length();
        if (groundGap < 2.5 && s > 0.8) {
            BlockPos below = BlockPos.containing(d.getX(), d.getY() - groundGap - 0.5, d.getZ());
            BlockState bs = level.getBlockState(below);
            int n = 2 + (int) (s * 2);
            for (int i = 0; i < n; i++) {
                double ox = (level.getRandom().nextDouble() - 0.5) * 3, oz = (level.getRandom().nextDouble() - 0.5) * 3;
                if (bs.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
                    level.addParticle(ParticleTypes.LAVA, d.getX() + ox, below.getY() + 1.05, d.getZ() + oz, 0, 0.2, 0);
                } else if (!bs.getFluidState().isEmpty()) {
                    level.addParticle(ParticleTypes.SPLASH, d.getX() + ox, below.getY() + 1.05, d.getZ() + oz, -nv.x * 0.3, 0.35, -nv.z * 0.3);
                    level.addParticle(ParticleTypes.BUBBLE_POP, d.getX() + ox, below.getY() + 1.05, d.getZ() + oz, 0, 0.05, 0);
                } else if (!bs.isAir()) {
                    level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, bs), d.getX() + ox, below.getY() + 1.05, d.getZ() + oz, -nv.x * 0.2, 0.15, -nv.z * 0.2);
                }
            }
        }
        if (f.thermal > 0 && level.getRandom().nextInt(2) == 0) {
            level.addParticle(ParticleTypes.WHITE_ASH, d.getX() + (level.getRandom().nextDouble() - 0.5) * 3, d.getY(), d.getZ() + (level.getRandom().nextDouble() - 0.5) * 3, 0, 0.3, 0);
        }
    }

    /** One block straight out from a line, at any angle round it. */
    public static Vec3 perpendicular(Vec3 dir, double angle) {
        Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 a = dir.cross(up).normalize();
        Vec3 b = dir.cross(a).normalize();
        return a.scale(Math.cos(angle)).add(b.scale(Math.sin(angle)));
    }

    private static void sound(DragonEntity d, SoundEvent sound, float volume, float pitch) {
        d.level().playLocalSound(d.getX(), d.getY(), d.getZ(), sound, SoundSource.NEUTRAL, volume, pitch, false);
    }

    private static void sync(DragonEntity d) {
        FlightState f = d.flight;
        if (++f.syncTimer >= 10 || f.sentFlying != f.flying || f.sentPose != f.pose) {
            f.syncTimer = 0;
            f.sentFlying = f.flying;
            f.sentPose = f.pose;
            clientSync.accept(d);
        }
    }
}
