package dev.skyborne.item;

import dev.skyborne.block.DragonEggBlock;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** One item for all nine eggs; the species rides along in the block-state component. */
public class DragonEggItem extends BlockItem {
    public DragonEggItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display,
                                java.util.function.Consumer<Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        super.appendHoverText(stack, context, display, lines, flag);
        dev.skyborne.block.EggLineage lineage = stack.get(dev.skyborne.registry.ModDataComponents.EGG_LINEAGE.get());
        if (lineage != null && !lineage.mother().isEmpty() && !lineage.father().isEmpty()) {
            lines.accept(Component.translatable("item.skyborne.dragon_egg.parents", lineage.mother(), lineage.father()).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.skyborne.dragon_egg.named", DragonEggBlock.speciesOf(stack).displayName());
    }
}
