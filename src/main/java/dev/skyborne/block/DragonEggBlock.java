package dev.skyborne.block;

import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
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
 * A dragon egg. Keep something hot within two blocks (a lit campfire, fire, lava or magma) and it slowly cracks,
 * then hatches into a baby of its species, tamed to the nearest player. Left cold, it just waits.
 * Right-click it to see how close it is.
 */
public class DragonEggBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    public static final IntegerProperty SPECIES = IntegerProperty.create("species", 0, DragonSpecies.values().length - 1);
    public static final IntegerProperty HATCH = IntegerProperty.create("hatch", 0, 3);
    private static final VoxelShape SHAPE = Block.box(4, 0, 4, 12, 12, 12);

    public DragonEggBlock(Properties properties) {
        super(properties.randomTicks());
        this.registerDefaultState(this.stateDefinition.any().setValue(SPECIES, 0).setValue(HATCH, 0));
    }

    public static ItemStack eggStack(DragonSpecies species) {
        ItemStack stack = new ItemStack(ModItems.DRAGON_EGG.get());
        stack.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(SPECIES, species.ordinal()));
        return stack;
    }

    public static DragonSpecies speciesOf(ItemStack stack) {
        BlockItemStateProperties props = stack.get(DataComponents.BLOCK_STATE);
        Integer id = props == null ? null : props.get(SPECIES);
        return DragonSpecies.byId(id == null ? 0 : id);
    }

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DragonEggBlockEntity(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SPECIES, HATCH);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!isWarm(level, pos) || random.nextInt(2) != 0) return;
        int hatch = state.getValue(HATCH);
        if (hatch < 3) {
            level.setBlock(pos, state.setValue(HATCH, hatch + 1), Block.UPDATE_CLIENTS);
            level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.8F, 0.8F + random.nextFloat() * 0.3F);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
        } else {
            hatch(level, pos, state);
        }
    }

    public static void hatch(ServerLevel level, BlockPos pos, BlockState state) {
        DragonSpecies species = DragonSpecies.byId(state.getValue(SPECIES));
        EggLineage lineage = level.getBlockEntity(pos) instanceof DragonEggBlockEntity be ? be.lineage() : null;
        level.removeBlock(pos, false);
        level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 1.0F, 0.7F);
        level.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 20, 0.3, 0.3, 0.3, 0.05);
        DragonEntity baby = ModEntities.DRAGON.get().create(level, EntitySpawnReason.BREEDING);
        if (baby == null) return;
        baby.setSpecies(species);
        baby.inherit(lineage);
        baby.setBaby(true);
        baby.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360F, 0);
        Player nearest = level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 24, false);
        if (nearest != null) {
            baby.tame(nearest);
            baby.setTrust(45); // imprinted: it already half trusts you
            baby.remember("hatched");
            dev.skyborne.progress.Achievements.grant(nearest, "hatch");
            nearest.sendSystemMessage(Component.literal("A ").append(species.displayName()).append(" hatched! It imprinted on you."));
        }
        level.addFreshEntity(baby);
        level.sendParticles(ParticleTypes.HEART, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 5, 0.4, 0.3, 0.4, 0);
    }

    static boolean isWarm(Level level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 1, 2))) {
            if (UpdraftVentBlock.isHeat(level.getBlockState(p))) return true;
        }
        return false;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            DragonSpecies species = DragonSpecies.byId(state.getValue(SPECIES));
            String[] stages = {"still and quiet", "rocking a little", "cracked", "about to hatch"};
            String warmth = isWarm(level, pos) ? "It's warm." : "It's cold. Put a lit campfire, fire, lava or magma within two blocks.";
            player.sendOverlayMessage(species.displayName().copy().append(" egg: " + stages[state.getValue(HATCH)] + ". " + warmth));
        }
        return InteractionResult.SUCCESS;
    }

    /** Taking an egg makes every wild dragon nearby furious with you. */
    @Override
    public BlockState playerWillDestroy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel server && !player.isCreative()) DragonEntity.eggTaken(server, pos, player);
        return super.playerWillDestroy(level, pos, state, player);
    }
}
