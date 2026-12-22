package dev.skyborne.item;

import java.util.List;

import dev.skyborne.entity.DragonEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * One whistle for the whole flock. Your dragons hear it from 128 blocks away (in loaded chunks).
 *  - right-click: they take off and fly to you
 *  - sneak + right-click: they fly home to their roosts
 */
public class DragonWhistleItem extends Item {
    public DragonWhistleItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        boolean home = player.isShiftKeyDown();
        level.playSound(player, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 1.0F, home ? 1.2F : 1.8F);
        if (level instanceof ServerLevel server) {
            List<DragonEntity> dragons = server.getEntitiesOfClass(DragonEntity.class, player.getBoundingBox().inflate(128),
                    d -> d.isTame() && d.isOwnedBy(player) && !d.isBaby() && !d.isVehicle());
            int n = 0;
            for (DragonEntity d : dragons) {
                if (home ? d.sendHome() : d.comeAlong(player)) n++;
            }
            Component msg = n == 0
                    ? Component.literal(home ? "None of your dragons has a roost to go home to." : "No dragon of yours heard the whistle.").withStyle(ChatFormatting.GRAY)
                    : Component.literal(n + (n == 1 ? " dragon " : " dragons ") + (home ? "flying home." : "coming along.")).withStyle(ChatFormatting.AQUA);
            player.sendOverlayMessage(msg);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 1.0F, home ? 1.2F : 1.8F);
        }
        player.getCooldowns().addCooldown(player.getItemInHand(hand), 30);
        return InteractionResult.SUCCESS;
    }
}
