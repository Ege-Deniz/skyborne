package dev.skyborne.flight;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The weight in a dragon's body, for whoever is watching. The animations say what it is doing; this says what that does to the rest
 * of it. The tail is a string of pieces that each want to stay where they were, so it swings out late behind a turn, whips back when
 * the turn does, and twists after a roll. The two wings carry their own loads: they bow up when it pulls out of a dive, the tips trail
 * the roll, the low one draws in and the high one reaches. The legs swing. The head goes first and stays level while the body rolls
 * under it.
 *
 * Everything here is in the body's own space, as the renderer wants it: x to the dragon's right, y up, z out along the tail, and
 * angles in radians. It only ever runs on a client and nothing depends on it.
 */
public final class Limber {
    /** Seven pieces of tail is the most any of them has. */
    public static final int TAIL = 7;
    /** How much of the pitch the body is drawn with. */
    public static final float PITCH = 0.8F;

    /**
     * How a kind of dragon is put together.
     *
     * @param tail   pieces of tail
     * @param stiff  how hard each piece is pulled back into line
     * @param loose  how much of its swing each piece keeps from one tick to the next
     * @param most   the furthest one piece bends against the next, in degrees
     * @param heavy  how slowly it rolls: 1 is a middling dragon
     * @param wing   how much the wings give
     * @param spine  how high its body hangs over its feet, in model pixels: that's what it rolls about
     */
    private record Build(int tail, float stiff, float loose, float most, float heavy, float wing, float spine) {}

    private static final Build[] BUILDS = {
            new Build(5, 0.20F, 0.76F, 24F, 0.85F, 1.0F, 12F),   // Nightglide: quick, and its tail cracks like a whip
            new Build(4, 0.13F, 0.80F, 17F, 1.5F, 0.7F, 12F),    // Cinderhorn: there's a club on the end of that
            new Build(6, 0.15F, 0.77F, 27F, 1.0F, 1.0F, 12F),    // Tidewyrm: a ribbon
            new Build(5, 0.17F, 0.72F, 19F, 1.15F, 1.25F, 15.5F),  // Rimeback: long soft feathers
            new Build(5, 0.24F, 0.76F, 23F, 0.8F, 0.95F, 12F),   // Twinstorm
            new Build(3, 0.30F, 0.68F, 15F, 0.7F, 0.7F, 10F),    // Thornquill: short everything
            new Build(7, 0.20F, 0.78F, 23F, 0.95F, 1.15F, 7F),  // Duneskate: the tail is most of it
            new Build(6, 0.14F, 0.76F, 25F, 1.25F, 0.9F, 9F),   // Mirehood: half snake
            new Build(5, 0.11F, 0.80F, 20F, 0.9F, 1.3F, 12F),    // Lumenmoth: hardly weighs a thing
    };

    /** What it looks like at one moment. Left and right are the dragon's own. */
    public static final class Shape {
        public final float[] tailX = new float[TAIL], tailY = new float[TAIL], tailZ = new float[TAIL];
        public int tail;
        public float headX, headY, headZ;
        /** How far each wing is lifted at the shoulder, bent at the elbow and out to the tip (both up), and drawn in. */
        public float liftLeft, liftRight, bendLeft, bendRight, drawLeft, drawRight;
        /** How deep it is beating, 1 as animated. */
        public float beat = 1F;
        /** How far the legs have swung: back, and to the right. */
        public float legBack, legSide;
        /** Skin and ears in the wind, 0 to 1, and a clock to shake them by. */
        public float wind, clock;
        /** How the ground lies under it: nose up, right side down, and how far to let the body down, in blocks. */
        public float slopeX, slopeZ, sink;
        /** What each foot has to give, in blocks, up is positive: front left, front right, back left, back right. */
        public final float[] foot = new float[4];

