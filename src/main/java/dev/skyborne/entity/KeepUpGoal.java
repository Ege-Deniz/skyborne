package dev.skyborne.entity;

import java.util.EnumSet;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import org.jspecify.annotations.Nullable;

/** Comes along with you, as pets do. One of them at a time, or whichever you whistled for, and never close enough to stand on your toes. */
final class KeepUpGoal extends Goal {
    private final DragonEntity d;
    private int again;

    KeepUpGoal(DragonEntity d) {
        this.d = d;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private @Nullable LivingEntity owner() {
        if (!this.d.comesAlong() || this.d.unableToMoveToOwner() || this.d.isBusy()) return null;
        LivingEntity owner = this.d.getOwner();
        return owner == null || owner.level() != this.d.level() || this.d.isAbove(owner) ? null : owner;
    }

    private boolean furtherThan(LivingEntity owner, double gap) {
        double far = gap + this.d.elbowRoom();
        return this.d.distanceToSqr(owner) > far * far;
    }

    @Override
    public boolean canUse() {
        LivingEntity owner = this.owner();
        return owner != null && this.furtherThan(owner, this.d.isBaby() ? 5 : 11);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity owner = this.owner();
        return owner != null && !this.d.getNavigation().isDone() && this.furtherThan(owner, this.d.isBaby() ? 2.5 : 5);
    }

    @Override
    public void start() {
        this.again = 0;
        this.tick();
    }

    @Override
    public void stop() {
        this.d.getNavigation().stop();
    }

    @Override
    public void tick() {
        LivingEntity owner = this.owner();
        if (owner == null) return;
        this.d.getLookControl().setLookAt(owner, 10.0F, this.d.getMaxHeadXRot());
        if (--this.again > 0) return;
        this.again = this.adjustedTickDelay(10);
        if (this.d.shouldTryTeleportToOwner()) this.d.tryToTeleportToOwner();
        else this.d.getNavigation().moveTo(owner, this.d.isBaby() && this.furtherThan(owner, 8) ? 1.6 : 1.2);
    }
}
