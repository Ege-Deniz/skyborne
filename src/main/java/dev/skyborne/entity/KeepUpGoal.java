package dev.skyborne.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.FollowOwnerGoal;

/** Comes along with you, as pets do. But the more of them there are, the wider they spread: nine dragons can't all stand on your toes. */
final class KeepUpGoal extends FollowOwnerGoal {
    private static final float START = 8, STOP = 3;
    private final DragonEntity d;

    KeepUpGoal(DragonEntity d) {
        super(d, 1.1, START, STOP);
        this.d = d;
    }

    private boolean furtherThan(float gap) {
        LivingEntity owner = this.d.getOwner();
        double far = gap + this.d.elbowRoom();
        return owner != null && this.d.distanceToSqr(owner) > far * far;
    }

    @Override
    public boolean canUse() {
        return super.canUse() && this.furtherThan(START);
    }

    @Override
    public boolean canContinueToUse() {
        return super.canContinueToUse() && this.furtherThan(STOP);
    }
}