        private void set(Shape o) {
            System.arraycopy(o.tailX, 0, this.tailX, 0, TAIL);
            System.arraycopy(o.tailY, 0, this.tailY, 0, TAIL);
            System.arraycopy(o.tailZ, 0, this.tailZ, 0, TAIL);
            System.arraycopy(o.foot, 0, this.foot, 0, 4);
            this.tail = o.tail;
            this.headX = o.headX;
            this.headY = o.headY;
            this.headZ = o.headZ;
            this.liftLeft = o.liftLeft;
            this.liftRight = o.liftRight;
            this.bendLeft = o.bendLeft;
            this.bendRight = o.bendRight;
            this.drawLeft = o.drawLeft;
            this.drawRight = o.drawRight;
            this.beat = o.beat;
            this.legBack = o.legBack;
            this.legSide = o.legSide;
            this.wind = o.wind;
            this.clock = o.clock;
            this.slopeX = o.slopeX;
            this.slopeZ = o.slopeZ;
            this.sink = o.sink;
        }

        private static Shape between(Shape a, Shape b, float t) {
            Shape s = new Shape();
            s.tail = b.tail;
            for (int i = 0; i < TAIL; i++) {
                s.tailX[i] = Mth.lerp(t, a.tailX[i], b.tailX[i]);
                s.tailY[i] = Mth.lerp(t, a.tailY[i], b.tailY[i]);
                s.tailZ[i] = Mth.lerp(t, a.tailZ[i], b.tailZ[i]);
            }
            for (int i = 0; i < 4; i++) s.foot[i] = Mth.lerp(t, a.foot[i], b.foot[i]);
            s.headX = Mth.lerp(t, a.headX, b.headX);
            s.headY = Mth.lerp(t, a.headY, b.headY);
            s.headZ = Mth.lerp(t, a.headZ, b.headZ);
            s.liftLeft = Mth.lerp(t, a.liftLeft, b.liftLeft);
            s.liftRight = Mth.lerp(t, a.liftRight, b.liftRight);
            s.bendLeft = Mth.lerp(t, a.bendLeft, b.bendLeft);
            s.bendRight = Mth.lerp(t, a.bendRight, b.bendRight);
            s.drawLeft = Mth.lerp(t, a.drawLeft, b.drawLeft);
            s.drawRight = Mth.lerp(t, a.drawRight, b.drawRight);
            s.beat = Mth.lerp(t, a.beat, b.beat);
            s.legBack = Mth.lerp(t, a.legBack, b.legBack);
            s.legSide = Mth.lerp(t, a.legSide, b.legSide);
            s.wind = Mth.lerp(t, a.wind, b.wind);
            s.clock = Mth.lerp(t, a.clock, b.clock);
            s.slopeX = Mth.lerp(t, a.slopeX, b.slopeX);
            s.slopeZ = Mth.lerp(t, a.slopeZ, b.slopeZ);
            s.sink = Mth.lerp(t, a.sink, b.sink);
            return s;
        }
    }

    /**
     * Where a kind's legs are jointed, from the model itself the first time one is drawn: height and depth of hip, knee and ankle in
     * model pixels, for a front leg and then a back one, and how far out to the side the feet are.
     */
    private static final float[][] LEGS = new float[DragonSpecies.values().length][];

    public static float @Nullable [] legs(DragonSpecies species) {
        return LEGS[species.ordinal()];
    }

    public static void legs(DragonSpecies species, float[] joints) {
        LEGS[species.ordinal()] = joints;
    }

    /**
     * How the animation itself last moved the body: turned (x, y, z in radians), shifted (x, y, z in pixels), and the point it turns
     * about. The renderer leaves it here so that whoever is in the saddle goes up and down with it.
     */
    public final float[] heave = new float[8];

