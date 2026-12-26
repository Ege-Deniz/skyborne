package dev.skyborne.client;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import dev.skyborne.config.SkyborneClientConfig;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.Limber;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Where you watch from. The camera is on a long spring behind the dragon and a little above it: throw it into a turn and it slides across
 * the picture before the camera has caught up, pull out of a dive and it drops away under you. In the saddle your eyes go where the
 * saddle goes.
 */
public final class Chase {
    /** How far behind the camera has been left, out in the world, and how fast it's catching up. */
    private static Vec3 left = Vec3.ZERO, leftO = Vec3.ZERO, going = Vec3.ZERO;
    private static float rise, riseO;
    private static Vec3 at = Vec3.ZERO, along = Vec3.ZERO;
    private static int who = -1;

    private Chase() {}

    static void tick(@Nullable DragonEntity d, boolean flying) {
        leftO = left;
        riseO = rise;
        if (d == null) {
            who = -1;
            left = leftO = going = Vec3.ZERO;
            rise = riseO = 0;
            return;
        }
        Vec3 v = d.position().subtract(at);
        at = d.position();
        if (who != d.getId() || v.lengthSqr() > 64) {
            who = d.getId();
            along = v = Vec3.ZERO;
            left = leftO = going = Vec3.ZERO;
        }
        Vec3 pushed = flying ? v.subtract(along) : Vec3.ZERO;
        along = v;
        if (pushed.lengthSqr() > 0.36) pushed = pushed.normalize().scale(0.6);
        going = going.subtract(pushed.scale(0.85)).subtract(left.scale(0.085)).scale(0.8);
        left = left.add(going);
        double most = 1.1 + 0.6 * Limber.size(d);
        if (left.length() > most) left = left.normalize().scale(most);
        float want = flying ? (0.5F + 0.34F * (float) Math.min(2.5, v.length())) * (0.4F + 0.6F * Limber.size(d)) : 0F;
        rise += (want - rise) * 0.08F;
    }

    /** From where the game would have put the camera to where we'd like it. Null to leave it be. */
    public static @Nullable Vec3 place(Entity viewer, Vec3 camera, Quaternionf facing, boolean outside, boolean mirrored, float pt) {
        DragonEntity d = FlightClient.steeredDragon();
        if (d == null || who != d.getId() || viewer != Minecraft.getInstance().player) return null;
        Vec3 to;
        if (outside) {
            if (mirrored || !SkyborneClientConfig.CAMERA_SWING.get()) return null;
            Vector3f up = new Vector3f(0, Mth.lerp(pt, riseO, rise), 0).rotate(facing);
            to = camera.add(leftO.lerp(left, pt)).add(up.x, up.y, up.z);
        } else {
            float much = Mth.clamp(SkyborneClientConfig.CAMERA_ROLL.get().floatValue() / 0.75F, 0F, 1F);
            to = camera.lerp(Astride.eyes(d, viewer, camera, pt), much);
        }
        if (to.distanceToSqr(camera) < 1.0E-6) return null;
        Vec3 way = to.subtract(camera), further = to.add(way.normalize().scale(0.25));
        HitResult hit = viewer.level().clip(new ClipContext(camera, further, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, viewer));
        if (hit.getType() == HitResult.Type.MISS) return to;
        double room = Math.max(0, hit.getLocation().distanceTo(camera) - 0.25);
        return camera.add(way.normalize().scale(Math.min(room, way.length())));
    }
}
