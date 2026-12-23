package dev.skyborne.entity;

import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.progress.Journey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A bell by the trough is a supper bell. Everybody who lives there comes, one at a time: the greedy one first, the little ones
 * next, because the brave one lets them; the shy one when it has gone quiet, and the lazy one last of all. None of that is a
 * secret from the greedy one. It has been counting, in its way, and one day it's the one who rings.
 */
public final class Supper {
    private enum Step {
        /** Heard it. Somebody else is going first. */
        WAIT,
        COME,
        /** Head down. Or, if there's nothing in there, looking at you about it. */
        STAY,
        /** Off again, so the next one can get in. */
        OFF,
        /** On its way to do something it has thought about for days. */
        TO_BELL,
        /** Rung it. Now it waits until you've seen. */
        SHOW,
        NONE
    }

    private static final int BY_THE_TROUGH = 12, AT_HOME = 40, AT_TABLE = 9;
    /** Once could have been luck. After the second supper, on another day, it knows. Then it does it once a week at the very most, whoever's idea it is that week. */
    private static final int WORKED_OUT = 2;
    private static final long WEEK = 24000L * 7;

    private final DragonEntity d;
    private Step step = Step.NONE;
    private int age, after, meals;
    private long last;
    private boolean seen, atOnce;
    private @Nullable BlockPos bell, trough;
    private @Nullable DragonEntity before;
    private @Nullable ServerPlayer owner;
    private @Nullable Vec3 off;

    Supper(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE;
    }

    void stop() {
        this.step = Step.NONE;
        this.before = null;
        this.owner = null;
        this.off = null;
        this.atOnce = false;
    }

    void save(ValueOutput output) {
        output.putInt("Suppers", this.meals);
        output.putLong("SupperDay", this.last);
        output.storeNullable("SupperBell", BlockPos.CODEC, this.bell);
        output.storeNullable("SupperTrough", BlockPos.CODEC, this.trough);
    }

    void load(ValueInput input) {
        this.meals = input.getIntOr("Suppers", 0);
        this.last = input.getLongOr("SupperDay", 0);
        this.bell = input.read("SupperBell", BlockPos.CODEC).orElse(null);
        this.trough = input.read("SupperTrough", BlockPos.CODEC).orElse(null);
    }

    // ================================================================ you ring it

    /** Server: somebody rang a bell that isn't for anything else. True if there's a trough by it, and anybody to come. */
    public static boolean rung(ServerLevel level, BlockPos bell, ServerPlayer p) {
        List<DragonEntity> home = level.getEntitiesOfClass(DragonEntity.class, new net.minecraft.world.phys.AABB(bell).inflate(AT_HOME, 24, AT_HOME), d -> d.supper().canCome(p, bell));
        if (home.isEmpty()) return false;
        BlockPos trough = trough(level, bell);
        if (trough == null) return false;
        home.sort(Comparator.<DragonEntity>comparingInt(Supper::turn).thenComparingDouble(d -> d.distanceToSqr(Vec3.atCenterOf(trough))));
        List<DragonEntity> coming = new ArrayList<>();
        // nobody gets up to look into an empty trough, except the one who has to be sure
        boolean empty = food(level, trough) <= 0;
        for (DragonEntity d : home) {
            if (coming.size() >= (empty ? 1 : AT_TABLE)) break;
            d.supper().called(bell, trough, p, coming.isEmpty() ? null : coming.getLast());
            coming.add(d);
        }
        Journey.once(p, "oren_bell"); // found that out by yourself, then. He'll keep his
        return true;
    }

    /** It lives with you, and there's a trough there, and it has been at it. That gets on your sleeves, and somebody in Haven knows the smell. */
    void ate(ServerLevel level, BlockPos trough) {
        if (!this.d.homeHere(level) || !this.d.getHomePos().closerThan(trough, AT_HOME) || !(this.d.getOwner() instanceof ServerPlayer p)) return;
        if (!Journey.did(p, "trough_home") && !dev.skyborne.goatrun.GoatRun.isCourse(level, trough)) Journey.once(p, "trough_home"); // near the baskets a bell means goats
    }

