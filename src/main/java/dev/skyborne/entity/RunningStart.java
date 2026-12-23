package dev.skyborne.entity;

import net.minecraft.core.PositionAndRotation;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * You come running and grab the saddle. One that trusts you doesn't stand there and wait to be turned round: it's facing the way
 * you were going, and it has already started.
 */
final class RunningStart {
    /** About as fast as you were. */
    private static final double PACE = 0.32;

    private RunningStart() {}

    /** Server, just before somebody gets on. True if it's going the same way they are. */
    static boolean turn(DragonEntity d, Player p) {
        if (!p.isSprinting() || d.feeling() < 2 || d.isFlyingNow() || d.isInWater()) return false;
        d.setYRot(p.getYRot());
        d.setYBodyRot(p.getYRot());
        d.setYHeadRot(p.getYRot());
        return true;
    }

    /** And just after. Whoever is in the saddle moves it on their own screen from here on, so that's who has to be told. */
    static void go(DragonEntity d, Player p) {
        if (!(p instanceof ServerPlayer sp) || d.getControllingPassenger() != p) return;
        Vec3 way = Vec3.directionFromRotation(0, d.getYRot()).scale(PACE);
        // only listened to if it's somewhere else than it was: a hair's breadth will do
        sp.connection.send(new ClientboundMoveVehiclePacket(PositionAndRotation.of(d.position().add(0, 0.002, 0), d.getYRot(), 0F)));
        sp.connection.send(new ClientboundSetEntityMotionPacket(d.getId(), way));
        d.remember("running_start");
    }
}
