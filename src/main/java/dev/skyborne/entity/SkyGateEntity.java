package dev.skyborne.entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.world.HollowRealm;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** A ring of crystal hanging in the air with somewhere else on the other side of it. You go through it by going through it. */
public class SkyGateEntity extends Entity implements GeoEntity {
    private static final EntityDataAccessor<Float> DATA_RADIUS = SynchedEntityData.defineId(SkyGateEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_CLOSING = SynchedEntityData.defineId(SkyGateEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation OPEN = RawAnimation.begin().thenPlay("animation.gate.open").thenLoop("animation.gate.turn");
    private static final RawAnimation CLOSE = RawAnimation.begin().thenPlayAndHold("animation.gate.close");

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    /** Which side of the ring everybody was on a moment ago. */
    private final Map<UUID, Double> sides = new HashMap<>();
    /** Ticks left, or -1 for one that never closes. */
    private int life = -1;

    public SkyGateEntity(EntityType<? extends SkyGateEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    /** {@code at} is the middle of the ring; {@code life} of 0 means it stays open. */
    public static @Nullable SkyGateEntity open(ServerLevel level, Vec3 at, float yaw, int life, float radius) {
        SkyGateEntity gate = ModEntities.SKY_GATE.get().create(level, EntitySpawnReason.EVENT);
        if (gate == null) return null;
        gate.snapTo(at.x, at.y, at.z, yaw, 0F);
        gate.entityData.set(DATA_RADIUS, radius);
        gate.life = life > 0 ? life : -1;
        level.addFreshEntity(gate);
        if (life > 0) {
            level.playSound(null, at.x, at.y, at.z, ModSounds.GATE.get(), SoundSource.AMBIENT, 6.0F, 1.0F);
            level.sendParticles(ParticleTypes.END_ROD, true, true, at.x, at.y, at.z, 120, radius * 0.5, radius * 0.5, radius * 0.5, 0.2);
        }
        return gate;
    }

    public float getRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_RADIUS, 7F);
        builder.define(DATA_CLOSING, false);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel level)) {
            this.shimmer();
            return;
        }
        if (this.life > 0) {
            this.life--;
            if (this.life == 30) this.entityData.set(DATA_CLOSING, true);
            if (this.life == 0) {
                this.discard();
                return;
            }
        }
        if (this.tickCount < 25 || this.entityData.get(DATA_CLOSING)) return;
        Vec3 n = Vec3.directionFromRotation(0, this.getYRot());
        double r = this.getRadius() * 0.95;
        for (ServerPlayer p : List.copyOf(level.players())) {
            if (p.isSpectator() || !p.isAlive()) continue;
            if (p.getVehicle() instanceof DragonEntity d && d.getControllingPassenger() != p) continue; // whoever is steering decides
            Entity body = p.getRootVehicle();
            Vec3 rel = body.position().add(0, body.getBbHeight() * 0.5, 0).subtract(this.position());
            double along = rel.dot(n);
            Double before = this.sides.put(p.getUUID(), along);
            if (p.isOnPortalCooldown() || rel.subtract(n.scale(along)).lengthSqr() > r * r) continue;
            boolean crossed = before != null && before * along <= 0 && Math.abs(before - along) < 14;
            if (!crossed && Math.abs(along) > 0.7) continue;
            this.sides.clear();
            HollowRealm.travel(p);
        }
    }

    private void shimmer() {
        float r = this.getRadius();
        Vec3 n = Vec3.directionFromRotation(0, this.getYRot()), side = new Vec3(-n.z, 0, n.x);
        for (int i = 0; i < 3; i++) {
            double a = this.random.nextDouble() * Math.PI * 2, d = r * (0.85 + this.random.nextDouble() * 0.3);
            Vec3 p = this.position().add(side.scale(Math.cos(a) * d)).add(0, Math.sin(a) * d, 0);
            Vec3 v = this.position().subtract(p).scale(0.02).add(side.scale(-Math.sin(a) * 0.05)).add(0, Math.cos(a) * 0.05, 0);
            this.level().addAlwaysVisibleParticle(this.random.nextInt(3) == 0 ? ParticleTypes.GLOW : ParticleTypes.END_ROD, true, p.x, p.y, p.z, v.x, v.y, v.z);
        }
        if (this.tickCount % 90 == 1) this.level().playLocalSound(this.getX(), this.getY(), this.getZ(), net.minecraft.sounds.SoundEvents.BEACON_AMBIENT, SoundSource.AMBIENT, 1.6F, 1.4F, false);
    }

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
        controllers.add(new AnimationController<SkyGateEntity>("gate", 0, state -> state.setAndContinue(this.entityData.get(DATA_CLOSING) ? CLOSE : OPEN)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }
}