    private final DragonEntity d;
    private final Shape now = new Shape(), was = new Shape();
    /** Which way each piece of the tail points, out in the world, and how fast that is changing. */
    private final Vector3f[] point = new Vector3f[TAIL], swing = new Vector3f[TAIL];
    private final float[] twist = new float[TAIL], spin = new float[TAIL];
    private final Vector3f leg = new Vector3f(0, -1, 0), legSwing = new Vector3f();
    private Vec3 at = Vec3.ZERO, along = Vec3.ZERO;
    private boolean fresh = true;
    private float rollWas, yawWas, pitchWas;
    /** Smoothed: how fast it is rolling, how hard it is pulling up, both in degrees a tick, and how much work it is doing. */
    private float rolling, pulling, work = 1F;
    private float liftL, liftR, bendL, bendR, bendLv, bendRv;
    private float headYaw, headPitch, headYawV, headPitchV;
    private int seenAt;

    public Limber(DragonEntity dragon) {
        this.d = dragon;
        for (int i = 0; i < TAIL; i++) {
            this.point[i] = new Vector3f(0, 0, 1);
            this.swing[i] = new Vector3f();
        }
    }

    /** How quickly this kind rolls into a turn: a stiffness and what it keeps of its swing. */
    public static float heft(DragonSpecies species) {
        return BUILDS[species.ordinal()].heavy;
    }

    /** What it looks like, partway between the last tick and this one. */
    public Shape shape(float partialTick) {
        return Shape.between(this.was, this.now, partialTick);
    }

    /** The way the body is drawn: turned to face where it's going, then nose down, then rolled. */
    public static Quaternionf body(float yaw, float pitch, float roll) {
        return new Quaternionf().rotateY((180F - yaw) * Mth.DEG_TO_RAD).rotateX(-pitch * PITCH * Mth.DEG_TO_RAD).rotateZ(-roll * Mth.DEG_TO_RAD);
    }

    /**
     * How the whole body is tipped, in the renderer's space with the dragon at its real size: laid along the ground, or pitched and rolled
     * about its own spine in the air.
     */
    public static Matrix4f tilt(DragonSpecies species, Shape shape, float pitch, float roll, float size) {
        float spine = BUILDS[species.ordinal()].spine / 16F;
        return new Matrix4f().translate(0, shape.sink / Math.max(0.05F, size), 0).rotateX(shape.slopeX).rotateZ(-shape.slopeZ)
                .translate(0, spine, 0).rotateX(-pitch * PITCH * Mth.DEG_TO_RAD).rotateZ(-roll * Mth.DEG_TO_RAD).translate(0, -spine, 0);
    }

    /** Model pixels to blocks. */
    public static float size(DragonEntity d) {
        return d.getSpecies().scale * DragonEntity.ADULT_SIZE * d.getAgeScale();
    }

    /** Once a tick, after it has moved and once it's known how far it leans. */
    public void tick(boolean flying) {
        DragonEntity d = this.d;
        FlightState f = d.flight;
        Build b = BUILDS[d.getSpecies().ordinal()];
        this.was.set(this.now);
        Vec3 here = d.position(), v = here.subtract(this.at);
        float yaw = d.yBodyRot, pitch = f.visualPitch, roll = f.bank + f.barrel;
        // it was put there, or nobody has been looking for a while: start again from standing still
        if (this.fresh || v.lengthSqr() > 64 || d.tickCount - this.seenAt > 2) {
            this.fresh = false;
            this.settle(yaw, pitch, roll, b);
            v = Vec3.ZERO;
        }
        this.seenAt = d.tickCount;
        this.at = here;
        this.along = this.along.lerp(v, 0.5);
        double s = v.length();

        float dYaw = Mth.wrapDegrees(yaw - this.yawWas), dPitch = Mth.wrapDegrees(pitch - this.pitchWas), dRoll = Mth.wrapDegrees(roll - this.rollWas);
        this.yawWas = yaw;
        this.pitchWas = pitch;
        this.rollWas = roll;
        this.rolling += (Mth.clamp(dRoll, -30F, 30F) - this.rolling) * 0.45F;
        // what a turn costs is mostly carried by the wings once it's leaning into it
        float load = flying ? -dPitch + Math.abs(dYaw) * Math.abs(Mth.sin(roll * Mth.DEG_TO_RAD)) : 0F;
        this.pulling += (Mth.clamp(load, -9F, 9F) * (float) Math.min(1.4, s) - this.pulling) * 0.3F;

        Quaternionf body = body(yaw, pitch, roll);
        this.tail(b, body, flying, s, dRoll);
        this.head(body, flying, yaw, pitch, roll, dYaw);
        this.wings(b, flying, s, roll);
        this.legs(body, flying);
        this.ground(b, flying, (float) v.y);
        Shape n = this.now;
        n.wind += ((flying ? (float) Mth.clamp((s - 0.3) / 1.4, 0, 1) : 0F) - n.wind) * 0.2F;
        n.clock = d.tickCount;
        this.was.clock = d.tickCount - 1;
    }

