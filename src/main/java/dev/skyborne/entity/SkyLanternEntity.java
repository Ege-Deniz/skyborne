package dev.skyborne.entity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import dev.skyborne.progress.Achievements;
import dev.skyborne.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoveSimulationType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Paper, a candle, and somewhere to be. It goes up slowly, wherever the air is going, and after a couple of minutes it's one of
 * the stars. A dragon flying past sets it swinging; fly through a sky full of them and they part for you.
 */
public class SkyLanternEntity extends Entity {
    public static final int LIFE = 20 * 115;
    public static final int AMBER = 0xFFB347;
    private static final EntityDataAccessor<Integer> DATA_COLOR = SynchedEntityData.defineId(SkyLanternEntity.class, EntityDataSerializers.INT);
    /** Who has been flying between them, how many so far, and since when. */
    private static final Map<UUID, int[]> THROUGH = new HashMap<>();

    /** How far it has been knocked over, on the screen only. */
    public float tilt, tiltO;
    private @Nullable UUID from;
    private @Nullable UUID lastPast;

    public static void forget() {
        THROUGH.clear();
    }

    public SkyLanternEntity(EntityType<? extends SkyLanternEntity> type, Level level) {
        super(type, level);
    }

    /** Server: let one go. */
    public static @Nullable SkyLanternEntity release(ServerLevel level, Vec3 at, int color, @Nullable Component wish, @Nullable ServerPlayer from) {
        SkyLanternEntity l = ModEntities.SKY_LANTERN.get().create(level, EntitySpawnReason.EVENT);
        if (l == null) return null;
        l.entityData.set(DATA_COLOR, color);
        if (wish != null) {
            l.setCustomName(wish);
            l.setCustomNameVisible(true);
        }
        l.from = from == null ? null : from.getUUID();
        l.setPos(at.x, at.y, at.z);
        level.addFreshEntity(l);
        level.playSound(null, at.x, at.y, at.z, dev.skyborne.registry.ModSounds.LANTERN.get(), net.minecraft.sounds.SoundSource.AMBIENT, 0.8F, 0.9F + level.getRandom().nextFloat() * 0.2F);
        return l;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_COLOR, AMBER);
    }

    public int getColor() {
        return this.entityData.get(DATA_COLOR);
    }

    /** 0 just lit, 1 about to go out. */
    public float age(float partialTick) {
        return Mth.clamp((this.tickCount + partialTick) / LIFE, 0, 1);
    }

    /** Everybody's own game drifts it along between updates, or it would go up in little jerks. */
    @Override
    public MoveSimulationType getMoveSimulationType() {
        return MoveSimulationType.SERVER_AND_CLIENT;
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 v = this.getDeltaMovement();
        double t = this.level().getGameTime() * 0.006 + this.getId() * 0.7;
        // it takes a moment to fill, and then the same slow wind has all of them, each a little differently
        double up = 0.075 * Math.min(1, this.tickCount / 50.0) + Math.sin(t * 2.3) * 0.006;
        double wx = Math.sin(this.level().getGameTime() * 0.0011) * 0.035 + Math.cos(t) * 0.014, wz = Math.cos(this.level().getGameTime() * 0.0009) * 0.035 + Math.sin(t * 1.3) * 0.014;
        if (this.tickCount < 40) wx = wz = 0;
        v = new Vec3(Mth.lerp(0.04, v.x, wx), Mth.lerp(0.06, v.y, up), Mth.lerp(0.04, v.z, wz));
        this.setDeltaMovement(v);
        this.move(MoverType.SELF, v);
        this.tiltO = this.tilt;
        this.tilt += (float) (Math.min(0.9, v.horizontalDistance() * 5) - this.tilt) * 0.2F;
        if (!(this.level() instanceof ServerLevel level)) {
            if (this.random.nextInt(50) == 0) this.level().addParticle(ParticleTypes.SMALL_FLAME, this.getX(), this.getY() + 0.1, this.getZ(), 0, -0.01, 0);
            return;
        }
        if ((this.tickCount + this.getId()) % 2 == 0) this.parted(level); // half of them this tick, half of them the next
        if (this.tickCount > LIFE) {
            if (this.hasCustomName() && this.from != null && level.getServer().getPlayerList().getPlayer(this.from) instanceof ServerPlayer p) {
                p.sendOverlayMessage(Component.translatable("lanterns.skyborne.gone", this.getCustomName()).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
            }
            this.discard();
        }
    }

    /** The air a dragon pushes ahead of itself. */
    private void parted(ServerLevel level) {
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, new AABB(this.position(), this.position()).inflate(6), DragonEntity::isFlyingNow)) {
            Vec3 off = this.position().subtract(d.position().add(0, d.getBbHeight() / 2, 0)), go = d.getKnownMovement();
            double far = off.length();
            if (far < 0.1 || go.lengthSqr() < 0.02) continue;
            double push = Math.max(0, 1 - far / 6.5) * Math.min(0.5, go.length() * 0.4);
            this.setDeltaMovement(this.getDeltaMovement().add(off.scale(push / far)).add(go.scale(push * 0.25)));
            this.needsSync = true;
            if (d.getControllingPassenger() instanceof ServerPlayer p && !p.getUUID().equals(this.lastPast)) {
                this.lastPast = p.getUUID();
                int[] n = THROUGH.computeIfAbsent(p.getUUID(), k -> new int[2]);
                int now = (int) level.getGameTime();
                if (now - n[1] > 200) n[0] = 0;
                n[1] = now;
                if (++n[0] >= 6) {
                    n[0] = 0;
                    d.remember("lanterns");
                    Achievements.grant(p, "between_the_lights");
                }
            }
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 220 * 220;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {}
}
