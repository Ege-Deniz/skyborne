package dev.skyborne.mixin;

import dev.skyborne.entity.DragonEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Leaves don't stop a dragon in the air: it goes up through a treetop with a rustle instead of being held down by one. Nor do they
 * push the camera into the back of its rider's head on the way. Everybody else, and a dragon on its feet, finds them as solid as ever.
 */
@Mixin(LeavesBlock.class)
abstract class LeavesBlockMixin extends Block {
    private LeavesBlockMixin(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (context instanceof EntityCollisionContext c && c.getEntity() instanceof Entity e
                && (e instanceof DragonEntity d ? d : e.getVehicle()) instanceof DragonEntity d && d.isFlyingNow()) return Shapes.empty();
        return super.getCollisionShape(state, level, pos, context);
    }
}
