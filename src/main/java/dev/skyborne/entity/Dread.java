package dev.skyborne.entity;

import java.util.List;
import java.util.Locale;

import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.registry.ModTags;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * There is one small animal it can't be doing with, and it was born that way. The first few times, it gets behind you, as flat as
 * something that size will go, and looks past your elbow until the thing has gone. After that it only goes the long way round. And
 * one day, a good deal later, it walks straight past.
 */
final class Dread {
    private enum Step { NONE, HIDE, FLAT, ROUND, STARE, PAST }

    private enum Thing {
        CHICKEN(Chicken.class), CAT(Cat.class), FROG(Frog.class), RABBIT(Rabbit.class);

        final Class<? extends Animal> kind;

        Thing(Class<? extends Animal> kind) {
            this.kind = kind;
        }

        String words() {
            return "@dread.skyborne." + this.name().toLowerCase(Locale.ROOT);
        }
    }

    /** Days it spends hiding behind you, days before it has had enough of itself, and how long it leaves it in between. */
    private static final int HIDES = 4, DAYS = 10, REST = 20 * 60 * 6;
    private static final int OVER = -1;

    private final DragonEntity d;
    private Step step = Step.NONE;
    private @Nullable Animal thing;
    private Vec3 from = Vec3.ZERO, by = Vec3.ZERO, on = Vec3.ZERO;
    private int rest = 400, age, held, moves, stuck;
    private boolean lain, passed;
    /** How many days it has met one, the last of them, and how many kinds turned out to live next door. */
    private int times, others;
    private long day = -1;

    Dread(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE;
    }

    /** What it is. Nobody is afraid of their own neighbours: a Mirehood grew up with frogs, and a Rimeback has seen a rabbit. */
    private Thing what() {
        List<Thing> all = switch (this.d.getSpecies()) {
            case MIREHOOD, TIDEWYRM -> List.of(Thing.CHICKEN, Thing.CAT, Thing.RABBIT);
            case RIMEBACK, DUNESKATE, THORNQUILL -> List.of(Thing.CHICKEN, Thing.CAT, Thing.FROG);
            case NIGHTGLIDE -> List.of(Thing.CHICKEN, Thing.FROG, Thing.RABBIT);
            case LUMENMOTH -> List.of(Thing.CHICKEN, Thing.CAT, Thing.FROG); // frogs eat moths. It's thought about that
            case CINDERHORN, TWINSTORM -> List.of(Thing.values());
        };
        return all.get(Math.floorMod((this.d.getUUID().hashCode() >>> 5) + this.others, all.size()));
    }

    // ================================================================ getting about without walking into anybody

    static Vec3 flat(Vec3 v) {
        return new Vec3(v.x, 0, v.z);
    }

