package dev.skyborne.block;

import dev.skyborne.registry.ModTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Holds up to 8 fish. Dragons living nearby eat from it every morning (well-fed dragons recover stamina faster)
 * and whenever they are hurt. Fill it by hand or with Fish Traps.
 */
public class FeedingTroughBlock extends Block {
    public static final int MAX_FOOD = 8;
    public static final IntegerProperty FOOD = IntegerProperty.create("food", 0, MAX_FOOD);
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 7, 15);

    public FeedingTroughBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(FOOD, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FOOD);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(ModTags.DRAGON_FOOD)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        int food = state.getValue(FOOD);
        if (food >= MAX_FOOD) {
            if (!level.isClientSide()) player.sendOverlayMessage(inside(food));
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide()) {
            stack.consume(1, player);
            level.setBlock(pos, state.setValue(FOOD, food + 1), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.FISH_SWIM, SoundSource.BLOCKS, 0.6F, 1.2F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            player.sendOverlayMessage(inside(state.getValue(FOOD)));
        }
        return InteractionResult.SUCCESS;
    }

    /** What you'd say if you looked in and somebody asked. */
    private static Component inside(int food) {
        String how = food <= 0 ? "empty" : food <= 2 ? "low" : food < MAX_FOOD ? "some" : "full";
        return Component.translatable("trough.skyborne." + how).withStyle(ChatFormatting.GRAY);
    }

    /** Adds one fish if there is room. */
    public static boolean addFood(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof FeedingTroughBlock) || s.getValue(FOOD) >= MAX_FOOD) return false;
        level.setBlock(pos, s.setValue(FOOD, s.getValue(FOOD) + 1), Block.UPDATE_ALL);
        return true;
    }

    /** Takes one fish if there is one. */
    public static boolean takeFood(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof FeedingTroughBlock) || s.getValue(FOOD) <= 0) return false;
        level.setBlock(pos, s.setValue(FOOD, s.getValue(FOOD) - 1), Block.UPDATE_ALL);
        return true;
    }
}
