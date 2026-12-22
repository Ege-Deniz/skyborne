package dev.skyborne.entity;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.progress.Achievements;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * A hatchling on your head. Pick yours up and it settles in and holds on to your hair. Step off something and it flaps for
 * all it's worth: it can't hold you up, but it does its best, and its best turns out to be just enough. It won't be this size
 * for long.
 *
 * The game doesn't let anything ride a player, so this isn't riding: the little one simply knows whose head it is on, and is
 * put there again at the end of every tick, on both sides.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Carry {
    /** Past this much of its growing up it doesn't fit any more. */
    public static final float TOO_BIG = 0.4F;
    private static final double REACH = 3.4;
    private static final Map<UUID, DragonEntity> HELD = new HashMap<>();

    private Carry() {}

    public static void forget() {
        HELD.clear();
    }

    /** Server: the claw key, with your own two feet on the ground. */
    public static void press(ServerPlayer p, ServerLevel level) {
        DragonEntity had = held(p);
        if (had != null) {
            putDown(had, p);
            return;
        }
        if (p.isSpectator() || p.isPassenger()) return;
        DragonEntity best = null, big = null;
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(REACH), o -> o.isBaby() && o.isAlive() && o.isTame() && o.isOwnedBy(p) && !o.isCarried() && !o.isVehicle() && !o.isPassenger() && !o.isRoped())) {
            if (d.getGrowth() >= TOO_BIG) big = d;
            else if (best == null || d.distanceToSqr(p) < best.distanceToSqr(p)) best = d;
        }
        if (best == null) {
            if (big != null) p.sendOverlayMessage(Component.translatable("carry.skyborne.too_big", big.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        best.setOrderedToSit(false);
        best.setInSittingPose(false);
        best.getNavigation().stop();
        best.setCarrier(p.getId());
        HELD.put(p.getUUID(), best);
        best.playSound(ModSounds.PURR.get(), 0.7F, best.getVoicePitch());
        best.remember("on_head");
        Achievements.grant(p, "on_your_head");
    }

    /** Whoever is sitting on this player's head. Server only. */
    public static @Nullable DragonEntity held(Player p) {
        DragonEntity d = HELD.get(p.getUUID());
        return d != null && !d.isRemoved() && d.getCarrier() == p ? d : null;
    }

    static void putDown(DragonEntity d, @Nullable Player p) {
        d.setCarrier(0);
        d.noPhysics = false;
        if (p == null) return;
        HELD.remove(p.getUUID());
        Vec3 at = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(0.9 + d.getBbWidth() / 2));
        boolean room = d.level().noCollision(d, d.getDimensions(d.getPose()).makeBoundingBox(at).deflate(0.02));
        if (!room) at = p.position();
        d.snapTo(at.x, at.y, at.z, p.getYRot(), 0F);
        d.setDeltaMovement(Vec3.ZERO);
        d.resetFallDistance();
    }

    /** Falling, rather than flying, swimming, climbing or sitting on something. */
    public static boolean falling(Player p, double speed) {
        return !p.onGround() && speed < -0.12 && !p.isPassenger() && !p.isInWater() && !p.onClimbable() && !p.getAbilities().flying && !p.isFallFlying() && !p.isSpectator();
    }

    /** As fast as you'll fall with this one flapping. The older it is, the better it gets at it. */
    public static double slowest(DragonEntity d) {
        return -Mth.lerp(Math.min(1, d.getGrowth() / TOO_BIG), 0.36, 0.2);
    }

    /** Either side: on top of the head, facing where the head faces. */
    static void place(DragonEntity d, Player p) {
        double up = p.getBbHeight() - 0.04;
        d.noPhysics = true;
        var path = d.getInterpolation();
        if (path != null) path.cancel();
        // a little to the back of the head, or its chin would be in your eyes
        Vec3 off = Vec3.directionFromRotation(0, p.yBodyRot).scale(-0.2);
        d.setPos(p.getX() + off.x, p.getY() + up, p.getZ() + off.z);
        d.xo = p.xo + off.x;
        d.yo = p.yo + up;
        d.zo = p.zo + off.z;
        d.xOld = p.xOld + off.x;
        d.yOld = p.yOld + up;
        d.zOld = p.zOld + off.z;
        d.setYRot(p.yBodyRot);
        d.yRotO = p.yBodyRotO;
        d.yBodyRot = p.yBodyRot;
        d.yBodyRotO = p.yBodyRotO;
        d.yHeadRot = p.yHeadRot;
        d.yHeadRotO = p.yHeadRotO;
        d.setDeltaMovement(Vec3.ZERO);
        d.resetFallDistance();
    }

    /** Client: the same, after everybody has moved. */
    public static void placeOnScreen(DragonEntity d, Player p, double back) {
        place(d, p);
        if (back == 0) return;
        Vec3 off = Vec3.directionFromRotation(0, p.yBodyRot).scale(-back);
        d.setPos(d.position().add(off));
        d.xo += off.x;
        d.zo += off.z;
        d.xOld += off.x;
        d.zOld += off.z;
    }

    /** Server, from the hatchling's own tick. */
    static void tick(DragonEntity d, ServerLevel level) {
        Player p = d.getCarrier();
        if (p == null || !p.isAlive() || p.isSpectator() || p.level() != level || p.isSleeping()) {
            putDown(d, p != null && p.level() == level ? p : null);
            return;
        }
        if (d.getGrowth() >= TOO_BIG || !d.isBaby()) {
            putDown(d, p);
            p.sendOverlayMessage(Component.translatable("carry.skyborne.grown", d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            d.remember("too_big");
            return;
        }
        boolean flap = falling(p, p.getKnownMovement().y);
        d.setFluttering(flap);
        if (flap) {
            p.resetFallDistance();
            if (d.tickCount % 5 == 0) d.playSound(ModSounds.FLAP.get(), 0.35F, 1.8F);
            if (p.getKnownMovement().y < -0.18 && dev.skyborne.flight.FlightPhysics.gapBelow(level, p.position(), 12) > 10) Achievements.grant(p, "doing_its_best");
        } else if (d.tickCount % 600 == 0) {
            d.addTrust(1);
            d.playSound(ModSounds.PURR.get(), 0.4F, d.getVoicePitch());
        }
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || HELD.isEmpty()) return;
        HELD.values().removeIf(d -> d.isRemoved() || !d.isCarried());
        for (DragonEntity d : HELD.values()) {
            if (d.level() == level && d.getCarrier() instanceof Player p && p.level() == level) place(d, p);
        }
    }

    /** Through a portal together. */
    @SubscribeEvent
    static void onTravel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        DragonEntity d = HELD.remove(p.getUUID());
        if (d == null || d.isRemoved()) return;
        d.setCarrier(0);
        d.noPhysics = false;
        d.teleport(new TeleportTransition(p.level(), p.position(), Vec3.ZERO, p.getYRot(), 0F, Set.of(), arrived -> {
            if (!(arrived instanceof DragonEntity here)) return;
            here.setCarrier(p.getId());
            HELD.put(p.getUUID(), here);
        }));
    }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        DragonEntity d = HELD.remove(event.getEntity().getUUID());
        if (d != null && !d.isRemoved()) putDown(d, event.getEntity());
    }
}
