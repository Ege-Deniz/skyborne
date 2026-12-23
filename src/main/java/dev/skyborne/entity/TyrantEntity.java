package dev.skyborne.entity;

import java.util.List;
import java.util.UUID;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.world.Hollow;
import dev.skyborne.world.HollowRealm;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The Tyrant. The largest thing in the Hollow, and the reason nothing else will live there. It is a dragon; somebody chained
 * it when it was small, and it grew, and the collar didn't.
 *
 * It has no health bar. You can tell how it's going by looking at it: plates come off, light shows through the cracks, it
 * flies worse. It breathes in for two seconds before it breathes out, and with its head up like that its throat is open.
 * When it can't fight any more it comes down on the shore, and what happens then is up to you.
 */
public class TyrantEntity extends Mob implements GeoEntity {
    public enum State { SLEEP, WAKE, CIRCLE, INHALE, BREATHE, CHARGE, GALE, STAGGER, FALL, DOWN, FREE, LEAD, REST, STIR, RISE }

    private static final State[] STATES = State.values();
    private static final EntityDataAccessor<Byte> DATA_STATE = SynchedEntityData.defineId(TyrantEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_CRACKS = SynchedEntityData.defineId(TyrantEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_CHAINS = SynchedEntityData.defineId(TyrantEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Vector3fc> DATA_AIM = SynchedEntityData.defineId(TyrantEntity.class, EntityDataSerializers.VECTOR3);
    /** How the ground it's lying on rises: towards its head, and towards its right. */
    private static final EntityDataAccessor<Vector3fc> DATA_SLOPE = SynchedEntityData.defineId(TyrantEntity.class, EntityDataSerializers.VECTOR3);

    private static final RawAnimation SLEEP = loop("sleep"), FLY = loop("fly"), GLIDE = loop("glide"), HOVER = loop("hover"), DIVE = loop("dive"), INHALE = loop("inhale"),
            BREATHE = loop("breathe"), STAGGER = loop("stagger"), DOWN = loop("down"), IDLE = loop("idle"),
            EYES_SHUT = loop("eyes_shut"), EYES_HALF = loop("eyes_half"), BLINK = loop("blink");
    /** How long one breath reaches, and how wide it is (the cosine of half of it). */
    private static final double REACH = 52, WIDTH = 0.955;
    /** How far out it circles. The wings only just clear the crystal. */
    private static final double RING = 43;

    /** While this is in the future the music is the Tyrant's. Client only. */
    public static long clientFightUntil;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    private final Part head, neck, chest, hips, tail1, tail2, wingL, wingR;
    private final Part[] parts;
    private int time, hurtRest, alone, nextMove = 120;
    private double orbit, orbitWay = 1;
    private boolean helpCame;
    private Vec3 velocity = Vec3.ZERO, dash = Vec3.ZERO;

    public TyrantEntity(EntityType<? extends TyrantEntity> type, Level level) {
        super(type, level);
        this.head = new Part(this, true, 5.0F, 4.4F);
        this.neck = new Part(this, false, 4.0F, 4.0F);
        this.chest = new Part(this, false, 9.0F, 7.5F);
        this.hips = new Part(this, false, 7.5F, 6.0F);
        this.tail1 = new Part(this, false, 4.5F, 4.0F);
        this.tail2 = new Part(this, false, 3.5F, 3.0F);
        this.wingL = new Part(this, false, 9.0F, 2.5F);
        this.wingR = new Part(this, false, 9.0F, 2.5F);
        this.parts = new Part[] {this.head, this.neck, this.chest, this.hips, this.tail1, this.tail2, this.wingL, this.wingR};
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    private static RawAnimation loop(String name) {
        return RawAnimation.begin().thenLoop("animation.dragon." + name);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 300).add(Attributes.FOLLOW_RANGE, 200).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 3);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_STATE, (byte) 0);
        builder.define(DATA_CRACKS, (byte) 0);
        builder.define(DATA_CHAINS, (byte) 3);
        builder.define(DATA_AIM, new Vector3f(0, 0, 1));
        builder.define(DATA_SLOPE, new Vector3f());
    }

    public State state() {
        return STATES[Math.floorMod(this.entityData.get(DATA_STATE), STATES.length)];
    }

    /** 0 to 3: how much of the armour has gone. */
    public int cracks() {
        return this.entityData.get(DATA_CRACKS);
    }

    public int chains() {
        return this.entityData.get(DATA_CHAINS);
    }

    private void go(State s) {
        this.entityData.set(DATA_STATE, (byte) s.ordinal());
        this.time = 0;
    }

    public boolean isFighting() {
        State s = this.state();
        return s != State.SLEEP && s.ordinal() < State.FALL.ordinal();
    }

    public static @Nullable TyrantEntity find(ServerLevel level) {
        List<? extends TyrantEntity> all = level.getEntities(ModEntities.TYRANT.get(), e -> !e.isRemoved());
        return all.isEmpty() ? null : all.getFirst();
    }

    public static boolean isAwake(ServerLevel level) {
        TyrantEntity t = find(level);
        return t != null && t.isFighting();
    }

    // ================================================================ every tick

    /** It isn't a mob that walks about, so none of what a mob normally does applies to it. */
    @Override
    public void aiStep() {
        this.time++;
        if (this.level() instanceof ServerLevel level) this.think(level);
        else this.look();
        this.yBodyRot = this.yHeadRot = this.getYRot();
        this.yBodyRotO = this.yHeadRotO = this.yRotO;
        this.placeParts();
    }

    /** Where everything is in each pose, measured off the model (tools/gen_giants.py), so that what you hit is what you see. */
    private void placeParts() {
        State s = this.state();
        boolean abed = s == State.SLEEP || s == State.REST || s == State.STIR;
        boolean low = abed || s == State.DOWN, spread = !abed;
        Vec3 f = Vec3.directionFromRotation(low ? 0 : this.getXRot() * 0.7F, this.getYRot()), r = new Vec3(-f.z, 0, f.x).normalize();
        double ahead = 18, up = 4.8, neckAhead = 9.7, neckUp = 4.7;
        switch (s) {
            case SLEEP, DOWN, REST, STIR -> {
                ahead = 17.5;
                up = 0;
                neckUp = 0.3;
            }
            case INHALE -> { // reared back with its throat open
                ahead = 9;
                up = 19.6;
                neckAhead = 6.8;
                neckUp = 10.4;
            }
            case BREATHE -> up = 6.8;
            case STAGGER -> {
                ahead = 16;
                up = -1.2;
                neckUp = 3;
            }
            case WAKE, GALE, FREE, RISE -> {
                ahead = 17;
                up = 9;
                neckUp = 6.8;
            }
            default -> {}
        }
        this.place(this.head, f, r, ahead, 0, up);
        this.place(this.neck, f, r, neckAhead, 0, neckUp);
        this.place(this.chest, f, r, 2.5, 0, low ? 0 : 2.3);
        this.place(this.hips, f, r, -3, 0, low ? 0 : 2.5);
        this.place(this.tail1, f, r, -9, 0, low ? 0.6 : 3.5);
        this.place(this.tail2, f, r, -16.5, 0, low ? 1 : 4);
        this.place(this.wingR, f, r, spread ? 1 : -1, spread ? 14.5 : 4.5, low ? spread ? 1 : 7 : 8);
        this.place(this.wingL, f, r, spread ? 1 : -1, spread ? -14.5 : -4.5, low ? spread ? 1 : 7 : 8);
    }

    private void place(Part part, Vec3 f, Vec3 r, double ahead, double side, double up) {
        Vector3fc slope = this.entityData.get(DATA_SLOPE);
        Vec3 at = this.position().add(f.scale(ahead)).add(r.scale(side)).add(0, up + slope.x() * ahead + slope.y() * side, 0);
        part.setOldPosAndRot();
        part.setPos(at.x, at.y, at.z);
    }

    public Vec3 mouth() {
        Vec3 f = Vec3.directionFromRotation(0, this.getYRot());
        boolean up = this.state() == State.INHALE;
        return this.head.getBoundingBox().getCenter().add(f.scale(up ? 1.4 : 3.4)).add(0, up ? 2.4 : -0.4, 0);
    }

    private void think(ServerLevel level) {
        if (this.hurtRest > 0) this.hurtRest--;
        // there is only one of it, even if two pieces of the world each remember one
        if (this.tickCount % 40 == 5 && !level.getEntities(ModEntities.TYRANT.get(), e -> e != this && !e.isRemoved() && e.getId() < this.getId()).isEmpty()) {
            this.discard();
            return;
        }
        if (this.state() == State.SLEEP && HollowRealm.isFree(level)) {
            this.discard();
            return;
        }
        ServerPlayer prey = this.prey(level);
        if (this.isFighting()) {
            this.alone = prey == null ? this.alone + 1 : 0;
            if (this.alone > 200) { // nobody left to be angry at
                this.setHealth(this.getMaxHealth());
                this.entityData.set(DATA_CRACKS, (byte) 0);
                this.helpCame = false;
                Vec3 lair = this.lair();
                this.snapTo(lair.x, lair.y, lair.z, Hollow.LAIR_YAW, 0F);
                this.velocity = Vec3.ZERO;
                this.go(State.SLEEP);
                return;
            }
        }
        switch (this.state()) {
            case SLEEP -> this.sleep(level);
            case WAKE -> this.wake(level);
            case CIRCLE -> this.circle(level, prey);
            case INHALE -> this.inhale(level, prey);
            case BREATHE -> this.breathe(level, prey);
            case CHARGE -> this.charge(level, prey);
            case GALE -> this.gale(level, prey);
            case STAGGER -> this.stagger(level);
            case FALL -> this.fall(level);
            case DOWN -> this.down(level);
            case FREE -> this.leave(level);
            case LEAD -> {
                if (this.caller != null) this.callOn(level, this.caller);
                else if (this.passing != null) this.goOver(level, this.passing);
                else this.goInFront(level);
            }
            case REST -> this.restHere(level);
            case STIR -> this.stir(level);
            case RISE -> this.getUp(level);
        }
    }

    private @Nullable ServerPlayer prey(ServerLevel level) {
        ServerPlayer best = null;
        double d = 170 * 170;
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            double e = p.distanceToSqr(this);
            if (e < d) {
                d = e;
                best = p;
            }
        }
        return best;
    }

