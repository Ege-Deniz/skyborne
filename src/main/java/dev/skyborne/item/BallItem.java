package dev.skyborne.item;

import dev.skyborne.entity.BallEntity;
import dev.skyborne.entity.Fetch;
import dev.skyborne.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Wool, wound tight. Throw it. */
public class BallItem extends Item {
    public BallItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.BALL.get(), SoundSource.PLAYERS, 0.5F, 1.4F);
        if (level instanceof ServerLevel server) {
            BallEntity ball = Projectile.spawnProjectileFromRotation(BallEntity::new, server, stack, player, 0.0F, 1.25F, 0.6F);
            if (player instanceof ServerPlayer p) Fetch.thrown(ball, p, server);
        }
        player.getCooldowns().addCooldown(stack, 10);
        stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }
}
