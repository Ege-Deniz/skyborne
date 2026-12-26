package dev.skyborne.client;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;

import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.flight.Limber;
import net.minecraft.util.Mth;

/** Puts what {@link Limber} worked out onto the model, on top of whatever the animation is doing. */
final class Bones {
    private static final String[] TAILS = {"tail1", "tail2", "tail3", "tail4", "tail5", "tail6"};
    private static final String[] NECKS = {"neck", "neck2", "neck3"}, HEADS = {"head", "head2"};
    /** In the order Limber keeps its feet. The model's right is the dragon's left. */
    private static final String[] LEGS = {"front_right_", "front_left_", "back_right_", "back_left_"};
    private static final String[] EARS = {"right_ear", "left_ear"}, WEBS = {"arm_web", "fore_web"};
    private static final float DEG = Mth.DEG_TO_RAD;

    private Bones() {}

    static void tail(BoneSnapshots bones, Limber.Shape s) {
        for (int i = 0; i < s.tail; i++) {
            int at = i;
            bones.ifPresent(i == s.tail - 1 ? "tail_end" : TAILS[i], b -> b.setRotX(b.getRotX() + s.tailX[at]).setRotY(b.getRotY() + s.tailY[at]).setRotZ(b.getRotZ() + s.tailZ[at]));
        }
    }

    /** The neck shares it out, a bit each, and the head does the rest. */
    static void neck(BoneSnapshots bones, int shared, boolean two, float x, float y, float z) {
        float part = 1F / (shared + 1);
        for (int i = 0; i < (two ? 2 : shared); i++) turn(bones, NECKS[i], x * part, y * part, z * part);
        for (String head : HEADS) turn(bones, head, x * part, y * part, z * part);
    }

    private static void turn(BoneSnapshots bones, String bone, float x, float y, float z) {
        bones.ifPresent(bone, b -> b.setRotX(b.getRotX() + x).setRotY(b.getRotY() + y).setRotZ(b.getRotZ() + z));
    }

    static void wings(BoneSnapshots bones, DragonSpecies species, Limber.Shape s) {
        int pairs = species == DragonSpecies.LUMENMOTH ? 2 : 1;
        for (int side = 0; side < 2; side++) {
            boolean left = side == 0; // the dragon's own left
            String name = left ? "right_" : "left_";
            float up = left ? -1F : 1F, lift = up * (left ? s.liftLeft : s.liftRight), bend = up * (left ? s.bendLeft : s.bendRight), draw = left ? s.drawLeft : s.drawRight;
            for (int pair = 0; pair < pairs; pair++) {
                String wing = pair == 0 ? name : name + "hind";
                float k = pair == 0 ? 1F : 0.8F, in = -up * draw * DEG;
                bones.ifPresent(wing + "wing", b -> b.setRotZ(b.getRotZ() * s.beat + lift * k + bend * 0.22F).setRotY(b.getRotY() + in * 24F));
                bones.ifPresent(wing + "forearm", b -> b.setRotZ(b.getRotZ() * s.beat + bend * 0.5F * k).setRotY(b.getRotY() - in * 40F));
                for (int i = 1; i <= 5; i++) {
                    float more = bend * (0.62F - 0.09F * i) * k, tight = in * (42F - 5F * i);
                    bones.ifPresent(wing + "finger" + i, b -> b.setRotZ(b.getRotZ() * s.beat + more).setRotY(b.getRotY() + tight));
                }
                if (s.wind > 0.05F) {
                    for (int i = 0; i < 2; i++) {
                        float shake = s.wind * 1.7F * DEG * Mth.sin(s.clock * 1.55F + i * 1.9F + side * 0.8F + pair);
                        bones.ifPresent(wing + WEBS[i], b -> b.setRotX(b.getRotX() + shake));
                    }
                }
            }
        }
    }

    static void ears(BoneSnapshots bones, Limber.Shape s) {
        if (s.wind <= 0.02F) return;
        for (int i = 0; i < 2; i++) {
            float back = s.wind * (0.34F + 0.07F * Mth.sin(s.clock * 1.8F + i * 2F));
            bones.ifPresent(EARS[i], b -> b.setRotX(b.getRotX() + back));
        }
    }