    private void settle(float yaw, float pitch, float roll, Build b) {
        Quaternionf body = body(yaw, pitch, roll);
        for (int i = 0; i < TAIL; i++) {
            body.transform(this.point[i].set(0, 0, 1));
            this.swing[i].zero();
            this.twist[i] = this.spin[i] = 0;
        }
        body.transform(this.leg.set(0, -1, 0));
        this.legSwing.zero();
        this.yawWas = yaw;
        this.pitchWas = pitch;
        this.rollWas = roll;
        this.along = Vec3.ZERO;
        this.now.sink = 0;
        this.now.tail = b.tail;
        this.was.set(this.now);
    }

    /**
     * A string of pieces, each hinged on the one before. A piece is pulled into line with the last one, dragged back by the air, and let
     * down a little by its own weight, and it keeps most of whatever swing it had. That's all it takes.
     */
    private void tail(Build b, Quaternionf body, boolean flying, double s, float dRoll) {
        Shape n = this.now;
        n.tail = b.tail;
        Quaternionf frame = new Quaternionf(body);
        Vector3f rest = new Vector3f(), stream = new Vector3f(), local = new Vector3f();
        float drag = flying ? (float) Mth.clamp(s * 0.05, 0, 0.09) : 0F;
        if (this.along.lengthSqr() > 1.0E-4) {
            Vec3 back = this.along.normalize().scale(-1);
            stream.set((float) back.x, (float) back.y, (float) back.z);
        } else drag = 0;
        float most = b.most * Mth.DEG_TO_RAD, turned = dRoll;
        for (int i = 0; i < b.tail; i++) {
            float out = b.tail == 1 ? 1F : i / (float) (b.tail - 1);
            Vector3f p = this.point[i], w = this.swing[i];
            frame.transform(rest.set(0, 0, 1));
            // it gets slacker toward the end, which is where the crack of the whip comes from
            float pull = b.stiff * (1.2F - 0.45F * out) * (flying ? 1F : 1.25F);
            w.add((rest.x - p.x) * pull, (rest.y - p.y) * pull, (rest.z - p.z) * pull);
            if (drag > 0) w.add((stream.x - p.x) * drag, (stream.y - p.y) * drag, (stream.z - p.z) * drag);
            if (flying) w.y -= 0.006F * (1.2F - (float) Math.min(1, s)); // it hangs, when there's no wind to hold it up
            w.mul(flying ? b.loose : b.loose * 0.86F);
            p.add(w).normalize();

            new Quaternionf(frame).conjugate().transform(local.set(p));
            if (local.z < 0.2F) local.z = 0.2F;
            local.normalize();
            float x = -(float) Math.asin(Mth.clamp(local.y, -1F, 1F)), y = (float) Mth.atan2(local.x, local.z);
            float bend = (float) Math.sqrt(x * x + y * y);
            if (bend > most) {
                // as far as that joint goes: take it round with the rest
                float k = most / bend;
                x *= k;
                y *= k;
                new Quaternionf(frame).rotateY(y).rotateX(x).transform(p.set(0, 0, 1));
                w.mul(0.7F);
            }
            // and it rolls after the body, a piece at a time
            this.twist[i] -= turned * 0.55F;
            this.spin[i] = (this.spin[i] - this.twist[i] * 0.3F) * 0.62F;
            float before = this.twist[i];
            this.twist[i] = Mth.clamp(this.twist[i] + this.spin[i], -26F, 26F);
            turned = turned * 0.45F + this.twist[i] - before;

            n.tailX[i] = x;
            n.tailY[i] = y;
            // the renderer rolls the other way round
            n.tailZ[i] = -this.twist[i] * Mth.DEG_TO_RAD;
            frame.rotateZ(n.tailZ[i]).rotateY(y).rotateX(x);
        }
    }

