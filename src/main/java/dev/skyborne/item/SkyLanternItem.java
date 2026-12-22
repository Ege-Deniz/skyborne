package dev.skyborne.item;

import dev.skyborne.entity.SkyLanternEntity;
import dev.skyborne.progress.Achievements;
import dev.skyborne.world.LanternNight;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Light it and let go. A dye in your other hand colours the paper; a name from an anvil goes up with it. */
public class SkyLanternItem extends Item {
    public SkyLanternItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level instanceof ServerLevel server) {
            ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            DyeColor dye = other.get(DataComponents.DYE);
            Vec3 at = player.getEyePosition().add(Vec3.directionFromRotation(0, player.getYRot()).scale(0.9)).subtract(0, 0.4, 0);
            SkyLanternEntity.release(server, at, dye == null ? SkyLanternEntity.AMBER : dye.getTextureDiffuseColor() & 0xFFFFFF, stack.get(DataComponents.CUSTOM_NAME), player instanceof ServerPlayer p ? p : null);
            if (LanternNight.isOn(server, player.position())) Achievements.grant(player, "a_light_for_them");
        }
        player.getCooldowns().addCooldown(stack, 12);
        stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }
}
