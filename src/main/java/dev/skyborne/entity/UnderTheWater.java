package dev.skyborne.entity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Low over deep water for a while, and there's a row of lights under you, keeping your pace. You think it's your own reflection
 * until you turn, and it turns a moment later. Then they drop away into the dark, there's nothing, and nothing, and a Tidewyrm
 * comes out of the sea beside you, goes over the two of you once, and is gone.
 *
 * It belongs to the water and not to anybody here. The first one is at night if it can be, when the lights do the work, but it
 * doesn't wait for ever for somebody who's always in bed by then: by day it's a long dark shape. After that it's rare, and
 * sometimes it's only the lights. One of these flies one of them from beginning to end. It passes through things on the
 * way, so that it can never be in yours.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class UnderTheWater implements DragonEntity.Pilot {
    private static final String TAG = "skyborne.under_the_water", KNOWN = "undersea", BY_DAY = "undersea_by_day";
    private static final long REST = 24000L * 2;
    private static final int LOOK = 10, LOW_FOR = 80;
    /** How deep it has to be: all along to follow you, and where it comes up and goes back in. */
    private static final double DEEP = 12, DEEPER = 14;
    /** Its feet are this far down when it keeps you company, and before the leap. */
    private static final double NEAR = 5.5, UNDER = 12;
    /** The leap. It starts ahead of you and off to one side, comes over the top well clear of you, and ends on the other. */
    private static final int LEAP = 58, LEAD = 5;
    private static final double AHEAD = 26, BEHIND = -8, ASIDE = 15, CLEAR = 7.5, ROOM = 8;

    private enum Part { BESIDE, DROP, LEAP, AWAY }

    /** What each player has been doing over the water lately. */
    private static final class Skim {
        int low;
        long notBefore;
    }

    private static final Map<UUID, Skim> SKIMS = new HashMap<>();
    private static final Map<UUID, UnderTheWater> NOW = new HashMap<>();

    private final UUID who;
    private final boolean first, leaps, kin;
    private final double surface;
    private final int side, stay;
    private DragonEntity wyrm;
    private Part part = Part.BESIDE;
    private int t, age, slow;
    private boolean done, out, called;
    private Vec3 way, speed;
    /** How fast it is going. Kept here, because the game has its own ideas about what happens to creatures in water. */
    private Vec3 pace;
    private @Nullable Vec3 last;
    private Vec3 from = Vec3.ZERO, along = Vec3.ZERO, across = Vec3.ZERO;
    private double top;

    private UnderTheWater(ServerPlayer p, DragonEntity ridden, double surface, boolean first, boolean leaps, DragonEntity wyrm) {
        this.who = p.getUUID();
        this.first = first;
        this.kin = ridden.getSpecies() == DragonSpecies.TIDEWYRM; // one of its own: it only wants to come along for a bit
        this.leaps = leaps && !this.kin;
        this.surface = surface;
        this.wyrm = wyrm;
        this.pace = Vec3.ZERO;
        this.speed = p.getKnownMovement().multiply(1, 0, 1);
        this.way = this.speed.length() > 0.2 ? this.speed.normalize() : Vec3.directionFromRotation(0, ridden.getYRot());
        this.side = p.getRandom().nextBoolean() ? 1 : -1;
        this.stay = this.kin ? 280 : 130 + p.getRandom().nextInt(70);
    }

    public static void forget() {
        SKIMS.clear();
        NOW.clear();
    }

    // ================================================================ when

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        long time = level.getGameTime();
        for (ServerPlayer p : level.players()) if ((time + p.getId()) % LOOK == 0) look(level, p, time);
        if (time % 20 != 0 || NOW.isEmpty()) return;
        // it minds its own business to the end; this is only for when it can't, because the world has stopped around it
        for (Iterator<UnderTheWater> it = NOW.values().iterator(); it.hasNext(); ) {
            UnderTheWater u = it.next();
            u.age += 20;
            if (!u.done && !u.wyrm.isRemoved() && u.age < 20 * 60 && level.isPositionEntityTicking(u.wyrm.blockPosition())) continue;
            u.wyrm.discard();
            it.remove();
        }
    }

    private static void look(ServerLevel level, ServerPlayer p, long time) {
        UUID id = p.getUUID();
        Skim s = SKIMS.get(id);
        double surface = p.getVehicle() instanceof DragonEntity d && d.isFlyingNow() && d.getFirstPassenger() == p && !d.isDown()
                && p.getKnownMovement().length() > 0.7 ? surface(level, d.position(), 5) : Double.NaN;
        if (Double.isNaN(surface)) {
            if (s != null && (s.low = Math.max(0, s.low - 30)) == 0 && time > s.notBefore) SKIMS.remove(id);
            return;
        }
        if (s == null) SKIMS.put(id, s = new Skim());
        s.low += LOOK;
        if (s.low < LOW_FOR || time < s.notBefore && s.notBefore - time < 20 * 600) return;
        s.low = 0;
        if (NOW.containsKey(id) || !(p.getVehicle() instanceof DragonEntity ridden)) return;
        boolean first = !Journey.did(p, KNOWN), night = level.isDarkOutside(), before = !Journey.noted(p, KNOWN).isEmpty();
        long since = Journey.sinceNoted(p, KNOWN);
        if (first ? before && since >= 0 && since < 20 * 300 : since >= 0 && since < REST) return;
        if (!deep(level, p.position(), p.getKnownMovement(), surface)) return;
        for (UnderTheWater u : NOW.values()) if (u.wyrm.level() == level && u.wyrm.distanceToSqr(p) < 160 * 160) return; // one between you is plenty
        s.notBefore = time + 20 * 150;
        if (first ? !night && !longEnough(level, p) : level.getRandom().nextInt(10) >= (night ? 4 : 2)) return;
        begin(level, p, ridden, surface, first, first || level.getRandom().nextInt(3) != 0);
    }

    /** Low over the sea in daylight again, and never met it: the third time it comes anyway, and the second if it's getting dark or raining. */
    private static boolean longEnough(ServerLevel level, ServerPlayer p) {
        int times = Journey.noted(p, BY_DAY).length() + 1;
        Journey.note(p, BY_DAY, "~".repeat(Math.min(times, 3)));
        return times > 2 || times == 2 && level.getSkyDarken() > 0;
    }

    /** An operator would like to see it now. */
    public static boolean summon(ServerLevel level, ServerPlayer p) {
        if (NOW.containsKey(p.getUUID()) || !(p.getVehicle() instanceof DragonEntity d) || !d.isFlyingNow()) return false;
        double surface = surface(level, d.position(), 12);
        return !Double.isNaN(surface) && deep(level, p.position(), p.getKnownMovement(), surface) && begin(level, p, d, surface, false, true);
    }

    private static boolean begin(ServerLevel level, ServerPlayer p, DragonEntity ridden, double surface, boolean first, boolean leaps) {
        DragonEntity d = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        if (d == null) return false;
        d.setGenes(Coat.wild(level.getRandom()));
        UnderTheWater u = new UnderTheWater(p, ridden, surface, first, leaps, d);
        // behind you and a long way down: it's just some lights by the time you can see it
        Vec3 at = ridden.position().subtract(u.way.scale(16)).add(-u.way.z * u.side * 5, 0, u.way.x * u.side * 5);
        if (!u.enter(level, d, new Vec3(at.x, Math.max(surface - UNDER, floor(level, at) + 1), at.z), u.way)) return false;
        u.pace = u.speed;
        NOW.put(u.who, u);
        Journey.note(p, KNOWN, "seen");
        return true;
    }

    private boolean enter(ServerLevel level, DragonEntity d, Vec3 at, Vec3 towards) {
        d.setSpecies(DragonSpecies.TIDEWYRM);
        d.setVisitor();
        d.setSilent(true); // nothing down there makes a sound; what there is to hear is said below
        d.addTag(TAG);
        d.noPhysics = true;
        d.setPilot(this);
        d.snapTo(at.x, at.y, at.z, yaw(towards), 0F);
        d.yBodyRot = d.yHeadRot = d.getYRot();
        if (!level.addFreshEntity(d)) return false;
        d.setServerFlight(true, FlightPose.GLIDE);
        this.wyrm = d;
        return true;
    }

    /** If the game was closed in the middle of it, it isn't there any more when it opens again. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getEntity() instanceof DragonEntity d && d.isVisitor() && d.entityTags().contains(TAG)) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        SKIMS.remove(event.getEntity().getUUID());
    }

    /** On the screen: this is one of them, and it turns its head to see who that is up there. */
    public static boolean looksAcross(DragonEntity d) {
        return d.isSilent() && d.getSpecies() == DragonSpecies.TIDEWYRM && !d.isVehicle();
    }

    // ================================================================ the water

    /** The height of the water under here if it's no further down than that, or NaN. */
    private static double surface(ServerLevel level, Vec3 at, int within) {
        double gap = FlightPhysics.gapBelow(level, at, within);
        return gap < within && level.getFluidState(BlockPos.containing(at.x, at.y - gap - 0.4, at.z)).is(FluidTags.WATER) ? at.y - gap : Double.NaN;
    }

    private static double floor(ServerLevel level, Vec3 at) {
        BlockPos b = BlockPos.containing(at);
        return level.isLoaded(b) ? level.getHeight(Heightmap.Types.OCEAN_FLOOR, b.getX(), b.getZ()) : 1000;
    }

    /** Open water that far down, with no ice on it and no ship: anything solid at all counts as the floor. */
    private static boolean open(ServerLevel level, Vec3 at, double surface, double deep) {
        return floor(level, at) <= surface - deep && level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z)) <= surface + 1;
    }

    private static boolean deep(ServerLevel level, Vec3 at, Vec3 going, double surface) {
        Vec3 way = going.multiply(1, 0, 1).normalize();
        for (int k = -16; k <= 64; k += 8) if (!open(level, at.add(way.scale(k)), surface, DEEP)) return false;
        return true;
    }

    // ================================================================ what it does

    @Override
    public boolean active() {
        return !this.done;
    }

    @Override
    public void fly(DragonEntity d, ServerLevel level) {
        if (d != this.wyrm || this.done) {
            d.discard();
            return;
        }
        this.t++;
        d.noPhysics = true;
        d.setAirSupply(d.getMaxAirSupply());
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(this.who);
        DragonEntity r = p != null && p.isAlive() && p.level() == level && p.getVehicle() instanceof DragonEntity o && o.isFlyingNow() ? o : null;
        if (r != null) {
            Vec3 at = r.position(), v = this.last == null ? this.speed : at.subtract(this.last);
            if (v.length() < 8) this.speed = this.speed.lerp(v.multiply(1, 0, 1), 0.2);
            this.last = at;
            if (this.speed.length() > 0.15) this.way = this.way.lerp(this.speed.normalize(), 0.12).normalize(); // a moment after you
        }
        switch (this.part) {
            case BESIDE -> this.beside(d, level, r);
            case DROP -> this.drop(d, level, r);
            case LEAP -> this.leap(d, level, p, r);
            case AWAY -> this.away(d, level);
        }
    }

    private void next(Part part) {
        this.part = part;
        this.t = 0;
    }

    /** Up from behind and below, and then exactly as fast as you are. */
    private void beside(DragonEntity d, ServerLevel level, @Nullable DragonEntity r) {
        this.slow = this.speed.length() < 0.35 ? this.slow + 1 : 0;
        if (r == null || r.getY() - this.surface > 13 || this.slow > 30 || r.position().subtract(d.position()).horizontalDistance() > 48
                || this.t % 10 == 0 && !open(level, d.position().add(this.way.scale(20)), this.surface, NEAR + 3)) {
            this.next(Part.AWAY);
            return;
        }
        if (this.t > this.stay) {
            if (this.kin && this.first && level.getServer().getPlayerList().getPlayer(this.who) instanceof ServerPlayer p) Journey.once(p, KNOWN); // that was it, for them
            this.next(this.leaps ? Part.DROP : Part.AWAY);
            return;
        }
        float up = Mth.smoothstep(Mth.clamp(this.t / 75F, 0F, 1F));
        double ahead = Mth.lerp(up, -16, 4) + LEAD * this.speed.length(), aside = (this.kin ? 8 : 3 * Math.sin(this.t * 0.045)) * this.side;
        Vec3 want = r.position().add(this.way.scale(ahead)).add(-this.way.z * aside, 0, this.way.x * aside);
        double y = this.surface - Mth.lerp(up, UNDER, NEAR);
        if (this.t % 5 == 0) this.top = floor(level, d.position()) + 1.5;
        Vec3 off = new Vec3(want.x - d.getX(), 0, want.z - d.getZ()).scale(0.1);
        if (off.length() > 0.8) off = off.normalize().scale(0.8);
        Vec3 v = this.pace.lerp(this.speed.add(off).add(0, Mth.clamp((Math.max(y, this.top) - d.getY()) * 0.12, -0.4, 0.4), 0), 0.3);
        this.move(d, v, 5F);
        d.setServerFlight(true, FlightPose.GLIDE);
        if (this.t % 8 == 0) level.sendParticles(ParticleTypes.BUBBLE, d.getX(), d.getY() + 2, d.getZ(), 1, 1.5, 0.3, 1.5, 0.02);
    }

    /** The lights go down and fall behind. And then there's nothing for a while. */
    private void drop(DragonEntity d, ServerLevel level, @Nullable DragonEntity r) {
        Vec3 v = this.pace;
        this.move(d, new Vec3(v.x * 0.965, Math.max(v.y - 0.03, -0.55), v.z * 0.965), 4F);
        d.setServerFlight(true, FlightPose.DIVE);
        if (this.t < 62) return;
        if (r == null || !this.plan(level, r)) this.next(Part.AWAY);
    }

    /** Where it will come up, and whether there's water enough to do it in. */
    private boolean plan(ServerLevel level, DragonEntity r) {
        double up = r.getY() - this.surface;
        if (up > 8.5 || up < 0 || this.speed.length() < 0.5) return false;
        Vec3 out = new Vec3(-this.way.z * this.side, 0, this.way.x * this.side), base = r.position().add(this.speed.scale(LEAD));
        this.from = new Vec3(base.x, this.surface, base.z).add(this.way.scale(AHEAD)).add(out.scale(ASIDE));
        this.along = this.speed.add(this.way.scale((BEHIND - AHEAD) / LEAP));
        this.across = out.scale(-2 * ASIDE / LEAP);
        this.top = Mth.clamp(up + CLEAR, 9, 16);
        for (int k = 0; k <= LEAP + 10; k += 8) if (!open(level, this.from.add(this.along.add(this.across).scale(k)), this.surface, k > 16 && k < 48 ? 4 : DEEPER)) return false;
        // a new one, so that nobody sees the old one hurry
        DragonEntity again = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        if (again == null) return false;
        again.setGenes(this.wyrm.getGenes());
        DragonEntity old = this.wyrm;
        if (!this.enter(level, again, this.from.add(0, -UNDER, 0), this.along.add(this.across))) return false;
        old.discard();
        this.next(Part.LEAP);
        return true;
    }

    /** Up, over, and in again. It's thrown, the way anything that size would be, only a little slower. */
    private void leap(DragonEntity d, ServerLevel level, @Nullable ServerPlayer p, @Nullable DragonEntity r) {
        double s = 2.0 * this.t / LEAP - 1;
        if (r != null && s < 0) this.top = Math.max(this.top, Math.min(this.top + 0.25, r.getY() - this.surface + CLEAR)); // you're going up as well? so is it
        Vec3 to = this.from.add(this.along.add(this.across).scale(this.t)).add(0, (this.top + UNDER) * (1 - s * s) - UNDER, 0);
        if (r != null && to.y > this.surface - 3) { // whatever you do, it goes round you
            Vec3 off = to.add(0, 1.4, 0).subtract(r.position().add(0, 1.5, 0));
            double flat = off.horizontalDistance(), need = Math.sqrt(Math.max(0, ROOM * ROOM - off.y * off.y));
            if (need > flat && flat > 0.01) to = to.add(off.x / flat * (need - flat), 0, off.z / flat * (need - flat));
        }
        Vec3 v = to.subtract(d.position());
        this.move(d, v.length() > 4 ? v.normalize().scale(4) : v, 7F);
        d.setServerFlight(true, s > -0.4 && s < 0.45 ? FlightPose.GLIDE : FlightPose.DIVE); // wings in, wide open at the top, and in again
        if (r != null && Math.abs(s) < 0.75) d.yHeadRot = d.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw(r.position().subtract(d.position())) - d.getYRot()), -60F, 60F);
        boolean air = d.getY() + 1 > this.surface;
        if (air != this.out) {
            this.out = air;
            level.sendParticles(ParticleTypes.SPLASH, d.getX(), this.surface + 0.3, d.getZ(), air ? 90 : 50, 1.7, 0.4, 1.7, 0.3);
            level.sendParticles(ParticleTypes.CLOUD, d.getX(), this.surface + 0.5, d.getZ(), air ? 10 : 5, 1.3, 0.2, 1.3, 0.05);
            // it goes back in very quietly
            if (air) {
                sound(level, d, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2.2F, 0.55F);
                sound(level, d, SoundEvents.DOLPHIN_JUMP, 1.8F, 0.5F);
            } else sound(level, d, SoundEvents.DOLPHIN_SPLASH, 0.8F, 0.55F);
        }
        if (air) level.sendParticles(ParticleTypes.FALLING_WATER, d.getX(), d.getY() + 0.6, d.getZ(), 4, 2.2, 0.3, 2.2, 0);
        if (!this.called && s > -0.12) {
            this.called = true;
            sound(level, d, d.callSound(), 1.6F, 0.62F);
        }
        if (this.t < LEAP) return;
        this.next(Part.AWAY);
        if (p == null || r == null) return;
        if (this.first) Journey.once(p, KNOWN);
        r.remember("undersea");
    }

    /** Down and on, until there's nobody near enough to see where it went. */
    private void away(DragonEntity d, ServerLevel level) {
        Vec3 v = this.pace, on = Vec3.directionFromRotation(0, d.getYRot());
        boolean down = d.getY() > this.surface - 17;
        this.move(d, v.lerp(new Vec3(on.x * 1.05, down ? -0.45 : 0, on.z * 1.05), 0.07), 2F);
        d.setServerFlight(true, FlightPose.GLIDE);
        if (this.t > 200 || this.t % 10 == 0 && this.t > 30 && level.getNearestPlayer(d, 60) == null) this.done = true;
        if (!this.done) return;
        NOW.remove(this.who, this);
        d.discard();
    }

    private void move(DragonEntity d, Vec3 v, float turn) {
        if (v.horizontalDistance() > 0.06) d.setYRot(Mth.approachDegrees(d.getYRot(), yaw(v), turn));
        d.yBodyRot = d.yHeadRot = d.getYRot();
        d.flight.nose = Mth.approach(d.flight.nose, Mth.clamp((float) -Math.toDegrees(Math.atan2(v.y, Math.max(0.3, v.horizontalDistance()))), -65F, 65F), 6F);
        d.setXRot(d.flight.nose);
        this.pace = v;
        d.setDeltaMovement(v);
        d.move(net.minecraft.world.entity.MoverType.SELF, v);
        d.resetFallDistance();
    }

    private static float yaw(Vec3 v) {
        return (float) Math.toDegrees(Math.atan2(-v.x, v.z));
    }

    private static void sound(ServerLevel level, DragonEntity d, SoundEvent what, float loud, float pitch) {
        level.playSound(null, d.getX(), d.getY(), d.getZ(), what, SoundSource.NEUTRAL, loud, pitch);
    }
}