    /** Trailing and swinging in the air; standing on what's under each of them on the ground. */
    static void legs(BoneSnapshots bones, DragonSpecies species, Limber.Shape s, float size) {
        float[] joints = Limber.legs(species);
        if (joints == null) {
            measure(bones, species);
            return;
        }
        boolean swinging = Math.abs(s.legBack) + Math.abs(s.legSide) > 0.002F, tipped = Math.abs(s.slopeX) + Math.abs(s.slopeZ) > 0.002F;
        for (int i = 0; i < 4; i++) {
            float upper = -s.slopeX * 0.75F, lower = 0F, foot = -s.slopeX * 0.25F, side = s.slopeZ * 0.8F;
            if (swinging) {
                float k = i < 2 ? 0.8F : 1.1F;
                upper -= s.legBack * k;
                lower -= s.legBack * 0.45F * k;
                side += s.legSide * k;
            }
            float up = s.foot[i] * 16F / size;
            if (Math.abs(up) > 0.05F) {
                float[] bent = bend(joints, i < 2 ? 0 : 6, up);
                upper += bent[0];
                lower += bent[1];
                foot += bent[2];
            } else if (!swinging && !tipped) continue;
            float u = upper, l = lower, f = foot, z = side;
            bones.ifPresent(LEGS[i] + "leg", b -> b.setRotX(b.getRotX() + u).setRotZ(b.getRotZ() + z));
            bones.ifPresent(LEGS[i] + "shin", b -> b.setRotX(b.getRotX() + l));
            bones.ifPresent(LEGS[i] + "foot", b -> b.setRotX(b.getRotX() + f));
        }
    }

    /**
     * How far to turn hip, knee and ankle so that the foot ends up this much higher, in model pixels, and still flat. Two bones and a
     * triangle: the hip and the foot are where they are, so there's only one place for the knee, on the side it was on before.
     */
    static float[] bend(float[] j, int at, float up) {
        float hy = j[at], hz = j[at + 1], ky = j[at + 2] - hy, kz = j[at + 3] - hz, ay = j[at + 4] - hy, az = j[at + 5] - hz;
        double thigh = Math.hypot(ky, kz), shin = Math.hypot(ay - ky, az - kz), was = Math.hypot(ay, az), ny = ay + up;
        double now = Mth.clamp(Math.hypot(ny, az), Math.abs(thigh - shin) + 0.6, thigh + shin - 0.02);
        was = Mth.clamp(was, Math.abs(thigh - shin) + 0.01, thigh + shin - 0.01);
        // angles in the plane of the leg, from up towards the tail, which is the way a turn about x goes
        double foot = Math.atan2(az, ay), knee = Math.atan2(kz, ky), aim = Math.atan2(az, ny);
        double side = Math.signum(Mth.wrapDegrees((float) Math.toDegrees(knee - foot)));
        double before = Math.acos(Mth.clamp((thigh * thigh + was * was - shin * shin) / (2 * thigh * was), -1.0, 1.0));
        double after = Math.acos(Mth.clamp((thigh * thigh + now * now - shin * shin) / (2 * thigh * now), -1.0, 1.0));
        double hip = turn(aim - foot) + side * (after - before), k2 = knee + hip;
        double sy = Math.cos(aim) * now - Math.cos(k2) * thigh, sz = Math.sin(aim) * now - Math.sin(k2) * thigh;
        double low = turn(Math.atan2(sz, sy) - Math.atan2(az - kz, ay - ky));
        return new float[] {(float) hip, (float) (low - hip), (float) -low};
    }

    private static double turn(double a) {
        return Math.atan2(Math.sin(a), Math.cos(a));
    }

    private static void measure(BoneSnapshots bones, DragonSpecies species) {
        float[] j = new float[13];
        String[] parts = {"leg", "shin", "foot"};
        for (int leg = 0; leg < 2; leg++) {
            for (int p = 0; p < 3; p++) {
                BoneSnapshot b = bones.get((leg == 0 ? "front_left_" : "back_left_") + parts[p]).orElse(null);
                if (b == null) return;
                GeoBone bone = b.getBone();
                j[leg * 6 + p * 2] = bone.pivotY();
                j[leg * 6 + p * 2 + 1] = bone.pivotZ();
                j[12] = Math.max(j[12], Math.abs(bone.pivotX()));
            }
        }
        Limber.legs(species, j);
    }

    /** What the animation is doing with the body just now, for the one in the saddle. */
    static void heave(BoneSnapshots bones, float[] to) {
        bones.ifPresent("body", b -> {
            to[0] = b.getRotX();
            to[1] = b.getRotY();
            to[2] = b.getRotZ();
            to[3] = -b.getTranslateX();
            to[4] = b.getTranslateY();
            to[5] = b.getTranslateZ();
            to[6] = b.getBone().pivotY();
            to[7] = b.getBone().pivotZ();
        });
    }
}