    private Vec3 lair() {
        return new Vec3(Hollow.LAIR_X + 0.5, HollowRealm.lairHeight(), Hollow.LAIR_Z + 0.5);
    }

    // ================================================================ moving something this big

    private void drift(Vec3 want, double how) {
        this.velocity = this.velocity.lerp(want, how);
        this.setDeltaMovement(this.velocity);
        this.setPos(this.position().add(this.velocity));
    }

    private void fly(Vec3 to, double speed, double how) {
        Vec3 d = to.subtract(this.position());
        double len = d.length();
        this.drift(len < 0.01 ? Vec3.ZERO : d.scale(Math.min(speed, len * 0.12) / len), how);
    }

    private void turn(Vec3 dir, float rate) {
        if (dir.horizontalDistanceSqr() > 1.0E-4) {
            this.setYRot(Mth.approachDegrees(this.getYRot(), (float) Math.toDegrees(Math.atan2(-dir.x, dir.z)), rate));
        }
        float pitch = (float) -Math.toDegrees(Math.atan2(dir.y, Math.max(0.05, dir.horizontalDistance())));
        this.setXRot(Mth.approach(this.getXRot(), Mth.clamp(pitch, -40, 50), 2.0F));
    }

    private void level_(float rate) {
        this.setXRot(Mth.approach(this.getXRot(), 0, rate));
    }

    private void noise(ServerLevel level, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, this.head.getX(), this.head.getY(), this.head.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
    }

    // ================================================================ asleep

