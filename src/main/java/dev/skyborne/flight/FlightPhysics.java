package dev.skyborne.flight;

import java.util.Iterator;

import dev.skyborne.block.GaleRingBlock;
import dev.skyborne.block.UpdraftVentBlock;
import dev.skyborne.entity.DragonEntity;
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
 * The idea: speed is energy. Diving turns height into speed, climbing turns speed back into height,
 * and the wings (lift) bend your momentum toward wherever the nose points. So a dive followed by a hard
 * pull-up throws you back into the sky, and a slow dragon that pulls up too hard stalls and drops its nose.
 * Wingbeats add energy and cost stamina; gliding, thermals and gale rings are free energy, which is why
 * building them around your aerie matters.
 *
 * Ridden flight runs on the rider's client (that client is authoritative for the vehicle, like a boat),
 * so it feels instant. Unridden flight (whistle calls, flying home, flying in formation) runs on the server.
 */
public final class FlightPhysics {
    // ---- tuning
    static final double GRAVITY_ALONG_PATH = 0.055; // speed gained per tick in a vertical dive
    static final double DRAG_GLIDE = 0.0105;
    static final double DRAG_TUCKED = 0.0062;
    static final double DRAG_BRAKE = 0.07;
    static final double DRAG_LINEAR = 0.004;
    static final double STALL_SPEED = 0.32;
    static final double FULL_LIFT_SPEED = 0.8;
    static final double MAX_SPEED = 2.6;      // 52 blocks/s in a tucked dive
    static final double FLAP_THRUST = 0.042;  // per tick of downstroke
    static final double SONIC_SPEED = 2.15;

    /** Set by the client so the physics can tell the server about flying/pose changes without touching client classes here. */
    public static java.util.function.Consumer<DragonEntity> clientSync = d -> {};

    private FlightPhysics() {}

    // ================================================================ ridden

    public static void tickRidden(DragonEntity d, Player rider, Vec3 groundInput, FlightInput in) {
        FlightState f = d.flight;
        f.tickTimers();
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

        boolean jumpEdge = in.jump() && !f.jumpWas;
        f.jumpWas = in.jump();
        f.sprintWas = in.sprint();

        if (jumpEdge && (d.onGround() || d.isInWater()) && f.stamina > 0.12F) {
            takeOff(d, in.sprint() || f.speed > 0.2);
            return;
        }
        d.setSpeed(d.groundSpeed() * (in.sprint() ? 1.45F : 1.0F));
        d.walkTravel(groundInput);
    }

