package dev.skyborne.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** The great crystal in the Hollow. It has gone dim, but it isn't dead. */
public class HollowCrystalBlock extends Block {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public HollowCrystalBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT) || random.nextInt(24) != 0) return;
        level.addParticle(ParticleTypes.END_ROD, pos.getX() + random.nextDouble() * 1.4 - 0.2, pos.getY() + random.nextDouble(), pos.getZ() + random.nextDouble() * 1.4 - 0.2,
                0, 0.02 + random.nextDouble() * 0.03, 0);
    }
}
