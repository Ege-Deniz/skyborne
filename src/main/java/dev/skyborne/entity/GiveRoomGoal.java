package dev.skyborne.entity;

import java.util.EnumSet;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * You're walking, and it's in the way: not for long. Unless you're looking straight at it, because then you're probably coming to
 * see it. And when there are several of them about, only the one that's with you stands right next to you.
 */
final class GiveRoomGoal extends Goal {
    private final DragonEntity d;
    private @Nullable Vec3 to;
    private int left, wait;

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
            if (this.d.getBoundingBox().inflate(0.4).clip(eye, eye.add(p.getLookAngle().scale(8))).isPresent()) return false;
            boolean inTheWay = walking && way.normalize().dot(from.normalize()) > 0.4;
            boolean oneOfMany = this.d.isOwnedBy(p) && !this.d.isCompanion() && !this.d.isBaby() && from.lengthSqr() < (half + 2.5) * (half + 2.5);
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
