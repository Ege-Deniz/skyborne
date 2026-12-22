package dev.skyborne.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the sky isles are made of. It is solid, but daylight passes straight through it, so an isle never leaves the
 * land below it in the dark. Build a roof out of it and the room underneath stays as bright as a field.
 */
public class SkystoneBlock extends Block {
    public SkystoneBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 0;
    }
}
