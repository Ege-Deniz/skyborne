package dev.skyborne.item;

import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.SkyGateEntity;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.world.HollowRealm;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The tip of the Tyrant's broken horn. One long note, and the way to the Hollow opens in front of you. */
public class HollowHornItem extends Item {
    public HollowHornItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        boolean down = server.dimension() == HollowRealm.KEY;
        if (!down && (server.dimension() != Level.OVERWORLD || !server.canSeeSky(player.blockPosition().above()))) {
            player.sendOverlayMessage(Component.translatable("item.skyborne.hollow_horn.no_sky").withStyle(ChatFormatting.GRAY));
            return InteractionResult.FAIL;
        }
        boolean flying = player.getVehicle() instanceof DragonEntity d && d.isFlyingNow();
        Vec3 dir = Vec3.directionFromRotation(0, player.getYRot());
        // in the air it opens far enough ahead to line up for; on foot, a few steps away and standing on the ground
        double far = flying ? 64 : 11;
        while (far > 11 && !server.isPositionEntityTicking(BlockPos.containing(player.position().add(dir.scale(far))))) far -= 8;
        Vec3 at = player.position().add(dir.scale(far)).add(0, flying ? 0 : 4.2, 0);
        SkyGateEntity.open(server, at, player.getYRot(), 20 * 60, flying ? 12F : 5F);
        server.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.HORN.get(), SoundSource.PLAYERS, 4.0F, 1.0F);
        player.getCooldowns().addCooldown(player.getItemInHand(hand), 20 * 30);
        return InteractionResult.SUCCESS;
    }
}