    /** It looks where it's going before it goes there, and keeps its eyes level while everything behind them leans. */
    private void head(Quaternionf body, boolean flying, float yaw, float pitch, float roll, float dYaw) {
        float wantYaw = 0, wantPitch = 0, level = 0;
        if (flying) {
            float lookYaw, lookPitch;
            if (this.d.getControllingPassenger() instanceof LivingEntity rider) {
                lookYaw = yaw + Mth.clamp(Mth.wrapDegrees(rider.getYRot() - yaw), -55F, 55F);
                lookPitch = pitch * PITCH + Mth.clamp(rider.getXRot() - pitch, -30F, 30F);
            } else {
                lookYaw = yaw + Mth.clamp(dYaw * 9F, -45F, 45F);
                lookPitch = pitch * PITCH;
            }
            Vec3 to = Vec3.directionFromRotation(lookPitch, lookYaw);
            Vector3f local = new Quaternionf(body).conjugate().transform(new Vector3f((float) to.x, (float) to.y, (float) to.z));
            wantYaw = Mth.clamp((float) Mth.atan2(-local.x, -local.z), -1.0F, 1.0F);
            wantPitch = Mth.clamp((float) Math.asin(Mth.clamp(local.y, -1F, 1F)), -0.7F, 0.7F);
            level = Mth.wrapDegrees(roll);
            // going all the way round, there's no such thing as level
            level = this.d.flight.barrelTicks > 0 ? 0 : Mth.clamp(level * 0.6F, -42F, 42F);
        }
        this.headYawV = (this.headYawV + (wantYaw - this.headYaw) * 0.16F) * 0.62F;
        this.headPitchV = (this.headPitchV + (wantPitch - this.headPitch) * 0.16F) * 0.62F;
        this.headYaw += this.headYawV;
        this.headPitch += this.headPitchV;
        this.now.headY = this.headYaw;
        this.now.headX = this.headPitch;
        this.now.headZ += (level * Mth.DEG_TO_RAD - this.now.headZ) * 0.25F;
    }

