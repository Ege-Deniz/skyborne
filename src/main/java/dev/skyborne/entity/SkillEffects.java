package dev.skyborne.entity;

import java.util.List;
import dev.skyborne.flight.FlightPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The server half of every species skill: what it does to the world. */
public final class SkillEffects {
    private SkillEffects() {}

    /** Starts the skill. Returns the number of ticks {@link #tick} should keep running for (0 for instant skills). */
    public static int start(DragonEntity d, ServerLevel level, Player rider) {
        Vec3 at = d.position().add(0, d.getBbHeight() * 0.5, 0);
        switch (DragonSkill.of(d.getSpecies())) {
            case SHADOW_VEIL -> {
                d.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 160, 0, false, false));
                rider.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 160, 0, false, false));
                // everything hunting you loses the scent
                for (Mob mob : level.getEntitiesOfClass(Mob.class, d.getBoundingBox().inflate(32),
                        m -> m.getTarget() == rider || m.getTarget() == d)) {
                    mob.setTarget(null);
                }
                level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y, at.z, 60, 1.4, 0.8, 1.4, 0.05);
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 40, 1.2, 0.8, 1.2, 0.1);
                sound(level, at, SoundEvents.ILLUSIONER_MIRROR_MOVE, 1.2F, 0.7F);
                return 0;
            }
            case MAGMA_QUAKE -> {
                level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 20, 0.8, 0.5, 0.8, 0.1);
                sound(level, at, SoundEvents.BLAZE_SHOOT, 1.2F, 0.5F);
                return 60; // wait for the impact
            }
            case TIDAL_ROAR -> {
                tidalRoar(d, level, rider);
                return 0;
            }
            case WINTERS_WAKE -> {
                level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, 80, 1.6, 0.8, 1.6, 0.08);
                sound(level, at, SoundEvents.POWDER_SNOW_STEP, 1.5F, 0.6F);
                sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5F, 0.5F);
                return 200;
            }
            case STORM_BLINK -> {
                bolt(level, d.position());
                return 6; // strike again where it comes out of the blink
            }
            case QUILL_NOVA -> {
                quillNova(d, level);
                return 0;
            }
            case DUST_DEVIL -> {
                sound(level, at, SoundEvents.BREEZE_WHIRL, 2.0F, 0.6F);
                sound(level, at, SoundEvents.SAND_BREAK, 2.0F, 0.5F);
                return 50;
            }
            case MIRE_FOG -> {
                sound(level, at, SoundEvents.SPORE_BLOSSOM_BREAK, 2.0F, 0.5F);
                sound(level, at, dev.skyborne.registry.ModSounds.ROARS.get(DragonSpecies.MIREHOOD).get(), 1.0F, 0.7F);
                d.skillAt = d.position();
                return 180;
            }
            case LULLABY -> {
                sound(level, at, dev.skyborne.registry.ModSounds.LULLABY.get(), 2.0F, 1.0F);
                return 200;
            }
        }
        return 0;
    }

    /** Runs every server tick while a timed skill is active. {@code left} counts down to 1. */
    public static void tick(DragonEntity d, ServerLevel level, int left) {
        switch (DragonSkill.of(d.getSpecies())) {
            case MAGMA_QUAKE -> {
                boolean impact = d.onGround() || d.isInWater() || FlightPhysics.gapBelow(level, d.position(), 4) < 2.5;
                if (impact || left == 1) {
                    quake(d, level);
                    d.endSkill();
                } else {
                    level.sendParticles(ParticleTypes.FLAME, d.getX(), d.getY() + 0.5, d.getZ(), 6, 0.6, 0.6, 0.6, 0.02);
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, d.getX(), d.getY() + 1, d.getZ(), 3, 0.5, 0.5, 0.5, 0.01);
                }
            }
            case WINTERS_WAKE -> wintersWake(d, level, left);
            case DUST_DEVIL -> dustDevil(d, level, left);
            case MIRE_FOG -> mireFog(d, level, left);
            case LULLABY -> lullaby(d, level, left);
            case STORM_BLINK -> {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, d.getX(), d.getY() + 1, d.getZ(), 30, 1.2, 0.8, 1.2, 0.4);
                if (left == 1) {
                    bolt(level, d.position());
                    List<LivingEntity> near = enemies(d, level, d.getBoundingBox().inflate(8));
                    for (int i = 0; i < Math.min(4, near.size()); i++) {
                        LivingEntity e = near.get(i);
                        e.hurtServer(level, d.damageSources().source(DamageTypes.LIGHTNING_BOLT, d, d.getControllingPassenger()), 9.0F);
                        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + 1, e.getZ(), 20, 0.3, 0.6, 0.3, 0.3);
                    }
                }
            }
            default -> {}
        }
    }

    // ------------------------------------------------------------------ the skills

    private static void quake(DragonEntity d, ServerLevel level) {
        Vec3 from = d.position().add(0, 0.5, 0);
        var hit = level.clip(new ClipContext(from, from.add(0, -6, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, d));
        Vec3 c = hit.getType() == HitResult.Type.MISS ? d.position() : hit.getLocation();
        Entity rider = d.getControllingPassenger();
        for (LivingEntity e : enemies(d, level, new AABB(c, c).inflate(7, 4, 7))) {
            double dist = Math.sqrt(e.distanceToSqr(c));
            float dmg = (float) Math.max(4.0, 14.0 - dist * 1.4);
            e.hurtServer(level, d.damageSources().source(DamageTypes.FIREBALL, d, rider), dmg);
            e.igniteForSeconds(4.0F);
            Vec3 away = e.position().subtract(c).multiply(1, 0, 1).normalize().scale(1.1);
            e.push(away.x, 0.9, away.z);
            e.needsSync = true;
        }
        BlockState ground = level.getBlockState(BlockPos.containing(c).below());
        if (ground.isAir()) ground = Blocks.MAGMA_BLOCK.defaultBlockState();
        // a ring of rock and fire running out from the impact
        for (int ring = 1; ring <= 3; ring++) {
            int n = 14 * ring;
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI * 2 / n;
                double r = ring * 2.0;
                double x = c.x + Math.cos(a) * r, z = c.z + Math.sin(a) * r;
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), x, c.y + 0.2, z, 3, 0.2, 0.3, 0.2, 0.3);
                if (ring > 1) level.sendParticles(ParticleTypes.FLAME, x, c.y + 0.2, z, 1, 0.1, 0.1, 0.1, 0.04);
            }
        }
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 0.5, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LAVA, c.x, c.y + 0.5, c.z, 40, 2.0, 0.4, 2.0, 0.3);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, c.y + 0.5, c.z, 20, 2.0, 0.5, 2.0, 0.02);
        sound(level, c, SoundEvents.GENERIC_EXPLODE.value(), 2.0F, 0.6F);
        sound(level, c, SoundEvents.WARDEN_SONIC_BOOM, 0.6F, 0.5F);
    }

    private static void tidalRoar(DragonEntity d, ServerLevel level, Player rider) {
        Vec3 look = rider.getLookAngle().multiply(1, 0.3, 1).normalize();
        Vec3 c = d.position().add(0, d.getBbHeight() * 0.5, 0);
        for (LivingEntity e : enemies(d, level, d.getBoundingBox().inflate(13, 6, 13))) {
            Vec3 to = e.position().subtract(c);
            double dist = to.length();
            boolean inCone = dist < 13 && to.normalize().dot(look) > 0.45;
            if (inCone || dist < 5) {
                Vec3 push = inCone ? look : to.normalize();
                e.push(push.x * 2.4, 0.7, push.z * 2.4);
                e.needsSync = true;
                e.hurtServer(level, d.damageSources().source(DamageTypes.MOB_ATTACK, d, rider), 5.0F);
                e.clearFire();
            }
        }
        // the wave puts out fires and soothes your side
        BlockPos cp = d.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(cp.offset(-6, -3, -6), cp.offset(6, 4, 6))) {
            if (level.getBlockState(p).is(BlockTags.FIRE) && !DragonBlastEntity.hearth(level, p)) level.removeBlock(p, false);
        }
        for (LivingEntity ally : level.getEntitiesOfClass(LivingEntity.class, d.getBoundingBox().inflate(10), e -> isFriend(d, e))) {
            ally.heal(6.0F);
            ally.clearFire();
            ally.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0));
            level.sendParticles(ParticleTypes.HEART, ally.getX(), ally.getY() + ally.getBbHeight() + 0.3, ally.getZ(), 2, 0.3, 0.2, 0.3, 0);
        }
        for (int i = 0; i < 18; i++) {
            Vec3 p = c.add(look.scale(1.5 + i * 0.7));
            double spread = 0.4 + i * 0.12;
            level.sendParticles(ParticleTypes.SPLASH, p.x, p.y, p.z, 20, spread, spread * 0.5, spread, 0.2);
            level.sendParticles(ParticleTypes.BUBBLE_POP, p.x, p.y, p.z, 6, spread, spread * 0.5, spread, 0.05);
            level.sendParticles(ParticleTypes.CLOUD, p.x, p.y, p.z, 2, spread, spread * 0.3, spread, 0.02);
        }
        sound(level, c, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2.0F, 0.6F);
        sound(level, c, dev.skyborne.registry.ModSounds.ROARS.get(DragonSpecies.TIDEWYRM).get(), 1.2F, 1.0F);
    }

    private static void wintersWake(DragonEntity d, ServerLevel level, int left) {
        BlockPos below = d.blockPosition();
        // frost the water under the flight path, out to a few blocks wide
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                if (dx * dx + dz * dz > 10) continue;
                for (int dy = 0; dy >= -16; dy--) {
                    BlockPos p = below.offset(dx, dy, dz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    if (s.is(Blocks.WATER) && level.getFluidState(p).isSource() && level.getBlockState(p.above()).isAir()) {
                        level.setBlockAndUpdate(p, Blocks.FROSTED_ICE.defaultBlockState());
                        level.scheduleTick(p, Blocks.FROSTED_ICE, 80 + level.getRandom().nextInt(60));
                    }
                    break;
                }
            }
        }
        level.sendParticles(ParticleTypes.SNOWFLAKE, d.getX(), d.getY() + 0.8, d.getZ(), 8, 1.2, 0.4, 1.2, 0.02);
        if (left % 5 == 0) {
            for (LivingEntity e : enemies(d, level, d.getBoundingBox().inflate(7))) {
                e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 2));
                e.setTicksFrozen(Math.max(e.getTicksFrozen(), 160));
                level.sendParticles(ParticleTypes.SNOWFLAKE, e.getX(), e.getY() + 1, e.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
            }
        }
    }

    private static void quillNova(DragonEntity d, ServerLevel level) {
        Vec3 c = d.position().add(0, d.getBbHeight() * 0.55, 0);
        for (int i = 0; i < 28; i++) {
            double a = i * Math.PI * 2 / 28;
            Vec3 dir = new Vec3(Math.cos(a), 0.05, Math.sin(a));
            level.addFreshEntity(new DragonBlastEntity(level, d, c.add(dir.scale(d.getBbWidth() * 0.7)), dir.scale(2.6), DragonSpecies.Breath.SPINES));
        }
        for (int i = 0; i < 14; i++) {
            double a = (i + 0.5) * Math.PI * 2 / 14;
            Vec3 dir = new Vec3(Math.cos(a) * 0.7, -0.7, Math.sin(a) * 0.7);
            level.addFreshEntity(new DragonBlastEntity(level, d, c.add(dir.scale(d.getBbWidth() * 0.7)), dir.scale(2.4), DragonSpecies.Breath.SPINES));
        }
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, c.x, c.y, c.z, 30, 1.5, 0.6, 1.5, 0.1);
        sound(level, c, SoundEvents.ARROW_SHOOT, 1.5F, 0.6F);
        sound(level, c, SoundEvents.PUFFER_FISH_BLOW_UP, 1.5F, 0.7F);
    }

    private static void dustDevil(DragonEntity d, ServerLevel level, int left) {
        Vec3 c = d.position();
        BlockParticleOption sand = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState());
        for (int i = 0; i < 26; i++) { // a spinning funnel, wider the further down it goes
            double h = i / 26.0, a = left * 0.9 + i * 0.7, r = 1.2 + (1 - h) * 4.5;
            level.sendParticles(sand, c.x + Math.cos(a) * r, c.y - 7 + h * 9, c.z + Math.sin(a) * r, 2, 0.15, 0.2, 0.15, 0.1);
        }
        if (left % 4 != 0) return;
        for (LivingEntity e : enemies(d, level, d.getBoundingBox().inflate(7, 14, 7))) {
            Vec3 to = c.subtract(e.position()).multiply(1, 0, 1);
            Vec3 swirl = new Vec3(-to.z, 0, to.x).normalize().scale(0.5).add(to.normalize().scale(0.2));
            e.push(swirl.x, 0.55, swirl.z);
            e.needsSync = true;
            e.hurtServer(level, d.damageSources().source(DamageTypes.MOB_ATTACK, d, d.getControllingPassenger()), 2.0F);
            if (e instanceof Mob mob) mob.setTarget(null);
        }
    }

    private static void mireFog(DragonEntity d, ServerLevel level, int left) {
        Vec3 c = d.skillAt == null ? d.position() : d.skillAt;
        var r = level.getRandom();
        for (int i = 0; i < 7; i++) {
            double a = r.nextDouble() * Math.PI * 2, q = Math.sqrt(r.nextDouble()) * 13;
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x + Math.cos(a) * q, c.y + r.nextDouble() * 3 - 1, c.z + Math.sin(a) * q, 1, 0.4, 0.2, 0.4, 0.002);
            level.sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, c.x + Math.cos(a) * q, c.y + r.nextDouble() * 4, c.z + Math.sin(a) * q, 2, 0.6, 0.6, 0.6, 0);
        }
        if (left % 20 != 0) return;
        AABB box = new AABB(c, c).inflate(13, 8, 13);
        for (LivingEntity e : enemies(d, level, box)) {
            e.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 1));
            e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 2));
            e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0));
            if (e instanceof Mob mob) mob.setTarget(null);
        }
        for (LivingEntity ally : level.getEntitiesOfClass(LivingEntity.class, box, e -> isFriend(d, e))) {
            ally.removeEffect(MobEffects.POISON);
            ally.heal(1.0F);
        }
    }

    private static void lullaby(DragonEntity d, ServerLevel level, int left) {
        Vec3 c = d.position().add(0, d.getBbHeight() * 0.6, 0);
        var r = level.getRandom();
        double ring = (200 - left) % 40 * 0.4;
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI / 5 + left * 0.05;
            level.sendParticles(ParticleTypes.END_ROD, c.x + Math.cos(a) * ring, c.y + r.nextDouble() - 0.5, c.z + Math.sin(a) * ring, 1, 0, 0, 0, 0.005);
        }
        if (left % 10 != 0) return;
        for (LivingEntity e : enemies(d, level, d.getBoundingBox().inflate(16))) {
            e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 9, false, false));
            e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30, 4, false, false));
            if (e instanceof Mob mob) {
                mob.setTarget(null);
                mob.getNavigation().stop();
            }
            level.sendParticles(ParticleTypes.NOTE, e.getX(), e.getY() + e.getBbHeight() + 0.3, e.getZ(), 1, 0.2, 0.1, 0.2, 1);
        }
        for (LivingEntity ally : level.getEntitiesOfClass(LivingEntity.class, d.getBoundingBox().inflate(16), e -> isFriend(d, e))) ally.heal(0.5F);
    }

    // ------------------------------------------------------------------ helpers

    private static void bolt(ServerLevel level, Vec3 at) {
        LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
        if (bolt != null) {
            bolt.snapTo(at.x, at.y, at.z);
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1, at.z, 50, 1.5, 1.0, 1.5, 0.5);
        sound(level, at, SoundEvents.TRIDENT_THUNDER.value(), 1.4F, 1.3F);
    }

    /** Your dragon, you, your other pets, and anyone riding them. */
    static boolean isFriend(DragonEntity d, Entity e) {
        if (e == d || d.hasPassenger(e)) return true;
        if (d.isAlly()) return e instanceof Player || e instanceof DragonEntity; // it came to help
        Entity owner = d.getOwner();
        if (owner == null) return false;
        if (e == owner || owner.hasPassenger(e) || e.getVehicle() == owner) return true;
        if (e.getVehicle() instanceof OwnableEntity mount && mount.getOwner() == owner) return true;
        return e instanceof OwnableEntity pet && pet.getOwner() == owner;
    }

    /** Whoever means you harm. Not the cows and not the neighbours: it's one button, and it gets pressed by accident. */
    private static List<LivingEntity> enemies(DragonEntity d, ServerLevel level, AABB box) {
        Entity owner = d.getOwner();
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !isFriend(d, e) && meansHarm(d, owner, e));
    }

    private static boolean meansHarm(DragonEntity d, Entity owner, LivingEntity e) {
        if (e instanceof Player p) return !p.isSpectator() && !(owner instanceof Player op && !op.canHarmPlayer(p));
        if (owner instanceof LivingEntity o && (o.getLastHurtMob() == e || o.getLastHurtByMob() == e)) return true; // you two have started already
        if (e == d.getTarget() || e instanceof Mob m && m.getTarget() != null && isFriend(d, m.getTarget())) return true;
        return e instanceof TrapperEntity || e instanceof Enemy && !(e instanceof NeutralMob); // endermen and the like only if they're after you
    }

    private static void sound(ServerLevel level, Vec3 at, net.minecraft.sounds.SoundEvent s, float vol, float pitch) {
        level.playSound(null, at.x, at.y, at.z, s, SoundSource.NEUTRAL, vol, pitch);
    }
}
