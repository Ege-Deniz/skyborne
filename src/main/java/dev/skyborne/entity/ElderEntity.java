package dev.skyborne.entity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import dev.skyborne.progress.Achievements;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.world.Isles;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The Elder. Older than the isles, about sixty blocks from nose to tail, with a little forest growing on its back. It
 * crosses the sky above the clouds, sings, and goes on its way. You can't fight it, tame it or take anything from it.
 * You can only fly beside it for a while.
 */
public class ElderEntity extends Entity implements GeoEntity {
    /** How far from the middle of its body still counts as flying with it. */
    public static final double COMPANY = 34;
    public static final double SPEED = 0.8;
    private static final int LIFETIME = 20 * 60 * 5;
    private static final int KEPT_COMPANY = 20 * 12;
    private static final RawAnimation DRIFT = RawAnimation.begin().thenLoop("animation.dragon.drift");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final Map<UUID, Integer> company = new HashMap<>();
    private final Set<UUID> known = new HashSet<>();
    /** Those it sang to but had nothing to show yet. If they come back having let something go, it sings again. */
    private final Set<UUID> notYet = new HashSet<>();
    private int songIn = 60;
    private double climb, low;
    private int lowFor;
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_LIGHT =
            SynchedEntityData.defineId(ElderEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    private dev.skyborne.world.CloudNight.Pass pass;

    public ElderEntity(EntityType<? extends ElderEntity> type, Level level) {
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
        builder.define(DATA_LIGHT, false);
    }

    /** Passing under the clouds on a night when they light up: there's nothing of it to see but that. */
    public void asLight(dev.skyborne.world.CloudNight.Pass pass) {
        this.pass = pass;
        this.entityData.set(DATA_LIGHT, true);
    }

    public boolean isLight() {
        return this.entityData.get(DATA_LIGHT);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.isLight()) {
            if (this.pass != null && this.level() instanceof ServerLevel level) this.pass.tick(this, level);
            return;
        }
        if (this.level() instanceof ServerLevel level) {
            this.wander(level);
            this.sing(level);
            if (this.tickCount % 10 == 0) this.watch(level);
            if (this.tickCount > LIFETIME && level.getNearestPlayer(this, 160) == null || this.tickCount > 20 && level.getNearestPlayer(this, 420) == null) this.discard();
        } else {
            this.glimmer();
        }
    }

    /** Under the clouds for once, for somebody who asked. Then it goes back up. */
    public void comeLow(double y) {
        this.low = y;
        this.lowFor = 20 * 20;
        this.songIn = 20 * 6;
    }

    /** A long, lazy curve above the clouds, rising over any isle in the way. */
    private void wander(ServerLevel level) {
        float yaw = this.getYRot() + (float) Math.sin(this.tickCount * 0.0035 + this.getId()) * 0.09F;
        Vec3 dir = Vec3.directionFromRotation(0, yaw);
        double want = 226 + Math.sin(this.tickCount * 0.008) * 5;
        if (this.lowFor > 0) {
            this.lowFor--;
            want = this.low;
        } else for (int ahead = 0; ahead <= 320; ahead += 40) {
            Isles.Cluster c = Isles.nearest(level.getSeed(), this.getX() + dir.x * ahead, this.getZ() + dir.z * ahead);
            if (c != null && Math.hypot(c.main().x() - this.getX() - dir.x * ahead, c.main().z() - this.getZ() - dir.z * ahead) < 155) {
                want = 292;
                break;
            }
        }
        this.climb = Mth.lerp(0.02, this.climb, Mth.clamp((want - this.getY()) * 0.02, -0.16, 0.3));
        Vec3 v = new Vec3(dir.x * SPEED, this.climb, dir.z * SPEED);
        this.setDeltaMovement(v);
        this.setYRot(yaw);
        this.setXRot((float) -Math.toDegrees(Math.atan2(this.climb, SPEED)));
        this.setPos(this.getX() + v.x, this.getY() + v.y, this.getZ() + v.z);
    }

    private void sing(ServerLevel level) {
        if (--this.songIn > 0) return;
        this.songIn = 20 * (24 + this.random.nextInt(16));
        level.playSound(null, this.getX(), this.getY(), this.getZ(), ModSounds.ELDER_SONG.get(), SoundSource.NEUTRAL, 14.0F, 0.95F + this.random.nextFloat() * 0.1F);
    }

    /** Stay beside it for a little while and it notices you. */
    private void watch(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            if (this.notYet.contains(p.getUUID()) && dev.skyborne.progress.Journey.freed(p) > 0) {
                this.notYet.remove(p.getUUID());
                this.known.remove(p.getUUID());
                this.company.remove(p.getUUID());
            }
            if (this.known.contains(p.getUUID()) || !(p.getVehicle() instanceof DragonEntity dragon) || !dragon.isFlyingNow()) continue;
            int t = this.company.getOrDefault(p.getUUID(), 0);
            boolean close = this.near(p.position());
            if (close && t == 0) dragon.playSound(dragon.callSound(), 1.6F, 1.1F); // your dragon says hello first
            t = close ? t + 10 : Math.max(0, t - 5);
            this.company.put(p.getUUID(), t);
            if (t < KEPT_COMPANY) continue;
            this.known.add(p.getUUID());
            this.songIn = 0;
            p.sendSystemMessage(Component.translatable("elder.skyborne.noticed").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            if (dragon.remember("elder")) dragon.addTrust(12);
            Achievements.grant(p, "elder");
            this.openTheWay(level, p, dragon);
        }
    }

    /** It only does this for people who have let something go. */
    private void openTheWay(ServerLevel level, ServerPlayer p, DragonEntity dragon) {
        if (dev.skyborne.progress.Journey.freed(p) == 0) {
            this.notYet.add(p.getUUID());
            p.sendSystemMessage(Component.translatable("elder.skyborne.not_yet").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        Vec3 dir = Vec3.directionFromRotation(0, p.getYRot()), at = dragon.position().add(dir.scale(78));
        double far = 78;
        while (far > 30 && !level.isPositionEntityTicking(net.minecraft.core.BlockPos.containing(at))) at = dragon.position().add(dir.scale(far -= 12));
        SkyGateEntity.open(level, at, p.getYRot(), 20 * 75, 15F);
        p.sendSystemMessage(Component.translatable("elder.skyborne.opens").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
    }

    /** Distance is measured to the line from its head to the root of its tail, not to its middle. */
    public boolean near(Vec3 p) {
        Vec3 dir = Vec3.directionFromRotation(0, this.getYRot());
        double along = Mth.clamp(p.subtract(this.position()).dot(dir), -26, 20);
        return p.distanceToSqr(this.position().add(dir.scale(along)).add(0, 3, 0)) < COMPANY * COMPANY;
    }

    /** Light drifts off its wings and hangs in the air behind it. */
    private void glimmer() {
        if (this.tickCount % 2 != 0) return;
        Vec3 dir = Vec3.directionFromRotation(0, this.getYRot()), side = new Vec3(-dir.z, 0, dir.x);
        Vec3 p = this.position().add(dir.scale(-this.random.nextDouble() * 26)).add(side.scale((this.random.nextDouble() - 0.5) * 40)).add(0, 1 + this.random.nextDouble() * 5, 0);
        this.level().addAlwaysVisibleParticle(ParticleTypes.END_ROD, true, p.x, p.y, p.z, 0, -0.01, 0);
    }

    // ------------------------------------------------------------------ not that kind of creature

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

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<ElderEntity>("drift", 0, state -> state.setAndContinue(DRIFT)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }
}