    private void sleep(ServerLevel level) {
        this.velocity = Vec3.ZERO;
        if (this.time % 110 == 60) this.noise(level, ModSounds.TYRANT_BREATHE.get(), 3.0F, 0.9F + this.random.nextFloat() * 0.1F);
        if (this.time % 5 != 0 || this.time < 60) return;
        // you can creep right up to it, if you creep
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative() || !p.isAlive()) continue;
            double d = p.distanceTo(this);
            if (d < 9 && !p.isShiftKeyDown() || d < 19 && (p.isSprinting() || p.getVehicle() instanceof DragonEntity)) {
                this.rouse(level);
                return;
            }
        }
    }

    private void rouse(ServerLevel level) {
        this.go(State.WAKE);
        this.orbit = Math.atan2(this.getZ(), this.getX());
        this.nextMove = 160;
        this.helpCame = false;
        for (ServerPlayer p : level.players()) p.sendSystemMessage(Component.translatable("journey.skyborne.tyrant_wakes").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    private void wake(ServerLevel level) {
        if (this.time == 34) {
            this.triggerAnim("action", "roar");
            this.noise(level, ModSounds.TYRANT_ROAR.get(), 10.0F, 0.9F);
        }
        if (this.time == 58) { // three chains held it to the shore; now they don't
            this.noise(level, SoundEvents.IRON_GOLEM_REPAIR, 5.0F, 0.5F);
            for (int i = 0; i < 3; i++) {
                double a = i * 2.1;
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_CHAIN.defaultBlockState()), this.getX() + Math.cos(a) * 5, this.getY() + 1, this.getZ() + Math.sin(a) * 5, 60, 1, 0.6, 1, 0.3);
            }
        }
        if (this.time > 92) this.drift(new Vec3(0, 0.55, 0), 0.05); // it finishes what it was saying first
        if (this.time > 148) this.go(State.CIRCLE);
    }

    // ================================================================ the fight

    private double pace() {
        return 0.78 + this.cracks() * 0.07;
    }

    private void circle(ServerLevel level, @Nullable ServerPlayer prey) {
        double height = 98 + Math.sin(this.tickCount * 0.011) * 15;
        if (prey != null) height = Mth.lerp(0.45, height, Mth.clamp(prey.getY(), 74, 150));
        this.orbit += this.orbitWay * this.pace() / RING;
        Vec3 ahead = new Vec3(Math.cos(this.orbit + this.orbitWay * 0.32) * RING, height, Math.sin(this.orbit + this.orbitWay * 0.32) * RING);
        Vec3 d = ahead.subtract(this.position());
        this.drift(d.normalize().scale(this.pace() + Math.max(0, d.length() - 20) * 0.01), 0.05);
        // if it has been knocked off its line, let the line come to it
        double real = Math.atan2(this.getZ(), this.getX()), off = Mth.wrapDegrees((float) Math.toDegrees(this.orbit - real));
        if (Math.abs(off) > 40) this.orbit = real;
        this.turn(this.velocity, 3.2F);
        if (prey == null || --this.nextMove > 0) return;
        double far = this.distanceTo(prey);
        int roll = this.random.nextInt(10);
        if (far < 26 && roll < 5) this.go(State.GALE);
        else if (roll < 3 && far < 80) this.go(State.CHARGE);
        else if (far < 70) this.go(State.INHALE);
        else {
            this.nextMove = 30;
            if (this.random.nextInt(3) == 0) this.orbitWay = -this.orbitWay;
            return;
        }
        if (this.state() == State.INHALE) this.noise(level, ModSounds.TYRANT_INHALE.get(), 9.0F, 0.92F + this.cracks() * 0.05F);
        else this.noise(level, ModSounds.TYRANT_ROAR.get(), 6.0F, 1.1F);
    }

    private void rest() {
        this.nextMove = 90 + this.random.nextInt(70) - this.cracks() * 14;
        this.go(State.CIRCLE);
    }

    /** Head up, throat open. This is the moment. */
    private void inhale(ServerLevel level, @Nullable ServerPlayer prey) {
        this.drift(new Vec3(0, Math.sin(this.time * 0.2) * 0.05, 0), 0.08);
        this.level_(2);
        if (prey != null) {
            Vec3 to = this.aimPoint(prey).subtract(this.mouth());
            this.turn(to.multiply(1, 0, 1), 3.4F);
            this.setXRot(Mth.approach(this.getXRot(), 0, 3));
            this.aim(to.normalize(), 1);
        }
        if (this.time >= 46 - this.cracks() * 4) {
            this.go(State.BREATHE);
            this.noise(level, ModSounds.TYRANT_ROAR.get(), 8.0F, 0.75F);
            this.noise(level, SoundEvents.ENDER_DRAGON_SHOOT, 6.0F, 0.5F);
        }
    }

    private Vec3 aimPoint(ServerPlayer p) {
        Entity body = p.getRootVehicle();
        return body.position().add(0, body.getBbHeight() * 0.5, 0);
    }

    private void aim(Vec3 dir, double how) {
        Vector3fc now = this.entityData.get(DATA_AIM);
        Vec3 v = new Vec3(now.x(), now.y(), now.z()).lerp(dir, how).normalize();
        this.entityData.set(DATA_AIM, v.toVector3f());
    }

    public Vec3 aim() {
        Vector3fc a = this.entityData.get(DATA_AIM);
        return new Vec3(a.x(), a.y(), a.z());
    }

    /** It follows you with it, but slower than you can fly. */
    private void breathe(ServerLevel level, @Nullable ServerPlayer prey) {
        this.drift(new Vec3(0, 0.02, 0), 0.08);
        if (prey != null) {
            this.aim(this.aimPoint(prey).subtract(this.mouth()).normalize(), 0.05 + this.cracks() * 0.008);
            this.turn(this.aim().multiply(1, 0, 1), 3.0F);
        }
        this.setXRot(Mth.approach(this.getXRot(), 0, 3));
        if (this.time % 5 == 0) this.scorch(level);
        if (this.time > 58) this.rest();
    }

    private void scorch(ServerLevel level) {
        Vec3 from = this.mouth(), dir = this.aim();
        AABB box = new AABB(from, from.add(dir.scale(REACH))).inflate(9);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this && e.isAlive())) {
            if (e instanceof DragonEntity d && d.livesInHollow() || e instanceof DragonEntity ally && ally.isAlly()) continue;
            Vec3 to = e.getBoundingBox().getCenter().subtract(from);
            double len = to.length();
            if (len > REACH || len > 4 && to.scale(1 / len).dot(dir) < WIDTH) continue;
            if (level.clip(new ClipContext(from, e.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS) continue;
            if (e.hurtServer(level, this.damageSources().mobAttack(this), 4.0F)) e.igniteForSeconds(2);
        }
    }

    /** It pulls up, it looks at you, and then all of it comes at you at once. */
    private void charge(ServerLevel level, @Nullable ServerPlayer prey) {
        if (this.time < 26) {
            this.drift(new Vec3(0, 0.18, 0), 0.08);
            if (prey != null) {
                Vec3 to = this.aimPoint(prey).add(prey.getRootVehicle().getKnownMovement().scale(9)).subtract(this.position().add(0, 4, 0));
                this.dash = to.normalize();
                this.turn(to, 4.5F);
            }
            return;
        }
        if (this.time == 26) this.noise(level, SoundEvents.ENDER_DRAGON_FLAP, 8.0F, 0.5F);
        double depth = this.position().horizontalDistance();
        boolean room = depth < 96 && this.getY() > Hollow.LAKE + 8;
        this.drift(this.dash.scale(room ? 1.9 : 0.6), 0.16);
        this.turn(this.velocity, 5F);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.head.getBoundingBox().minmax(this.chest.getBoundingBox()).inflate(1), e -> e != this && e.isAlive())) {
            if (e instanceof DragonEntity d && (d.livesInHollow() || d.isAlly())) continue;
            if (e.hurtServer(level, this.damageSources().mobAttack(this), 8.0F)) this.shove(e, this.velocity.normalize().scale(1.5).add(0, 0.5, 0));
        }
        if (this.time > 66 || !room && this.time > 40) this.rest();
    }

    private void gale(ServerLevel level, @Nullable ServerPlayer prey) {
        this.drift(new Vec3(0, 0.1, 0), 0.08);
        this.level_(2);
        if (prey != null) this.turn(this.aimPoint(prey).subtract(this.position()).multiply(1, 0, 1), 5F);
        if (this.time % 14 == 8) {
            this.noise(level, SoundEvents.ENDER_DRAGON_FLAP, 8.0F, 0.6F);
            Vec3 c = this.chest.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.CLOUD, true, true, c.x, c.y - 2, c.z, 90, 7, 2, 7, 0.5);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(38), e -> e != this && e.isAlive() && !e.isPassenger())) {
                Vec3 away = e.position().subtract(c);
                double d = away.length();
                if (d > 40) continue;
                this.shove(e, away.normalize().scale(1.25 * (1 - d / 48)).add(0, -0.12, 0));
            }
        }
        if (this.time > 54) this.rest();
    }

    /** A dragon somebody is steering only moves when their own screen says so, so tell it. */
    private void shove(Entity e, Vec3 push) {
        Entity body = e.getRootVehicle();
        Vec3 v = body.getKnownMovement().add(push);
        if (body.getControllingPassenger() instanceof ServerPlayer rider) {
            Vec3 before = body.getDeltaMovement();
            body.setDeltaMovement(v);
            rider.connection.send(new ClientboundSetEntityMotionPacket(body));
            body.setDeltaMovement(before);
        } else {
            body.setDeltaMovement(v);
            body.needsSync = true;
        }
    }

    private void stagger(ServerLevel level) {
        double down = this.getY() > Hollow.LAKE + 16 ? -0.34 : 0;
        this.drift(new Vec3(0, this.time < 50 ? down : 0.3, 0), 0.07);
        this.setYRot(this.getYRot() + 1.1F);
        this.level_(2);
        if (this.time % 6 == 0) {
            Vec3 c = this.head.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.LARGE_SMOKE, true, true, c.x, c.y, c.z, 8, 1, 1, 1, 0.03);
        }
        if (this.time > 78) this.rest();
    }

    // ================================================================ being hit

    private boolean struck(ServerLevel level, DamageSource source, float damage) {
        State s = this.state();
        if (s == State.SLEEP) {
            this.rouse(level);
            return true;
        }
        if (!this.isFighting() || s == State.WAKE || this.hurtRest > 0) return false;
        this.hurtRest = 7;
        Entity by = source.getEntity(), what = source.getDirectEntity();
        boolean wild = by instanceof DragonEntity d && !d.isTame();
        Vec3 at = what != null ? what.position() : this.chest.position();
        boolean face = at.distanceToSqr(this.head.getBoundingBox().getCenter()) < 6.5 * 6.5;
        float hit = Math.min(damage, 14) * (wild ? 0.25F : 0.55F);
        if (s == State.INHALE && face && !wild) {
            hit = 27;
            this.go(State.STAGGER);
            this.noise(level, ModSounds.TYRANT_ROAR.get(), 9.0F, 1.35F);
            level.sendParticles(ParticleTypes.EXPLOSION, true, true, at.x, at.y, at.z, 6, 1.5, 1.5, 1.5, 0);
        } else if (s == State.STAGGER) hit = Math.min(damage, 16) * 1.1F;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLACKSTONE.defaultBlockState()), true, true, at.x, at.y, at.z, 24, 1, 1, 1, 0.2);
        this.noise(level, SoundEvents.IRON_GOLEM_HURT, 4.0F, 0.5F);
        this.setHealth(Math.max(1, this.getHealth() - hit));
        int cracks = this.getHealth() > 225 ? 0 : this.getHealth() > 140 ? 1 : this.getHealth() > 65 ? 2 : 3;
        if (cracks > this.cracks()) {
            this.entityData.set(DATA_CRACKS, (byte) cracks);
            Vec3 c = this.chest.getBoundingBox().getCenter();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLACKSTONE.defaultBlockState()), true, true, c.x, c.y, c.z, 200, 4, 3, 4, 0.4);
            this.noise(level, SoundEvents.IRON_GOLEM_DAMAGE, 8.0F, 0.5F);
        }
        if (this.getHealth() <= 1) {
            this.go(State.FALL);
            this.triggerAnim("action", "roar_air");
            this.noise(level, ModSounds.TYRANT_ROAR.get(), 10.0F, 0.6F);
        } else if (cracks >= 2 && !this.helpCame) this.help(level);
        return true;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, damage);
        return this.state() != State.LEAD && this.struck(level, source, damage);
    }

    /** You cut them loose, and they went. This is where they went. */
    private void help(ServerLevel level) {
        this.helpCame = true;
        int n = 0;
        for (ServerPlayer p : level.players()) {
            int friends = Math.min(5, Journey.freed(p));
            for (int i = 0; i < friends && n < 8; i++, n++) {
                DragonEntity d = Journey.recall(level, p, i);
                if (d == null) continue;
                double a = n * 2.4;
                Vec3 at = new Vec3(Hollow.SHAFT_X + Math.cos(a) * 6, 206 + n * 4, Hollow.SHAFT_Z + Math.sin(a) * 6);
                d.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(Math.atan2(at.x, -at.z)), 0F);
                level.addFreshEntity(d);
                d.fightBeside(this, a);
                level.playSound(null, at.x, at.y, at.z, d.roarSound(), SoundSource.NEUTRAL, 9.0F, d.getVoicePitch());
            }
            if (friends > 0) p.sendSystemMessage(Component.translatable("journey.skyborne.they_came").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
        }
    }

    // ================================================================ after

    private void fall(ServerLevel level) {
        Vec3 lair = this.lair(), d = lair.subtract(this.position());
        double flat = d.horizontalDistance();
        this.fly(flat > 14 ? lair.add(0, Math.min(30, flat * 0.5), 0) : lair, 0.95, 0.06);
        if (flat > 6) this.turn(d.multiply(1, 0.4, 1), 4F);
        else {
            this.setYRot(Mth.approachDegrees(this.getYRot(), Hollow.LAIR_YAW, 4F));
            this.level_(3);
        }
        if (this.time % 4 == 0) {
            Vec3 c = this.chest.getBoundingBox().getCenter();
            level.sendParticles(ParticleTypes.LARGE_SMOKE, true, true, c.x, c.y, c.z, 14, 3, 2, 3, 0.02);
        }
        if (d.lengthSqr() > 1.2 && this.time < 400) return;
        this.snapTo(lair.x, lair.y, lair.z, Hollow.LAIR_YAW, 0F);
        this.velocity = Vec3.ZERO;
        this.setDeltaMovement(Vec3.ZERO);
        this.go(State.DOWN);
        this.noise(level, SoundEvents.GENERIC_EXPLODE.value(), 5.0F, 0.5F);
        level.sendParticles(ParticleTypes.CLOUD, true, true, lair.x, lair.y + 0.5, lair.z, 160, 8, 0.5, 8, 0.15);
        for (ServerPlayer p : level.players()) p.sendSystemMessage(Component.translatable("journey.skyborne.tyrant_down").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    private void down(ServerLevel level) {
        if (this.time % 90 == 40) this.noise(level, ModSounds.TYRANT_BREATHE.get(), 2.5F, 1.15F);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
        if (hand == InteractionHand.MAIN_HAND && (this.state() == State.REST || this.state() == State.STIR)) {
            if (this.level() instanceof ServerLevel level) this.leanOn(level, player);
            return InteractionResult.SUCCESS;
        }
        if (hand == InteractionHand.MAIN_HAND && this.state() == State.LEAD) {
            if (this.level() instanceof ServerLevel level) this.touch(level, player);
            return InteractionResult.SUCCESS;
        }
        if (hand != InteractionHand.MAIN_HAND || this.state() != State.DOWN) return InteractionResult.PASS;
        if (this.level() instanceof ServerLevel level && this.time > 24) this.unchain(level, player);
        return InteractionResult.SUCCESS;
    }

    /** The collar was made for something a tenth of this size. */
    private void unchain(ServerLevel level, Player player) {
        int left = this.chains() - 1;
        this.entityData.set(DATA_CHAINS, (byte) left);
        this.time = 0;
        Vec3 c = this.neck.getBoundingBox().getCenter();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_CHAIN.defaultBlockState()), c.x, c.y, c.z, 70, 1.6, 1.2, 1.6, 0.25);
        this.noise(level, SoundEvents.IRON_GOLEM_REPAIR, 2.0F, 0.5F + left * 0.1F);
        this.noise(level, ModSounds.ROPE.get(), 2.0F, 0.6F);
        player.sendOverlayMessage(Component.translatable("journey.skyborne.chain." + left).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        if (left <= 0) this.go(State.FREE);
    }

    /** Where it was going before somebody put a collar on it. Set when it's at the front of the Great Crossing. */
    private @Nullable CrossingEntity flock;

    public void lead(CrossingEntity flock) {
        this.flock = flock;
        this.entityData.set(DATA_CHAINS, (byte) 0);
        this.entityData.set(DATA_CRACKS, (byte) 3);
        this.go(State.LEAD);
    }

    /** It knows who you are. */
    public void greet(ServerLevel level) {
        this.triggerAnim("action", "roar_air");
        this.noise(level, ModSounds.TYRANT_SONG.get(), 9.0F, 1.0F);
    }

    private void goInFront(ServerLevel level) {
        if (this.flock == null || this.flock.isRemoved()) {
            this.discard();
            return;
        }
        if (this.time % 420 == 200) this.noise(level, ModSounds.TYRANT_SONG.get(), 10.0F, 0.95F);
        Vec3 to = this.flock.at(CrossingEntity.FRONT, Math.sin(this.time * 0.01) * 4, 2 + Math.sin(this.time * 0.017) * 2.5).subtract(this.position());
        this.drift(this.flock.getDeltaMovement().add(to.scale(0.03)), 0.12);
        this.turn(this.flock.getDeltaMovement().add(to.scale(0.006)), 1.5F);
    }

    @Override
    public boolean shouldBeSaved() {
        return this.state().ordinal() < State.LEAD.ordinal() && super.shouldBeSaved(); // out here it's only ever passing through
    }

    private void leave(ServerLevel level) {
        if (this.time < 90) { // it looks at whoever did that
            Player p = level.getNearestPlayer(this, 40);
            if (p != null) this.setYRot(Mth.approachDegrees(this.getYRot(), (float) Math.toDegrees(Math.atan2(-(p.getX() - this.getX()), p.getZ() - this.getZ())), 0.8F));
            if (this.time == 40) this.noise(level, ModSounds.TYRANT_BREATHE.get(), 3.0F, 1.3F);
            return;
        }
        if (this.time == 90) {
            this.triggerAnim("action", "roar");
            this.noise(level, ModSounds.TYRANT_ROAR.get(), 12.0F, 0.85F);
            HollowRealm.setFree(level);
            Vec3 c = this.head.position();
            ItemEntity horn = new ItemEntity(level, c.x, c.y + 2, c.z, new ItemStack(ModItems.HOLLOW_HORN.get()));
            horn.setUnlimitedLifetime();
            horn.setPermanentlyInvulnerable(true);
            level.addFreshEntity(horn);
            for (ServerPlayer p : level.players()) {
                Journey.markTyrant(p);
                Achievements.grant(p, "unbound");
                p.sendSystemMessage(Component.translatable("journey.skyborne.tyrant_free").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
            }
        }
        if (this.time >= 150) this.rise();
    }

    private int rising;
    private boolean out;

    /** Around the crystal, to see it lit, higher all the time; and when the way out is on this side of it, up the light and gone. */
    private void rise() {
        this.rising++;
        double ahead = Math.atan2(this.getZ(), this.getX()) + 0.4;
        double side = (this.getX() * Hollow.SHAFT_X + this.getZ() * Hollow.SHAFT_Z) / Math.max(1, this.position().horizontalDistance() * Math.hypot(Hollow.SHAFT_X, Hollow.SHAFT_Z));
        if (this.getY() > 172 && side > 0.3) this.out = true;
        Vec3 goal = this.out ? new Vec3(Hollow.SHAFT_X, 300, Hollow.SHAFT_Z) : new Vec3(Math.cos(ahead) * 48, Math.min(this.getY() + 16, 190), Math.sin(ahead) * 48);
        this.drift(goal.subtract(this.position()).normalize(), 0.05);
        this.turn(this.velocity, 4F);
        // or out of the part of this world that is awake, where it would only hang in the air
        boolean gone = this.rising > 40 && this.level() instanceof ServerLevel level && !level.isPositionEntityTicking(BlockPos.containing(this.position().add(this.velocity.scale(20))));
        if (this.getY() > 248 || this.rising > 1400 || gone) this.discard();
    }

    // ================================================================ somebody who missed it

    /** Who it has come back for: somebody who found their way here when it was already over. */
    private @Nullable UUID caller;
    /** When it got to them, and how long it stays. */
    private int met = -1, stay = 460;
    /** Which side of them it stops on: towards the crystal, or away from it if they're standing right under it. */
    private boolean inward, touched;

    /** It comes back down the light to have a look at someone. */
    public static void visit(ServerLevel level, ServerPlayer p) {
        TyrantEntity t = ModEntities.TYRANT.get().create(level, EntitySpawnReason.EVENT);
        if (t == null) return;
        // from as far up as this part of the world is awake
        Vec3 top = new Vec3(Hollow.SHAFT_X, 226, Hollow.SHAFT_Z), over = p.position().add(0, 60, 0), at = top;
        for (int i = 1; i < 10 && !level.isPositionEntityTicking(BlockPos.containing(at)); i++) at = top.lerp(over, i * 0.09);
        if (!level.isPositionEntityTicking(BlockPos.containing(at))) return;
        Vec3 d = p.position().subtract(at);
        t.caller = p.getUUID();
        t.inward = p.position().horizontalDistance() > 90;
        t.entityData.set(DATA_CHAINS, (byte) 0);
        t.entityData.set(DATA_CRACKS, (byte) 3);
        t.go(State.LEAD);
        t.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), 0F);
        if (!level.addFreshEntity(t)) return;
        level.playSound(null, at.x, at.y, at.z, ModSounds.TYRANT_SONG.get(), SoundSource.NEUTRAL, 16.0F, 0.95F);
        for (ServerPlayer o : level.players()) o.sendSystemMessage(Component.translatable("journey.skyborne.late").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    /** It finds them, it looks at them, it sings; and if they're standing still it puts its head down next to them. */
    private void callOn(ServerLevel level, UUID who) {
        ServerPlayer p = level.getPlayerByUUID(who) instanceof ServerPlayer s && s.isAlive() && !s.isSpectator() ? s : null;
        int here = this.met < 0 ? 0 : this.time - this.met;
        if (this.rising > 0 || p == null || here > this.stay) {
            if (this.rising == 0 && p != null) p.sendSystemMessage(Component.translatable("journey.skyborne.late_gone").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            this.rise();
            return;
        }
        Entity body = p.getRootVehicle();
        Vec3 at = body.position(), going = body.getKnownMovement(), way = at.multiply(1, 0, 1);
        double r = way.length();
        if (this.inward ? r < 75 : r > 110) this.inward = !this.inward;
        way = r < 1 ? new Vec3(1, 0, 0) : way.scale((this.inward ? -1 : 1) / r);
        boolean aloft = body instanceof DragonEntity d && d.isFlyingNow(), along = aloft && going.horizontalDistance() > 0.3, close = !aloft && here > 100;
        Vec3 spot = at.add(way.scale(close ? 21 : along ? 26 : 34)).add(along ? going.scale(10) : Vec3.ZERO);
        spot = new Vec3(spot.x, Math.max(at.y + (close ? 3 : 5), Math.max(Hollow.LAKE + 4, HollowRealm.floor(spot.x, spot.z) + 3)), spot.z);
        Vec3 left = spot.subtract(this.position());
        if (this.met < 0 && (left.length() < 14 || this.time > 600)) this.met = this.time;
        this.fly(this.around(spot), 1.5, 0.06);
        if (along || left.horizontalDistance() > 22) this.turn(this.velocity, 3F);
        else {
            this.turn(p.position().subtract(this.position()).multiply(1, 0, 1), 2.5F);
            if (close) this.setXRot(Mth.approach(this.getXRot(), 30, 3)); // that brings its head down to about yours
        }
        if (here == 40) this.greet(level);
        if (here == 80) {
            for (ServerPlayer o : level.players()) {
                if (Journey.beatTyrant(o)) continue;
                Journey.markTyrant(o);
                Achievements.grant(o, "unbound");
                o.sendSystemMessage(Component.translatable("journey.skyborne.late_met").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
            }
        }
        if (here > 100 && here % 90 == 50) this.noise(level, ModSounds.TYRANT_BREATHE.get(), 2.5F, 1.2F);
    }

    /** Straight there, unless the crystal is in the way; then round the side of it. */
    private Vec3 around(Vec3 to) {
        Vec3 me = this.position(), d = to.subtract(me).multiply(1, 0, 1);
        double len = d.length();
        if (len < 1) return to;
        double along = -(me.x * d.x + me.z * d.z) / (len * len);
        if (along <= 0 || along >= 1) return to;
        Vec3 near = me.add(d.scale(along));
        double off = near.horizontalDistance();
        if (off >= 38) return to;
        Vec3 side = off < 0.5 ? new Vec3(-d.z / len, 0, d.x / len) : new Vec3(near.x / off, 0, near.z / off);
        return new Vec3(side.x * 48, Mth.lerp(along, me.y, to.y), side.z * 48);
    }

    /** Nobody has to. But its nose is right there. */
    private void touch(ServerLevel level, Player player) {
        if (this.met < 0 || this.time - this.met <= 80 || this.touched || this.rising > 0) return;
        this.touched = true;
        this.stay = this.time - this.met + 90;
        this.noise(level, ModSounds.TYRANT_BREATHE.get(), 3.0F, 1.3F);
        player.sendOverlayMessage(Component.translatable("journey.skyborne.late_touch").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    // ================================================================ behind somebody's house

    /** Whose house it is, and which way is away from it. */
    private @Nullable UUID host;
    private float away;
    /** How long it has been light, when it gets up, how long somebody has stood by its head, and how long there has been nobody at all. */
    private int light, until = 6000, watched, nobody;
    /** How long everybody has been looking at it, and when somebody first saw it, and first came over. */
    private final java.util.Map<UUID, Integer> looks = new java.util.HashMap<>();
    private int found = -1, visited = -1;
    private boolean hinted;
    /** When it's next heard breathing, and how far off. */
    private int breath = 60;
    private float reach = 3;
    private double ground;
    /** Not stopping today, just going over: this way. And before that, round here. */
    private @Nullable Vec3 passing, house;

    /** It lies down where it is, next to somebody it knows, and goes to sleep. It gets up again by itself. */
    public void rest(ServerPlayer host, float up, float over) {
        Vec3 off = this.position().subtract(host.position());
        this.host = host.getUUID();
        this.away = (float) Math.toDegrees(Math.atan2(-off.x, off.z));
        this.reach = (float) Mth.clamp(off.horizontalDistance() / 10, 3, 9);
        this.entityData.set(DATA_SLOPE, new Vector3f(up, over, 0));
        this.unbound();
        this.go(State.REST);
    }

    public void passOver(ServerPlayer host, Vec3 way) {
        this.host = host.getUUID();
        this.house = host.position();
        this.passing = way;
        this.unbound();
        this.go(State.LEAD);
    }

    private void unbound() {
        this.entityData.set(DATA_CHAINS, (byte) 0);
        this.entityData.set(DATA_CRACKS, (byte) 3);
    }

    /** Looking at it, with nothing but air and glass in between. */
    private boolean isSeenBy(ServerLevel level, ServerPlayer p) {
        if (p.isSpectator() || !p.isAlive() || p.isSleeping() || p.distanceToSqr(this) > 130 * 130) return false;
        Vec3 eye = p.getEyePosition();
        for (Part part : new Part[] {this.chest, this.head, this.hips, this.tail2}) {
            Vec3 at = part.getBoundingBox().getCenter().add(0, 1, 0);
            Vec3 to = at.subtract(eye); // on the screen, which is a lot wider than it's high
            if (Math.abs(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z)) - p.getYRot())) > 50 || Math.abs((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())) - p.getXRot()) > 32) continue;
            if (level.clip(new ClipContext(eye, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    /** Every half a second. A second and a half of looking, and that's somebody who has seen it: the first of them, or nobody yet. */
    private @Nullable ServerPlayer lookedAt(ServerLevel level, boolean lay) {
        ServerPlayer first = null;
        for (ServerPlayer p : level.players()) {
            if (this.looks.getOrDefault(p.getUUID(), 0) < 3 && (!this.isSeenBy(level, p) || this.looks.merge(p.getUUID(), 1, Integer::sum) < 3)) continue;
            if (first == null || p.distanceToSqr(this) < first.distanceToSqr(this)) first = p;
            if (this.looks.merge(p.getUUID(), 1, Integer::sum) != 4) continue;
            if (lay && this.hinted && p.getUUID().equals(this.host)) Journey.once(p, "hill_line"); // they know
            if (dev.skyborne.world.HillBehindTheHouse.seen(p, lay) || p.getUUID().equals(this.host)) this.tell(p, lay ? "hill_line" : "hill_over", lay ? "hill" : "over");
        }
        return first;
    }

    private void tell(ServerPlayer p, String once, String line) {
        if (Journey.once(p, once)) p.sendSystemMessage(Component.translatable("journey.skyborne." + line).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    private void restHere(ServerLevel level) {
        this.velocity = Vec3.ZERO;
        if (--this.breath <= 0) { // they can hear it in the house until somebody has seen what it is. After that it's only somebody asleep
            boolean known = this.found >= 0;
            this.murmur(level, ModSounds.TYRANT_BREATHE.get(), known ? 1.2F : this.reach, 0.9F + this.random.nextFloat() * 0.1F);
            this.breath = known ? 150 + this.random.nextInt(120) : this.light < 1200 ? 110 : 260 + this.random.nextInt(120);
        }
        if (this.time % 10 != 0) return;
        long now = Math.floorMod(level.getDefaultClockTime(), 24000L);
        boolean day = now < 12000 || now >= 23500, near = false, about = false;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            near |= p.distanceToSqr(this.head.position()) < 9 * 9;
            about |= p.distanceToSqr(this) < 150 * 150;
        }
        this.nobody = about ? 0 : this.nobody + 10;
        if (this.nobody > 300) {
            this.discard();
            return;
        }
        if (day) this.light += 10;
        this.watched = near ? this.watched + 10 : Math.max(0, this.watched - 5);
        // the morning starts when somebody sees it, and again when they've come out to it
        ServerPlayer p = this.lookedAt(level, true);
        if (p != null && this.found < 0) {
            this.found = this.time;
            this.until = this.light + 3600;
        }
        if (p != null && this.visited < 0 && p.distanceToSqr(this) < 40 * 40 && (near || level.canSeeSky(p.blockPosition()))) {
            this.visited = this.time;
            this.until = this.light + 2400;
        }
        if (this.found < 0 && this.light == 1200 && this.host != null && level.getPlayerByUUID(this.host) instanceof ServerPlayer h && h.distanceToSqr(this) < 150 * 150 && Journey.once(h, "hill_hint")) { // once ever. Somebody who goes straight down to the mine isn't told every time
            this.hinted = true;
            h.sendSystemMessage(Component.translatable("journey.skyborne.hill").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        // it sleeps in, unless it has the feeling somebody is looking at it
        if (this.watched >= 200 && this.visited >= 0 && this.time - this.visited >= 600 || this.light > this.until) this.go(State.STIR);
    }

    /** One eye. */
    private void stir(ServerLevel level) {
        if (this.time == 10) this.murmur(level, ModSounds.TYRANT_BREATHE.get(), 3.0F, 1.25F);
        if (this.time % 10 == 0 && this.lookedAt(level, true) != null) this.found = 0;
        if (this.time > 110) this.go(State.RISE);
    }

    /** Up, very carefully. It says what it has to say standing still, and it's well over the roof before it goes anywhere. */
    private void getUp(ServerLevel level) {
        if (this.time == 1) this.ground = this.getY();
        if (this.time == 50) {
            this.murmur(level, ModSounds.TYRANT_SONG.get(), 6.0F, 1.0F);
            for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, this.getBoundingBox().inflate(64), DragonEntity::isTame)) d.remember("hill");
        }
        if (this.time <= 40) this.setPos(this.getX(), this.getY() + 0.015, this.getZ()); // out of the dent it made
        if (this.time < STANDS && this.time % 10 == 0 && this.lookedAt(level, true) != null) this.found = 0;
        if (this.time < STANDS) return;
        if (this.time == STANDS) {
            this.murmur(level, SoundEvents.ENDER_DRAGON_FLAP, 4.0F, 0.5F);
            level.sendParticles(ParticleTypes.CLOUD, true, true, this.getX(), this.ground + 0.5, this.getZ(), 90, 7, 0.4, 7, 0.08);
            if (this.host != null && level.getPlayerByUUID(this.host) instanceof ServerPlayer p && Journey.once(p, "hill_green")) dev.skyborne.world.HillBehindTheHouse.green(level, this.position(), this.getYRot());
            this.entityData.set(DATA_SLOPE, new Vector3f());
        }
        boolean clear = this.getY() > this.ground + 24;
        this.drift(clear ? Vec3.directionFromRotation(0, this.away).scale(0.95).add(0, 0.3, 0) : new Vec3(0, 0.85, 0), clear ? 0.04 : 0.09);
        if (clear) this.turn(this.velocity, 2.5F);
        if (this.time > 900 || !level.isPositionEntityTicking(this.blockPosition()) || this.time % 20 == 0 && level.getNearestPlayer(this, 180) == null) this.discard();
    }

    private static final int STANDS = 150;

    /** Low, and straight on, and singing. */
    private void goOver(ServerLevel level, Vec3 way) {
        if (this.house != null) {
            this.goRound(level, this.house);
            return;
        }
        this.drift(new Vec3(way.x, this.over(level, way, 60), way.z), 0.06);
        this.turn(this.velocity, 2F);
        if (this.time == 50) {
            this.triggerAnim("action", "roar_air");
            this.murmur(level, ModSounds.TYRANT_SONG.get(), 9.0F, 1.0F);
            for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, this.getBoundingBox().inflate(64), DragonEntity::isTame)) d.remember("hill_over");
        }
        if (this.time % 10 == 0) this.lookedAt(level, false);
        if (this.time > 500 || this.isLost(level)) this.discard();
    }

    /** There's no hurry. It goes round the house until somebody has come out and looked up, and then it comes over to them. Four minutes, and it goes anyway. */
    private void goRound(ServerLevel level, Vec3 house) {
        double a = Math.atan2(this.getZ() - house.z, this.getX() - house.x) + 0.55;
        Vec3 way = new Vec3(house.x + Math.cos(a) * 38 - this.getX(), 0, house.z + Math.sin(a) * 38 - this.getZ()).normalize().scale(0.85);
        this.drift(new Vec3(way.x, this.over(level, way, 36), way.z), 0.06);
        this.turn(this.velocity, 2.5F);
        if (this.time == 50) this.murmur(level, ModSounds.TYRANT_SONG.get(), 9.0F, 0.95F);
        if (this.isLost(level)) {
            this.discard();
            return;
        }
        if (this.time % 10 != 0 || this.time < 160) return;
        ServerPlayer p = this.lookedAt(level, false);
        if (p == null && this.time < 4800) return;
        Vec3 to = (p == null ? house : p.position()).subtract(this.position()).multiply(1, 0, 1);
        this.passing = to.lengthSqr() < 1 ? Vec3.directionFromRotation(0, this.getYRot()) : to.normalize();
        this.house = null;
        this.time = 0;
    }

    /** How fast up or down, to clear whatever is ahead with its feet tucked in. */
    private double over(ServerLevel level, Vec3 way, int far) {
        double high = level.getMinY();
        for (int ahead = 0; ahead <= far; ahead += 12) {
            high = Math.max(high, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, Mth.floor(this.getX() + way.x * ahead), Mth.floor(this.getZ() + way.z * ahead)));
        }
        return Mth.clamp((high + 26 - this.getY()) * 0.03, -0.25, 0.4);
    }

    /** Off where nothing moves, or where there's nobody to see it. */
    private boolean isLost(ServerLevel level) {
        return !level.isPositionEntityTicking(this.blockPosition()) || this.time > 150 && this.time % 20 == 0 && level.getNearestPlayer(this, 180) == null;
    }

    /** You put your hand on it. It's all right. */
    private void leanOn(ServerLevel level, Player player) {
        if (this.touched) return;
        this.touched = true;
        this.watched += 60;
        this.murmur(level, ModSounds.TYRANT_BREATHE.get(), 2.0F, 1.15F);
        player.sendOverlayMessage(Component.translatable("journey.skyborne.late_touch").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    /** Like {@link #noise}, but there's nothing to be afraid of. */
    private void murmur(ServerLevel level, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, this.head.getX(), this.head.getY(), this.head.getZ(), sound, SoundSource.NEUTRAL, volume, pitch);
    }

    // ================================================================ what you see

    private float leanUp, leanOver, leanUpO, leanOverO;

    /** Client: how far it's tipped to lie along the ground, nose up and right side up. In degrees. */
    public float leanUp(float partialTick) {
        return Mth.lerp(partialTick, this.leanUpO, this.leanUp);
    }

    public float leanOver(float partialTick) {
        return Mth.lerp(partialTick, this.leanOverO, this.leanOver);
    }

    private void look() {
        State s = this.state();
        Vector3fc slope = this.entityData.get(DATA_SLOPE);
        double up = Math.atan(slope.x()), over = Math.atan(slope.y() * Math.cos(up));
        this.leanUpO = this.leanUp;
        this.leanOverO = this.leanOver;
        float most = this.tickCount < 3 ? 90 : 0.6F; // it straightens out once it's in the air
        this.leanUp = Mth.approach(this.leanUp, (float) Math.toDegrees(up), most);
        this.leanOver = Mth.approach(this.leanOver, (float) Math.toDegrees(over), most);
        if (this.isFighting() || s == State.FALL) clientFightUntil = this.level().getGameTime() + 40;
        Level level = this.level();
        Vec3 mouth = this.mouth();
        switch (s) {
            case SLEEP, DOWN, REST -> {
                if (this.tickCount % 100 > 50 && this.tickCount % 4 == 0) level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, mouth.x, mouth.y + 0.4, mouth.z, 0, 0.03, 0.02);
            }
            case INHALE -> {
                for (int i = 0; i < 9; i++) { // everything loose in the air goes in
                    Vec3 from = mouth.add(this.aim().scale(6 + this.random.nextDouble() * 10)).add(this.random.nextGaussian() * 5, this.random.nextGaussian() * 5, this.random.nextGaussian() * 5);
                    Vec3 v = mouth.subtract(from).scale(0.085);
                    level.addAlwaysVisibleParticle(i % 3 == 0 ? ParticleTypes.FLAME : ParticleTypes.END_ROD, true, from.x, from.y, from.z, v.x, v.y, v.z);
                }
            }
            case BREATHE -> {
                Vec3 dir = this.aim();
                for (int i = 0; i < 46; i++) {
                    double speed = 1.1 + this.random.nextDouble() * 1.7, spread = 0.13;
                    Vec3 v = dir.add(this.random.nextGaussian() * spread, this.random.nextGaussian() * spread, this.random.nextGaussian() * spread).scale(speed);
                    Vec3 p = mouth.add(dir.scale(this.random.nextDouble() * 5));
                    ParticleOptions kind = i % 7 == 0 ? ParticleTypes.LARGE_SMOKE : i % 5 == 0 ? ParticleTypes.SOUL_FIRE_FLAME : i % 11 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME;
                    level.addAlwaysVisibleParticle(kind, true, p.x, p.y, p.z, v.x, v.y, v.z);
                }
            }
            default -> {}
        }
        // light leaks out where the armour is gone
        if (this.cracks() > 0 && s != State.FREE && s.ordinal() < State.REST.ordinal() && this.tickCount % (5 - this.cracks()) == 0) {
            AABB b = this.chest.getBoundingBox();
            level.addAlwaysVisibleParticle(ParticleTypes.FLAME, true, b.minX + this.random.nextDouble() * b.getXsize(), b.minY + this.random.nextDouble() * b.getYsize(), b.minZ + this.random.nextDouble() * b.getZsize(), 0, 0.02, 0);
        }
    }

    // ================================================================ the rest of being an entity

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        for (int i = 0; i < this.parts.length; i++) this.parts[i].setId(i + packet.getId() + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return this.parts;
    }

    @Override
    public boolean isPickable() {
        return false; // its parts are
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {}

    @Override
    public boolean canBeAffected(net.minecraft.world.effect.MobEffectInstance effect) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("Down", this.state() == State.FALL || this.state() == State.DOWN || this.state() == State.FREE && this.time < 90); // not free until it says so
        output.putInt("Chains", this.chains());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.entityData.set(DATA_CHAINS, (byte) Mth.clamp(input.getIntOr("Chains", 3), 1, 3));
        boolean down = input.getBooleanOr("Down", false);
        this.go(down ? State.DOWN : State.SLEEP);
        this.entityData.set(DATA_CRACKS, (byte) (down ? 3 : 0));
        if (!down) this.setHealth(this.getMaxHealth());
        Vec3 lair = this.lair();
        this.snapTo(lair.x, lair.y, lair.z, Hollow.LAIR_YAW, 0F); // wherever it was when the world stopped, it has gone back to bed
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<TyrantEntity>("movement", 12, state -> state.setAndContinue(switch (this.state()) {
            case SLEEP -> SLEEP;
            case WAKE -> this.time < 92 ? IDLE : HOVER;
            case CIRCLE -> this.tickCount / 70 % 4 == 3 ? GLIDE : FLY;
            case INHALE -> INHALE;
            case BREATHE -> BREATHE;
            case CHARGE -> this.time < 26 ? HOVER : DIVE;
            case GALE -> HOVER;
            case STAGGER -> STAGGER;
            case FALL -> GLIDE;
            case DOWN -> DOWN;
            case FREE -> this.time < 148 ? IDLE : FLY;
            case REST, STIR -> SLEEP;
            case RISE -> this.time < STANDS + 10 ? IDLE : FLY; // it jumps first, and only then opens its wings
            case LEAD -> this.position().subtract(this.xo, this.yo, this.zo).horizontalDistanceSqr() < 0.015 ? HOVER : this.tickCount / 80 % 3 == 2 ? GLIDE : FLY;
        })));
        controllers.add(new AnimationController<TyrantEntity>("action", 0, test -> com.geckolib.animation.object.PlayState.STOP).additiveAnimations()
                .triggerableAnim("roar", RawAnimation.begin().thenPlay("animation.dragon.roar"))
                .triggerableAnim("roar_air", RawAnimation.begin().thenPlay("animation.dragon.roar_air")));
        controllers.add(new AnimationController<TyrantEntity>("eyes", 3, state -> state.setAndContinue(switch (this.state()) {
            case SLEEP, REST -> EYES_SHUT;
            case STAGGER, DOWN, FALL, STIR -> EYES_HALF;
            default -> BLINK;
        })));
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (DATA_STATE.equals(accessor) && this.level().isClientSide()) this.time = 0; // the client only needs it to pick a pose
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    /** One of the boxes you can actually hit. */
    static class Part extends PartEntity<TyrantEntity> {
        final boolean face;
        private final EntityDimensions size;

        Part(TyrantEntity parent, boolean face, float w, float h) {
            super(parent);
            this.face = face;
            this.size = EntityDimensions.scalable(w, h);
            this.refreshDimensions();
        }

        @Override
        protected void defineSynchedData(SynchedEntityData.Builder builder) {}

        @Override
        protected void readAdditionalSaveData(ValueInput input) {}

        @Override
        protected void addAdditionalSaveData(ValueOutput output) {}

        @Override
        public boolean isPickable() {
            return true;
        }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
            return !this.isInvulnerableToBase(source) && this.getParent().hurtServer(level, source, damage);
        }

        @Override
        public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
            return this.getParent().interact(player, hand, at);
        }

        @Override
        public boolean is(Entity other) {
            return this == other || this.getParent() == other;
        }

        @Override
        public EntityDimensions getDimensions(Pose pose) {
            return this.size;
        }

        @Override
        public boolean shouldBeSaved() {
            return false;
        }
    }
}
