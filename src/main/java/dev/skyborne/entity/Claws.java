package dev.skyborne.entity;

import dev.skyborne.Skyborne;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.goatrun.GoatRun;
import dev.skyborne.progress.Achievements;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jspecify.annotations.Nullable;

/**
 * What a dragon does with its feet. Fly low over something, press the key, and it comes up with you; press it again and it
 * goes where you were pointing. What it is holding is an ordinary passenger that happens to hang underneath, so the game
 * already knows how to move it, send it to everybody and save it.
 *
 * A dragon has opinions about this. It will drop a zombie from any height you like. It won't do that to a villager.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Claws {
    /** Press a little early and the claws stay open for this long. */
    private static final int REACHING = 16;
    /** Further down than this and it won't let go of anything that would mind. */
    private static final int KIND = 7;

    private Claws() {}

    /** True for a passenger that is being carried rather than one that is riding. */
    public static boolean holds(Entity passenger) {
        return !(passenger instanceof Player) && !(passenger instanceof HavenFolkEntity);
    }

    public static @Nullable Entity heldBy(DragonEntity d) {
        for (Entity p : d.getPassengers()) if (holds(p)) return p;
        return null;
    }

    /** Server: the rider pressed the key. In the air it is claws; on the ground it is manners. */
    public static void press(DragonEntity d, ServerLevel level, ServerPlayer rider) {
        if (d.isBaby() || d.isNetted()) return;
        Entity held = heldBy(d);
        if (held != null) {
            letGo(d, level, rider, held);
            return;
        }
        if (!d.isFlyingNow()) {
            if (Seats.press(d, level, rider)) return;
        }
        d.reaching = REACHING;
        d.act("grab");
        d.playSound(ModSounds.CLAWS.get(), 0.8F, d.getVoicePitch());
        reach(d, level, rider);
    }

    /** Server, every tick. */
    static void tick(DragonEntity d, ServerLevel level) {
        if (d.rolled > 0) d.rolled--;
        Entity held = heldBy(d);
        if (d.reaching > 0) {
            d.reaching--;
            if (held == null && d.getFirstPassenger() instanceof ServerPlayer rider) reach(d, level, rider);
        }
        if (held == null) {
            d.carried = 0;
            return;
        }
        d.carried++;
        held.resetFallDistance();
        if (held instanceof Mob mob) {
            mob.setTarget(null); // it has other things on its mind
            if (mob instanceof Creeper c) c.setSwellDir(-1);
            if (d.carried % 50 == 20 && mob.getRandom().nextInt(3) == 0) mob.playAmbientSound();
        }
        // back on the ground: it puts it down in front of itself, and looks pleased
        if (!d.isFlyingNow() && d.onGround() && d.carried > 20) release(d, level, held, false);
    }

    /** The nearest thing worth having, a little ahead of where it is because it is moving. */
    private static void reach(DragonEntity d, ServerLevel level, ServerPlayer rider) {
        Vec3 going = rider.getKnownMovement();
        Vec3 feet = d.position().add(going.x * 1.5, -1.2, going.z * 1.5);
        double wide = 2.4 + d.getBbWidth() * 0.4 + Math.min(1.6, going.horizontalDistance());
        AABB box = new AABB(feet, feet).inflate(wide, 0, wide).expandTowards(0, -3.6, 0).expandTowards(0, 2.6, 0);
        Entity best = null;
        for (Entity e : level.getEntities(d, box, e -> wants(d, rider, e) && open(d, e))) {
            if (best == null || e.distanceToSqr(feet) < best.distanceToSqr(feet)) best = e;
        }
        if (best != null) {
            // it counts as laying hands on it: if this is somewhere you mayn't do that, neither may your dragon
            if (CommonHooks.onInteractEntity(rider, best, InteractionHand.MAIN_HAND, new Vec3(0, best.getBbHeight() * 0.5, 0)) != null) {
                d.reaching = 0;
                rider.sendOverlayMessage(Component.translatable("claws.skyborne.not_yours", best.getDisplayName()).withStyle(ChatFormatting.GRAY));
                return;
            }
            Entity from = best.getVehicle();
            grab(d, level, best);
            if (from instanceof DragonEntity other) GoatRun.snatched(level, rider, other, best);
            return;
        }
        // nothing with legs: sweep up whatever is lying there
        int got = 0;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, box, i -> i.isAlive() && !i.hasPickUpDelay() && open(d, i))) {
            if (++got > 24) break;
            item.playerTouch(rider);
        }
        if (got > 0 || d.reaching < REACHING) return; // it only says so once
        for (Entity e : level.getEntities(d, box, e -> e.isAlive() && !e.isVehicle() && !e.isPassenger() && somebodys(rider, e) && open(d, e))) {
            if (e instanceof DragonEntity grown && !grown.isBaby()) continue;
            rider.sendOverlayMessage(Component.translatable("claws.skyborne.somebodys", e.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return;
        }
    }

    /** Nothing solid between its feet and that: no roof, no stable door. Leaves don't stop it. */
    private static boolean open(DragonEntity d, Entity e) {
        Vec3 feet = d.position().add(0, 0.4, 0);
        for (double up : new double[] {0.95, 0.5}) {
            Vec3 to = e.position().add(0, e.getBbHeight() * up, 0);
            ClipContext line = new ClipContext(feet, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, d) {
                @Override
                public net.minecraft.world.phys.shapes.VoxelShape getBlockShape(net.minecraft.world.level.block.state.BlockState s, net.minecraft.world.level.BlockGetter l, net.minecraft.core.BlockPos p) {
                    return s.is(net.minecraft.tags.BlockTags.LEAVES) ? net.minecraft.world.phys.shapes.Shapes.empty() : super.getBlockShape(s, l, p);
                }
            };
            if (d.level().clip(line).getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    /** Would it pick this up? Nothing bigger than a horse, nobody else's horse or pet, and nothing that could take it personally. */
    static boolean wants(DragonEntity d, @Nullable Player rider, Entity e) {
        if (!e.isAlive() || e == rider || e.isVehicle() || e.isSpectator()) return false;
        // a goat in somebody else's claws is still a goat, unless they're rolling; one that's in a basket has been through enough
        if (e.getVehicle() != null && !(e instanceof Goat && e.getVehicle() instanceof DragonEntity other && other != d && !other.isSlippery())) return false;
        if (e instanceof Goat goat && goat.isNoAi()) return false;
        if (e instanceof PrimedTnt || e instanceof VehicleEntity) return true;
        if (!(e instanceof LivingEntity living) || e instanceof Player || e instanceof ArmorStand || e instanceof HavenFolkEntity || e instanceof TyrantEntity) return false;
        if (living.is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES)) return false;
        if (e instanceof DragonEntity small && (!small.isBaby() || small.isRoped())) return false;
        if (somebodys(rider, e)) return false;
        return e.getBbWidth() <= 1.65F && e.getBbHeight() <= 2.75F;
    }

    /** Whether it has a person, and that isn't you. Your own screen can't tell whose a horse is; the server can. */
    private static boolean somebodys(@Nullable Player rider, Entity e) {
        if (!(e instanceof OwnableEntity pet) || e instanceof Enemy) return false;
        var owner = pet.getOwnerReference();
        return owner != null ? rider == null || !owner.matches(rider) : e instanceof TamableAnimal t && t.isTame();
    }

    /** Server: take hold of it, whoever has it now. */
    public static void grab(DragonEntity d, ServerLevel level, Entity e) {
        d.reaching = 0;
        d.carried = 0;
        e.ejectPassengers();
        if (e instanceof Mob mob && mob.isLeashed()) mob.dropLeash();
        if (!e.startRiding(d, true, true)) return;
        d.act("grab");
        d.playSound(ModSounds.CLAWS.get(), 1.2F, d.getVoicePitch() * 1.2F);
        if (e instanceof Mob mob) mob.playAmbientSound();
        level.sendParticles(ParticleTypes.CLOUD, e.getX(), e.getY() + 0.3, e.getZ(), 10, 0.5, 0.2, 0.5, 0.05);
        if (d.getFirstPassenger() instanceof ServerPlayer rider) {
            Achievements.grant(rider, "claws");
            if (e instanceof net.minecraft.world.entity.npc.villager.AbstractVillager) Achievements.grant(rider, "air_mail");
            if (d.remember("carried", "@" + e.getType().getDescriptionId())) d.addTrust(2);
        }
    }

    private static void letGo(DragonEntity d, ServerLevel level, ServerPlayer rider, Entity held) {
        double gap = FlightPhysics.gapBelow(level, d.position(), 40);
        BlockPos under = BlockPos.containing(d.getX(), d.getY() - gap - 0.5, d.getZ());
        boolean soft = !level.getFluidState(under).isEmpty() && !level.getFluidState(under).is(net.minecraft.tags.FluidTags.LAVA) || GoatRun.isRunGoat(held);
        boolean minds = held instanceof LivingEntity && !(held instanceof Enemy) && !(held instanceof DragonEntity);
        if (minds && !soft && gap > KIND || minds && level.getFluidState(under).is(net.minecraft.tags.FluidTags.LAVA)) {
            rider.sendOverlayMessage(Component.translatable("claws.skyborne.holds_on", held.getDisplayName()).withStyle(ChatFormatting.GRAY));
            d.playSound(d.callSound(), 0.8F, d.getVoicePitch() * 1.1F);
            return;
        }
        if (held instanceof Enemy && gap > 18) Achievements.grant(rider, "express_delivery");
        release(d, level, held, true);
    }

    /** For the screen: something under it that it would take, so there's a word there when there's something to do. */
    public static boolean tempted(DragonEntity d, Player rider) {
        return !below(d, rider).isEmpty();
    }

    /** The same button does both, so: would it be the claws? Over a monster, what it does best comes first, and the claws are for while it gets its breath back. */
    public static boolean first(DragonEntity d, Player rider) {
        java.util.List<Entity> below = below(d, rider);
        boolean ready = d.getTrust() >= DragonSkill.TRUST && d.getSkillCooldown() <= 0;
        return !below.isEmpty() && !(ready && below.stream().anyMatch(e -> e instanceof net.minecraft.world.entity.monster.Enemy));
    }

    private static java.util.List<Entity> below(DragonEntity d, Player rider) {
        if (!d.isFlyingNow() || d.isBaby() || heldBy(d) != null) return java.util.List.of();
        Vec3 feet = d.position().add(d.getDeltaMovement().multiply(4, 0, 4));
        return d.level().getEntities(d, new AABB(feet, feet).inflate(5, 0, 5).expandTowards(0, -7, 0).expandTowards(0, 2, 0), e -> wants(d, rider, e) && open(d, e));
    }

    /** Whatever it's holding is safe from the ground, the trees and the river. Not from you letting go. */
    @SubscribeEvent
    static void onHurt(LivingIncomingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (e.getVehicle() instanceof DragonEntity && holds(e) && event.getSource().getEntity() == null
                && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) event.setCanceled(true);
    }

    /** Server: open the claws. Thrown things keep most of the dragon's speed; put-down things don't. */
    public static void release(DragonEntity d, ServerLevel level, Entity held, boolean thrown) {
        Vec3 v = d.getFirstPassenger() instanceof Player rider ? rider.getKnownMovement() : d.getDeltaMovement();
        held.stopRiding();
        if (held.isPassenger()) return;
        held.setDeltaMovement(thrown ? new Vec3(v.x * 0.75, Math.min(0, v.y * 0.5) - 0.05, v.z * 0.75) : Vec3.ZERO);
        held.syncVelocity = true;
        held.resetFallDistance();
        d.reaching = 0;
        d.carried = 0;
        d.act("grab");
        d.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 0.6F);
        if (!thrown) level.sendParticles(ParticleTypes.POOF, held.getX(), held.getY() + 0.1, held.getZ(), 6, 0.4, 0.05, 0.4, 0.02);
    }

    /** Where it hangs: under the belly in the air, never through the floor, and set down in front when there's no room underneath. */
    static Vec3 hang(DragonEntity d, Entity held) {
        float big = d.getScale() * d.getAgeScale(), h = held.getBbHeight();
        if (!d.isFlyingNow() && d.onGround()) {
            Vec3 fwd = Vec3.directionFromRotation(0, d.yBodyRot);
            return d.position().add(fwd.scale(d.getBbWidth() * 0.5 + held.getBbWidth() * 0.5 + 0.35));
        }
        double drop = Math.min(h - 0.28 * big, FlightPhysics.gapBelow(d.level(), d.position(), 4));
        Vec3 fwd = Vec3.directionFromRotation(0, d.getYRot());
        return d.position().add(fwd.scale(0.1 * big)).add(0, -Math.max(0, drop), 0);
    }
}
