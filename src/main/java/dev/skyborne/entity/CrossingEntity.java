package dev.skyborne.entity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Great Crossing. Some mornings they all go over at once: every kind there is, family after family, and nobody in Haven knows
 * where from or where to. This is the middle of it. Nearly all of the flock is only drawn (see CrossingRenderer), and opens
 * around you as you fly through; a handful in the middle are as real as yours.
 *
 * There has always been a space at the front, the size of something. Until you've been to the Hollow and let it go.
 *
 * And there's always one who is too small for it, and falls behind.
 */
public class CrossingEntity extends Entity {
    public static final double SPEED = 0.72;
    /** How far in front of the middle the leader goes. */
    public static final double FRONT = 66;
    private static final int LIFETIME = 20 * 60 * 5, KEPT_COMPANY = 20 * 14;
    private static final EntityDataAccessor<Integer> DATA_SEED = SynchedEntityData.defineId(CrossingEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_LEAVING = SynchedEntityData.defineId(CrossingEntity.class, EntityDataSerializers.BOOLEAN);
    private static final double[][] SLOTS = Places.REAL;

    private final Map<UUID, Integer> company = new HashMap<>();
    private final Set<UUID> known = new HashSet<>(), knows = new HashSet<>();
    private @Nullable DragonEntity mother, little;
    private @Nullable TyrantEntity leader;
    private @Nullable UUID thanking;
    private int thanks, songIn = 30, fallingFor = -1;
    private double climb;
    private boolean saved;
    /** Client: how far it has come out of the haze, or gone back into it. 0 to 1. */
    private float clear, clearO;

    public CrossingEntity(EntityType<? extends CrossingEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 3);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_SEED, 1);
        builder.define(DATA_LEAVING, false);
    }

    public int seed() {
        return this.entityData.get(DATA_SEED);
    }

    public float clear(float partialTick) {
        return Mth.lerp(partialTick, this.clearO, this.clear);
    }

    /** Everybody who is really there. Called once it's in the world. */
    public void gather(ServerLevel level, boolean led) {
        RandomSource r = level.getRandom();
        this.entityData.set(DATA_SEED, r.nextInt());
        DragonSpecies kind = DragonSpecies.random(r);
        for (int i = 0; i < SLOTS.length; i++) {
            DragonEntity d = this.add(level, i == 0 ? kind : DragonSpecies.random(r), SLOTS[i]);
            if (i == 0) this.mother = d;
        }
        this.little = this.add(level, kind, new double[] {1, 9, 0.5});
        if (this.little != null) {
            this.little.setBaby(true);
            if (this.mother != null) this.little.setGenes(this.mother.getGenes());
        }
        if (led) {
            this.leader = ModEntities.TYRANT.get().create(level, EntitySpawnReason.EVENT);
            if (this.leader != null) {
                Vec3 at = this.at(FRONT, 0, 2);
                this.leader.snapTo(at.x, at.y, at.z, this.getYRot(), 0F);
                this.leader.lead(this);
                level.addFreshEntity(this.leader);
            }
        }
    }

    private @Nullable DragonEntity add(ServerLevel level, DragonSpecies species, double[] slot) {
        DragonEntity d = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        if (d == null) return null;
        d.setSpecies(species);
        d.setGenes(Coat.wild(level.getRandom()));
        d.setVisitor();
        Vec3 at = this.at(slot[0], slot[1], slot[2]);
        d.snapTo(at.x, at.y, at.z, this.getYRot(), 0F);
        d.setPilot(new Place(slot));
        level.addFreshEntity(d);
        d.setServerFlight(true, FlightPose.FLAP);
        return d;
    }

    /** A point in the flock: ahead of the middle, to the right of it, and above it. */
    public Vec3 at(double ahead, double side, double up) {
        Vec3 f = Vec3.directionFromRotation(0, this.getYRot());
        return this.position().add(f.x * ahead - f.z * side, up, f.z * ahead + f.x * side);
    }

    /** Which places belong to somebody real. The rest of the flock is only drawn, and keeps clear of them. */
    public static final class Places {
        private static final double[][] REAL = {{4, 9, 2}, {-3, -11, 5}, {15, -7, -5}, {-14, 3, -6}, {-21, 17, 2}, {22, 12, 7}, {-27, -13, -3}};

        /** Ahead of the middle, to the right, above it, and how many blocks it needs around it. */
        public static double[][] taken() {
            double[][] all = new double[REAL.length + 1][];
            for (int i = 0; i < REAL.length; i++) all[i] = new double[] {REAL[i][0], REAL[i][1], REAL[i][2], 9};
            all[REAL.length] = new double[] {FRONT, 0, 2, 16};
            return all;
        }
    }

    /** One of the real ones, keeping its place in the flock, unless it has something better to do. */
    private final class Place implements DragonEntity.Pilot {
        private final double[] slot;

        Place(double[] slot) {
            this.slot = slot;
        }

        @Override
        public boolean active() {
            return !CrossingEntity.this.isRemoved();
        }

        @Override
        public void fly(DragonEntity d, ServerLevel level) {
            CrossingEntity c = CrossingEntity.this;
            if (d == c.little && c.fallingFor >= 0) {
                // doing its best
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, d.getBlockX(), d.getBlockZ());
                Vec3 f = Vec3.directionFromRotation(0, c.getYRot() + (float) Math.sin(c.tickCount * 0.02) * 50F);
                double y = Math.max(d.getY() - 2.2, ground + 26 + Math.sin(c.tickCount * 0.05) * 3);
                FlightPhysics.steer(d, new Vec3(d.getX() + f.x * 10, y, d.getZ() + f.z * 10), 0.3, true);
                if (c.tickCount % 90 == 0) d.playSound(d.callSound(), 3.0F, 1.6F);
                return;
            }
            Vec3 to;
            double speed = SPEED;
            ServerPlayer friend = d == c.mother && c.thanks > 0 && c.thanking != null && level.getPlayerByUUID(c.thanking) instanceof ServerPlayer p ? p : null;
            if (friend != null && friend.getVehicle() instanceof DragonEntity theirs) {
                Vec3 side = Vec3.directionFromRotation(0, theirs.getYRot() + 90);
                to = theirs.position().add(side.scale(6.5)).add(theirs.getKnownMovement().scale(8)).add(0, 0.5, 0);
                speed = Math.max(speed, theirs.getKnownMovement().length() + 0.4);
            } else {
                double t = c.tickCount * 0.013 + this.slot[0];
                to = c.at(this.slot[0] + 9 + Math.sin(t) * 2, this.slot[1] + Math.sin(t * 1.4) * 2, this.slot[2] + Math.cos(t * 1.1) * 1.5);
                double behind = to.subtract(d.position()).horizontalDistance();
                speed = SPEED * Mth.clamp(behind / 9, 0.7, 1.9) / Math.min(1.0, behind * 0.09 + 0.12);
            }
            FlightPhysics.steer(d, to, speed, false);
        }
    }

    // ================================================================ every tick

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel level)) {
            this.clearO = this.clear;
            this.clear = Mth.clamp(this.clear + (this.entityData.get(DATA_LEAVING) ? -0.022F : 0.014F), 0, 1);
            return;
        }
        this.travel(level);
        if (--this.songIn <= 0) {
            this.songIn = 150;
            level.playSound(null, this.getX(), this.getY(), this.getZ(), ModSounds.CROSSING.get(), SoundSource.NEUTRAL, 12.0F, 0.96F + this.random.nextFloat() * 0.08F);
        }
        if (this.thanks > 0) this.thanks--;
        this.mindTheLittleOne(level);
        if (this.tickCount % 10 == 0) {
            this.watch(level);
            // the edge of the world that's awake is coming up; go into the haze, don't just stop. If it wakes up after all, come back out
            this.entityData.set(DATA_LEAVING, this.tickCount > LIFETIME - 60 || !level.isPositionEntityTicking(BlockPos.containing(this.at(40, 0, 0))));
        }
        if (this.leader != null && !this.leader.isRemoved() && !level.isPositionEntityTicking(this.leader.blockPosition())) this.leader.discard();
        if (this.tickCount > LIFETIME || this.tickCount > 40 && level.getNearestPlayer(this, 300) == null || !level.isPositionEntityTicking(this.blockPosition())) this.end(level);
    }

    private void travel(ServerLevel level) {
        float yaw = this.getYRot() + (float) Math.sin(this.tickCount * 0.004 + this.seed() % 7) * 0.05F;
        Vec3 dir = Vec3.directionFromRotation(0, yaw);
        double want = 152;
        for (int ahead = -40; ahead <= 120; ahead += 20) {
            want = Math.max(want, level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(this.getX() + dir.x * ahead), Mth.floor(this.getZ() + dir.z * ahead)) + 50);
        }
        this.climb = Mth.lerp(0.03, this.climb, Mth.clamp((Math.min(want, 250) - this.getY()) * 0.02, -0.12, 0.25));
        Vec3 v = new Vec3(dir.x * SPEED, this.climb, dir.z * SPEED);
        this.setDeltaMovement(v);
        this.setYRot(yaw);
        this.setPos(this.getX() + v.x, this.getY() + v.y, this.getZ() + v.z);
    }

    private void mindTheLittleOne(ServerLevel level) {
        DragonEntity small = this.little, big = this.mother;
        if (small == null || big == null || small.isRemoved() || big.isRemoved() || this.saved) return;
        if (this.fallingFor < 0) {
            // it holds on until there's somebody up here to see
            if (this.tickCount < 120) return;
            boolean seen = false;
            for (ServerPlayer p : level.players()) seen |= p.getVehicle() instanceof DragonEntity d && d.isFlyingNow() && this.near(p.position(), 60);
            if (!seen && this.tickCount < 700) return;
            this.fallingFor = 0;
            this.tell(level, "falling");
            return;
        }
        this.fallingFor++;
        if (this.fallingFor % 160 == 40) big.playSound(big.callSound(), 5.0F, big.getVoicePitch() * 0.85F);
        if (!(small.getVehicle() instanceof DragonEntity carrier)) return;
        ServerPlayer rider = carrier.getFirstPassenger() instanceof ServerPlayer p ? p : null;
        if (this.fallingFor % 50 == 0) small.playSound(small.callSound(), 1.0F, 1.7F);
        if (carrier.position().distanceToSqr(big.position()) > 11 * 11) return;
        this.saved = true;
        Claws.release(carrier, level, small, false);
        Claws.grab(big, level, small);
        big.playSound(big.callSound(), 4.0F, big.getVoicePitch() * 1.1F);
        big.act("roar_air");
        if (rider == null) return;
        this.thanking = rider.getUUID();
        this.thanks = 280;
        carrier.addTrust(10);
        carrier.remember("little_one");
        Achievements.grant(rider, "little_one");
        Journey.note(rider, "little_one", small.getSpecies().id + ":" + small.getGenes());
        rider.sendSystemMessage(Component.translatable("crossing.skyborne.thanks").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
    }

    private void tell(ServerLevel level, String line) {
        for (ServerPlayer p : level.players()) {
            if (this.near(p.position(), 130)) p.sendSystemMessage(Component.translatable("crossing.skyborne." + line).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    /** Whether that is in among them, or as good as. */
    public boolean near(Vec3 p, double within) {
        Vec3 f = Vec3.directionFromRotation(0, this.getYRot());
        double along = Mth.clamp(p.subtract(this.position()).dot(f), -100, FRONT);
        return p.distanceToSqr(this.position().add(f.scale(along))) < within * within;
    }

    private void watch(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            if (!(p.getVehicle() instanceof DragonEntity d) || !d.isFlyingNow()) continue;
            if (this.leader != null && !this.leader.isRemoved() && !this.knows.contains(p.getUUID()) && p.distanceToSqr(this.leader.mouth()) < 30 * 30) {
                this.knows.add(p.getUUID());
                this.leader.greet(level);
                p.sendSystemMessage(Component.translatable("crossing.skyborne.knows").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
                d.remember("old_friend");
                Achievements.grant(p, "old_friend");
            }
            if (this.known.contains(p.getUUID())) continue;
            int t = this.company.getOrDefault(p.getUUID(), 0);
            boolean with = this.near(p.position(), 42);
            if (with && t == 0) d.playSound(d.callSound(), 2.0F, d.getVoicePitch());
            t = with ? t + 10 : Math.max(0, t - 5);
            this.company.put(p.getUUID(), t);
            if (t < KEPT_COMPANY) continue;
            this.known.add(p.getUUID());
            d.addTrust(6);
            d.remember("crossing");
            Achievements.grant(p, "crossing");
            p.sendSystemMessage(Component.translatable(this.leader == null ? "crossing.skyborne.gap" : "crossing.skyborne.led").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    /** Over the horizon. The real ones find their own way from here, and nobody leaves without the little one. */
    private void end(ServerLevel level) {
        if (this.little != null && this.mother != null && !this.saved && this.little.isAlive() && this.mother.isAlive() && !this.little.isPassenger()) {
            Vec3 by = this.little.position().add(3, 2, 0);
            if (level.isPositionEntityTicking(BlockPos.containing(by))) {
                this.mother.snapTo(by.x, by.y, by.z, this.getYRot(), 0F);
                Claws.grab(this.mother, level, this.little);
            }
        }
        this.discard();
    }

    // ------------------------------------------------------------------ not that kind of thing

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {}
}
