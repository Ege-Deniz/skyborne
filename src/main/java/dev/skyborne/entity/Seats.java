package dev.skyborne.entity;

import dev.skyborne.progress.Achievements;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/** The second half of the saddle, and who gets to sit there. */
public final class Seats {
    public static final double REACH = 6;

    private Seats() {}

    /** Whoever from Haven is sitting behind the rider. */
    public static @Nullable HavenFolkEntity friendOn(DragonEntity d) {
        for (var p : d.getPassengers()) if (p instanceof HavenFolkEntity folk) return folk;
        return null;
    }

    /** Somebody close enough to climb up. Works on either side, so the screen can say who. */
    public static @Nullable HavenFolkEntity friendNear(DragonEntity d) {
        if (!d.hasDragonSaddle() || d.isBaby() || d.ridersOn() > 1) return null;
        HavenFolkEntity best = null;
        for (HavenFolkEntity f : d.level().getEntitiesOfClass(HavenFolkEntity.class, d.getBoundingBox().inflate(REACH), f -> f.isAlive() && !f.isPassenger())) {
            if (best == null || f.distanceToSqr(d) < best.distanceToSqr(d)) best = f;
        }
        return best;
    }

    /** Server: the claw key, on the ground. True if somebody got on or off. */
    static boolean press(DragonEntity d, ServerLevel level, ServerPlayer rider) {
        HavenFolkEntity on = friendOn(d);
        if (on != null) {
            on.stopRiding();
            on.ride().over(rider, d);
            return true;
        }
        HavenFolkEntity near = friendNear(d);
        if (near == null) return false;
        if (!near.startRiding(d, true, true)) return false;
        near.ride().begin(rider, d);
        Achievements.grant(rider, "room_for_one_more");
        return true;
    }

    /** One line from one person, the way everybody in Haven talks to you. */
    public static void say(ServerPlayer to, HavenFolkEntity.Who who, Component line) {
        to.sendSystemMessage(Component.empty().append(Component.translatable("folk.skyborne." + who.id).withStyle(net.minecraft.ChatFormatting.GOLD))
                .append(Component.literal("  ")).append(line.copy().withStyle(net.minecraft.ChatFormatting.WHITE)));
    }
}
