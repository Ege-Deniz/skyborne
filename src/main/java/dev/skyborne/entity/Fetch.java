package dev.skyborne.entity;

import java.util.Comparator;
import java.util.List;

import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.registry.ModTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * You throw it, and what happens next depends on who you threw it for. A brave one is back before you've lowered your arm. A
 * playful one goes the long way round. A shy one puts it down over there and waits for you to look somewhere else. A lazy one
 * watches it go by, twice. And a greedy one has a ball now, thank you.
 */
public final class Fetch implements DragonEntity.Pilot {
    private enum Step { NONE, CHASE, FLY, LAND, BRING, LAP, TEASE }

    private static final double NEAR = 26;
    private static final int PATIENCE = 20 * 45;

    private final DragonEntity d;
    private Step step = Step.NONE;
    private @Nullable ServerPlayer player;
    private @Nullable Entity ball;
    private int age, stuck, shrugs, rounds, wait, lap;
    private boolean leapt;
    private @Nullable Vec3 to;

    Fetch(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE;
    }

    private boolean has() {
        return this.d.getItemBySlot(EquipmentSlot.MAINHAND).is(ModItems.BALL.get());
    }

    /** Server: a ball has just left somebody's hand. Everybody of theirs who is up for it goes after it. */
    public static void thrown(BallEntity ball, ServerPlayer p, ServerLevel level) {
        List<DragonEntity> about = level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(NEAR, 12, NEAR),
                d -> d.isTame() && d.isOwnedBy(p) && d.feeling() >= 1 && !d.isCarried() && d.atEase() && !d.isAsleep() && !d.isOrderedToSit() && !d.shelter().busy() && !d.fetch().has());
        about.sort(Comparator.comparingDouble(d -> d.distanceToSqr(p)));
        int going = 0;
        for (DragonEntity d : about) {
            if (going >= 3) return;
            if (d.fetch().go(ball, p)) going++;
        }
    }

    private boolean go(BallEntity ball, ServerPlayer p) {
        if (this.d.getPersonality() == Personality.LAZY && !this.d.isBaby() && ++this.shrugs % 3 != 0) {
            this.d.getLookControl().setLookAt(ball, 40F, 40F); // it saw. It saw, all right
            this.d.playSound(this.d.callSound(), 0.35F, this.d.getVoicePitch() * 0.8F);
            if (this.shrugs % 3 == 2) p.sendOverlayMessage(Component.translatable("fetch.skyborne.lazy", this.d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return false;
        }
        this.player = p;
        this.ball = ball;
        this.step = Step.CHASE;
        this.age = this.stuck = this.wait = this.lap = 0;
        this.rounds = 2 + this.d.getRandom().nextInt(2);
        this.leapt = false;
        return true;
    }

    private double pace() {
        return switch (this.d.getPersonality()) {
            case BRAVE -> 1.6;
            case PLAYFUL, GREEDY -> 1.5;
            case SHY -> 1.25;
            case LAZY -> 0.9;
        };
    }

    private double reach() {
        return this.d.getBbWidth() * 0.6 + 1.1;
    }

    // ================================================================ every tick

    /** Server. True while it's busy with this. */
    boolean tick(ServerLevel level) {
        if (this.step == Step.NONE) {
            if (this.has() && this.d.tickCount % 20 == 0) this.drop(level, null); // it was in the middle of this when the world was put away
            return false;
        }
        ServerPlayer p = this.player;
        boolean over = p == null || p.isRemoved() || p.level() != level || ++this.age > PATIENCE || this.d.isVehicle() || this.d.getTarget() != null || this.d.isOrderedToSit()
                || p.distanceToSqr(this.d) > 90 * 90;
        if (over) {
            this.stop(level);
            return false;
        }
        switch (this.step) {
            case CHASE -> this.chase(level, p);
            case FLY -> {
                if (!this.d.isFlyingNow() && this.d.onGround() && this.age % 20 == 0) this.d.takeOffIfGrounded();
            }
            case LAND -> {
                if (this.d.onGround() && !this.d.isFlyingNow()) this.turnBack();
            }
            case BRING -> this.bring(level, p);
            case LAP -> this.lap(p);
            case TEASE -> this.tease(level, p);
            default -> {}
        }
        return this.step != Step.NONE;
    }

    void stop(@Nullable ServerLevel level) {
        if (this.d.getPilot() == this) this.d.setPilot(null);
        if (level != null && this.has()) this.drop(level, null);
        this.step = Step.NONE;
        this.player = null;
        this.ball = null;
        this.to = null;
    }

    /** The ball, wherever it has got to: still bouncing, or lying in the grass. */
    private @Nullable Entity find(ServerLevel level) {
        if (this.ball != null && this.ball.isAlive()) return this.ball;
        Vec3 last = this.ball == null ? this.d.position() : this.ball.position();
        Entity best = null;
        for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(last, last).inflate(3), i -> i.isAlive() && i.getItem().is(ModItems.BALL.get()))) {
            if (best == null || i.distanceToSqr(last) < best.distanceToSqr(last)) best = i;
        }
        return this.ball = best;
    }

    private void chase(ServerLevel level, ServerPlayer p) {
        Entity b = this.find(level);
        if (b == null) { // somebody else got there first: it watches them bring it back
            this.stop(null);
            return;
        }
        this.d.getLookControl().setLookAt(b, 40F, 40F);
        Vec3 gap = b.position().subtract(this.d.position());
        double flat = gap.horizontalDistance();
        if (flat < this.reach() && gap.y > -1.5 && gap.y < this.d.getBbHeight() + 1.4) {
            this.take(level, b);
            return;
        }
        // up it goes, all four feet off the ground
        if (!this.leapt && b instanceof BallEntity && this.d.onGround() && flat < 6 && gap.y > 1.2 && gap.y < 6 && this.d.getPersonality() != Personality.LAZY) {
            this.leapt = true;
            Vec3 way = gap.multiply(1, 0, 1).normalize();
            this.d.setDeltaMovement(way.x * 0.5, 0.42 + gap.y * 0.06, way.z * 0.5);
            this.d.needsSync = true;
            this.d.playSound(ModSounds.FLAP.get(), 0.6F, 1.3F);
            return;
        }
        if (this.age % 5 == 0) {
            boolean path = this.d.getNavigation().moveTo(b, this.pace());
            var way = this.d.getNavigation().getPath();
            this.stuck = path && way != null && (way.canReach() || flat > 14) ? Math.max(0, this.stuck - 1) : this.stuck + 1;
        }
        // over a cliff, or across the water: that's what wings are for
        boolean far = gap.y < -7 || flat > 30 || this.stuck > 5;
        if (far && !this.d.isBaby() && !this.d.isLeashed()) {
            this.step = Step.FLY;
            this.d.setPilot(this);
            this.d.takeOffIfGrounded();
        } else if (this.stuck > 24) {
            this.stop(level);
        }
    }

    private void take(ServerLevel level, Entity b) {
        ItemStack stack = b instanceof ItemEntity i ? i.getItem().split(1) : ((BallEntity) b).getItem().copyWithCount(1);
        if (!(b instanceof ItemEntity i) || i.getItem().isEmpty()) b.discard();
        this.d.setItemSlot(EquipmentSlot.MAINHAND, stack);
        this.d.setGuaranteedDrop(EquipmentSlot.MAINHAND);
        this.d.playSound(ModSounds.BALL.get(), 0.8F, 0.7F);
        this.ball = null;
        this.age = 0;
        if (this.step == Step.FLY) return;
        this.turnBack();
    }

    /** Server: it was thrown right at it. */
    boolean snap(ServerLevel level, BallEntity ball) {
        if (this.has() || !(ball.getOwner() instanceof ServerPlayer p) || !this.d.isTame() || !this.d.isOwnedBy(p) || !this.d.atEase() || this.d.isAsleep() || this.d.isOrderedToSit()) return false;
        if (this.step == Step.NONE) {
            this.player = p;
            this.rounds = 2;
        }
        this.step = Step.CHASE;
        this.take(level, ball);
        return true;
    }

    private void turnBack() {
        this.wait = 0;
        this.to = null;
        this.step = this.d.isBaby() ? Step.BRING : switch (this.d.getPersonality()) {
            case PLAYFUL -> Step.LAP;
            case GREEDY -> Step.TEASE;
            default -> Step.BRING;
        };
    }

    // ================================================================ and back

    private void bring(ServerLevel level, ServerPlayer p) {
        boolean shy = this.d.getPersonality() == Personality.SHY && !this.d.isBaby();
        double enough = shy ? 6.5 : this.reach() + 1.0, gap = this.d.distanceTo(p);
        this.d.getLookControl().setLookAt(p, 30F, 30F);
        if (gap > enough) {
            if (this.age % 6 == 0) this.d.getNavigation().moveTo(p, this.pace() * 0.9);
            if (this.d.getNavigation().isDone() && ++this.wait > 60) this.given(level, p, shy); // near enough
            return;
        }
        this.d.getNavigation().stop();
        this.given(level, p, shy);
    }

    private void given(ServerLevel level, ServerPlayer p, boolean shy) {
        boolean toss = this.d.getPersonality() == Personality.PLAYFUL && !this.d.isBaby() && this.d.getRandom().nextBoolean();
        if (toss) this.toss(level, p);
        else this.drop(level, shy ? null : p);
        if (Journey.today(p, "fetch_" + this.d.getUUID())) this.d.addTrust(2);
        level.sendParticles(ParticleTypes.HEART, this.d.getX(), this.d.getY() + this.d.getBbHeight() + 0.2, this.d.getZ(), 1, 0.3, 0.2, 0.3, 0);
        this.d.remember("fetch");
        Achievements.grant(p, "fetch");
        Personality mood = this.d.getPersonality();
        this.stop(null);
        if (this.d.isBaby()) return;
        if (mood == Personality.BRAVE) this.d.playSound(this.d.callSound(), 0.8F, this.d.getVoicePitch() * 1.1F); // again
        if (mood == Personality.LAZY) this.d.nap(400);
        if (shy) { // back a bit. And another bit
            Vec3 off = this.d.position().add(this.d.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(3));
            this.d.getNavigation().moveTo(off.x, off.y, off.z, 0.9);
        }
    }

    private void drop(ServerLevel level, @Nullable ServerPlayer at) {
        ItemStack stack = this.d.getItemBySlot(EquipmentSlot.MAINHAND).copy();
        this.d.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        if (stack.isEmpty()) return;
        Vec3 from = this.d.mouthPos();
        ItemEntity item = new ItemEntity(level, from.x, from.y, from.z, stack);
        item.setDeltaMovement(at == null ? new Vec3(0, 0.05, 0) : at.position().subtract(from).multiply(1, 0, 1).scale(0.12).add(0, 0.12, 0));
        item.setPickUpDelay(12);
        level.addFreshEntity(item);
        this.d.playSound(ModSounds.BALL.get(), 0.6F, 0.8F);
    }

    /** With a flick of the head, more or less in your direction. */
    private void toss(ServerLevel level, ServerPlayer p) {
        ItemStack stack = this.d.getItemBySlot(EquipmentSlot.MAINHAND).copy();
        this.d.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        BallEntity ball = dev.skyborne.registry.ModEntities.BALL.get().create(level, EntitySpawnReason.EVENT);
        if (ball == null || stack.isEmpty()) return;
        Vec3 from = this.d.mouthPos().add(0, 0.4, 0);
        ball.setItem(stack);
        ball.setPos(from.x, from.y, from.z);
        ball.setDeltaMovement(p.position().subtract(from).multiply(1, 0, 1).scale(0.07).add(0, 0.55, 0));
        level.addFreshEntity(ball);
        this.d.act("shake");
        this.d.playSound(ModSounds.BALL.get(), 0.7F, 1.2F);
    }

    /** The long way round: once about you, for the look of it. */
    private void lap(ServerPlayer p) {
        Vec3 from = this.d.position().subtract(p.position()).multiply(1, 0, 1);
        if (this.to == null) {
            if (from.length() > 8) {
                if (this.age % 6 == 0) this.d.getNavigation().moveTo(p, this.pace());
                if (this.age > 200) this.step = Step.BRING;
                return;
            }
            this.lap = 0;
        }
        if (this.to == null || this.d.position().subtract(this.to).horizontalDistance() < 1.8 || ++this.wait > 40) {
            this.wait = 0;
            if (++this.lap > 6) {
                this.step = Step.BRING;
                this.to = null;
                return;
            }
            double a = Math.atan2(from.z, from.x) + Math.toRadians(62);
            this.to = p.position().add(Math.cos(a) * 5.5, 0, Math.sin(a) * 5.5);
            this.d.getNavigation().moveTo(this.to.x, this.to.y, this.to.z, this.pace());
            if (this.lap == 3 && this.d.onGround()) this.d.setDeltaMovement(this.d.getDeltaMovement().add(0, 0.42, 0));
        }
    }

    /** Close enough to show you. Not close enough to take it. */
    private void tease(ServerLevel level, ServerPlayer p) {
        boolean bribed = this.d.loves(p.getMainHandItem()) || p.getMainHandItem().is(ModTags.DRAGON_FOOD) || p.getOffhandItem().is(ModTags.DRAGON_FOOD);
        if (bribed || this.rounds <= 0 || ++this.wait > 260) {
            this.step = Step.BRING;
            this.wait = 0;
            return;
        }
        this.d.getLookControl().setLookAt(p, 40F, 40F);
        double gap = this.d.distanceTo(p), close = this.d.getBbWidth() / 2 + 3.2;
        if (gap > 9) {
            if (this.age % 6 == 0) this.d.getNavigation().moveTo(p, 1.2);
        } else if (gap < close) {
            this.rounds--;
            Vec3 off = this.d.position().add(this.d.position().subtract(p.position()).multiply(1, 0, 1).normalize().yRot((this.d.getRandom().nextFloat() - 0.5F) * 1.4F).scale(9));
            this.d.getNavigation().moveTo(off.x, off.y, off.z, 1.6);
            this.d.playSound(this.d.callSound(), 0.6F, this.d.getVoicePitch() * 1.25F);
            level.sendParticles(ParticleTypes.NOTE, this.d.getX(), this.d.getY() + this.d.getBbHeight() + 0.3, this.d.getZ(), 1, 0.3, 0.2, 0.3, 1);
            if (Journey.once(p, "tease")) p.sendOverlayMessage(Component.translatable("fetch.skyborne.greedy", this.d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        } else if (this.d.getNavigation().isDone() && this.age % 10 == 0) {
            this.d.getNavigation().stop();
        }
    }

    // ================================================================ in the air

    @Override
    public boolean active() {
        return this.step == Step.FLY;
    }

    @Override
    public void fly(DragonEntity d, ServerLevel level) {
        ServerPlayer p = this.player;
        if (p == null || this.step != Step.FLY) {
            d.setPilot(null);
            return;
        }
        if (this.has()) {
            // back up to you; the ordinary business of coming when called does the landing
            d.setPilot(null);
            this.step = Step.LAND;
            d.callTo(p);
            return;
        }
        Entity b = this.find(level);
        if (b == null || this.age > 20 * 25) {
            this.stop(null);
            d.callTo(p);
            return;
        }
        Vec3 at = b.position().add(b.getDeltaMovement().scale(3));
        double gap = d.position().distanceTo(b.position());
        if (gap < 3.2 + d.getBbWidth() * 0.4) {
            boolean falling = b instanceof BallEntity;
            this.take(level, b);
            d.act("roar_air");
            if (falling) Achievements.grant(p, "out_of_thin_air");
            return;
        }
        FlightPhysics.steer(d, at.add(0, gap > 10 ? 1.5 : 0.3, 0), gap > 8 ? 1.35 : 0.6, gap > 12);
    }
}
