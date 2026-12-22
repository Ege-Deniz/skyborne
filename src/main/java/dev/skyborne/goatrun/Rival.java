package dev.skyborne.goatrun;

import dev.skyborne.entity.Claws;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.HavenFolkEntity.Who;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Somebody from Haven, on their own dragon, after the same goats as you.
 *
 * Isla is fast, and would sooner have yours than fetch her own. Tobb is slow and never misses, and says sorry. Pip has a
 * dragon that bounces, no plan, and a very good time.
 */
final class Rival implements DragonEntity.Pilot {
    static final Who[] WHO = {Who.MAREN, Who.ISLA, Who.TOBB, Who.PIP};
    private static final DragonSpecies[] MOUNT = {null, DragonSpecies.TIDEWYRM, DragonSpecies.CINDERHORN, DragonSpecies.THORNQUILL};
    private static final String[] NAME = {"", "Gannet", "Anvil", "Biscuit"};
    private static final double[] SPEED = {0, 1.12, 0.78, 0.96};
    /** How long they need to get their breath back between goats. */
    private static final int[] REST = {0, 120, 230, 190};

    final int team;
    private final GoatRun run;
    private final @Nullable DragonEntity dragon;
    private final HavenFolkEntity folk;
    private final Vec3 board;
    private @Nullable Goat after;
    private int age, rest, steal = 300, beside, lookAgain, goingHome;
    private boolean done;

    Rival(GoatRun run, int team) {
        this.run = run;
        this.team = team;
        ServerLevel level = run.level;
        BlockPos gold = run.gold();
        // the real one if they're about; otherwise they've come over for the afternoon
        HavenFolkEntity found = null;
        for (HavenFolkEntity f : level.getEntitiesOfClass(HavenFolkEntity.class, new net.minecraft.world.phys.AABB(gold).inflate(70), f -> f.isAlive() && f.who() == WHO[team] && !f.isPassenger())) found = f;
        boolean guest = found == null;
        if (guest) {
            found = ModEntities.HAVEN_FOLK.get().create(level, EntitySpawnReason.EVENT);
            if (found != null) {
                found.setWho(WHO[team]);
                found.setGuest();
            }
        }
        // and so is their dragon, if this is where it lives
        DragonEntity own = null;
        if (!guest) {
            for (DragonEntity o : level.getEntitiesOfClass(DragonEntity.class, new net.minecraft.world.phys.AABB(gold).inflate(80),
                    o -> o.isAlive() && o.getKeeper() == WHO[team] && o.getPilot() == null)) own = o;
        }
        DragonEntity d = found == null ? null : own != null ? own : ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        this.dragon = d;
        this.folk = found;
        this.board = found == null || guest ? Vec3.atCenterOf(gold) : found.position();
        if (d == null) {
            this.done = true;
            return;
        }
        if (own != null) {
            d.rouse();
            d.setCloth(GoatRun.COLORS[team]);
            d.setPilot(this);
            d.setServerFlight(true, FlightPose.CLIMB);
            d.setDeltaMovement(0, 0.9, 0);
            return;
        }
        RandomSource r = level.getRandom();
        double a = r.nextDouble() * Math.PI * 2;
        d.setSpecies(MOUNT[team]);
        int coat = 1 + r.nextInt(3);
        d.setGenes(Coat.pack(coat, coat));
        d.setDragonSaddled(true);
        d.setCloth(GoatRun.COLORS[team]);
        d.setCustomName(Component.literal(NAME[team]));
        d.setVisitor();
        d.setPilot(this);
        d.snapTo(gold.getX() + Math.cos(a) * 58, gold.getY() + 30 + r.nextInt(8), gold.getZ() + Math.sin(a) * 58, (float) Math.toDegrees(a) + 90F, 0F);
        level.addFreshEntity(d);
        d.setServerFlight(true, FlightPose.GLIDE);
        if (guest) {
            found.snapTo(d.position(), d.getYRot(), 0F);
            level.addFreshEntity(found);
            found.startRiding(d, true, true);
            this.say("start");
        }
    }

    Who who() {
        return WHO[this.team];
    }

    @Override
    public boolean active() {
        return !this.done;
    }

    private void say(String line) {
        this.run.tell(this.who(), this.who().id + "." + line);
    }

    void robbed() {
        this.after = null;
        this.rest = 30;
        this.steal = Math.min(this.steal, 60); // and now it's personal
        this.say("robbed");
    }

    void lostHer() {
        this.after = null;
        this.rest = 50;
        this.say("lost_her");
    }

    @Override
    public void fly(DragonEntity d, ServerLevel level) {
        this.age++;
        if (this.rest > 0) this.rest--;
        if (this.steal > 0) this.steal--;
        if (this.run.over > 0) {
            this.goHome(d, level);
            return;
        }
        if (this.folk.isRemoved()) {
            this.done = true;
            return;
        }
        if (this.folk.getVehicle() != d) {
            // down over their head, and they jump for it
            Vec3 at = this.folk.position().add(0, 2.5, 0);
            if (this.age > 300 || d.position().subtract(at).horizontalDistance() < 3.5 && Math.abs(d.getY() - at.y) < 7) {
                this.folk.startRiding(d, true, true);
                this.say("start");
                this.rest = 20 + this.team * 15;
                return;
            }
            FlightPhysics.steer(d, at, this.age > 160 ? 0.5 : 0.95, true);
            return;
        }
        Entity held = Claws.heldBy(d);
        if (held != null) this.carry(d, level, held);
        else this.seek(d, level);
    }