    private static void takeOff(DragonEntity d, boolean running) {
        FlightState f = d.flight;
        Level level = d.level();
        Vec3 look = Vec3.directionFromRotation(0, d.getYRot());
        double run = running ? 0.55 : 0.2;
        d.setDeltaMovement(look.x * run, d.isInWater() ? 1.05 : 0.95, look.z * run);
        f.flying = true;
        f.stamina -= 0.1F;
        f.flapPhase = 0;
        f.pose = FlightPose.CLIMB;
        f.shake = 0.6F;
        // a ring of dust (or spray) blown out by the first wingbeat
        BlockState below = level.getBlockState(d.blockPosition().below());
        for (int i = 0; i < 28; i++) {
            double a = i / 28.0 * Math.PI * 2;
            double vx = Math.cos(a) * 0.45, vz = Math.sin(a) * 0.45;
            if (d.isInWater()) {
                level.addParticle(ParticleTypes.SPLASH, d.getX() + vx * 3, d.getY() + 0.2, d.getZ() + vz * 3, vx, 0.3, vz);
            } else if (!below.isAir()) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), d.getX() + vx * 2, d.getY() + 0.1, d.getZ() + vz * 2, vx, 0.15, vz);
            }
            level.addParticle(ParticleTypes.CLOUD, d.getX() + vx * 2.5, d.getY() + 0.2, d.getZ() + vz * 2.5, vx * 0.6, 0.02, vz * 0.6);
        }
        sound(d, SoundEvents.ENDER_DRAGON_FLAP, 1.0F, 0.9F);
        sound(d, SoundEvents.BREEZE_WHIRL, 0.5F, 1.4F);
    }

    private static void air(DragonEntity d, Player rider, FlightInput in) {
        FlightState f = d.flight;
        Level level = d.level();
        Vec3 v = d.getDeltaMovement();
        double speed = v.length();
        float yaw = d.getYRot();
        float pitch = d.getXRot();

        // ---------------------------------------------------------- steering: the dragon follows your look, but has inertia
        double lift = Mth.clamp((speed - STALL_SPEED) / (FULL_LIFT_SPEED - STALL_SPEED), 0.0, 1.0);
        boolean tuck = in.sprint() && pitch > 20.0F && !in.jump();
        boolean brake = in.forward() < 0;
        boolean hover = speed < 0.42 && !tuck && !in.descend() && in.forward() <= 0 && f.stamina > 0.02F;

        float targetYaw = rider.getYRot();
        float targetPitch = Mth.clamp(rider.getXRot(), -65.0F, 80.0F);
        if (in.descend()) targetPitch = Math.max(targetPitch, 55.0F);
        if (lift < 0.35 && !hover) targetPitch = Math.max(targetPitch, 30.0F); // stall: the nose drops to win speed back
        if (hover) targetPitch = Mth.clamp(targetPitch, -20.0F, 25.0F);

        float agility = (float) Mth.clampedLerp(speed / 2.2, 10.0, 3.2);
        if (hover) agility = 12.0F;
        float yawStep = Mth.clamp(Mth.wrapDegrees(targetYaw - yaw) * 0.3F, -agility, agility);
        yawStep += -in.strafe() * agility * 0.45F * (hover ? 0 : 1);
        yaw += yawStep;
        pitch += Mth.clamp((targetPitch - pitch) * 0.22F, -5.5F, 5.5F);

        Vec3 fwd = Vec3.directionFromRotation(pitch, yaw);
        Vec3 left = new Vec3(Math.cos(Math.toRadians(yaw)), 0, Math.sin(Math.toRadians(yaw)));
        double dive = -fwd.y; // + nose down

        // ---------------------------------------------------------- energy
        speed += GRAVITY_ALONG_PATH * dive * (tuck ? 1.25 : 1.0);

        boolean wantsFlap = (in.forward() > 0 || in.jump() || hover) && !tuck && f.stamina > 0.01F;
        float flapRate = hover ? 0.09F : in.jump() ? 0.085F : 0.07F;
        boolean downstroke = false;
        if (wantsFlap) {
            f.flapPhase += flapRate;
            downstroke = f.flapPhase % 1.0F < 0.4F;
            if (f.flapPhase >= 1.0F) {
                f.flapPhase -= 1.0F;
                f.stamina -= hover ? 0.018F : in.jump() ? 0.02F : 0.012F;
            }
        } else {
            f.flapPhase = Mth.approach(f.flapPhase, 0.5F, 0.03F); // wings settle into a glide
            f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.0015F * d.staminaRegen());
        }
        float power = d.flapPower();
        if (downstroke && in.forward() > 0) speed += FLAP_THRUST * power;

        // ---------------------------------------------------------- drag, ground effect
        double groundGap = gapBelow(level, d.position(), 5);
        boolean groundEffect = groundGap < 4 && speed > 0.6 && !brake;
        double c2 = tuck ? DRAG_TUCKED : brake ? DRAG_BRAKE : DRAG_GLIDE;
        if (groundEffect) c2 *= 0.65;
        speed -= speed * speed * c2 + speed * DRAG_LINEAR * (brake ? 6 : 1);
        speed = Mth.clamp(speed, 0.0, tuck ? MAX_SPEED : MAX_SPEED * 0.85);

        // ---------------------------------------------------------- lift bends momentum toward the nose
        Vec3 dir = v.lengthSqr() > 1.0E-6 ? v.normalize() : fwd;
        double align = 0.12 + 0.5 * lift;
        Vec3 newDir = dir.add(fwd.subtract(dir).scale(align)).normalize();
        Vec3 nv = newDir.scale(speed);
        double sink = 0.075 * (1 - lift) + (wantsFlap ? 0.0 : 0.006);
        if (groundEffect) sink *= 0.2;
        nv = nv.add(0, -sink, 0);
        if (in.jump() && downstroke) nv = nv.add(0, 0.075 * power, 0);

        if (hover) {
            double vy = nv.y * 0.7 + (in.jump() ? 0.05 : 0.0);
            nv = new Vec3(nv.x * 0.85, vy, nv.z * 0.85).add(left.scale(in.strafe() * 0.035));
            if (downstroke) nv = nv.add(0, 0.02, 0);
        }

        // ---------------------------------------------------------- burst wingbeat (sprint when level)
        if (in.sprint() && !f.sprintWas && !tuck && f.burstCooldown == 0 && f.stamina > 0.15F) {
            nv = nv.add(fwd.scale(0.6 * power));
            f.burstCooldown = 50;
            f.stamina -= 0.14F;
            f.fovKick = 1.0F;
            f.shake = 0.5F;
            burstFx(d, fwd);
        }
        f.sprintWas = in.sprint();
        f.jumpWas = in.jump();

        // ---------------------------------------------------------- barrel roll (double-tap A or D)
        int rollReq = FlightInput.pendingBarrelRoll;
        if (rollReq != 0) {
            FlightInput.pendingBarrelRoll = 0;
            if (f.barrelTicks == 0 && f.stamina > 0.08F && speed > 0.3) {
                f.barrelTicks = 14;
                f.barrelDir = rollReq;
                f.stamina -= 0.08F;
                nv = nv.add(left.scale(rollReq * 0.85));
                sound(d, SoundEvents.PHANTOM_FLAP, 0.9F, 1.3F);
            }
        }

        // ---------------------------------------------------------- free energy: thermals and gale rings
        f.thermal = thermalAt(d);
        if (f.thermal > 0) {
            nv = nv.add(0, 0.085 * f.thermal, 0);
            f.stamina = Math.min(d.staminaCapacity(), f.stamina + 0.01F * f.thermal);
        }
        nv = galeRings(d, nv, fwd);

        // ---------------------------------------------------------- move
        d.setYRot(yaw);
        d.setXRot(pitch);
        d.yBodyRot = d.yHeadRot = yaw;
        d.setDeltaMovement(nv);
        d.move(MoverType.SELF, nv);
        d.resetFallDistance();

        double moved = nv.length();
        if (d.horizontalCollision && moved > 0.9) {
            // bonk: shed most of the speed, shake, puff of dust
            d.setDeltaMovement(d.getDeltaMovement().scale(0.3));
            f.shake = 1.0F;
            sound(d, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.8F, 0.6F);
        }

        if ((d.onGround() || d.isInWater()) && !(in.jump() && f.stamina > 0.05F)) {
            land(d, nv);
            return;
        }

        f.stamina = Math.max(0, f.stamina);
        f.speed = moved;
        sonicBoom(d, nv);
        effects(d, nv, groundGap, groundEffect);

        if (tuck) f.pose = FlightPose.DIVE;
        else if (brake && !hover) f.pose = FlightPose.BRAKE;
        else if (hover) f.pose = FlightPose.HOVER;
        else if (in.jump() && wantsFlap) f.pose = FlightPose.CLIMB;
        else if (wantsFlap) f.pose = FlightPose.FLAP;
        else f.pose = FlightPose.GLIDE;
    }

    private static void land(DragonEntity d, Vec3 velocity) {
        FlightState f = d.flight;
        Level level = d.level();
        f.flying = false;
        f.pose = FlightPose.GROUNDED;
        f.sonic = false;
        double impact = Math.max(-velocity.y, 0) + velocity.horizontalDistance() * 0.4;
        d.setDeltaMovement(velocity.multiply(0.5, 0, 0.5));
        BlockState below = level.getBlockState(d.blockPosition().below());
        int n = (int) Mth.clamp(impact * 40, 8, 50);
        for (int i = 0; i < n; i++) {
            double a = level.getRandom().nextDouble() * Math.PI * 2;
            double s = 0.2 + level.getRandom().nextDouble() * 0.4 * (1 + impact);
            if (d.isInWater()) {
                level.addParticle(ParticleTypes.SPLASH, d.getX(), d.getY() + 0.3, d.getZ(), Math.cos(a) * s, 0.4, Math.sin(a) * s);
            } else if (!below.isAir()) {
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, below), d.getX() + Math.cos(a) * 1.5, d.getY() + 0.1, d.getZ() + Math.sin(a) * 1.5, Math.cos(a) * s, 0.2, Math.sin(a) * s);
            }
        }
        if (impact > 0.6) {
            f.shake = (float) Math.min(1.0, impact);
            sound(d, below.getSoundType().getFallSound(), 1.2F, 0.6F);
        }
        sound(d, SoundEvents.ENDER_DRAGON_FLAP, 0.7F, 1.2F);
    }

    // ================================================================ unridden flight (server)

    /**
     * Flies toward the dragon's flight target. Simple but sturdy: hold a cruise height, climb over anything in the way,
     * slow down on approach and land when close.
     */
    public static void tickAutopilot(DragonEntity d) {
        Vec3 target = d.getFlightTarget();
        Vec3 pos = d.position();
        Vec3 v = d.getDeltaMovement();
        if (target == null) {
            target = new Vec3(pos.x, pos.y - 20, pos.z); // nothing to do: glide down and land
        }
        Vec3 to = target.subtract(pos);
        double hd = Math.sqrt(to.x * to.x + to.z * to.z);
        boolean formation = d.isInFormation();

        double cruiseY = target.y + (hd > 14 && !formation ? 7 : 0);
        double groundY = pos.y - gapBelow(d.level(), pos, 24);
        cruiseY = Math.max(cruiseY, Math.min(groundY + 4, target.y + 4) + (hd > 8 ? 0 : -4));

        Vec3 flat = hd > 1.0E-3 ? new Vec3(to.x / hd, 0, to.z / hd) : Vec3.directionFromRotation(0, d.getYRot());
        Vec3 eye = pos.add(0, 1.0, 0);
        BlockHitResult hit = d.level().clip(new ClipContext(eye, eye.add(flat.scale(9)).add(0, -0.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d));
        if (hit.getType() != HitResult.Type.MISS) cruiseY = Math.max(cruiseY, pos.y + 5);

        double maxSpeed = formation ? 2.0 : 0.95;
        double hSpeed = Math.min(maxSpeed, hd * (formation ? 0.16 : 0.07) + 0.1);
        double vSpeed = Mth.clamp((cruiseY - pos.y) * 0.08, -0.4, 0.45);
        Vec3 desired = new Vec3(flat.x * hSpeed, vSpeed, flat.z * hSpeed);
        Vec3 nv = v.add(desired.subtract(v).scale(formation ? 0.16 : 0.08));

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

        boolean arrived = d.getFlightTarget() == null || (hd < 2.5 && pos.y - target.y < 2.5 && !formation);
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

    private static void burstFx(DragonEntity d, Vec3 fwd) {
        Level level = d.level();
        Vec3 back = d.position().add(0, 1, 0).subtract(fwd.scale(1.5));
        for (int i = 0; i < 24; i++) {
            double a = i / 24.0 * Math.PI * 2;
            Vec3 ring = perpendicular(fwd, a).scale(0.5);
            level.addParticle(ParticleTypes.CLOUD, back.x, back.y, back.z, ring.x - fwd.x * 0.2, ring.y - fwd.y * 0.2, ring.z - fwd.z * 0.2);
        }
        sound(d, SoundEvents.ENDER_DRAGON_FLAP, 1.3F, 0.75F);
        sound(d, SoundEvents.WIND_CHARGE_BURST.value(), 0.6F, 0.8F);
    }

    private static void sonicBoom(DragonEntity d, Vec3 nv) {
        FlightState f = d.flight;
        double s = nv.length();
        if (!f.sonic && s > SONIC_SPEED) {
            f.sonic = true;
            f.shake = 1.0F;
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
        } else if (f.sonic && s < 1.7) {
            f.sonic = false;
        }
    }

    /** Contrails off the wingtips when pulling hard or going fast, and spray when skimming water. */
    private static void effects(DragonEntity d, Vec3 nv, double groundGap, boolean groundEffect) {
        FlightState f = d.flight;
        Level level = d.level();
        double s = nv.length();
        if (s > 1.35 || Math.abs(f.bank) > 30 && s > 0.9) {
            double rollRad = Math.toRadians(f.bank);
            double yawRad = Math.toRadians(d.getYRot());
            Vec3 right = new Vec3(-Math.cos(yawRad), 0, -Math.sin(yawRad));
            double span = 2.6 * d.getAgeScale();
            Vec3 c = d.position().add(0, 1.1, 0);
            Vec3 tipR = c.add(right.scale(span * Math.cos(rollRad))).add(0, -span * Math.sin(rollRad), 0);
            Vec3 tipL = c.add(right.scale(-span * Math.cos(rollRad))).add(0, span * Math.sin(rollRad), 0);
            level.addParticle(ParticleTypes.CLOUD, tipR.x, tipR.y, tipR.z, 0, 0, 0);
            level.addParticle(ParticleTypes.CLOUD, tipL.x, tipL.y, tipL.z, 0, 0, 0);
        }
        if (groundEffect && groundGap < 2.5 && s > 0.8) {
            BlockPos below = BlockPos.containing(d.getX(), d.getY() - groundGap - 0.5, d.getZ());
            BlockState bs = level.getBlockState(below);
            for (int i = 0; i < 4; i++) {
                double ox = (level.getRandom().nextDouble() - 0.5) * 3, oz = (level.getRandom().nextDouble() - 0.5) * 3;
                if (!bs.getFluidState().isEmpty()) {
                    level.addParticle(ParticleTypes.SPLASH, d.getX() + ox, below.getY() + 1.05, d.getZ() + oz, -nv.x * 0.3, 0.3, -nv.z * 0.3);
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
