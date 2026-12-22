package dev.skyborne.entity;

import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** A net in the air. On a dragon it drags at the wings until it is rolled off; on anything else it just holds on. */
public class NetEntity extends ThrowableItemProjectile {
    private boolean caught;

    public NetEntity(EntityType<? extends NetEntity> type, Level level) {
        super(type, level);
    }

    public NetEntity(Level level, LivingEntity thrower, ItemStack stack) {
        super(ModEntities.NET.get(), thrower, level, stack);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.NET.get();
    }

    @Override
    protected double getDefaultGravity() {
        return 0.02;
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        Entity thrower = this.getOwner();
        if (thrower instanceof TrapperEntity && target instanceof TrapperEntity) return false;
        if (thrower != null && (target == thrower.getVehicle() || target.hasPassenger(thrower))) return false;
        if (target instanceof DragonEntity d && d.getKeeper() != null) return false;
        if (target instanceof DragonEntity d && thrower instanceof LivingEntity owner && d.isTame() && d.isOwnedBy(owner)) return false;
        return super.canHitEntity(target);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (!(this.level() instanceof ServerLevel level)) return;
        Entity e = hit.getEntity();
        if (e.getVehicle() instanceof DragonEntity mount) e = mount; // it goes over both of you
        if (e instanceof DragonEntity d) {
            if (d.isRoped()) return;
            d.net(90);
            this.caught = true;
        } else if (e instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 110, 5));
            living.setDeltaMovement(0, Math.min(0, living.getDeltaMovement().y), 0);
            living.needsSync = true;
            if (living instanceof TrapperEntity t) t.tangled(this.getOwner());
            this.caught = true;
        }
        level.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY(), this.getZ(), 12, 0.6, 0.4, 0.6, 0.1);
        this.playSound(ModSounds.NET.get(), 1.0F, 0.7F);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (this.level() instanceof ServerLevel level && this.random.nextInt(3) != 0) this.spawnAtLocation(level, new ItemStack(ModItems.NET.get()));
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!this.level().isClientSide()) this.discard();
    }
}
