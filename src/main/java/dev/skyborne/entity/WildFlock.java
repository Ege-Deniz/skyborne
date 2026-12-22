package dev.skyborne.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import dev.skyborne.Skyborne;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Wild dragons on the move. Now and then a flock of one species appears in the distance, circling slowly in a loose
 * V before it moves on. Fly up and join them: their slipstream carries you, and if you stay with them long enough,
 * one of them gets curious and follows you home. Flocks live only in memory; a flock that is unloaded just becomes
 * a few wild dragons that glide down and land.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class WildFlock {
    private static final List<WildFlock> ACTIVE = new ArrayList<>();

    public static void forget() {
        ACTIVE.clear();
    }
    private static final int CIRCLE_TICKS = 3600, DEPART_TICKS = 900;
    private static final int COMPANY_NEEDED = 300; // 15 seconds of flying together

    private final ServerLevel level;
    private final Vec3 anchor;
    private final double radius, altitude, phase;
    private final int dir;
    private final List<DragonEntity> members = new ArrayList<>();
    private final Map<UUID, Integer> company = new HashMap<>();
    private final Set<UUID> befriended = new HashSet<>();
    private int age;
    private Vec3 departFrom = Vec3.ZERO, departDir = Vec3.ZERO;

    private WildFlock(ServerLevel level, Vec3 anchor, double radius, double altitude, double phase, int dir) {
        this.level = level;
        this.anchor = anchor;
        this.radius = radius;
        this.altitude = altitude;
        this.phase = phase;
        this.dir = dir;
    }

    // ------------------------------------------------------------------ where each member flies

    /** The point a member is steering for: its place in a loose V that follows the flock's path. */
    Vec3 pointFor(DragonEntity d) {
        int slot = Math.max(0, this.members.indexOf(d));
        Vec3 lead, tangent;
        if (this.age < CIRCLE_TICKS) {
            double w = 0.55 / this.radius;
            double a = this.phase + this.dir * this.age * w;
            lead = this.anchor.add(Math.cos(a) * this.radius, 0, Math.sin(a) * this.radius);
            tangent = new Vec3(-Math.sin(a) * this.dir, 0, Math.cos(a) * this.dir);
        } else {
            lead = this.departFrom.add(this.departDir.scale((this.age - CIRCLE_TICKS) * 0.85));
            tangent = this.departDir;
        }
        lead = new Vec3(lead.x, this.altitude + Math.sin(this.age * 0.012) * 4, lead.z);
        if (slot == 0) return lead;
        int rank = (slot + 1) / 2, side = slot % 2 == 0 ? 1 : -1;
        Vec3 normal = new Vec3(-tangent.z, 0, tangent.x);
        return lead.add(tangent.scale(-rank * 5.0)).add(normal.scale(side * rank * 4.5)).add(0, rank * 0.8, 0);
    }

    void leave(DragonEntity d) {
        this.members.remove(d);
        d.setWildFlock(null);
    }

    // ------------------------------------------------------------------ life of a flock

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        ACTIVE.removeIf(f -> f.level == level && !f.tick());
        if (level.getGameTime() % 400 == 0) maybeSpawn(level);
    }

    /** Returns false when the flock is gone. */
    private boolean tick() {
        this.age++;
        this.members.removeIf(m -> !m.isAlive() || m.isRemoved() || m.isTame() || m.getWildFlock() != this);
        if (this.members.isEmpty()) return false;
        if (this.age == CIRCLE_TICKS) {
            double a = this.phase + this.dir * this.age * (0.55 / this.radius);
            this.departFrom = this.anchor.add(Math.cos(a) * this.radius, 0, Math.sin(a) * this.radius);
            this.departDir = new Vec3(-Math.sin(a) * this.dir, 0, Math.cos(a) * this.dir);
        }
        if (this.age % 10 == 0) this.watchRiders();
        if (this.age >= CIRCLE_TICKS + DEPART_TICKS) {
            // gone over the horizon
            for (DragonEntity m : List.copyOf(this.members)) {
                this.leave(m);
                if (this.level.getNearestPlayer(m, 96) == null) m.discard();
            }
            return false;
        }
        return true;
    }

    /** Riders who fly along with the flock earn its curiosity: one member breaks off and follows them. */
    private void watchRiders() {
        for (ServerPlayer p : this.level.players()) {
            if (!(p.getVehicle() instanceof DragonEntity mount) || !mount.isFlyingNow() || this.befriended.contains(p.getUUID())) continue;
            boolean close = this.members.stream().anyMatch(m -> m.distanceToSqr(p) < 18 * 18);
            int t = this.company.getOrDefault(p.getUUID(), 0);
            t = close ? t + 10 : Math.max(0, t - 5);
            this.company.put(p.getUUID(), t);
            if (t >= COMPANY_NEEDED && this.members.size() > 1) {
                this.befriended.add(p.getUUID());
                DragonEntity curious = this.members.get(this.members.size() - 1);
                this.leave(curious);
                curious.becomeCuriousOf(p);
                p.sendSystemMessage(Component.translatable("flock.skyborne.curious", curious.getSpecies().displayName().copy().withColor(curious.getSpecies().color))
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                this.level.playSound(null, curious.getX(), curious.getY(), curious.getZ(), curious.callSound(), SoundSource.NEUTRAL, 1.4F, 1.1F);
            }
        }
    }

    /** The middle of the nearest flock that isn't leaving yet, if there is one this close. */
    public static @Nullable Vec3 near(ServerLevel level, Vec3 to, double within) {
        Vec3 best = null;
        for (WildFlock f : ACTIVE) {
            double d = f.anchor.distanceTo(to);
            if (f.level != level || f.age > CIRCLE_TICKS - 500 || d > within) continue;
            within = d;
            best = f.anchor;
        }
        return best;
    }

    private static void maybeSpawn(ServerLevel level) {
        if (!level.isBrightOutside() || ACTIVE.size() >= 3) return;
        RandomSource r = level.getRandom();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || r.nextInt(30) != 0) continue;
            boolean nearby = ACTIVE.stream().anyMatch(f -> f.level == level && f.anchor.distanceToSqr(p.position()) < 220 * 220);
            if (nearby) continue;
            double a = r.nextDouble() * Math.PI * 2;
            double dist = 60 + r.nextDouble() * 30;
            Vec3 anchor = p.position().add(Math.cos(a) * dist, 0, Math.sin(a) * dist);
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(anchor.x), Mth.floor(anchor.z));
            double altitude = Math.min(Math.max(ground + 32, p.getY() + 18), 185);
            WildFlock flock = new WildFlock(level, new Vec3(anchor.x, altitude, anchor.z), 34 + r.nextDouble() * 18, altitude,
                    r.nextDouble() * Math.PI * 2, r.nextBoolean() ? 1 : -1);
            DragonSpecies species = DragonSpecies.forBiome(level, p.blockPosition(), r);
            int count = 3 + r.nextInt(3);
            for (int i = 0; i < count; i++) {
                DragonEntity d = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
                if (d == null) continue;
                d.setSpecies(species);
                flock.members.add(d);
                d.setWildFlock(flock);
            }
            for (DragonEntity d : flock.members) {
                Vec3 at = flock.pointFor(d);
                d.snapTo(at.x, at.y, at.z, r.nextFloat() * 360F, 0F);
                d.setServerFlight(true, FlightPose.GLIDE);
                level.addFreshEntity(d);
            }
            if (!flock.members.isEmpty()) ACTIVE.add(flock);
            return;
        }
    }
}