    static float yaw(Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-to.x, to.z));
    }

    /** How close a straight walk from a to b comes to somebody. */
    private static double gap(Vec3 about, Vec3 a, Vec3 b) {
        Vec3 from = flat(a.subtract(about)), way = flat(b.subtract(a));
        double t = way.lengthSqr() < 1.0E-4 ? 0 : Mth.clamp(-from.dot(way) / way.lengthSqr(), 0, 1);
        return from.add(way.scale(t)).length();
    }

    /** The next place to make for on the way from one spot to another, keeping clear of somebody who's standing in between. */
    static Vec3 round(Vec3 about, Vec3 from, Vec3 to, double clear) {
        if (gap(about, from, to) + 1.0E-4 >= Math.min(clear, Math.min(flat(from.subtract(about)).length(), flat(to.subtract(about)).length()))) return to;
        Vec3 a = flat(from.subtract(about)), b = flat(to.subtract(about));
        double at = Math.atan2(a.z, a.x), turn = Math.toRadians(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(b.z, b.x) - at)));
        double next = at + Mth.clamp(turn, -0.85, 0.85), far = Mth.clamp(a.length(), clear * 1.15, clear * 1.15 + 1.5);
        return new Vec3(about.x + Math.cos(next) * far, to.y, about.z + Math.sin(next) * far);
    }

    /**
     * One step, or a few. Something this wide thinks it has got there when it's still half its own width away, so the last bit
     * has to be done without a map: straight at it, every tick, as long as there's ground to put its feet on. False if it can't.
     */
    static boolean walk(DragonEntity d, Vec3 to, double speed, boolean think) {
        Vec3 way = flat(to.subtract(d.position()));
        if (way.length() > d.getBbWidth() * 0.5 + 2.5 || !footing(d, d.position().add(way.normalize().scale(Math.min(way.length(), 1.5))))) {
            return !think || d.getNavigation().moveTo(to.x, to.y, to.z, speed);
        }
        d.getNavigation().stop();
        d.getMoveControl().setWantedPosition(to.x, d.getY(), to.z, speed);
        return true;
    }

    private static boolean footing(DragonEntity d, Vec3 at) {
        BlockPos under = BlockPos.containing(at.x, d.getY() - 0.2, at.z);
        for (int i = 0; i < 2; i++) if (d.level().getBlockState(under.below(i)).isFaceSturdy(d.level(), under.below(i), Direction.UP)) return true;
        return false;
    }

    /** As near as any part of it should come to your middle. */
    static double clear(DragonEntity d) {
        return d.getBbWidth() * 0.707 + 0.5; // its corners stick out
    }

    // ================================================================ every tick

    /** Server. True while it has eyes for nothing else. */
    boolean tick(ServerLevel level) {
        if (this.rest > 0) this.rest--;
        if (this.step == Step.NONE) return this.rest <= 0 && this.times != OVER && (this.d.tickCount + this.d.getId()) % 20 == 0 && this.meets(level);
        if (!(this.d.getOwner() instanceof ServerPlayer p) || !Nod.about(level, p) || !Nod.undisturbed(this.d) || this.d.isOrderedToSit() || this.d.hurtTime > 0
                || this.d.fetch().busy() || this.d.shelter().busy() || hasFish(p) || p.position().distanceToSqr(this.from) > 6 * 6 || this.thing == null || ++this.age > 420) {
            this.stop();
            return false;
        }
        if (this.step != Step.PAST) this.d.getLookControl().setLookAt(this.thing, 25F, 40F);
        switch (this.step) {
            case HIDE -> this.hide(level, p, this.thing);
            case FLAT -> this.lie(p, this.thing);
            case ROUND -> this.goRound(level, p, this.thing);
            case STARE -> {
                this.d.getNavigation().stop();
                if (--this.held <= 0) this.stop();
            }
            case PAST -> this.walkPast(p, this.thing);
            default -> {}
        }
        return this.busy();
    }

    void stop() {
        if (this.lain) this.d.setInSittingPose(this.d.isOrderedToSit());
        this.lain = false;
        this.step = Step.NONE;
        this.thing = null;
    }

    /** One thing at a time, and lunch comes first. */
    private static boolean hasFish(LivingEntity p) {
        return p.isHolding(s -> s.is(ModTags.DRAGON_FOOD));
    }

    /** There's one. Over there. It's looking at us. */
    private boolean meets(ServerLevel level) {
        if (this.d.isBaby() || !this.d.isCompanion() || this.d.feeling() < 1 || !this.d.atEase() || this.d.isBusy() || this.d.isOrderedToSit() || this.d.isInSittingPose() || this.d.isAsleep()) return false;
        if (!(this.d.getOwner() instanceof ServerPlayer p) || !Nod.about(level, p) || p.distanceToSqr(this.d) > 12 * 12 || Math.abs(p.getY() - this.d.getY()) > 3 || hasFish(p)) return false;
        List<? extends Animal> near = level.getEntitiesOfClass(this.what().kind, this.d.getBoundingBox().inflate(7, 3, 7), a -> a.isAlive() && !a.isVehicle() && !a.isPassenger());
        Animal it = null;
        for (Animal a : near) if ((it == null || a.distanceToSqr(this.d) < it.distanceToSqr(this.d)) && this.d.hasLineOfSight(a)) it = a;
        if (it == null) return false;
        var bed = this.d.getHome();
        boolean home = bed != null && bed.dimension().equals(level.dimension()) && bed.pos().closerToCenterThan(this.d.position(), 26);
        if (home && this.times == 0 && this.others < 3 && (near.size() >= 3 || it instanceof TamableAnimal pet && pet.isTame())) { // you keep them. Then it's something else it can't stand
            this.others++;
            this.rest = 200;
            return false;
        }
        boolean today = Journey.day(level) == this.day;
        this.thing = it;
        this.from = p.position();
        this.age = this.stuck = 0;
        this.moves = 2;
        this.passed = false;
        this.rest = REST;
        if (!today && this.times < HIDES) this.step = Step.HIDE;
        else if (!today && this.times >= DAYS && this.d.feeling() >= 4 && this.lineUp(p, it)) this.step = Step.PAST;
        else if (!home) this.step = Step.ROUND;
        else { // it has to live here
            this.step = Step.STARE;
            this.held = 50;
            this.count(level);
        }
        return true;
    }

    private void count(ServerLevel level) {
        if (this.day == Journey.day(level)) return;
        this.day = Journey.day(level);
        this.times++;
    }

    // ================================================================ behind you

    /** With you in between, and a little to one side, so that it can see. */
    private Vec3 behind(ServerPlayer p, Animal it, double back, double aside) {
        Vec3 away = flat(p.position().subtract(it.position()));
        away = away.lengthSqr() < 0.04 ? flat(p.getLookAngle()).scale(-1) : away;
        away = away.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize();
        Vec3 side = new Vec3(-away.z, 0, away.x);
        if (side.dot(this.d.position().subtract(p.position())) < 0) side = side.scale(-1);
        // and far enough back that it's looking past your elbow and not out of your ear
        double half = this.d.getBbWidth() * 0.5;
        return p.position().add(away.scale(Math.max(half + back, this.d.noseReach() + 0.6))).add(side.scale(Math.max(aside, half * 0.75)));
    }

    private void hide(ServerLevel level, ServerPlayer p, Animal it) {
        Vec3 spot = this.behind(p, it, 1.7, 0.8);
        double far = flat(spot.subtract(this.d.position())).length();
        // something this wide tends to stop a step short. That'll do, as long as you're the one in front
        boolean near = far < 1.0 || far < 2.4 && this.age > 20 && this.d.getNavigation().isDone();
        if (near && it.distanceToSqr(this.d) > it.distanceToSqr(p) && !this.d.getBoundingBox().intersects(p.getBoundingBox())) {
            this.step = Step.FLAT;
            this.held = 0;
            this.lain = true;
            this.d.playSound(this.d.callSound(), 0.4F, this.d.getVoicePitch() * 1.4F);
            this.count(level);
            this.d.remember("dread", this.what().words());
            return;
        }
        boolean think = this.age % 6 == 1;
        boolean goes = walk(this.d, round(p.position(), this.d.position(), spot, clear(this.d)), 1.35, think);
        if (!think) return;
        this.stuck = goes ? 0 : this.stuck + 1;
        if (this.stuck > 4 || this.age > 110) this.stop(); // no way to get there. It'll have to be brave
    }

    private void lie(ServerPlayer p, Animal it) {
        this.d.getNavigation().stop();
        this.d.getMoveControl().setWait();
        this.d.setInSittingPose(true);
        float yaw = Mth.approachDegrees(this.d.getYRot(), yaw(it.position().subtract(this.d.position())), 7F);
        this.d.setYRot(yaw);
        this.d.setYBodyRot(yaw);
        this.held++;
        if (this.d.getBoundingBox().intersects(p.getBoundingBox())) { // you've backed into it
            this.stop();
            return;
        }
        double away = it.distanceTo(this.d);
        if (!it.isAlive() || away > 11 || this.held > 240) {
            this.stop();
            this.d.act("shake"); // nothing happened. Nobody saw anything
            return;
        }
        boolean tooNear = away < this.d.getBbWidth() * 0.5 + 1.3;
        if (!tooNear && flat(this.behind(p, it, 1.7, 0.8).subtract(this.d.position())).length() < 3.2) return;
        if (--this.moves < 0) {
            this.stop();
            return;
        }
        // it's coming this way, or you've stepped aside
        this.d.setInSittingPose(false);
        if (tooNear) this.d.setDeltaMovement(this.d.getDeltaMovement().add(0, 0.4, 0));
        this.step = Step.HIDE;
        this.age = 0;
    }

    // ================================================================ the long way round

    private void goRound(ServerLevel level, ServerPlayer p, Animal it) {
        Vec3 spot = this.behind(p, it, 3.4, 1.5);
        double far = flat(spot.subtract(this.d.position())).length();
        if (far < 1.6 || this.age > 130 || this.age > 20 && this.d.getNavigation().isDone()) {
            this.d.getNavigation().stop();
            this.step = Step.STARE;
            this.held = 34;
            this.count(level);
            return;
        }
        Vec3 next = round(it.position(), this.d.position(), spot, 5);
        if (next == spot) next = round(p.position(), this.d.position(), spot, clear(this.d));
        walk(this.d, next, 1.0, this.age % 8 == 1);
    }

    // ================================================================ and straight past

    /** A line that goes right by it and out the other side, and not through you. */
    private boolean lineUp(ServerPlayer p, Animal it) {
        Vec3 way = flat(it.position().subtract(this.d.position()));
        if (way.length() < 3.5) return false;
        way = way.normalize();
        Vec3 side = new Vec3(-way.z, 0, way.x).scale(this.d.getBbWidth() * 0.5 + it.getBbWidth() * 0.5 + 0.9);
        for (int k = 1; k >= -1; k -= 2) {
            this.by = it.position().add(side.scale(k));
            this.on = this.by.add(way.scale(7));
            if (gap(p.position(), this.d.position(), this.by) > clear(this.d) && gap(p.position(), this.by, this.on) > clear(this.d)) return true;
        }
        return false;
    }

    private void walkPast(ServerPlayer p, Animal it) {
        Vec3 to = this.passed ? this.on : this.by, ahead = Vec3.directionFromRotation(0, this.d.yBodyRot).scale(8);
        // head up, eyes front
        this.d.getLookControl().setLookAt(this.d.getX() + ahead.x, this.d.getEyeY() + 2, this.d.getZ() + ahead.z, 12F, 40F);
        if (flat(to.subtract(this.d.position())).length() < 1.7) {
            this.age = 0;
            if (!this.passed) {
                this.passed = true;
                return;
            }
            this.stop();
            this.times = OVER;
            this.d.act("shake");
            this.d.playSound(ModSounds.PURR.get(), 0.6F, this.d.getVoicePitch());
            this.d.remember("dread_over", this.what().words());
            return;
        }
        if (this.age % 8 == 1) this.stuck = this.d.getNavigation().moveTo(to.x, to.y, to.z, 0.85) ? 0 : this.stuck + 1;
        if (this.stuck <= 3 && this.age <= 160) return;
        this.stop(); // not like this. Another day
        this.rest = 20 * 90;
    }

    // ================================================================ saving

    void save(ValueOutput output) {
        output.putInt("DreadTimes", this.times);
        output.putInt("DreadOthers", this.others);
        output.putLong("DreadDay", this.day);
    }

    void load(ValueInput input) {
        this.times = input.getIntOr("DreadTimes", 0);
        this.others = input.getIntOr("DreadOthers", 0);
        this.day = input.getLongOr("DreadDay", -1);
    }
}
