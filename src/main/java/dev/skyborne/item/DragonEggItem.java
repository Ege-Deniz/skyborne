package dev.skyborne.item;

import dev.skyborne.block.DragonEggBlock;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/** One item for all six eggs; the species rides along in the block-state component. */
public class DragonEggItem extends BlockItem {
    public DragonEggItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.skyborne.dragon_egg.named", DragonEggBlock.speciesOf(stack).displayName());
    }
}
