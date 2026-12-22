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
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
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
 * On top of that sits Flow: fly well (skim, thread gaps, pull out of dives low, roll, hit rings) and the dragon
 * gets faster; fill it and Sprint triggers a Surge.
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
        f.tickTimers();
        if (f.frostTicks > 0) f.frostTicks--;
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

        boolean jumpEdge = in.jump() && !f.jumpWas;
        f.jumpWas = in.jump();
        f.sprintWas = in.sprint();

        if (jumpEdge && (d.onGround() || d.isInWater())) {
            takeOff(d, in.sprint() || f.speed > 0.2);
            return;
        }
        d.setSpeed(d.groundSpeed() * (in.sprint() ? 1.5F : 1.0F));
        d.walkTravel(groundInput);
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

    private static void takeOff(DragonEntity d, boolean running) {
        FlightState f = d.flight;
        Level level = d.level();
        Vec3 look = Vec3.directionFromRotation(0, d.getYRot());
        double run = running ? 0.6 : 0.25;
        d.setDeltaMovement(look.x * run, d.isInWater() ? 1.1 : 1.0, look.z * run);
        f.flying = true;
        f.speed = run + 0.3;
        f.momentum = 0;
        f.yawVel = f.pitchVel = 0;
        d.setXRot(-25.0F);
        f.pose = FlightPose.CLIMB;
        f.shake = 0.6F;
        f.fovKick = 0.6F;
        // a ring of dust (or spray) blown out by the first wingbeat
        BlockState below = level.getBlockState(d.blockPosition().below());
        for (int i = 0; i < 32; i++) {
            double a = i / 32.0 * Math.PI * 2;
            double vx = Math.cos(a) * 0.5, vz = Math.sin(a) * 0.5;
            if (d.isInWater()) {
                level.addParticle(ParticleTypes.SPLASH, d.getX() + vx * 3, d.getY() + 0.2, d.getZ() + vz * 3, vx, 0.3, vz);
            } else if (!below.isAir()) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), d.getX() + vx * 2, d.getY() + 0.1, d.getZ() + vz * 2, vx, 0.15, vz);
            }
            level.addParticle(ParticleTypes.CLOUD, d.getX() + vx * 2.5, d.getY() + 0.2, d.getZ() + vz * 2.5, vx * 0.6, 0.02, vz * 0.6);
        }
        sound(d, dev.skyborne.registry.ModSounds.FLAP.get(), 1.0F, 0.9F);
        sound(d, SoundEvents.BREEZE_WHIRL, 0.5F, 1.4F);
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
        // forgiving: unless you ask to go down, the dragon lifts its nose rather than plough into the ground
        if (!in.descend() && gap < 2.0 && targetPitch > 0 && s > 0.6 && f.slamTicks == 0 && !underwater) targetPitch *= (float) (gap / 2.0);
        if (f.slamTicks > 0) targetPitch = 82.0F;
        // flown straight into something: it doesn't hang there, it goes up it with its claws until there's sky again
        boolean scrabbling = f.wallTicks > 2 && !hover && !braking && !in.descend() && f.slamTicks == 0;
        if (scrabbling) targetPitch = Math.min(targetPitch, -58.0F);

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
        k = Math.min(0.2F, k * agility);
        keep = (1.0F - Mth.sqrt(k)) * (1.0F - Mth.sqrt(k));
        maxTurn *= agility;
        f.yawVel = Mth.clamp(f.yawVel * keep + Mth.wrapDegrees(targetYaw - yaw) * k, -maxTurn, maxTurn);
        f.pitchVel = Mth.clamp(f.pitchVel * keep + (targetPitch - pitch) * k, -7.0F, 7.0F);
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
        if (Math.abs(noseDown) < 0.25) f.momentum *= 0.985;
        if (hover || braking) f.momentum *= 0.9;
        target = Math.max(0.0, target + (hover ? 0 : f.momentum));

        s += (target - s) * (target > s ? 0.07 : braking ? 0.12 : 0.035);
        s = Mth.clamp(s, 0.0, MAX_SPEED);

        // ---------------------------------------------------------- velocity swings onto the nose, a little behind it
        Vec3 desired = fwd.scale(s);
        if (in.jump() && !hover) desired = desired.add(0, 0.12, 0);
        double grip = GRIP;
        if (hover) {
            double vy = in.jump() ? 0.32 : in.descend() ? -0.32 : 0.0;
            desired = left.scale(in.strafe() * 0.3).add(0, vy, 0);
            grip = 0.2;
        }
        Vec3 nv = v.add(desired.subtract(v).scale(grip));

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
                sound(d, SoundEvents.PHANTOM_FLAP, 0.9F, 1.3F);
                stunt(d, "BARREL ROLL", 0.08F);
                clientRoll.accept(rollReq); // everybody else sees it too, and spinning is how you get out of a net
            }
        }

        // ---------------------------------------------------------- Surge: Sprint with a full flow bar
        boolean sprintEdge = in.sprint() && !f.sprintWas;
        if (sprintEdge && f.flow >= 0.999F && !hover) {
            f.surgeTicks = 40;
            f.flow = 0.35F;
            f.flowO = 0.35F;
            f.momentum = Math.max(f.momentum, 0.6);
            f.shake = 0.9F;
            f.fovKick = 1.0F;
            nv = nv.add(fwd.scale(0.9));
            surgeFx(d, fwd);
            stunt(d, "SURGE", 0.0F);
        }
        f.sprintWas = in.sprint();
        f.jumpWas = in.jump();

        // ---------------------------------------------------------- free energy: thermals and gale rings
        f.thermal = thermalAt(d);
        if (f.thermal > 0) {
            nv = nv.add(0, 0.09 * f.thermal, 0);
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
            f.combo = 0;
            sound(d, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8F, 0.6F);
        }

        boolean inLava = species == DragonSpecies.CINDERHORN && d.isInLava(); // a Cinderhorn skims lava like water
        boolean touching = d.onGround() || (d.isInWater() && species != DragonSpecies.TIDEWYRM) || inLava;
        if (touching && !in.jump()) {
            boolean wantsLand = (in.descend() || s < 0.55 || hover || braking || f.slamTicks > 0) && !inLava;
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
            if (springy && f.stuntTimer < 30) stunt(d, "BOUNCE", 0.05F);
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

        if (hover) f.pose = FlightPose.HOVER;
        else if (braking) f.pose = FlightPose.BRAKE;
        else if (pitch > 35.0F && s > 1.2) f.pose = FlightPose.DIVE;
        else if (in.jump() || pitch < -15.0F) f.pose = FlightPose.CLIMB;
        else if (in.forward() > 0 || f.boosting || f.surgeTicks > 0 || s < 0.7) f.pose = FlightPose.FLAP;
        else f.pose = FlightPose.GLIDE;
    }

    /** Set by the client: tells the server the rider is rolling out of a net. */
    public static java.util.function.IntConsumer clientRoll = dir -> {};

    /** Ropes over the wings: it sinks, wallows and can barely climb until they come off. */
    private static Vec3 netted(DragonEntity d, Vec3 nv) {
        FlightState f = d.flight;
        f.momentum = Math.min(f.momentum, 0.2);
        f.surgeTicks = 0;
        f.shake = Math.max(f.shake, 0.18F);
        double wallow = Math.sin(d.tickCount * 0.5) * 0.05;
        return new Vec3(nv.x + wallow, Math.min(nv.y, 0.1) - 0.09, nv.z - wallow);
    }

    // ================================================================ flow and stunts

    /** Awards a stunt: a name on screen, flow, and a chime that climbs with the combo. */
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
            if (e.near(d.position())) return e;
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
        stunt(d, skill.displayName().getString().toUpperCase(java.util.Locale.ROOT), 0.1F);
    }

    static void stunt(DragonEntity d, String name, float flowGain) {
        FlightState f = d.flight;
        String moment = STUNT_MOMENTS.get(name);
        if (moment != null) clientAchieve.accept(moment);
        f.combo = f.comboTimer > 0 ? f.combo + 1 : 1;
        f.comboTimer = 90;
        f.flow = Math.min(1.0F, f.flow + flowGain * d.getPersonality().flowGain * (1.0F + 0.15F * (f.combo - 1)));
        f.stunt = name;
        f.stuntTimer = 45;
        sound(d, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.35F, 0.9F + 0.08F * Math.min(f.combo, 10));
        if (f.flow >= 0.999F && f.flowO < 0.999F) {
            sound(d, SoundEvents.PLAYER_LEVELUP, 0.45F, 1.6F);
        }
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
        sound(d, dev.skyborne.registry.ModSounds.FLAP.get(), 1.4F, 0.7F);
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
        sound(d, dev.skyborne.registry.ModSounds.FLAP.get(), 0.7F, 1.2F);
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
        d.setXRot(Mth.approach(d.getXRot(), (float) Mth.clamp(-Math.toDegrees(Math.atan2(nv.y, Math.max(0.12, flat))), -40, 55), 5.0F));
        d.setDeltaMovement(nv);
        d.move(MoverType.SELF, nv);
        d.resetFallDistance();
        FlightPose pose = flat < 0.3 ? FlightPose.HOVER : nv.y > 0.12 ? FlightPose.CLIMB : nv.y < -0.45 ? FlightPose.DIVE : nv.y < -0.12 ? FlightPose.GLIDE : FlightPose.FLAP;
        d.setServerFlight(true, pose);
    }

    public static void tickAutopilot(DragonEntity d) {
        Vec3 target = d.getFlightTarget();
        Vec3 pos = d.position();
        Vec3 v = d.getDeltaMovement();
        if (target == null) {
            target = new Vec3(pos.x, pos.y - 20, pos.z); // nothing to do: glide down and land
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
        float pitch = (float) Mth.clamp(-Math.toDegrees(Math.atan2(nv.y, Math.max(0.05, nv.horizontalDistance()))), -45, 60);
        d.setYRot(yaw);
        d.setXRot(Mth.approach(d.getXRot(), pitch, 4.0F));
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
        float best = 0;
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
                sound(d, SoundEvents.WIND_CHARGE_BURST.value(), 1.0F, 1.0F + 0.1F * Math.min(f.ringChain, 6));
                sound(d, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.8F + 0.12F * Math.min(f.ringChain, 8));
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

    /** Vapor off the wingtips when fast, turning hard or in the flow; spray and dust when skimming low. */
    private static void effects(DragonEntity d, Vec3 nv, double groundGap) {
        FlightState f = d.flight;
        Level level = d.level();
        double s = nv.length();
        boolean trails = s > 1.3 || (Math.abs(f.yawVel) > 4.0F && s > 0.9) || (f.flow > 0.5F && s > 0.9) || f.surgeTicks > 0;
        if (trails) {
            double rollRad = Math.toRadians(f.bank);
            double yawRad = Math.toRadians(d.getYRot());
            Vec3 right = new Vec3(-Math.cos(yawRad), 0, -Math.sin(yawRad));
            double span = 2.6 * d.getAgeScale();
            Vec3 c = d.position().add(0, 1.1, 0);
            Vec3 tipR = c.add(right.scale(span * Math.cos(rollRad))).add(0, -span * Math.sin(rollRad), 0);
            Vec3 tipL = c.add(right.scale(-span * Math.cos(rollRad))).add(0, span * Math.sin(rollRad), 0);
            int steps = 1 + (int) Math.min(3, s / 0.9); // fill the gap between ticks so the trail reads as a line
            for (int i = 0; i < steps; i++) {
                double back = i / (double) steps;
                level.addParticle(ParticleTypes.CLOUD, tipR.x - nv.x * back, tipR.y - nv.y * back, tipR.z - nv.z * back, 0, 0, 0);
                level.addParticle(ParticleTypes.CLOUD, tipL.x - nv.x * back, tipL.y - nv.y * back, tipL.z - nv.z * back, 0, 0, 0);
            }
        }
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

    static Vec3 perpendicular(Vec3 dir, double angle) {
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
