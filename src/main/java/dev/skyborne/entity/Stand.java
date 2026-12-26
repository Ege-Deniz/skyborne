package dev.skyborne.entity;

import org.jspecify.annotations.Nullable;

import dev.skyborne.Skyborne;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/**
 * Something has hurt you, and your dragon was lying down. It might have been asleep, or you might have told it to stay: either way it
 * gets up and sees to it, and then it goes back to where it was and lies down again. One that's on its feet already does what any
 * pet would, only sooner.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Stand {
    private static final double NEAR = 24;
    /** How long it stays angry after the last time you were hit, and how long it gives itself to get back to its place. */
    private static final int ANGRY = 200, BACK = 500;

    private final DragonEntity d;
    private @Nullable Vec3 place;
    private float faced;
    private int angry, back, near;

    Stand(DragonEntity d) {
        this.d = d;
    }

    /** It doesn't wait for a good moment, or save anything for later. */
    boolean cross() {
        return this.angry > 0;
    }

    /** It's on its feet, but you told it to stay and it hasn't forgotten. */
    boolean wasTold() {
        return this.place != null;
    }

    void stop() {
        this.place = null;
        this.angry = this.back = 0;
    }

    @SubscribeEvent
    static void onHurt(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getSource().getEntity() instanceof LivingEntity by) || by == p || event.getInflictedDamage() <= 0) return;
        for (DragonEntity d : p.level().getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(NEAR, 12, NEAR), d -> d.isOwnedBy(p))) d.stand.up(p, by);
    }

    private void up(ServerPlayer p, LivingEntity by) {
        DragonEntity d = this.d;
        if (d.isBaby() || d.feeling() < 1 || !d.wantsToAttack(by, p) || !by.isAlive() || !d.freeToFight()) return;
        this.angry = ANGRY;
        if (d.getTarget() != null && d.getTarget().isAlive() && d.getTarget() != p) return; // busy with the last one
        boolean told = d.toldToStay();
        if (d.isOrderedToSit() || d.isInSittingPose()) {
            if (told && this.place == null) {
                this.place = d.position();
                this.faced = d.getYRot();
            }
            d.onItsFeet();
            d.playSound(d.roarSound(), 0.9F, d.getVoicePitch());
            if (told) d.remember("stood_up");
        }
        d.setTarget(by);
    }

    /** Server, every tick. */
    void tick(ServerLevel level) {
        if (this.angry > 0) this.angry--;
        if (this.place == null) return;
        DragonEntity d = this.d;
        // you got on, or told it something else, or it can't: then that's that
        if (d.hasRider() || d.isOrderedToSit() || d.isLeashed() || d.down.spent()) {
            this.place = null;
            return;
        }
        if (d.getTarget() != null && d.getTarget().isAlive()) {
            this.back = BACK;
            return;
        }
        this.back--;
        double far = d.position().distanceTo(this.place);
        this.near = far < 5 ? this.near + 1 : 0;
        boolean there = far < 0.9 || this.near > 70;
        if (!there && this.back > 0 && !d.isFlyingNow()) {
            // finding its way there ends a few steps short for something this big, so it walks the last of it straight
            if (far < 5 && d.getNavigation().isDone()) d.getMoveControl().setWantedPosition(this.place.x, this.place.y, this.place.z, 0.8);
            else if (d.getNavigation().isDone() || this.back % 40 == 0) d.getNavigation().moveTo(this.place.x, this.place.y, this.place.z, 1.0);
            return;
        }
        if (!d.onGround()) return;
        d.getNavigation().stop();
        if (there) {
            d.setYRot(this.faced);
            d.setYBodyRot(this.faced);
        }
        this.place = null;
        this.near = 0;
        d.setOrderedToSit(true);
        d.setInSittingPose(true);
    }
}
