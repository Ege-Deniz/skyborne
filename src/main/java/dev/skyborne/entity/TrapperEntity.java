package dev.skyborne.entity;

import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;

/**
 * Somebody who catches dragons for a living. They throw nets, at you and at whatever you're riding, and they're no good at
 * anything else: hurt one badly enough and it drops everything and runs for it. Nobody has to die over this.
 */
public class TrapperEntity extends PathfinderMob {
    /** The look of whoever is in charge; the ones below it are everybody else. */
    public static final int CAPTAIN = 3;
    private static final EntityDataAccessor<Byte> DATA_LOOK = SynchedEntityData.defineId(TrapperEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_GAVE_UP = SynchedEntityData.defineId(TrapperEntity.class, EntityDataSerializers.BOOLEAN);
    private int fleeing, shoutIn;

    public TrapperEntity(EntityType<? extends TrapperEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.MOVEMENT_SPEED, 0.29).add(Attributes.ATTACK_DAMAGE, 3).add(Attributes.FOLLOW_RANGE, 46);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LOOK, (byte) 0);
        builder.define(DATA_GAVE_UP, false);
    }

    public int getLook() {
        return this.entityData.get(DATA_LOOK);
    }

    public void setLook(int look) {
        this.entityData.set(DATA_LOOK, (byte) look);
        this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.NET.get()));
        this.setDropChance(EquipmentSlot.MAINHAND, 0F);
        if (look == CAPTAIN) {
            this.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SPYGLASS));
            this.setDropChance(EquipmentSlot.OFFHAND, 0F);
            this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            this.setHealth(40);
        }
    }

    public boolean gaveUp() {
        return this.entityData.get(DATA_GAVE_UP);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new RunForIt());
        this.goalSelector.addGoal(2, new ThrowNets());
        this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.1, false) {
            @Override
            public boolean canUse() {
                return !TrapperEntity.this.gaveUp() && TrapperEntity.this.close() && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return !TrapperEntity.this.gaveUp() && TrapperEntity.this.close() && super.canContinueToUse();
            }
        });
        this.goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 0.9));
        this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
        // they notice you when you walk in on them, but a dragon overhead they notice from a long way off
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, (p, level) ->
                !this.gaveUp() && this.distanceToSqr(p) < (p.getVehicle() instanceof DragonEntity ? 44 * 44 : p.isShiftKeyDown() ? 7 * 7 : 16 * 16)));
    }

    private boolean close() {
        LivingEntity t = this.getTarget();
        return t != null && !t.isPassenger() && this.distanceToSqr(t) < 5 * 5;
    }

    /** You threw one of their own nets at them. */
    public void tangled(@Nullable Entity by) {
        if (by instanceof Player p) this.say(p, "tangled", 2);
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        LivingEntity before = this.getTarget();
        super.setTarget(target);
        if (before == null && target instanceof Player p && !this.gaveUp() && this.shoutIn <= 0) {
            this.shoutIn = 200;
            this.say(p, p.getVehicle() instanceof DragonEntity ? "rider" : "spotted", 3);
            if (this.getLook() == CAPTAIN) this.playSound(ModSounds.HORN.get(), 3.0F, 0.75F);
        }
    }

    /** What they say goes over your hotbar, once in a while, and that's all the dialogue there is. */
    private void say(Player p, String what, int variants) {
        if (this.level().isClientSide()) return;
        p.sendOverlayMessage(Component.literal("“").append(Component.translatable("trapper.skyborne." + what + "." + this.random.nextInt(variants))).append("”").withStyle(ChatFormatting.GRAY));
        this.playSound(ModSounds.MURMUR.get(), 1.4F, this.getVoicePitch());
    }

    @Override
    public float getVoicePitch() {
        return (this.getLook() == CAPTAIN ? 0.6F : 0.72F + this.getLook() * 0.06F) + this.random.nextFloat() * 0.06F;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.shoutIn > 0) this.shoutIn--;
        if (this.level() instanceof ServerLevel level && this.gaveUp() && ++this.fleeing > 20 * 12 && level.getNearestPlayer(this, 24) == null) {
            level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + 1, this.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
            this.discard();
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (source.getEntity() instanceof TrapperEntity) return false;
        // whatever would have finished it off makes it give up instead
        if (!this.gaveUp() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && this.getHealth() - damage <= this.getMaxHealth() * 0.3F) {
            damage = Math.max(0.5F, Math.min(damage, this.getHealth() - 3));
            boolean hurt = super.hurtServer(level, source, damage);
            this.giveUp(level, source.getEntity());
            return hurt;
        }
        return super.hurtServer(level, source, damage);
    }

    private void giveUp(ServerLevel level, @Nullable Entity to) {
        this.entityData.set(DATA_GAVE_UP, true);
        this.setTarget(null);
        this.getNavigation().stop();
        this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        this.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        this.drop(level, ModItems.NET.get(), 1 + this.random.nextInt(2));
        this.drop(level, Items.LEATHER, 1 + this.random.nextInt(3));
        this.drop(level, Items.STRING, 1 + this.random.nextInt(4));
        if (this.getLook() == CAPTAIN) {
            this.drop(level, Items.SPYGLASS, 1);
            this.drop(level, Items.EMERALD, 4 + this.random.nextInt(5));
        } else if (this.random.nextInt(3) == 0) this.drop(level, Items.EMERALD, 1);
        Player p = to instanceof Player direct ? direct : to instanceof DragonEntity d && d.getOwner() instanceof Player owner ? owner : level.getNearestPlayer(this, 24);
        if (p != null) this.say(p, this.getLook() == CAPTAIN ? "captain_gives_up" : "gives_up", this.getLook() == CAPTAIN ? 1 : 4);
    }

    private void drop(ServerLevel level, Item item, int n) {
        this.spawnAtLocation(level, new ItemStack(item, n));
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PLAYER_DEATH;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("Look", this.getLook());
        output.putBoolean("GaveUp", this.gaveUp());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.entityData.set(DATA_LOOK, (byte) input.getIntOr("Look", 0));
        this.entityData.set(DATA_GAVE_UP, input.getBooleanOr("GaveUp", false));
    }

    // ================================================================ what they do all day

    /** Stand, aim at where it's going to be, throw. */
    private class ThrowNets extends Goal {
        private int wind;

        ThrowNets() {
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = TrapperEntity.this.getTarget();
            return t != null && t.isAlive() && !TrapperEntity.this.gaveUp() && !TrapperEntity.this.close();
        }

        @Override
        public void start() {
            this.wind = 30 + TrapperEntity.this.random.nextInt(30);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            TrapperEntity me = TrapperEntity.this;
            LivingEntity t = me.getTarget();
            if (t == null) return;
            Entity aim = t.getVehicle() != null ? t.getVehicle() : t;
            me.getLookControl().setLookAt(aim, 30F, 60F);
            boolean flying = t.getVehicle() instanceof DragonEntity;
            double d = me.distanceTo(aim), reach = flying ? 40 : 14;
            boolean sees = me.getSensing().hasLineOfSight(aim);
            if (sees && d < reach) me.getNavigation().stop();
            else me.getNavigation().moveTo(t, 1.0);
            // no point in throwing another while the last one is still on it
            boolean busy = aim instanceof DragonEntity dragon && dragon.isNetted() || t.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS);
            if (!sees || d > reach || busy || --this.wind > 0) return;
            this.wind = 60 + me.random.nextInt(50) - (me.getLook() == CAPTAIN ? 25 : 0);
            this.launch(aim, d);
        }

        private void launch(Entity aim, double d) {
            TrapperEntity me = TrapperEntity.this;
            if (!(me.level() instanceof ServerLevel level)) return;
            NetEntity thrown = new NetEntity(level, me, new ItemStack(ModItems.NET.get()));
            float speed = 1.75F;
            double t = d / speed;
            Vec3 lead = aim.position().add(0, aim.getBbHeight() * 0.5, 0).add(aim.getKnownMovement().scale(t * 0.85));
            Vec3 to = lead.subtract(thrown.position());
            thrown.shoot(to.x, to.y + 0.01 * t * t, to.z, speed, me.getLook() == CAPTAIN ? 2F : 5F);
            level.addFreshEntity(thrown);
            me.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            me.playSound(ModSounds.NET.get(), 1.5F, 0.9F + me.random.nextFloat() * 0.2F);
        }
    }

    private class RunForIt extends Goal {
        RunForIt() {
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return TrapperEntity.this.gaveUp();
        }

        @Override
        public void tick() {
            TrapperEntity me = TrapperEntity.this;
            if (!me.getNavigation().isDone()) return;
            Player p = me.level().getNearestPlayer(me, 40);
            Vec3 away = p == null ? DefaultRandomPos.getPos(me, 16, 7) : DefaultRandomPos.getPosAway(me, 18, 7, p.position());
            if (away != null) me.getNavigation().moveTo(away.x, away.y, away.z, 1.45);
        }
    }
}
