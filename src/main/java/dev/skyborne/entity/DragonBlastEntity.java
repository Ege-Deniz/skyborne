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
    private static final net.minecraft.core.particles.BlockParticleOption SAND =
            new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.SAND.defaultBlockState());
    private static final net.minecraft.network.syncher.EntityDataAccessor<Byte> DATA_KIND =
            net.minecraft.network.syncher.SynchedEntityData.defineId(DragonBlastEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BYTE);
    private int life;

    public DragonBlastEntity(EntityType<? extends DragonBlastEntity> type, Level level) {
        super(type, level);
        this.accelerationPower = 0.0;
    }

    public DragonBlastEntity(Level level, LivingEntity shooter, Vec3 pos, Vec3 velocity, DragonSpecies.Breath kind) {
        this(ModEntities.DRAGON_BLAST.get(), level);
        this.entityData.set(DATA_KIND, (byte) kind.ordinal());
        this.setOwner(shooter);
        this.setPos(pos.x, pos.y, pos.z);
        this.setDeltaMovement(velocity);
        this.accelerationPower = 0.0;
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_KIND, (byte) 0);
    }

    public DragonSpecies.Breath kind() {
        DragonSpecies.Breath[] all = DragonSpecies.Breath.values();
        return all[Math.floorMod(this.entityData.get(DATA_KIND), all.length)];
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
        DragonSpecies.Breath kind = this.kind();
        int n = kind == DragonSpecies.Breath.SPINES ? 2 : 6;
        for (int i = 0; i < n; i++) {
            Vec3 p = from.add(step.scale(i / (double) n));
            double jx = (r.nextDouble() - 0.5) * 0.25, jy = (r.nextDouble() - 0.5) * 0.25, jz = (r.nextDouble() - 0.5) * 0.25;
            switch (kind) {
                case PLASMA -> {
                    level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, p.x + jx, p.y + jy, p.z + jz, 0, 0, 0);
                    if (i % 2 == 0) level.addParticle(ParticleTypes.FLAME, p.x, p.y, p.z, 0, 0, 0);
                }
                case LAVA -> {
                    level.addParticle(ParticleTypes.FLAME, p.x + jx, p.y + jy, p.z + jz, 0, 0, 0);
                    if (i % 2 == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, p.x, p.y, p.z, 0, 0.03, 0);
                    if (r.nextInt(5) == 0) level.addParticle(ParticleTypes.LAVA, p.x, p.y, p.z, 0, 0, 0);
                }
                case STEAM -> {
                    level.addParticle(ParticleTypes.CLOUD, p.x + jx, p.y + jy, p.z + jz, 0, 0.02, 0);
                    level.addParticle(ParticleTypes.BUBBLE_POP, p.x + jx, p.y + jy, p.z + jz, 0, 0, 0);
                }
                case FROST -> {
                    level.addParticle(ParticleTypes.SNOWFLAKE, p.x + jx, p.y + jy, p.z + jz, 0, 0, 0);
                    if (i % 2 == 0) level.addParticle(ParticleTypes.ITEM_SNOWBALL, p.x, p.y, p.z, 0, 0, 0);
                }
                case LIGHTNING -> {
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x + jx * 2, p.y + jy * 2, p.z + jz * 2, jx, jy, jz);
                    if (i % 3 == 0) level.addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z, 0, 0, 0);
                }
                case SPINES -> level.addParticle(ParticleTypes.CRIT, p.x, p.y, p.z, 0, 0, 0);
                case SAND -> {
                    level.addParticle(SAND, p.x + jx * 2, p.y + jy * 2, p.z + jz * 2, jx, 0.02, jz);
                    if (i % 3 == 0) level.addParticle(ParticleTypes.DUST_PLUME, p.x, p.y, p.z, 0, 0, 0);
                }
                case SPORES -> {
                    level.addParticle(ParticleTypes.ITEM_SLIME, p.x + jx, p.y + jy, p.z + jz, 0, 0, 0);
                    level.addParticle(ParticleTypes.FALLING_SPORE_BLOSSOM, p.x + jx * 2, p.y + jy * 2, p.z + jz * 2, 0, 0, 0);
                }
                case GLIMMER -> {
                    level.addParticle(ParticleTypes.END_ROD, p.x, p.y, p.z, jx * 0.1, jy * 0.1, jz * 0.1);
                    if (i % 2 == 0) level.addParticle(ParticleTypes.GLOW, p.x + jx, p.y + jy, p.z + jz, 0, 0, 0);
                }
            }
        }
        if (kind == DragonSpecies.Breath.PLASMA && r.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4, (r.nextDouble() - 0.5) * 0.4);
        }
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
        if (shooter instanceof DragonEntity ally && ally.isAlly()) return e instanceof net.minecraft.world.entity.player.Player || e instanceof DragonEntity;
        Entity master = shooter instanceof OwnableEntity pet ? pet.getOwner() : null;
        if (master == null) return false;
        if (e == master || master.hasPassenger(e) || e.getVehicle() == master) return true;
        // where people have agreed not to hurt each other, neither do their dragons
        if (master instanceof net.minecraft.world.entity.player.Player p && !harms(p, e)) return true;
        return e instanceof OwnableEntity other && other.getOwner() == master;
    }

    static boolean harms(net.minecraft.world.entity.player.Player by, Entity e) {
        Entity other = e instanceof net.minecraft.world.entity.player.Player ? e : e instanceof OwnableEntity pet ? pet.getOwner() : null;
        return !(other instanceof net.minecraft.world.entity.player.Player p) || p == by || by.canHarmPlayer(p);
    }

    /** A fire somebody made to last: on netherrack, magma, soul sand. Those are left alone. */
    static boolean hearth(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos fire) {
        return level.getBlockState(fire.below()).is(level.dimensionType().infiniburn());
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
        DragonSpecies.Breath kind = this.kind();
        Vec3 at = this.position();
        switch (kind) {
            case PLASMA -> {
                this.explode(level, 1.8F, griefing, 0.6F);
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 40, 0.4, 0.4, 0.4, 0.25);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 20, 0.3, 0.3, 0.3, 0.6);
            }
            case LAVA -> {
                // slow and heavy: the biggest blast, sets everything nearby alight
                this.explode(level, 2.4F, griefing, 0.7F);
                for (LivingEntity e : this.enemiesNear(level, 4.0)) e.igniteForSeconds(6.0F);
                level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 24, 0.6, 0.4, 0.6, 0.2);
            }
            case STEAM -> {
                // a scalding jet: no crater, a big shove, and it puts out fires
                for (LivingEntity e : this.enemiesNear(level, 3.5)) {
                    e.hurtServer(level, this.damageSources().source(DamageTypes.FIREBALL, this, shooter), 8.0F);
                    e.push(e.position().subtract(at).normalize().scale(1.4).add(0, 0.5, 0));
                }
                net.minecraft.core.BlockPos.betweenClosed(net.minecraft.core.BlockPos.containing(at).offset(-3, -2, -3), net.minecraft.core.BlockPos.containing(at).offset(3, 2, 3))
                        .forEach(p -> {
                            if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.FIRE) && !hearth(level, p)) level.removeBlock(p, false);
                        });
                level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 50, 1.0, 0.6, 1.0, 0.15);
                level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.FIRE_EXTINGUISH, net.minecraft.sounds.SoundSource.NEUTRAL, 1.2F, 0.7F);
            }
            case FROST -> {
                // freezes what it hits and frosts water over (the frost melts on its own)
                for (LivingEntity e : this.enemiesNear(level, 3.5)) {
                    e.hurtServer(level, this.damageSources().source(DamageTypes.FREEZE, this, shooter), 6.0F);
                    e.setTicksFrozen(Math.max(e.getTicksFrozen(), 300));
                    e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, 120, 3));
                }
                net.minecraft.core.BlockPos c = net.minecraft.core.BlockPos.containing(at);
                for (net.minecraft.core.BlockPos p : net.minecraft.core.BlockPos.betweenClosed(c.offset(-3, -3, -3), c.offset(3, 1, 3))) {
                    if (p.distSqr(c) <= 10 && level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.WATER)
                            && level.getFluidState(p).isSource() && level.getBlockState(p.above()).isAir()) {
                        level.setBlockAndUpdate(p, net.minecraft.world.level.block.Blocks.FROSTED_ICE.defaultBlockState());
                        level.scheduleTick(p, net.minecraft.world.level.block.Blocks.FROSTED_ICE, 60 + this.random.nextInt(60));
                    }
                }
                level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 60, 1.0, 0.8, 1.0, 0.1);
                level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.GLASS_BREAK, net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 1.4F);
            }
            case LIGHTNING -> {
                // a bolt (for show) and an arc that jumps to up to three more enemies
                net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
                if (bolt != null) {
                    bolt.snapTo(at.x, at.y, at.z);
                    bolt.setVisualOnly(true);
                    level.addFreshEntity(bolt);
                }
                java.util.List<LivingEntity> near = this.enemiesNear(level, 7.0);
                near.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(at)));
                Vec3 prev = at;
                for (int i = 0; i < Math.min(4, near.size()); i++) {
                    LivingEntity e = near.get(i);
                    e.hurtServer(level, this.damageSources().source(DamageTypes.LIGHTNING_BOLT, this, shooter), i == 0 ? 10.0F : 6.0F);
                    Vec3 to = e.getBoundingBox().getCenter();
                    for (int k = 0; k <= 10; k++) {
                        Vec3 p = prev.lerp(to, k / 10.0);
                        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 2, 0.08, 0.08, 0.08, 0.02);
                    }
                    prev = to;
                }
            }
            case SPINES -> {
                // no blast: each spine hits hard where it lands
                for (LivingEntity e : this.enemiesNear(level, 1.2)) {
                    e.hurtServer(level, this.damageSources().source(DamageTypes.ARROW, this, shooter), 5.0F);
                }
                level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.3);
                level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.ARROW_HIT, net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 0.8F);
            }
            case SAND -> {
                // a wall of grit: it stings, it blinds, and it shoves
                for (LivingEntity e : this.enemiesNear(level, 4.0)) {
                    e.hurtServer(level, this.damageSources().source(DamageTypes.MOB_PROJECTILE, this, shooter), 7.0F);
                    e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BLINDNESS, 100, 0));
                    e.push(e.position().subtract(at).normalize().scale(0.9).add(0, 0.35, 0));
                }
                level.sendParticles(SAND, at.x, at.y, at.z, 90, 1.4, 0.8, 1.4, 0.2);
                level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.SAND_BREAK, net.minecraft.sounds.SoundSource.NEUTRAL, 2.0F, 0.6F);
            }
            case SPORES -> {
                // bursts into a cloud that keeps working after you've gone
                for (LivingEntity e : this.enemiesNear(level, 4.5)) {
                    e.hurtServer(level, this.damageSources().source(DamageTypes.MOB_PROJECTILE, this, shooter), 4.0F);
                    e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 140, 1));
                    e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, 100, 1));
                }
                level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, at.x, at.y, at.z, 80, 1.8, 1.0, 1.8, 0);
                level.sendParticles(ParticleTypes.ITEM_SLIME, at.x, at.y, at.z, 30, 0.8, 0.5, 0.8, 0.1);
                level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_BREAK, net.minecraft.sounds.SoundSource.NEUTRAL, 1.5F, 0.6F);
            }
            case GLIMMER -> {
                // more light than anyone should look at
                for (LivingEntity e : this.enemiesNear(level, 4.0)) {
                    e.hurtServer(level, this.damageSources().source(DamageTypes.INDIRECT_MAGIC, this, shooter), 7.0F);
                    e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 200, 0));
                    if (e instanceof net.minecraft.world.entity.Mob mob) mob.setTarget(null);
                }
                level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 50, 0.3, 0.3, 0.3, 0.25);
                level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.AMETHYST_CLUSTER_BREAK, net.minecraft.sounds.SoundSource.NEUTRAL, 1.6F, 1.3F);
            }
        }
    }

    private java.util.List<LivingEntity> enemiesNear(ServerLevel level, double radius) {
        return level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(radius), e -> e.isAlive() && !this.isFriend(e));
    }

    private void explode(ServerLevel level, float power, boolean griefing, float damageScale) {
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
                return super.getEntityDamageAmount(explosion, entity, exposure) * damageScale;
            }
        };
        level.explode(this, this.damageSources().source(DamageTypes.FIREBALL, this, shooter), friendly,
                this.getX(), this.getY(), this.getZ(), power, griefing,
                griefing ? Level.ExplosionInteraction.MOB : Level.ExplosionInteraction.NONE);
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