    /** Two wings, each with its own share of the weight. */
    private void wings(Build b, boolean flying, double s, float roll) {
        FlightState f = this.d.flight;
        FlightPose pose = flying ? this.d.getFlightPose() : FlightPose.GROUNDED;
        Shape n = this.now;
        boolean open = flying && pose != FlightPose.DIVE;
        float lean = flying && f.barrelTicks == 0 ? Mth.clamp(Mth.wrapDegrees(roll) / 65F, -1.2F, 1.2F) : 0F; // right side down is positive
        float give = b.wing, half = pose == FlightPose.GLIDE ? 1F : 0.55F;

        // no two gusts are the same on both sides
        float t = this.d.tickCount + this.d.getId() * 37, gust = open ? (float) Math.min(1, s) * half : 0F;
        float gustL = gust * (2.4F * Mth.sin(t * 0.071F) + 1.5F * Mth.sin(t * 0.163F + 1F)), gustR = gust * (2.4F * Mth.sin(t * 0.083F + 2F) + 1.5F * Mth.sin(t * 0.147F));

        // the high wing reaches up and out, the low one levels off under it
        float wantL = open ? 13F * Math.max(0, lean) - 5F * Math.max(0, -lean) + gustL : 0F;
        float wantR = open ? 13F * Math.max(0, -lean) - 5F * Math.max(0, lean) + gustR : 0F;
        this.liftL += (wantL * half - this.liftL) * 0.16F;
        this.liftR += (wantR * half - this.liftR) * 0.16F;

        // tips: bowed up by a pull, left behind by a roll. A wing on its way up trails its tip below it
        float pull = Mth.clamp(this.pulling * 3.6F, -16F, 22F), trail = Mth.clamp(this.rolling * 2.6F, -24F, 24F);
        float tipL = open ? (pull - trail) * give : 0F, tipR = open ? (pull + trail) * give : 0F;
        this.bendLv = (this.bendLv + (tipL - this.bendL) * 0.2F) * 0.7F;
        this.bendRv = (this.bendRv + (tipR - this.bendR) * 0.2F) * 0.7F;
        this.bendL += this.bendLv;
        this.bendR += this.bendRv;

        n.liftLeft = this.liftL * Mth.DEG_TO_RAD;
        n.liftRight = this.liftR * Mth.DEG_TO_RAD;
        n.bendLeft = this.bendL * Mth.DEG_TO_RAD;
        n.bendRight = this.bendR * Mth.DEG_TO_RAD;
        float drawL = open ? 0.42F * Math.max(0, -lean) * half : 0F, drawR = open ? 0.42F * Math.max(0, lean) * half : 0F;
        n.drawLeft += (drawL - n.drawLeft) * 0.14F;
        n.drawRight += (drawR - n.drawRight) * 0.14F;

        // idling along it hardly bothers; flat out, or going up, it means it
        float work = pose == FlightPose.CLIMB ? 1.12F : f.boosting && this.d.isLocallySteered() ? 1.18F : pose == FlightPose.FLAP ? (float) Mth.clamp(0.74 + 0.26 * s, 0.8, 1.05) : 1F;
        this.work += (work - this.work) * 0.12F;
        n.beat = this.work;
    }

    /** They trail, and they swing. */
    private void legs(Quaternionf body, boolean flying) {
        Vector3f rest = body.transform(new Vector3f(0, -1, 0));
        this.legSwing.add((rest.x - this.leg.x) * 0.14F, (rest.y - this.leg.y) * 0.14F, (rest.z - this.leg.z) * 0.14F).mul(0.78F);
        this.leg.add(this.legSwing).normalize();
        Vector3f local = new Quaternionf(body).conjugate().transform(new Vector3f(this.leg));
        float k = flying ? 1F : 0F;
        float back = Mth.clamp((float) Math.asin(Mth.clamp(local.z, -1F, 1F)), -0.55F, 0.55F) * k, side = Mth.clamp((float) Mth.atan2(local.x, Math.max(0.2F, -local.y)), -0.6F, 0.6F) * k;
        this.now.legBack += (back - this.now.legBack) * 0.6F;
        this.now.legSide += (side - this.now.legSide) * 0.6F;
    }

    /** Heights of the ground under each foot and behind it, from the last time anybody looked. */
    private final float[] under = new float[5];
    private int looked = -100;
    private float wantX, wantZ, wantSink, drape;
    private final float[] wantFoot = new float[4];
    private boolean stood;

