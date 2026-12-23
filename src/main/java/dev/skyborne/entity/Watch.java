package dev.skyborne.entity;

import java.util.ArrayDeque;

import dev.skyborne.Skyborne;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import org.jspecify.annotations.Nullable;

/**
 * It looks the way you aren't looking. Something comes up behind you, and it says so once, very low. And if you hear a hiss before
 * you've turned round, and it's fond of you and close enough and there's a way round you, then all you'll see is wing.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Watch {
    private enum Step { NONE, OVER, COVER, AFTER }

    /** Between one word of warning and the next, and between one wing and the next. A cave is still a cave. */
    private static final int HUSH = 20 * 120, REST = 20 * 60;
    /** Blocks a tick. It means it. And as far as it can get before the bang. */
    private static final double PACE = 0.85, FAR = 11;
    /** What's left of it on your side of the wing, and the most it does to the dragon. */
    private static final float THROUGH = 0.15F, SCORCH = 8;

    private final DragonEntity d;
    private final ArrayDeque<Integer> known = new ArrayDeque<>();
    private @Nullable Mob eyed;
    private int staring, hush = 100;

    private Step step = Step.NONE;
    private @Nullable ServerPlayer who;
    private @Nullable Creeper creeper;
    private int rest, age, calm, away, after;
    /** Its wing was out over you already; it only has to leave it there. */
    private boolean lent;
    private boolean told, shoved, bang;

    Watch(DragonEntity d) {
        this.d = d;
    }

    /** On its way between you and something, or there. */
    boolean busy() {
        return this.step != Step.NONE && !this.lent;
    }

    /** Server, every tick, after everything else has decided where it's looking. */
    void tick(ServerLevel level) {
        if (this.hush > 0) this.hush--;
        if (this.rest > 0) this.rest--;
        if (this.step != Step.NONE) this.guard(level);
        else if (this.staring > 0) this.stare(level);
        else if (this.hush == 0 && (this.d.tickCount + this.d.getId()) % 10 == 0 && this.d.isCompanion()) this.listen(level);
    }

    // ================================================================ behind you

    private void listen(ServerLevel level) {
        if (this.d.isBaby() || this.d.feeling() < 1 || this.d.isAsleep() || this.d.isVehicle() || this.d.isFlyingNow() || this.d.isRoped() || this.d.isNetted() || this.d.getTarget() != null) return;
        if (!(this.d.getOwner() instanceof ServerPlayer p) || p.level() != level || !p.isAlive() || p.isSpectator() || p.isPassenger() || p.distanceToSqr(this.d) > 14 * 14) return;
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        Mob worst = null;
        int tried = 0;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(14, 6, 14), m -> (m instanceof Enemy || m instanceof TrapperEntity) && m.isAlive() && !m.isPassenger())) {
            boolean coming = m.getTarget() == p;
            if (!coming && (m instanceof NeutralMob || m.distanceToSqr(p) > 9 * 9) || this.known.contains(m.getId())) continue;
            if (++tried > 8) break;
            if (!p.hasLineOfSight(m)) continue; // there's a wall in between. It can growl all it likes out there
            if (look.dot(m.getEyePosition().subtract(eye).normalize()) > 0.2) this.note(m); // you've seen that one yourself
            else if ((worst == null || m.distanceToSqr(p) < worst.distanceToSqr(p)) && this.d.hasLineOfSight(m)) worst = m;
        }
        if (worst == null) return;
        this.note(worst);
        this.eyed = worst;
        this.staring = 56;
        this.hush = HUSH;
        // one that only happens to be about gets a look. The sound is for the ones that are coming
        if (worst.getTarget() == p) this.d.playSound(this.d.roarSound(), 0.4F, this.d.getVoicePitch() * 0.6F);
    }

    /** Once for each of them. */
    private void note(Mob m) {
        this.known.addLast(m.getId());
        if (this.known.size() > 32) this.known.removeFirst();
    }

    /** It doesn't take its eyes off it until you've seen it too. Whatever its feet were doing, they go on doing. */
    private void stare(ServerLevel level) {
        this.staring--;
        if (this.eyed == null || !this.eyed.isAlive() || this.eyed.level() != level || this.d.isVehicle() || this.d.isFlyingNow() || this.d.isAsleep()) {
            this.staring = 0;
            this.eyed = null;
            return;
        }
        this.d.getLookControl().setLookAt(this.eyed, 30F, 40F);
        if (this.d.getOwner() instanceof ServerPlayer p && this.staring > 12 && p.getLookAngle().dot(this.eyed.getEyePosition().subtract(p.getEyePosition()).normalize()) > 0.75) this.staring = 12;
    }

    // ================================================================ the wing

    /** A creeper has just been lit. The game says so itself, so nobody has to go looking for one. */
    @SubscribeEvent
    static void onHiss(VanillaGameEvent event) {
        if (!(event.getCause() instanceof Creeper c) || !event.getVanillaEvent().is(GameEvent.PRIME_FUSE) || !(event.getLevel() instanceof ServerLevel level) || c.isPassenger()) return;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(c) > 5 * 5 || !p.isAlive() || p.isSpectator() || p.isPassenger()) continue;
            for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(10, 3, 10), d -> d.isCompanion() && d.isOwnedBy(p))) {
                if (d.watch.stepIn(level, p, c)) return;
            }
        }
    }

    private boolean stepIn(ServerLevel level, ServerPlayer p, Creeper c) {
        if (this.rest > 0 || this.step != Step.NONE || this.d.isBaby() || this.d.feeling() < 3 || this.d.isAsleep() || this.d.down.spent() || this.d.getHealth() < this.d.getMaxHealth() * 0.3F) return false;
        this.lent = this.d.getRoof() != Shelter.NONE && this.d.shelter().busy() && Shelter.sideOf(this.d, p.position(), 0.7) == this.d.getRoof();
        this.told = this.d.isOrderedToSit() && !this.d.shelter().settled() && !this.d.waits.settled();
        if (!this.lent) {
            if (!this.d.atEase() || this.d.isBuried() || this.told && this.d.feeling() < 4) return false; // told to stay means stay, unless it would follow you anywhere
            if (!this.wayRound(level, p, c)) return false;
            this.d.shelter().stop();
            this.d.waits.stop();
            this.d.fetch().stop(level);
            this.d.nod.stop();
            this.d.dread.stop();
            this.d.getNavigation().stop();
            this.d.setOrderedToSit(false);
            this.d.setInSittingPose(false);
            this.d.playSound(ModSounds.FLAP.get(), 0.9F, 0.7F);
        }
        this.step = this.lent ? Step.COVER : Step.OVER;
        this.who = p;
        this.creeper = c;
        this.age = this.calm = this.away = this.after = 0;
        this.shoved = this.bang = false;
        this.staring = 0;
        this.rest = REST;
        return true;
    }

    /** Right up against it, side on to you, and no part of it on your toes. */
    private Vec3 spot(ServerPlayer p, Creeper c) {
        Vec3 out = Dread.flat(c.position().subtract(p.position()));
        if (out.lengthSqr() < 0.04) out = Dread.flat(this.d.position().subtract(p.position()));
        out = out.lengthSqr() < 0.04 ? new Vec3(1, 0, 0) : out.normalize();
        double half = this.d.getBbWidth() * 0.5;
        return p.position().add(out.scale(Math.max(half + 0.8, (half + 0.45) / Math.max(Math.abs(out.x), Math.abs(out.z)))));
    }

    /** Is there one that isn't through you, or through a wall, and that it can run in time? If not, it doesn't happen. */
    private boolean wayRound(ServerLevel level, ServerPlayer p, Creeper c) {
        if (Math.abs(this.d.getY() - p.getY()) > 2 || Math.abs(c.getY() - p.getY()) > 2) return false;
        Vec3 spot = this.spot(p, c), at = this.d.position();
        double run = 0;
        for (int i = 0; i < 6; i++) {
            Vec3 next = Dread.round(p.position(), at, spot, Dread.clear(this.d));
            run += Dread.flat(next.subtract(at)).length();
            if (run > FAR || !this.open(level, at, next)) return false;
            at = next;
            if (next == spot) break;
        }
        if (at != spot) return false;
        // and something to stand on when it gets there, that isn't a pond
        if (level.clip(new ClipContext(spot.add(0, 1.2, 0), spot.add(0, -2.2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.d)).getType() == HitResult.Type.MISS) return false;
        return level.getFluidState(BlockPos.containing(spot)).isEmpty() && level.getFluidState(BlockPos.containing(spot).below()).isEmpty();
    }

    /** Room for all of it, the whole way. A step up is all right. */
    private boolean open(ServerLevel level, Vec3 from, Vec3 to) {
        var size = this.d.getDimensions(Pose.STANDING);
        int n = Mth.ceil(Dread.flat(to.subtract(from)).length());
        for (int i = 1; i <= n; i++) {
            var box = size.makeBoundingBox(from.lerp(to, i / (double) n)).deflate(0.15, 0, 0.15);
            if (!level.noBlockCollision(this.d, box.setMinY(box.minY + 1.1))) return false;
        }
        return true;
    }

    private void guard(ServerLevel level) {
        ServerPlayer p = this.who;
        Creeper c = this.creeper;
        // a fight doesn't put it off. This is the fight
        if (p == null || c == null || !p.isAlive() || p.level() != level || p.isPassenger() || p.isSpectator() || p.distanceToSqr(this.d) > 8 * 8 || ++this.age > 100
                || this.d.isVehicle() || this.d.isFlyingNow() || this.d.isCalled() || this.d.isInWater() || this.d.isLeashed()) {
            this.done();
            return;
        }
        if (!this.lent) {
            this.d.getNavigation().stop();
            this.d.getMoveControl().setWait();
        }
        if (this.step == Step.AFTER) {
            this.after(level);
            return;
        }
        this.calm = c.getSwellDir() > 0 ? 0 : this.calm + 1;
        if (this.bang || c.isRemoved() || !c.isAlive() || this.calm > 12) {
            this.step = Step.AFTER;
            return;
        }
        this.d.getLookControl().setLookAt(c, 40F, 40F);
        if (this.lent) return;
        Vec3 spot = this.spot(p, c);
        if (this.step == Step.OVER) this.run(p, spot);
        if (this.step == Step.COVER) {
            this.d.setDeltaMovement(0, this.d.getDeltaMovement().y, 0);
            this.d.setInSittingPose(true); // low, so that there's no way in underneath
            this.away = Shelter.sideOf(this.d, p.position(), 1.0) == this.d.getRoof() ? 0 : this.away + 1;
            if (this.away > 8) { // you've gone. Quite right
                this.done();
                return;
            }
        }
        if (Dread.flat(spot.subtract(this.d.position())).length() < 3 || this.step == Step.COVER) this.turn(p, spot);
        if (!this.shoved && this.d.getBoundingBox().inflate(0.3).intersects(c.getBoundingBox())) { // out of the way, you
            this.shoved = true;
            Vec3 out = Dread.flat(spot.subtract(p.position())).normalize();
            c.push(out.x * 0.5, 0.12, out.z * 0.5);
            this.d.playSound(ModSounds.THUD.get(), 0.6F, 1.05F / this.d.getSpecies().scale);
        }
    }

    private void run(ServerPlayer p, Vec3 spot) {
        Vec3 way = Dread.flat(Dread.round(p.position(), this.d.position(), spot, Dread.clear(this.d)).subtract(this.d.position()));
        double far = way.length();
        if (far < 0.45 && Dread.flat(spot.subtract(this.d.position())).length() < 0.5 || this.age > 18) {
            this.step = Step.COVER;
            return;
        }
        Vec3 stride = far < 1.0E-3 ? Vec3.ZERO : way.scale(Math.min(PACE, far) / far);
        // not through you, even now
        var box = p.getBoundingBox();
        var me = this.d.getBoundingBox();
        if (!me.intersects(box) && me.move(stride).intersects(box)) {
            Vec3 x = new Vec3(stride.x, 0, 0), z = new Vec3(0, 0, stride.z);
            stride = !me.move(x).intersects(box) ? x : !me.move(z).intersects(box) ? z : Vec3.ZERO;
        }
        this.d.setDeltaMovement(stride.x, this.d.getDeltaMovement().y, stride.z);
        this.d.needsSync = true;
        if (Dread.flat(spot.subtract(this.d.position())).length() < 3) return;
        float yaw = Mth.approachDegrees(this.d.getYRot(), Dread.yaw(way), 30F);
        this.d.setYRot(yaw);
        this.d.setYBodyRot(yaw);
    }

    /** Side on, whichever side is less of a turn, and the wing on yours comes up. */
    private void turn(ServerPlayer p, Vec3 spot) {
        float across = Dread.yaw(p.position().subtract(spot)) + 90F;
        if (Math.abs(Mth.wrapDegrees(across - this.d.getYRot())) > 90) across += 180F;
        float yaw = Mth.approachDegrees(this.d.getYRot(), across, 26F);
        this.d.setYRot(yaw);
        this.d.setYBodyRot(yaw);
        if (this.d.getRoof() != Shelter.NONE) return;
        int side = Shelter.side(across, this.d.getBbWidth() * 0.5, Shelter.reach(this.d), p.position().subtract(spot), 1.0);
        if (side == Shelter.NONE) return;
        this.d.setRoof(side);
        this.d.playSound(ModSounds.WING_SNAP.get(), 0.8F, this.d.getVoicePitch());
    }

    private void after(ServerLevel level) {
        this.after++;
        double top = this.d.getY() + this.d.getBbHeight() * 0.8, wide = this.d.getBbWidth() * 0.35;
        if (this.after == 2 && this.bang) level.sendParticles(ParticleTypes.LARGE_SMOKE, this.d.getX(), top, this.d.getZ(), 12, wide, 0.2, wide, 0.01);
        if (this.after == 14 && !this.lent) this.d.setRoof(Shelter.NONE);
        if (this.after < 30) return;
        if (this.bang) { // soot everywhere, and extremely pleased
            if (!this.d.isInSittingPose() || !this.lent) this.d.act("shake");
            level.sendParticles(ParticleTypes.SMOKE, this.d.getX(), top, this.d.getZ(), 24, wide, 0.3, wide, 0.03);
            level.sendParticles(ParticleTypes.HEART, this.d.getX(), this.d.getY() + this.d.getBbHeight() + 0.2, this.d.getZ(), 1, 0.3, 0.1, 0.3, 0);
            this.d.playSound(ModSounds.PURR.get(), 0.8F, this.d.getVoicePitch());
            this.d.remember("shielded");
        }
        this.done();
    }

    /** And if it had been told to stay, then that's what it was doing all along. */
    private void done() {
        boolean stay = this.told && !this.lent && Nod.undisturbed(this.d);
        this.stop();
        if (!stay) return;
        this.d.setOrderedToSit(true);
        this.d.setInSittingPose(true);
    }

    void stop() {
        if (this.busy()) {
            this.d.setRoof(Shelter.NONE);
            this.d.setInSittingPose(this.d.isOrderedToSit());
        }
        this.step = Step.NONE;
        this.lent = false;
        this.who = null;
        this.creeper = null;
    }

    // ================================================================ the bang

    private boolean covers(LivingEntity e, Creeper c) {
        if (this.step != Step.COVER && this.step != Step.OVER || this.d.getRoof() == Shelter.NONE || Shelter.sideOf(this.d, e.position(), 1.0) != this.d.getRoof()) return false;
        return this.lent || Dread.flat(this.d.position().subtract(e.position())).dot(c.position().subtract(e.position())) > 0;
    }

    private static boolean covered(ServerPlayer p, Creeper c) {
        return !p.level().getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(6), d -> d.watch.covers(p, c)).isEmpty();
    }

    /** Most of it stays on the other side. It isn't nothing for the dragon either, but it won't go down for it. */
    @SubscribeEvent
    static void onHurt(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof Creeper c)) return;
        if (event.getEntity() instanceof DragonEntity d && d.watch.step != Step.NONE) {
            float left = Math.min(Math.min(event.getAmount(), SCORCH), d.getHealth() - d.getMaxHealth() * 0.2F);
            if (left > 0) event.setAmount(left);
            else event.setCanceled(true);
        } else if (event.getEntity() instanceof ServerPlayer p && covered(p, c)) {
            event.setAmount(event.getAmount() * THROUGH);
        }
    }

    /** It has braced itself. Otherwise the bang would throw it at you, which is not the idea. */
    @SubscribeEvent
    static void onBang(ExplosionKnockbackEvent event) {
        if (!(event.getExplosion().getDirectSourceEntity() instanceof Creeper c)) return;
        if (event.getAffectedEntity() instanceof DragonEntity d && d.watch.step != Step.NONE) {
            event.setKnockbackVelocity(Vec3.ZERO);
            if (d.watch.creeper == c) d.watch.bang = true;
        } else if (event.getAffectedEntity() instanceof ServerPlayer p && covered(p, c)) {
            event.setKnockbackVelocity(event.getKnockbackVelocity().scale(THROUGH));
        }
    }
}
