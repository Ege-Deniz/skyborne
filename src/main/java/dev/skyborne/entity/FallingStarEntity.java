package dev.skyborne.entity;

import dev.skyborne.progress.Achievements;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One falling star. It crosses the sky in a few seconds. Fly into it and it's yours; otherwise it burns out on the way
 * down, and now and then what's left of it reaches the ground.
 */
public class FallingStarEntity extends Entity implements ItemSupplier {
    private static final int LIFETIME = 220;
    private static final double CATCH = 5.0;

    public FallingStarEntity(EntityType<? extends FallingStarEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public ItemStack getItem() {
        return new ItemStack(ModItems.FALLEN_STAR.get());
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 from = this.position(), v = this.getDeltaMovement(), to = from.add(v);
        if (this.level() instanceof ServerLevel level) {
            if (this.tickCount > LIFETIME) {
                this.discard();
                return;
            }
            for (ServerPlayer p : level.players()) {
                if (!p.isSpectator() && p.getVehicle() instanceof DragonEntity dragon && dragon.isFlyingNow()
                        && distanceToPath(p.position().add(0, 0.5, 0), from, to) < CATCH) {
                    this.caughtBy(level, p, dragon);
                    return;
                }
            }
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
            if (hit.getType() != HitResult.Type.MISS) {
                this.land(level, hit.getLocation());
                return;
            }
        } else {
            this.trail(from, v);
        }
        this.setPos(to.x, to.y, to.z);
    }

    private static double distanceToPath(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double t = Math.max(0, Math.min(1, p.subtract(a).dot(ab) / Math.max(1.0E-6, ab.lengthSqr())));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    private void caughtBy(ServerLevel level, ServerPlayer player, DragonEntity dragon) {
        ItemStack star = this.getItem();
        if (!player.getInventory().add(star)) player.spawnAtLocation(level, star);
        level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1, player.getZ(), 60, 1.2, 0.8, 1.2, 0.2);
        level.sendParticles(ParticleTypes.FIREWORK, player.getX(), player.getY() + 1, player.getZ(), 30, 0.6, 0.6, 0.6, 0.25);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.STAR_CHIME.get(), SoundSource.PLAYERS, 1.6F, 1.0F);
        dragon.remember("star");
        Achievements.grant(player, "catch_a_star");
        this.discard();
    }

    /** Most are gone by the time they get here. */
    private void land(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.3, at.z, 40, 0.4, 0.3, 0.4, 0.18);
        level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 12, 0.5, 0.1, 0.5, 0.05);
        level.playSound(null, at.x, at.y, at.z, ModSounds.STAR_CHIME.get(), SoundSource.AMBIENT, 2.5F, 0.7F);
        if (this.random.nextInt(3) == 0) {
            ItemEntity item = new ItemEntity(level, at.x, at.y + 0.4, at.z, this.getItem());
            item.setGlowingTag(true);
            level.addFreshEntity(item);
        }
        this.discard();
    }

    private void trail(Vec3 from, Vec3 v) {
        RandomSource r = this.random;
        for (int i = 0; i < 7; i++) {
            Vec3 p = from.add(v.scale(i / 7.0));
            this.level().addAlwaysVisibleParticle(ParticleTypes.END_ROD, true, p.x + (r.nextDouble() - 0.5) * 0.4, p.y + (r.nextDouble() - 0.5) * 0.4, p.z + (r.nextDouble() - 0.5) * 0.4,
                    v.x * 0.05, v.y * 0.05, v.z * 0.05);
        }
        if (this.tickCount % 2 == 0) {
            this.level().addAlwaysVisibleParticle(ParticleTypes.FIREWORK, true, from.x, from.y, from.z, (r.nextDouble() - 0.5) * 0.1, 0.02, (r.nextDouble() - 0.5) * 0.1);
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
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