    /**
     * Standing on a hillside: the body lies along the slope, it lets itself down until the lowest foot is on something, and the other legs
     * bend to make up the rest. Coming up a step it's carried up over a few ticks, and not all at once.
     */
    private void ground(Build b, boolean flying, float rose) {
        DragonEntity d = this.d;
        Shape n = this.now;
        float[] legs = LEGS[d.getSpecies().ordinal()];
        boolean standing = !flying && d.onGround() && !d.isPassenger() && !d.isInWater() && !d.isBuried() && legs != null;
        if (standing && this.stood && Math.abs(rose) > 0.2F && Math.abs(rose) < 1.3F) n.sink -= rose;
        this.stood = standing;
        if (!standing) {
            this.wantX = this.wantZ = this.wantSink = this.drape = 0;
            java.util.Arrays.fill(this.wantFoot, 0);
            this.looked = -100;
        } else if (d.tickCount - this.looked >= (this.along.lengthSqr() > 1.0E-4 || Math.abs(Mth.wrapDegrees(d.yBodyRot - d.yBodyRotO)) > 0.5F ? 1 : 12)) {
            this.looked = d.tickCount;
            this.feel(legs, size(d));
        }
        boolean resting = d.isInSittingPose() || d.isAsleep();
        float ease = standing ? 0.24F : 0.34F;
        n.slopeX += (this.wantX - n.slopeX) * ease;
        n.slopeZ += (this.wantZ - n.slopeZ) * ease;
        n.sink += (this.wantSink - n.sink) * ease;
        for (int i = 0; i < 4; i++) n.foot[i] += ((resting ? 0 : this.wantFoot[i]) - n.foot[i]) * ease;
        if (standing) for (int i = 0; i < b.tail; i++) n.tailX[i] -= this.drape / b.tail;
    }

    private void feel(float[] legs, float size) {
        DragonEntity d = this.d;
        float front = legs[5] * size / 16F, back = legs[11] * size / 16F, wide = legs[12] * size / 16F, behind = back + 1.1F * size;
        double yaw = d.yBodyRot * Mth.DEG_TO_RAD, sin = Math.sin(yaw), cos = Math.cos(yaw);
        for (int i = 0; i < 5; i++) {
            float out = i < 2 ? front : i < 4 ? back : behind, side = i == 4 ? 0 : i % 2 == 0 ? -wide : wide;
            // out is towards the tail, side is to its right
            this.under[i] = this.height(d.getX() + sin * out - cos * side, d.getZ() - cos * out - sin * side, size);
        }
        float f = (this.under[0] + this.under[1]) / 2, r = (this.under[2] + this.under[3]) / 2, left = (this.under[0] + this.under[2]) / 2, right = (this.under[1] + this.under[3]) / 2;
        this.wantX = Mth.clamp((float) Mth.atan2(f - r, back - front) * 0.85F, -0.42F, 0.42F);
        this.wantZ = Mth.clamp((float) Mth.atan2(left - right, wide * 2) * 0.45F, -0.2F, 0.2F);
        float level = Mth.lerp(-front / (back - front), f, r), nose = (float) Math.tan(this.wantX), lean = (float) Math.tan(this.wantZ), low = 0;
        for (int i = 0; i < 4; i++) {
            float out = i < 2 ? front : back, side = i % 2 == 0 ? -wide : wide;
            this.wantFoot[i] = this.under[i] - (level - out * nose - side * lean);
            low = Math.min(low, this.wantFoot[i]);
        }
        float down = Mth.clamp(level + low * 0.75F, -0.5F * size, 0.35F * size);
        for (int i = 0; i < 4; i++) this.wantFoot[i] = Mth.clamp(this.wantFoot[i] + level - down, -0.12F * size, 0.34F * size);
        this.wantSink = down;
        this.drape = Mth.clamp((float) Mth.atan2(this.under[4] - (level - behind * nose), 1.6F * size), -0.45F, 0.6F);
    }

    /** How high the ground is there, against its own feet. Nothing within reach counts as level: it isn't going to put its weight on that. */
    private float height(double x, double z, float size) {
        Level level = this.d.level();
        double feet = this.d.getY(), top = feet + 0.75 * size, end = feet - 0.8 * size;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(top); y >= Mth.floor(end); y--) {
            at.set(Mth.floor(x), y, Mth.floor(z));
            VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
            if (shape.isEmpty()) continue;
            double up = y + shape.max(Direction.Axis.Y, x - at.getX(), z - at.getZ());
            if (up > top) return 0F; // that's a wall
            if (up > end) return (float) (up - feet);
        }
        return 0F;
    }
}
