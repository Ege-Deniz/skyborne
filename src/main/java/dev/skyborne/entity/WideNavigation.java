package dev.skyborne.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Walking, for something as wide as a dragon. The usual way goes on to the next step of a path as soon as it's within half its own
 * width of this one, whatever is in between, and then it stands there with its shoulder against the doorpost.
 * This cuts a corner only if all of it fits past.
 */
public class WideNavigation extends GroundPathNavigation {
    public WideNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected void followThePath() {
        int next = this.path.getNextNodeIndex() + 1;
        if (this.mob.getBbWidth() < 1.2F || next >= this.path.getNodeCount()) {
            super.followThePath();
            return;
        }
        this.maxDistanceToWaypoint = this.mob.getBbWidth() / 2.0F;
        Vec3 at = this.path.getNextEntityPos(this.mob);
        double off = Math.max(Math.abs(this.mob.getX() - at.x), Math.abs(this.mob.getZ() - at.z));
        if (off <= this.maxDistanceToWaypoint && Math.abs(this.mob.getY() - at.y) < 1.2
                && (off < 0.35 || this.isFree(this.path.getEntityPosAtNode(this.mob, next)))) this.path.advance();
        this.doStuckDetection(this.getTempMobPos());
    }

    /** Whether all of it can go from where it is to there in a straight line. What it can step up on isn't in the way. */
    public boolean isFree(Vec3 to) {
        Vec3 way = to.subtract(this.mob.position());
        int steps = Mth.ceil(way.horizontalDistance() / 0.5);
        AABB body = this.mob.getBoundingBox().deflate(0.02, 0, 0.02);
        body = body.setMinY(body.minY + Math.min(this.mob.maxUpStep(), this.mob.getBbHeight() * 0.6)).setMaxY(body.maxY - 0.02);
        for (int i = 1; i <= steps; i++) if (!this.level.noCollision(this.mob, body.move(way.scale((double) i / steps)))) return false;
        return true;
    }
}