    private void carry(DragonEntity d, ServerLevel level, Entity held) {
        this.after = null;
        BlockPos b = this.run.baskets.get(this.team);
        if (b == null) {
            Claws.release(d, level, held, false);
            return;
        }
        if (this.who() == Who.PIP && held != this.run.marigold && level.getRandom().nextInt(420) == 0) {
            Claws.release(d, level, held, true);
            this.rest = 60;
            this.say("oops");
            return;
        }
        Vec3 over = Vec3.atBottomCenterOf(b).add(0, 5.5, 0), to = over.subtract(d.position());
        if (to.horizontalDistance() < 1.8 && d.getY() - b.getY() < 10 && d.getY() > b.getY() + 2) {
            Claws.release(d, level, held, false);
            boolean chase = this.run.marigold != null;
            this.rest = chase ? 10 : REST[this.team] + level.getRandom().nextInt(80);
            return;
        }
        FlightPhysics.steer(d, over, SPEED[this.team], true);
    }

    private void seek(DragonEntity d, ServerLevel level) {
        if (this.run.marigold != null && this.after != this.run.marigold) this.rest = Math.min(this.rest, 30);
        if (this.rest > 0) {
            // a lap of the field while the other two sort themselves out
            double a = this.age * 0.028 + this.team * 2.1;
            this.after = null;
            FlightPhysics.steer(d, Vec3.atCenterOf(this.run.gold()).add(Math.cos(a) * 30, 15 + this.team * 2, Math.sin(a) * 30), SPEED[this.team] * 0.8, true);
            return;
        }
        if (this.after == null || !this.after.isAlive() || this.run.isPenned(this.after) || --this.lookAgain <= 0
                || this.after.getVehicle() instanceof DragonEntity o && o.getPilot() instanceof Rival) {
            this.after = this.choose(d, level);
            this.lookAgain = 50 + level.getRandom().nextInt(40);
            this.beside = 0;
            if (this.after == null) {
                this.rest = 30;
                return;
            }
        }
        Goat g = this.after;
        if (g.getVehicle() instanceof DragonEntity other) {
            this.steal(d, level, g, other);
            return;
        }
        this.beside = 0;
        double dist = d.position().distanceTo(g.position());
        if (dist < 3.6 + d.getBbWidth() * 0.3) {
            Claws.grab(d, level, g);
            if (g == this.run.marigold) this.say("got_her");
            return;
        }
        FlightPhysics.steer(d, g.position().add(g.getDeltaMovement().scale(4)).add(0, dist > 12 ? 3 : 0.8, 0), dist > 9 ? SPEED[this.team] : 0.55, dist > 14);
    }

    /** Alongside, for about a second: long enough for somebody quick to notice. */
    private void steal(DragonEntity d, ServerLevel level, Goat g, DragonEntity other) {
        Vec3 v = other.getKnownMovement();
        double dist = d.position().distanceTo(other.position());
        FlightPhysics.steer(d, other.position().add(v.scale(7)).add(0, 1.5, 0), Math.max(SPEED[this.team] * 1.35, 0.3 + v.length()), true);
        if (dist > 7.5) {
            this.beside = Math.max(0, this.beside - 2);
            if (dist > 60) this.after = null;
            return;
        }
        ServerPlayer p = other.getFirstPassenger() instanceof ServerPlayer sp ? sp : null;
        if (++this.beside == 1 && p != null) {
            p.sendOverlayMessage(Component.translatable("run.skyborne.beside", this.folk.getDisplayName()).withStyle(net.minecraft.ChatFormatting.GOLD));
            this.folk.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        }
        if (other.isSlippery()) {
            this.steal = 260;
            this.rest = 25;
            this.after = null;
            this.say("slipped");
        } else if (this.beside > 24) {
            Claws.grab(d, level, g);
            this.steal = 500;
            this.say("stole");
        }
    }

    private @Nullable Goat choose(DragonEntity d, ServerLevel level) {
        RandomSource r = level.getRandom();
        Goat old = this.run.marigold;
        if (this.steal <= 0) {
            for (Goat g : this.run.goats) {
                boolean fair = this.who() == Who.ISLA || this.who() == Who.PIP && g == old;
                if (fair && g.getVehicle() instanceof DragonEntity o && o.hasRider() && o.distanceToSqr(d) < 70 * 70) return g;
            }
        }
        Goat best = null;
        double nearest = Double.MAX_VALUE;
        for (Goat g : this.run.goats) {
            if (this.run.isPenned(g) || g.isPassenger()) continue;
            boolean taken = false;
            for (Rival o : this.run.rivals) taken |= o != this && o.after == g && g != old;
            if (taken) continue;
            double far = g.distanceTo(d) * (this.who() == Who.PIP ? r.nextDouble() + 0.1 : 0.8 + r.nextDouble() * 0.4);
            if (g == old) far *= 0.3;
            if (far < nearest) {
                nearest = far;
                best = g;
            }
        }
        return best;
    }

    /** Back to where they were standing when all this started. */
    private void goHome(DragonEntity d, ServerLevel level) {
        Entity held = Claws.heldBy(d);
        if (held != null) Claws.release(d, level, held, false);
        this.goingHome++;
        double gap = FlightPhysics.gapBelow(level, d.position(), 8);
        if (d.position().subtract(this.board).horizontalDistance() < 3 && gap < 2.5 || this.goingHome > 260) {
            this.folk.stopRiding();
            if (gap > 3 || this.goingHome > 260) this.folk.goHome(level);
            this.done = true;
            return;
        }
        FlightPhysics.steer(d, this.board.add(0, this.goingHome < 60 ? 14 : 0.5, 0), 0.8, this.goingHome < 90);
    }
}
