package dev.skyborne.entity;

import org.jspecify.annotations.Nullable;

import dev.skyborne.config.SkyborneConfig;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A dragon's fire blast: a fast bolt of blue-white flame that bursts on impact. It never hurts the dragon that
 * fired it, its rider, the rider's other pets or the rest of the flock. It only scorches the ground when the
 * dragon griefing setting and the mobGriefing rule both allow it.
 *
 * It has no model; the trail and the burst are all particles.
 */
public class DragonBlastEntity extends AbstractHurtingProjectile {
    private static final int LIFETIME = 60;
    private int life;

    public DragonBlastEntity(EntityType<? extends DragonBlastEntity> type, Level level) {
        super(type, level);
        this.accelerationPower = 0.0;
    }

    public DragonBlastEntity(Level level, LivingEntity shooter, Vec3 pos, Vec3 velocity) {
        this(ModEntities.DRAGON_BLAST.get(), level);
        this.setOwner(shooter);
        this.setPos(pos.x, pos.y, pos.z);
        this.setDeltaMovement(velocity);
        this.accelerationPower = 0.0;
    }

    @Override
    public void tick() {
        Vec3 before = this.position();
        super.tick();
        Level level = this.level();
        if (level.isClientSide()) {
            this.trail(level, before, this.position());
        } else if (++this.life > LIFETIME) {
            this.discard();
        }
    }

    private void trail(Level level, Vec3 from, Vec3 to) {
        RandomSource r = level.getRandom();
        Vec3 step = to.subtract(from);
        int n = 6;
        for (int i = 0; i < n; i++) {
            Vec3 p = from.add(step.scale(i / (double) n));
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, p.x + (r.nextDouble() - 0.5) * 0.25, p.y + (r.nextDouble() - 0.5) * 0.25, p.z + (r.nextDouble() - 0.5) * 0.25, 0, 0, 0);
            if (i % 2 == 0) level.addParticle(ParticleTypes.FLAME, p.x, p.y, p.z, (r.nextDouble() - 0.5) * 0.05, (r.nextDouble() - 0.5) * 0.05, (r.nextDouble() - 0.5) * 0.05);
        }
        if (r.nextInt(3) == 0) level.addParticle(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4);
        level.addParticle(ParticleTypes.SMOKE, from.x, from.y, from.z, 0, 0.02, 0);
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity) && !this.isFriend(entity);
    }

    /** The shooter, its riders, its owner, and anything else that owner tamed. */
    private boolean isFriend(Entity e) {
        Entity shooter = this.getOwner();
        if (shooter == null) return false;
        if (e == shooter || shooter.hasPassenger(e) || e.getVehicle() == shooter || e instanceof DragonBlastEntity) return true;
        Entity master = shooter instanceof OwnableEntity pet ? pet.getOwner() : null;
        if (master == null) return false;
        if (e == master || master.hasPassenger(e) || e.getVehicle() == master) return true;
        return e instanceof OwnableEntity other && other.getOwner() == master;
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (this.level() instanceof ServerLevel level) {
            this.burst(level);
            this.discard();
        }
    }

    private void burst(ServerLevel level) {
        boolean griefing = SkyborneConfig.DRAGON_GRIEFING.get();
        Entity shooter = this.getOwner();
        ExplosionDamageCalculator friendly = new ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                return !DragonBlastEntity.this.isFriend(entity) && super.shouldDamageEntity(explosion, entity);
            }

            @Override
            public float getKnockbackMultiplier(Entity entity) {
                return DragonBlastEntity.this.isFriend(entity) ? 0.0F : 1.0F;
            }

            @Override
            public float getEntityDamageAmount(Explosion explosion, Entity entity, float exposure) {
                return super.getEntityDamageAmount(explosion, entity, exposure) * 0.6F;
            }
        };
        level.explode(this, this.damageSources().source(DamageTypes.FIREBALL, this, shooter), friendly,
                this.getX(), this.getY(), this.getZ(), 1.8F, griefing,
                griefing ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(), this.getZ(), 40, 0.4, 0.4, 0.4, 0.25);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY(), this.getZ(), 20, 0.3, 0.3, 0.3, 0.6);
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    protected @Nullable ParticleOptions getTrailParticle() {
        return null;
    }

    @Override
    protected float getInertia() {
        return 1.0F;
    }

    @Override
    protected float getLiquidInertia() {
        return 0.7F;
    }

    @Override
    public boolean isPickable() {
        return false;
    }
}
