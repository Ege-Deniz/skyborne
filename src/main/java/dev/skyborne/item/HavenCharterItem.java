package dev.skyborne.item;

import dev.skyborne.world.HavenSite;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * Creative only. Right-click on open ground to raise a whole dragon village around you (it levels a 69 by 69
 * block square), with a tamed, saddled dragon of every species already living in its stables.
 */
public class HavenCharterItem extends Item {
    public HavenCharterItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!player.isCreative()) {
            player.sendOverlayMessage(Component.literal("The Haven Charter only works in creative mode (or use /skyborne haven).").withStyle(ChatFormatting.GRAY));
            return InteractionResult.FAIL;
        }
        if (!player.isSecondaryUseActive()) {
            player.sendOverlayMessage(Component.literal("This levels the land around you and builds a whole village. Sneak + right-click to do it.").withStyle(ChatFormatting.GOLD));
            return InteractionResult.SUCCESS;
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer p) HavenSite.raise(server, p);
        return InteractionResult.SUCCESS;
    }
}
