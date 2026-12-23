package dev.skyborne.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.skyborne.entity.DragonEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A server puts a vehicle back when it has gone more than ten blocks further in a tick than its speed accounts for. That was
 * meant for boats. After a hiccup in the connection a dragon in a dive covers that easily, and gets snapped back for it.
 */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class MoveVehicleMixin {
    /** The game compares squared distances: 60 blocks is most of a second at a dragon's very fastest. */
    private static final double SKYBORNE_FLYING_LIMIT = 60.0 * 60.0;

    @Shadow
    public ServerPlayer player;

    /**
     * Only for a dragon in the air, and still a limit. Everything after it (walls, collisions) is checked as ever. If another
     * mod has changed this line there's nothing to find; then nothing happens and the game's own limit stays, hence require = 0.
     */
    @ModifyExpressionValue(method = "handleMoveVehicle", at = @At(value = "CONSTANT", args = "doubleValue=100.0"), require = 0)
    private double skyborne$roomToFly(double limit) {
        return this.player.getRootVehicle() instanceof DragonEntity dragon && dragon.isFlyingNow() ? Math.max(limit, SKYBORNE_FLYING_LIMIT) : limit;
    }
}
