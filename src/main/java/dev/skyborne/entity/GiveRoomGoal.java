package dev.skyborne.entity;

import java.util.EnumSet;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * You're walking, and it's in the way: not for long. Unless you're looking straight at it, because then you're probably coming to
 * see it. And when there are several of them about, only the one that's with you stands right next to you. If you're standing
 * still and all you can see is dragon, it works that out too, in its own time.
 */
final class GiveRoomGoal extends Goal {
    private final DragonEntity d;
    private @Nullable Vec3 to;
    private int left, wait, faceful;

    GiveRoomGoal(DragonEntity d) {
        this.d = d;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (--this.wait > 0) return false;
        this.wait = 3;
        if (!this.d.isTame() || this.d.isBusy() || !this.d.atEase() || this.d.isOrderedToSit() || this.d.isInSittingPose() || this.d.getRoof() != Shelter.NONE) return false;
        double half = this.d.getBbWidth() * 0.5;
        Player p = this.d.level().getNearestPlayer(this.d, half + 3.5);
        if (p == null || p.isSpectator() || p.isPassenger() || p.isCrouching()) return false; // creeping up on it is allowed
        Vec3 way = flat(p.getKnownMovement()), from = flat(this.d.position().subtract(p.position()));
        boolean walking = way.lengthSqr() > 0.05 * 0.05;
        if (!this.d.getBoundingBox().intersects(p.getBoundingBox())) {
            Vec3 eye = p.getEyePosition();
            if (this.d.getBoundingBox().inflate(0.4).clip(eye, eye.add(p.getLookAngle().scale(8))).isPresent()) {
                this.faceful = 0;
                return false;
            }
            boolean inTheWay = walking && way.normalize().dot(from.normalize()) > 0.4;
            boolean oneOfMany = this.d.isOwnedBy(p) && !this.d.isCompanion() && !this.d.isBaby() && from.lengthSqr() < (half + 2.5) * (half + 2.5);
            this.faceful = !walking && this.fillsTheView(p, from, half) ? this.faceful + 1 : 0;
            if (!inTheWay && !oneOfMany && this.faceful > 10) {
                this.faceful = 0;
                this.to = this.aside(p, from, half);
                return true;
            }
            if (!inTheWay && !oneOfMany) return false;
            if (!inTheWay) {
                this.to = this.d.position().add((from.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : from.normalize()).scale(3.5));
                return true;
            }
        }
        if (!walking) way = flat(p.getLookAngle());
        if (way.lengthSqr() < 1.0E-4) way = new Vec3(0, 0, 1);
        way = way.normalize();
        // off the path, on whichever side of it it's already standing
        Vec3 side = new Vec3(-way.z, 0, way.x);
        if (side.dot(from) < 0) side = side.scale(-1);
        this.to = p.position().add(side.scale(half + 4)).add(way.scale(1.5));
        return true;
    }

    /** Its nose is in your face, or its side is most of what's in front of you. */
    private boolean fillsTheView(Player p, Vec3 from, double half) {
        if (Math.abs(this.d.getY() - p.getY()) > 2 || p.isHolding(s -> s.is(dev.skyborne.registry.ModTags.DRAGON_FOOD))) return false;
        Vec3 look = flat(p.getLookAngle());
        if (look.lengthSqr() < 0.01) return false;
        look = look.normalize();
        Vec3 head = from.add(Vec3.directionFromRotation(0, this.d.yBodyRot).scale(this.d.noseReach()));
        return head.length() < 2.1 && head.normalize().dot(look) > 0.2 || from.length() < half + 1.8 && from.normalize().dot(look) > 0.35;
    }

    /** Beside you, on the side it's already on, and far enough off that its nose stays its own. */
    private Vec3 aside(Player p, Vec3 from, double half) {
        Vec3 look = flat(p.getLookAngle()).normalize(), side = new Vec3(-look.z, 0, look.x);
        if (side.dot(from) < 0) side = side.scale(-1);
        return p.position().add(side.scale(Math.max(half + 2.5, this.d.noseReach() + 2.2))).add(look.scale(1.5));
    }

    private static Vec3 flat(Vec3 v) {
        return new Vec3(v.x, 0, v.z);
    }

    @Override
    public void start() {
        this.left = this.adjustedTickDelay(40);
        if (this.to != null) this.d.getNavigation().moveTo(this.to.x, this.to.y, this.to.z, 1.3);
    }

    @Override
    public boolean canContinueToUse() {
        return --this.left > 0 && !this.d.getNavigation().isDone();
    }

    @Override
    public void stop() {
        this.d.getNavigation().stop();
        this.wait = 5;
    }
}
