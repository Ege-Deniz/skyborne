package dev.skyborne.entity;

import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** A woolly ball in the air. It bounces a few times and then it's just lying there, and whoever wants it can have it. */
public class BallEntity extends ThrowableItemProjectile {
    /** On the screen only: which way it was last going. */
    public float heading;

    public BallEntity(EntityType<? extends BallEntity> type, Level level) {
        super(type, level);
    }

    public BallEntity(Level level, LivingEntity thrower, ItemStack stack) {
        super(ModEntities.BALL.get(), thrower, level, stack);
    }

    @Override
    protected Item getDefaultItem() {
        return ModItems.BALL.get();
    }

    @Override
    protected double getDefaultGravity() {
        return 0.045;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel level && this.isAlive() && (this.tickCount > 400 || this.isInWater() && this.getDeltaMovement().length() < 0.08)) this.settle(level);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        Vec3 v = this.getDeltaMovement();
        Direction face = hit.getDirection();
        Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        double into = v.dot(n);
        Vec3 along = v.subtract(n.scale(into));
        Vec3 off = along.scale(0.7).subtract(n.scale(into * 0.52));
        Vec3 at = hit.getLocation().add(n.scale(0.06));
        this.setPos(at.x, at.y, at.z);
        this.setDeltaMovement(off);
        if (Math.abs(into) > 0.14) this.playSound(ModSounds.BALL.get(), (float) Math.min(0.9, 0.25 + Math.abs(into) * 0.7), 0.9F + this.random.nextFloat() * 0.25F);
        if (this.level() instanceof ServerLevel level && face == Direction.UP && off.length() < 0.16) this.settle(level);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (!(this.level() instanceof ServerLevel level)) return;
        if (hit.getEntity() instanceof DragonEntity d && d.fetch().snap(level, this)) return;
        Vec3 v = this.getDeltaMovement();
        this.setDeltaMovement(-v.x * 0.3, Math.abs(v.y) * 0.3 + 0.12, -v.z * 0.3);
        this.playSound(ModSounds.BALL.get(), 0.7F, 1.2F);
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        // not back into whoever just threw it, and not into anybody it has already bounced off
        return super.canHitEntity(target) && (target != this.getOwner() || this.tickCount > 12) && !(target instanceof DragonEntity d && d.isCarried());
    }

    private void settle(ServerLevel level) {
        ItemEntity item = new ItemEntity(level, this.getX(), this.getY() + 0.05, this.getZ(), this.getItem());
        item.setDeltaMovement(this.getDeltaMovement().multiply(0.6, 0, 0.6));
        item.setPickUpDelay(8);
        level.addFreshEntity(item);
        this.discard();
    }
}
