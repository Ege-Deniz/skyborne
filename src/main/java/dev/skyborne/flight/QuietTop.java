package dev.skyborne.flight;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

import dev.skyborne.entity.DragonEntity;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The top of a climb. Come out of a long dive, take your hands off, go straight up and stay there until the speed is spent, and
 * the wind stops: the wings half fold, its breath goes past you, and for less than a second nothing moves. Then it flies on.
 *
 * It is never a stall, and it never gets in the way of going somewhere. Only a dive can lead to it, not speed; with a key held,
 * or a hill in front, there's no top to it at all. The nose follows your view all the way through, any key ends it on the spot,
 * and so does looking where you'd rather go. The numbers were tried out on paper first, with everything that isn't a dive as well.
 */
public final class QuietTop {
    private static final double DIVE = 40;    // blocks down, nose down, in one go: less than that is only a hill going by
    private static final double CLIMB = 40;   // and up again. It's a good deal more than that before the speed is spent
    private static final int FRESH = 200;     // a dive is only good for the climb that comes straight after it
    private static final int STILL = 13;      // as long as nothing moves
    private static final int ENOUGH = 8;      // of that, to say that it happened
    private static final int REST = 200;
    private static final int HIGH = 32, AHEAD = 128; // blocks of air under it, and as far ahead as that

    /** Set by the client: every key and button that is down, one bit each. The server never asks. */
    public static IntSupplier keys = () -> 0;
    /** Set by the client: it's switched off, or there's a race or a fight on. */
    public static BooleanSupplier unwelcome = () -> false;
    /** Set by the client: that was the first one, for the diary. */
    public static Consumer<DragonEntity> happened = d -> {};

    private int fresh, hang, still, after, rest, down, at, asked;
    private float fold, foldO;
    private double came, wasAt, fell, low;

    public boolean hanging() {
        return this.hang > 0;
    }

    /** Out of a dive with the top perhaps still to come, or there already. No time for anybody else to take over. */
    public boolean near(DragonEntity d) {
        return this.hang > 0 || this.fresh > 0 && d.getXRot() < 0;
    }

    /** For testing: the next time the nose goes up there, that's the top. */
    public void ask() {
        this.asked = 200;
        this.rest = 0;
    }

    /** Once a tick, before the nose is moved. It has no say in where that goes: that's yours. */
    void tick(DragonEntity d, Player rider, FlightInput in, boolean busy) {
        FlightState f = d.flight;
        if (Math.abs(d.tickCount - this.at) > 2) { // it's been on the ground since, or carried somebody else
            this.fresh = this.hang = this.after = 0;
            this.fold = this.foldO = 0;
            this.fell = 0;
            this.wasAt = d.getY();
            this.down = -1;
        }
        this.at = d.tickCount;
        int now = keys.getAsInt();
        boolean pressed = (now & ~this.down) != 0;
        this.down = now;
        if (this.rest > 0) this.rest--;
        if (this.after > 0) this.after--;
        if (this.asked > 0) this.asked--;
        this.foldO = this.fold;
        this.fold += ((this.hang > 0 ? 1F : 0F) - this.fold) * (this.hang > 0 ? 0.16F : 0.3F);
        if (this.hang == 0 && this.fold < 0.01F) this.fold = 0;

        // whoever is holding a key is on their way somewhere
        boolean other = busy || pressed || in.forward() != 0 || in.strafe() != 0 || in.jump() || in.sprint() || in.descend()
                || d.horizontalCollision || d.verticalCollision || f.surgeTicks + f.barrelTicks > 0 || f.thermal > 0;
        this.dive(d, busy || d.horizontalCollision, other);
        if (this.hang == 0) {
            boolean spent = this.asked > 0 || this.fresh > 0 && this.rest == 0 && d.getY() - this.low > CLIMB && f.momentum <= -0.15 && f.speed < 1.45;
            if (!spent || other || d.getXRot() > -55 || rider.getXRot() > -58 || !open(d) || unwelcome.getAsBoolean()) return;
            this.hang = 1;
            this.still = 0;
            this.fresh = this.asked = 0;
            this.came = f.speed;
        }
        // while it's still running out, looking anywhere but up means you've had enough of climbing. Once it's quiet you can look round
        if (other || rider.getXRot() > (this.still == 0 ? -40 : 15) || this.still >= STILL || ++this.hang > 60) {
            if (this.still >= ENOUGH) happened.accept(d);
            this.hang = 0;
            this.after = 25;
            this.rest = REST;
            f.momentum = Math.max(f.momentum, 0); // what the climb cost it, it has back
            return;
        }
        this.breathe(d);
    }