    /** What Oren had it for was fog. */
    static ItemStack bell() {
        ItemStack it = new ItemStack(Items.BELL);
        it.set(DataComponents.ITEM_NAME, Component.translatable("folk.skyborne.oren.bell.item"));
        it.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("folk.skyborne.oren.bell.note").withStyle(ChatFormatting.GRAY))));
        return it;
    }

    private static int turn(DragonEntity d) {
        if (d.getPersonality() == Personality.GREEDY) return d.isBaby() ? -1 : 0;
        if (d.isBaby()) return 1;
        return switch (d.getPersonality()) {
            case PLAYFUL -> 2;
            case BRAVE -> 3;
            case SHY -> 4;
            default -> 5;
        };
    }

    /** Lives here, belongs to you, and isn't in the middle of something. Told to stay is told to stay, and asleep at night is asleep. */
    private boolean canCome(ServerPlayer p, BlockPos bell) {
        DragonEntity d = this.d;
        if (!d.isTame() || !d.isOwnedBy(p) || d.getHomePos() == null || !d.homeHere(d.level()) || !d.getHomePos().closerThan(bell, AT_HOME)) return false;
        if (this.busy() || d.isBusy() || d.isDown() || d.isCarried() || d.isVehicle() || d.isLeashed() || d.isFlyingNow() || !d.onGround() || d.getTarget() != null || d.getPilot() != null) return false;
        return d.isAsleep() ? !DragonEntity.isNight(d.level()) : !d.isOrderedToSit() && d.atEase();
    }

    private static @Nullable BlockPos trough(ServerLevel level, BlockPos bell) {
        BlockPos best = null;
        boolean full = false;
        for (BlockPos at : BlockPos.betweenClosed(bell.offset(-BY_THE_TROUGH, -6, -BY_THE_TROUGH), bell.offset(BY_THE_TROUGH, 3, BY_THE_TROUGH))) {
            if (!level.isLoaded(at) || !(level.getBlockState(at).getBlock() instanceof FeedingTroughBlock)) continue;
            boolean f = food(level, at) > 0;
            if (best != null && (full && !f || full == f && at.distSqr(bell) >= best.distSqr(bell))) continue;
            best = at.immutable();
            full = f;
        }
        return best;
    }

    private static int food(ServerLevel level, @Nullable BlockPos at) {
        if (at == null || !level.isLoaded(at)) return -1;
        var s = level.getBlockState(at);
        return s.getBlock() instanceof FeedingTroughBlock ? s.getValue(FeedingTroughBlock.FOOD) : -1;
    }

    private void called(BlockPos bell, BlockPos trough, ServerPlayer p, @Nullable DragonEntity before) {
        if (this.d.isAsleep()) {
            this.d.layAside();
            this.d.rouse();
        }
        this.bell = bell;
        this.trough = trough;
        this.owner = p;
        this.before = before;
        this.off = null;
        this.go(Step.WAIT);
        this.after = before == null ? 8 : 12 + this.d.getRandom().nextInt(24);
        if (this.d.getPersonality() == Personality.LAZY && !this.d.isBaby()) this.after += 140; // it's coming. It said it's coming
    }

    private void go(Step step) {
        this.step = step;
        this.age = 0;
    }

    // ================================================================ every tick

    /** Server. True while it's busy with this. */
    /** You rang and walked off. The one that goes where you go does just that. */
    private boolean leftBehind() {
        return this.d.comesAlong() && !this.d.isBaby() && this.d.getOwner() instanceof net.minecraft.world.entity.player.Player p && p.level() == this.d.level() && this.trough != null && !this.trough.closerToCenterThan(p.position(), 24);
    }

    boolean tick(ServerLevel level) {
        if (this.step == Step.NONE) {
            if (this.meals >= WORKED_OUT && (this.d.tickCount + this.d.getId()) % 600 == 0 && this.wantsTo(level)) this.setOut();
            return this.step != Step.NONE;
        }
        this.age++;
        if (this.d.isVehicle() || this.d.getTarget() != null || this.d.isOrderedToSit() || this.d.isLeashed() || this.d.isFlyingNow() || this.bell == null || this.trough == null
                || food(level, this.trough) < 0 || this.leftBehind()) {
            this.stop();
            return false;
        }
        switch (this.step) {
            case WAIT -> this.waitForIt();
            case COME -> this.come(level);
            case STAY -> this.stay(level);
            case OFF -> {
                if (this.off == null || this.age > 100 || this.age > 10 && this.d.getNavigation().isDone()) this.stop();
            }
            case TO_BELL -> this.toBell(level);
            case SHOW -> this.show(level);
            default -> {}
        }
        return this.step != Step.NONE;
    }

    /** Is there still somebody ahead of it? A shy one would like them not only to have started, but to have gone. */
    private boolean notYet() {
        if (this.before == null || !this.before.isAlive() || this.age > 20 * 180) return false;
        Step s = this.before.supper().step;
        return s == Step.WAIT || s == Step.COME || s != Step.NONE && this.d.getPersonality() == Personality.SHY;
    }

    private void waitForIt() {
        if (this.age % 20 == 1) this.d.getLookControl().setLookAt(Vec3.atCenterOf(this.age < 30 ? this.bell : this.trough));
        if (!this.notYet() && --this.after <= 0) this.go(Step.COME);
    }

    private double reach() {
        return this.d.getBbWidth() * 0.5 + 1.6;
    }

    /** The last few steps go straight at it, and that has to be said again every tick. */
    private boolean near(Vec3 at, double reach) {
        return Math.abs(this.d.getY() - at.y) < 1.6 && this.d.position().subtract(at).horizontalDistance() < reach + 4;
    }

    private void come(ServerLevel level) {
        this.d.getLookControl().setLookAt(Vec3.atCenterOf(this.trough));
        Vec3 at = Vec3.atBottomCenterOf(this.trough);
        if ((this.age % 5 == 0 || this.near(at, this.reach())) && this.d.stepUpTo(at, this.reach())) this.go(Step.STAY);
        else if (this.age > 20 * 25) this.stop(); // there's a fence in the way, or a you. It eats when it eats
    }

    private void stay(ServerLevel level) {
        this.d.getNavigation().stop();
        boolean greedy = this.d.getPersonality() == Personality.GREEDY;
        if (this.age == 1) {
            this.d.getLookControl().setLookAt(Vec3.atBottomCenterOf(this.trough));
            long today = Journey.day(level);
            if (food(level, this.trough) > 0 && today != this.last) { // a bell, and then fish. That's twice now
                this.last = today;
                this.meals++;
            }
            if (this.d.isFed() || !this.d.eatFrom(level, this.trough)) this.age = 12; // had its supper, or there isn't any
        }
        if (this.age > 1 && this.age <= 40) {
            this.d.getLookControl().setLookAt(Vec3.atBottomCenterOf(this.trough));
            return;
        }
        boolean hopeful = food(level, this.trough) <= 0 && this.owner != null && this.owner.level() == level;
        if (hopeful && this.age < 40 + 70) {
            this.lookFrom(this.owner, this.age / 24 % 2 == 0);
            return;
        }
        if (greedy && !hopeful && this.age < 40 + 30) return; // is that all? It might not be all
        this.stepAside();
    }

    /** At the trough, and at you, and at the trough. */
    private void lookFrom(ServerPlayer p, boolean trough) {
        if (trough) this.d.getLookControl().setLookAt(this.trough.getX() + 0.5, this.trough.getY() + 0.2, this.trough.getZ() + 0.5, 14F, 50F);
        else this.d.getLookControl().setLookAt(p, 14F, 40F);
    }

    /** Away from the trough, and from anybody who's standing at it. */
    private void stepAside() {
        Vec3 from = this.d.position().subtract(Vec3.atBottomCenterOf(this.trough)).multiply(1, 0, 1);
        if (from.lengthSqr() < 0.01) from = new Vec3(1, 0, 0);
        this.off = this.d.position().add(from.normalize().yRot((this.d.getRandom().nextFloat() - 0.5F) * 1.2F).scale(5 + this.d.getBbWidth()));
        this.d.getNavigation().moveTo(this.off.x, this.off.y, this.off.z, 0.9);
        this.go(Step.OFF);
    }

    // ================================================================ it rings it

    /** It's hungry, it's daytime, there's nothing in the trough, and you're about the place. And it hasn't just done this. */
    private boolean wantsTo(ServerLevel level) {
        DragonEntity d = this.d;
        Personality mood = d.getPersonality();
        if (mood != Personality.GREEDY && mood != Personality.PLAYFUL || d.isBaby() || d.isFed() || this.bell == null || this.trough == null) return false;
        if (!(d.getOwner() instanceof ServerPlayer p) || p.level() != level || !this.canCome(p, this.bell) || d.isAsleep() || DragonEntity.isNight(level) || level.isRaining()) return false;
        // home, and not at the bottom of a mine. The cellar's fine. It's rather hoping for the cellar
        if (!p.isAlive() || p.isSpectator() || p.isPassenger() || p.isSleeping() || !d.getHomePos().closerToCenterThan(p.position(), 48) || Math.abs(p.getY() - d.getHomePos().getY()) > 20) return false;
        if (food(level, this.trough) != 0 || !level.isLoaded(this.bell) || !(level.getBlockState(this.bell).getBlock() instanceof BellBlock)) return false;
        return (Journey.noted(p, "supper_bell").isEmpty() || Journey.sinceNoted(p, "supper_bell") > WEEK) && d.getRandom().nextInt(4) == 0;
    }

    private void setOut() {
        this.owner = this.d.getOwner() instanceof ServerPlayer p ? p : null;
        this.before = null;
        this.seen = false;
        this.go(this.owner == null ? Step.NONE : Step.TO_BELL);
    }

    private void toBell(ServerLevel level) {
        ServerPlayer p = this.owner;
        if (p == null || p.isRemoved() || this.age > 20 * 30 || !(level.getBlockState(this.bell).getBlock() instanceof BellBlock b)) {
            this.stop();
            return;
        }
        this.d.getLookControl().setLookAt(Vec3.atCenterOf(this.bell));
        // it may well be up on something, or hanging from something. Underneath will do
        Vec3 under = new Vec3(this.bell.getX() + 0.5, this.d.getY(), this.bell.getZ() + 0.5);
        double reach = this.reach() + 0.3;
        if (this.age % 5 != 0 && !this.near(under, reach) || !this.d.stepUpTo(under, reach) || Math.abs(this.d.getY() - this.bell.getY()) > 6) return;
        // written down first, so that whatever happens next, it's not doing it again tomorrow
        if (!this.atOnce) Journey.note(p, "supper_bell", "rung");
        this.d.act("nuzzle");
        b.attemptToRing(this.d, level, this.bell, null);
        this.go(Step.SHOW);
    }

    /** The bell isn't the point. The trough is the point, and you, and the trough. */
    private void show(ServerLevel level) {
        ServerPlayer p = this.owner;
        if (p == null || p.isRemoved() || p.level() != level || this.age > 20 * 90 || p.distanceToSqr(this.d) > 72 * 72) {
            this.stop();
            return;
        }
        this.d.getNavigation().stop();
        if (this.age == 16 && level.getBlockState(this.bell).getBlock() instanceof BellBlock b) b.attemptToRing(this.d, level, this.bell, null);
        if (food(level, this.trough) > 0) { // it works
            this.d.playSound(this.d.callSound(), 0.8F, this.d.getVoicePitch() * 1.1F);
            this.go(Step.COME);
            return;
        }
        if (this.age < 24) return;
        if (!this.seen) {
            this.lookFrom(p, this.age % 120 < 80);
            if (this.age % 10 != 0 || p.distanceToSqr(this.d) > 20 * 20 || !p.hasLineOfSight(this.d) || !isWatching(p, this.d)) return;
            this.seen = true;
            this.age = 24;
            this.d.remember("supper_bell");
            return;
        }
        if (this.age < 24 + 150) this.lookFrom(p, (this.age - 24) / 36 % 2 == 0);
        else this.stop();
    }

    private static boolean isWatching(ServerPlayer p, DragonEntity d) {
        Vec3 to = d.getEyePosition().subtract(p.getEyePosition());
        return p.getViewVector(1F).dot(to.normalize()) > 0.6;
    }

    // ================================================================ for having a look

    /** For testing: whoever lives nearest has worked it out just now, whatever its temper is. There has to be a bell, by an empty trough. */
    public static boolean tryOut(ServerLevel level, ServerPlayer p) {
        DragonEntity best = null;
        BlockPos bell = null;
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(48), d -> d.isTame() && d.isOwnedBy(p) && !d.isBaby() && d.getHomePos() != null)) {
            BlockPos b = null;
            for (BlockPos at : BlockPos.betweenClosed(p.blockPosition().offset(-24, -8, -24), p.blockPosition().offset(24, 8, 24))) {
                if (level.getBlockState(at).getBlock() instanceof BellBlock && (b == null || at.distSqr(p.blockPosition()) < b.distSqr(p.blockPosition()))) b = at.immutable();
            }
            if (b == null) return false;
            if (!d.supper().canCome(p, b) || best != null && d.distanceToSqr(p) > best.distanceToSqr(p)) continue;
            best = d;
            bell = b;
        }
        BlockPos trough = bell == null ? null : trough(level, bell);
        if (trough == null || food(level, trough) > 0) return false;
        Supper s = best.supper();
        if (best.isAsleep()) {
            best.layAside();
            best.rouse();
        }
        s.bell = bell;
        s.trough = trough;
        s.atOnce = true;
        s.setOut();
        return true;
    }
}
