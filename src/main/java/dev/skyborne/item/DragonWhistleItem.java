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
            for (DragonEntity d : DragonEntity.latestFirst(dragons)) {
                if (home ? d.sendHome() : d.comeAlong(player, n)) n++;
            }
            boolean far = !home && player instanceof net.minecraft.server.level.ServerPlayer p && dev.skyborne.entity.Companion.hurry(p);
            Component msg = n == 0
                    ? Component.translatable(far ? "whistle.skyborne.far" : home ? dragons.isEmpty() ? "whistle.skyborne.nobody" : "whistle.skyborne.stay" : "whistle.skyborne.nobody").withStyle(ChatFormatting.GRAY)
                    : Component.translatable(home ? n == 1 ? "whistle.skyborne.home" : "whistle.skyborne.home_all" : n == 1 ? "whistle.skyborne.come" : "whistle.skyborne.come_all").withStyle(ChatFormatting.GRAY);
            player.sendOverlayMessage(msg);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 1.0F, home ? 1.2F : 1.8F);
        }
        player.getCooldowns().addCooldown(player.getItemInHand(hand), 30);
        return InteractionResult.SUCCESS;
    }
}
