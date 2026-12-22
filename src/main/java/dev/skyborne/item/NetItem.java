package dev.skyborne.item;

import dev.skyborne.entity.NetEntity;
import dev.skyborne.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A weighted net. The trappers throw them at dragons. Nothing says you can't throw them back. */
public class NetItem extends Item {
    public NetItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.NET.get(), SoundSource.PLAYERS, 0.8F, 1.1F);
        if (level instanceof ServerLevel server) {
            Projectile.spawnProjectileFromRotation(NetEntity::new, server, stack, player, 0.0F, 1.5F, 1.0F);
        }
        player.getCooldowns().addCooldown(stack, 16);
        stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }
}
