package dev.skyborne.entity;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Everybody bobs up and down at animals, sooner or later. This one bobs back: as often as you did, in its own manner, and after
 * that the little ones have a go. A dragon that hardly knows you looks at you for a good while, and then at something else.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Nod {
    private enum Step { NONE, WATCH, DIP, FLOP, STARE }

    /** It can count this far. */
    private static final int MOST = 6;
    private static final Map<UUID, Knees> KNEES = new HashMap<>();

    /** What somebody's knees have been doing for the last second or two. */
    static final class Knees {
        final Vec3 at;
        boolean down, over;
        int dips, since, age;
        @Nullable DragonEntity who;

        Knees(Vec3 at) {
            this.at = at;
        }

        /** One tick of it. True once they've straightened up again and left it at that. */
        boolean tick(boolean down, Vec3 pos) {
            this.age++;
            this.since++;
            if (down != this.down) {
                this.down = down;
                this.since = 0;
                if (down) this.dips++;
            }
            // staying down there is sneaking, and getting somewhere with it is building a bridge
            if (down && this.since > 11 || pos.distanceToSqr(this.at) > 0.9 * 0.9) this.over = true;
            return !down && this.since > 10;
        }

        boolean second() {
            return this.down && this.since == 0 && this.dips == 2 && !this.over;
        }

        int pace() {
            return (this.age - this.since) / Math.max(1, this.dips);
        }
    }

    private final DragonEntity d;
    private Step step = Step.NONE;
    private @Nullable ServerPlayer who;
    private @Nullable DragonEntity big;
    private Vec3 at = Vec3.ZERO;
    /** How long it waits before each one, how long one takes it, and how far into this one it is. */
    private int[] beats = {};
    private int beat, wait, slow, into;
    private boolean chin, lain;

    Nod(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE;
    }

    void stop() {
        if (this.lain) this.d.setInSittingPose(this.d.isOrderedToSit());
        this.lain = false;
        this.step = Step.NONE;
        this.who = null;
        this.big = null;
    }

    // ================================================================ you

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        boolean down = p.isCrouching();
        Knees k = KNEES.get(p.getUUID());
        if (k == null) {
            if (!down) return;
            KNEES.put(p.getUUID(), k = new Knees(p.position()));
        }
        boolean done = k.tick(down, p.position());
        if (p.isPassenger()) k.over = true;
        if (k.second() && (k.who = notice(p)) != null) k.who.nod.watch(p);
        if (!done) return;
        KNEES.remove(p.getUUID());
        if (k.who != null && !k.over) k.who.nod.answer(p, k.dips, k.pace());
    }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        KNEES.remove(event.getEntity().getUUID());
    }

    /** The one you're looking at, or else the nearest. Only ever one: nine of them at it would be a dance. */
    private static @Nullable DragonEntity notice(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        DragonEntity best = null;
        double least = Double.MAX_VALUE;
        for (DragonEntity d : p.level().getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(16, 6, 16), d -> d.nod.free(p))) {
            Vec3 to = d.getBoundingBox().getCenter().subtract(eye);
            double far = to.length() * (look.dot(to.normalize()) > 0.8 ? 0.4 : 1) + (d.isBaby() ? 5 : 0);
            if (far >= least) continue;
            least = far;
            best = d;
        }
        return best;
    }

    /** Somebody who's here, on their own feet, and not in a fight. */
    static boolean about(ServerLevel level, @Nullable Player p) {
        if (p == null || p.isRemoved() || !p.isAlive() || p.level() != level || p.isSpectator() || p.isPassenger() || p.isSleeping() || p.hurtTime > 0) return false;
        return !(p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < 100) && !(p.getLastHurtMob() != null && p.tickCount - p.getLastHurtMobTimestamp() < 100);
    }

    /** Nothing has come up. A step down, or a hop, isn't something coming up. */
    static boolean undisturbed(DragonEntity d) {
        return d.atEase() || d.isAlive() && !d.onGround() && !d.isFlyingNow() && !d.isVehicle() && !d.isCalled() && !d.isInWater() && !d.isCarried() && d.getTarget() == null && d.fallDistance < 3;
    }

    // ================================================================ and it

    private boolean free(ServerPlayer p) {
        if (!this.d.atEase() || this.d.isAsleep() || this.d.isBuried() || this.d.down.spent() || this.d.isBusy() && !this.busy() && !this.covers(p)) return false;
        // to a wild one, somebody crouching with an empty hand is saying something else
        return (this.d.isTame() || !p.getMainHandItem().isEmpty()) && this.d.hasLineOfSight(p);
    }

    private boolean covers(Player p) {
        return this.d.getRoof() != Shelter.NONE && this.d.shelter().busy() && Shelter.sideOf(this.d, p.position(), 0.7) == this.d.getRoof();
    }

    private void begin(Step step, ServerPlayer p, int wait) {
        this.step = step;
        this.who = p;
        this.big = null;
        this.at = p.position();
        this.wait = wait;
        this.beat = 0;
        this.into = 99;
        this.chin = false;
    }

    /** What are you doing? */
    private void watch(ServerPlayer p) {
        if (!this.covers(p)) this.begin(Step.WATCH, p, 40);
    }

    private void answer(ServerPlayer p, int dips, int pace) {
        if (p.level() != this.d.level() || !this.free(p)) return;
        if (this.covers(p)) { // no room to bow with you under there. It leans on you instead
            this.d.act("nuzzle");
            this.d.playSound(ModSounds.PURR.get(), 0.5F, this.d.getVoicePitch());
            return;
        }
        if (!this.d.isTame() || this.d.feeling() == 0 || dips > MOST) { // it doesn't know you, or it has lost count
            this.begin(Step.STARE, p, 74);
            return;
        }
        boolean yours = this.d.isOwnedBy(p);
        int n = !yours ? 1 : this.d.isBaby() ? Mth.clamp(dips - 1 + this.d.getRandom().nextInt(3), 1, MOST) : dips;
        this.slow = slow(this.d.getSpecies(), this.d.isBaby(), pace);
        this.beats = manner(this.d.getSpecies(), this.d.isBaby(), n, 17 - 3 * this.d.feeling(), this.slow);
        this.begin(Step.DIP, p, this.beats[0]);
        if (!yours) return;
        this.d.remember("nod");
        if (!this.d.isBaby()) this.showYoung(p);
    }

    /** Ticks for one nod, all the way down and up again. */
    static int slow(DragonSpecies kind, boolean baby, int pace) {
        if (baby) return 9;
        return switch (kind) {
            case NIGHTGLIDE -> Mth.clamp(pace, 9, 20); // it keeps your time
            case RIMEBACK -> 28; // as if you'd been granted something
            case CINDERHORN -> 20;
            case TIDEWYRM, MIREHOOD -> 16;
            case TWINSTORM, DUNESKATE -> 11;
            case THORNQUILL, LUMENMOTH -> 9;
        };
    }

    /** How long it waits before each one. How many there are is how many it does, and not all of them can be trusted to count. */
    static int[] manner(DragonSpecies kind, boolean baby, int n, int first, int slow) {
        int[] all = new int[!baby && kind == DragonSpecies.THORNQUILL ? n + 1 : n];
        Arrays.fill(all, slow);
        all[0] = first;
        if (baby) return all;
        switch (kind) {
            case RIMEBACK -> all[0] = first + 14;
            case TWINSTORM -> { // the one head, the other straight after it, and then they have to think
                for (int i = 2; i < all.length; i += 2) all[i] = slow + 11;
            }
            case TIDEWYRM -> {
                for (int i = 1; i < all.length; i++) all[i] = slow + Math.max(0, 11 - i * 3); // slow, and then less slow, like a wave
            }
            case THORNQUILL -> all[n] = slow + 12; // and one more
            case DUNESKATE -> all[0] = 2;
            default -> {}
        }
        return all;
    }

    /** Where its nose points: up a little, right down, and there for a moment, and up again. */
    static float nose(int into, int slow, boolean stays) {
        float t = into / (float) slow;
        float low = t < 0.35F ? Mth.smoothstep(t / 0.35F) : t < 0.6F || stays ? 1 : t < 1 ? 1 - Mth.smoothstep((t - 0.6F) / 0.4F) : 0;
        return Mth.lerp(low, -12F, 38F);
    }

    /** The small ones have been watching. They try it one after the other, late. */
    private void showYoung(ServerPlayer p) {
        int late = this.beats[0] + (this.beats.length > 1 ? this.beats[1] : 0) + 14, n = 0;
        for (DragonEntity young : this.d.level().getEntitiesOfClass(DragonEntity.class, this.d.getBoundingBox().inflate(12, 5, 12), o -> o != this.d && o.isBaby() && o.isTame() && o.isOwnedBy(p) && o.nod.free(p))) {
            if (++n > 3) return;
            young.nod.slow = slow(young.getSpecies(), true, 0);
            young.nod.beats = this.beats.length > 3 ? new int[] {late, young.nod.slow} : new int[] {late};
            young.nod.begin(Step.DIP, p, late);
            young.nod.big = this.d;
            late += young.nod.slow * young.nod.beats.length + 8 + this.d.getRandom().nextInt(14);
        }
    }

    /** Server, every tick. True while this is what it's doing. */
    boolean tick(ServerLevel level) {
        if (this.step == Step.NONE) return false;
        ServerPlayer p = this.who;
        if (p == null || !about(level, p) || p.position().distanceToSqr(this.at) > 2.5 * 2.5 || !undisturbed(this.d) || this.d.hurtTime > 0 || this.d.isAsleep()
                || this.d.fetch().busy() || this.d.shelter().busy()) {
            this.stop();
            return false;
        }
        this.d.getNavigation().stop();
        this.d.getMoveControl().setWait();
        this.look(p);
        if (!this.d.isInSittingPose()) this.d.setYRot(Mth.approachDegrees(this.d.getYRot(), Dread.yaw(p.position().subtract(this.d.position())), 5F));
        if (this.step == Step.STARE && this.wait == 54) this.d.act("look"); // one way, and the other. No, it still doesn't know
        this.into++;
        if (--this.wait > 0) return true;
        if (this.step == Step.DIP) this.dip(level, p);
        else this.stop();
        return this.busy();
    }

    /** At you, or down at its own feet. The nod is all neck, so it can do it lying down as well. */
    private void look(ServerPlayer p) {
        LivingEntity seen = this.big != null && this.big.isAlive() && this.wait > 8 && this.beat == 0 ? this.big : p;
        if (this.step != Step.DIP || this.beat == 0 && this.wait > 4) {
            this.d.getLookControl().setLookAt(seen, 20F, 40F);
            return;
        }
        float yaw = Dread.yaw(p.position().subtract(this.d.position()));
        if (this.d.getSpecies() == DragonSpecies.TWINSTORM && this.into < this.slow) yaw += this.beat % 2 == 0 ? 16F : -16F; // you first. No, you
        Vec3 at = this.d.getEyePosition().add(Vec3.directionFromRotation(nose(this.into, this.slow, this.chin), yaw).scale(4));
        this.d.getLookControl().setLookAt(at.x, at.y, at.z, 20F, 40F);
    }

    private void dip(ServerLevel level, ServerPlayer p) {
        if (this.beat >= this.beats.length) {
            this.done(level, p);
            return;
        }
        this.into = 0;
        if (++this.beat < this.beats.length) {
            this.wait = this.beats[this.beat];
            return;
        }
        this.wait = this.slow + 4;
        if (this.d.isBaby()) {
            this.chin = this.d.getRandom().nextInt(3) == 0;
            if (this.chin) this.wait = 5;
            return;
        }
        Vec3 nose = this.d.mouthPos();
        if (this.d.getSpecies() == DragonSpecies.CINDERHORN) level.sendParticles(ParticleTypes.SMOKE, nose.x, nose.y, nose.z, 6, 0.12, 0.08, 0.12, 0.01);
        if (this.d.getSpecies() == DragonSpecies.LUMENMOTH) level.sendParticles(ParticleTypes.END_ROD, nose.x, nose.y, nose.z, 3, 0.25, 0.15, 0.25, 0.01);
    }

    private void done(ServerLevel level, ServerPlayer p) {
        if (this.chin) { // all the way down, then
            Vec3 at = this.d.position().add(Vec3.directionFromRotation(0, this.d.yBodyRot).scale(this.d.getBbWidth() * 0.6));
            level.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.2, at.z, 6, 0.2, 0.05, 0.2, 0.02);
            this.d.playSound(SoundEvents.PLAYER_SMALL_FALL, 0.7F, 1.3F);
            if (!this.d.isInSittingPose()) this.lain = true;
            this.d.setInSittingPose(true);
            this.step = Step.FLOP;
            this.wait = 22;
            return;
        }
        if (this.d.feeling() >= 2 && this.d.isOwnedBy(p) && !this.d.isBaby()) {
            this.d.playSound(ModSounds.PURR.get(), 0.5F, this.d.getVoicePitch());
        }
        this.stop();
    }
}
