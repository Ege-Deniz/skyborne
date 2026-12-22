package dev.skyborne.block;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A basket for putting goats in, from above, at speed. Nearly three blocks across, one block to place. The cloth on it says
 * whose it is: gold is yours, blue is Isla's, orange is Tobb's and pink is Pip's. Use an empty hand to change it.
 */
public class GoatBasketBlock extends Block {
    public static final int GOLD = 0, BLUE = 1, ORANGE = 2, PINK = 3;
    public static final IntegerProperty TEAM = IntegerProperty.create("team", 0, 3);
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(-13, 0, -13, 29, 3, 29),
            Block.box(-13, 3, -13, 29, 14, -10), Block.box(-13, 3, 26, 29, 14, 29),
            Block.box(-13, 3, -10, -10, 14, 26), Block.box(26, 3, -10, 29, 14, 26));

    public GoatBasketBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(TEAM, GOLD));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TEAM);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            if (dev.skyborne.goatrun.GoatRun.isRunning(level, pos)) return InteractionResult.PASS;
            BlockState next = state.cycle(TEAM);
            level.setBlock(pos, next, Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.8F, 1.1F);
            player.sendOverlayMessage(Component.translatable("block.skyborne.goat_basket.team." + next.getValue(TEAM)));
        }
        return InteractionResult.SUCCESS;
    }

    /** Where the {@code i}th goat sits: round the edge first, then in the middle, then on top of each other. */
    public static Vec3 slot(BlockPos pos, int i) {
        int layer = i / 6;
        double a = (i % 6) * Math.PI / 3 + layer * 0.5;
        double r = layer == 0 ? 0.78 : layer == 1 ? 0.5 : 0.2;
        return new Vec3(pos.getX() + 0.5 + Math.cos(a) * r, pos.getY() + 0.19 + layer * 0.55, pos.getZ() + 0.5 + Math.sin(a) * r);
    }

    /** Anything that has got this far is in. */
    public static boolean holds(BlockPos pos, Vec3 at) {
        double dx = at.x - pos.getX() - 0.5, dz = at.z - pos.getZ() - 0.5, dy = at.y - pos.getY();
        return Math.abs(dx) < 1.45 && Math.abs(dz) < 1.45 && dy > -0.2 && dy < 1.9;
    }
}