    /** How far down it has come with its nose down. Speed says nothing: it has that from sprinting too, and then there's a hill. */
    private void dive(DragonEntity d, boolean bumped, boolean held) {
        double y = d.getY(), by = Mth.clamp(this.wasAt - y, 0, 4);
        this.wasAt = y;
        if (bumped) this.fell = this.fresh = 0;
        else if (d.getXRot() > 30) {
            this.fell += by;
            if (this.fell > DIVE) {
                this.fresh = FRESH;
                this.low = y;
            }
        } else {
            if (d.getXRot() < 15) this.fell = 0;
            this.low = Math.min(this.low, y);
            this.fresh = Math.max(0, this.fresh - (d.getXRot() < -45 && !held ? 1 : 4)); // levelled out for long, or flown up there: that was that
        }
    }

    /** Its speed runs out about as fast as a thrown stone's. Afterwards it has it back sooner than it otherwise would. */
    double speed(FlightState f, double s, double target, double noseDown) {
        if (this.hang > 0) {
            f.momentum = Math.min(f.momentum, -0.3);
            s = Math.max(0.04, f.speed - Math.min(0.08, 0.028 + 0.006 * this.hang)); // it was losing about that much already
            if (s <= 0.12) this.still++;
        } else if (this.after > 0) {
            if (target > s) s += (target - s) * 0.09;
            if (noseDown > 0) f.momentum = Math.min(1.7, f.momentum + noseDown * 0.015);
        }
        return s;
    }

    /** How much further back the camera goes: it stays where the climb left it and drifts out a little. */
    public float room(double speed) {
        return this.hang > 0 ? (float) Math.max(0, this.came - speed) * 2.4F + 2.0F : 0F;
    }

    /** How far the wings are drawn in, 0 to 1. Only the one flying it knows; anyone else sees it glide. */
    public float fold(DragonEntity d, float partialTick) {
        return Math.abs(d.tickCount - this.at) > 2 ? 0F : Mth.lerp(partialTick, this.foldO, this.fold);
    }

    /** Nothing but air, below and ahead. If there's a hill there, that's what the climb was for. */
    private static boolean open(DragonEntity d) {
        for (int side = -25; side <= 25; side += 25) {
            Vec3 on = Vec3.directionFromRotation(0, d.getYRot() + side);
            for (int k = 0; k <= AHEAD; k += 8) {
                if (d.getY() - d.level().getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(d.getX() + on.x * k), Mth.floor(d.getZ() + on.z * k)) <= HIGH) return false;
            }
        }
        return true;
    }

    /** One breath, and it comes back past you, because you're both standing still. */
    private void breathe(DragonEntity d) {
        if (this.still < 1 || this.still > 7) return;
        Level level = d.level();
        RandomSource r = level.getRandom();
        Vec3 fwd = Vec3.directionFromRotation(d.getXRot(), d.getYRot());
        Vec3 mouth = d.position().add(0, d.getBbHeight() * 0.55, 0).add(fwd.scale(d.getSpecies().mouthZ * d.getScale() / 16.0 + 0.3));
        if (this.still == 1) level.playLocalSound(mouth.x, mouth.y, mouth.z, SoundEvents.HORSE_BREATHE, SoundSource.NEUTRAL, 0.5F, 0.6F, false);
        for (int i = 0; i < 2; i++) {
            Vec3 v = fwd.scale(-0.13).add(r.nextGaussian() * 0.02, r.nextGaussian() * 0.02, r.nextGaussian() * 0.02);
            level.addParticle(i == 1 && this.still % 3 == 0 ? its(d) : ParticleTypes.CLOUD, mouth.x + r.nextGaussian() * 0.12, mouth.y + r.nextGaussian() * 0.12, mouth.z + r.nextGaussian() * 0.12, v.x, v.y, v.z);
        }
    }

    /** There's a little of its own kind of breath in it. */
    private static ParticleOptions its(DragonEntity d) {
        return switch (d.getSpecies().breath) {
            case LAVA -> ParticleTypes.SMOKE;
            case FROST -> ParticleTypes.SNOWFLAKE;
            case LIGHTNING -> ParticleTypes.ELECTRIC_SPARK;
            case GLIMMER -> ParticleTypes.GLOW;
            default -> ParticleTypes.CLOUD;
        };
    }
}
