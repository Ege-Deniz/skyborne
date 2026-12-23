package dev.skyborne.block;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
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
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * A dragon egg. Keep something hot within two blocks (a lit campfire, fire, lava or magma) and it slowly cracks,
 * then hatches into a baby of its species. It belongs to whoever put the egg there, wherever they are by then; an egg
 * nobody placed goes to the nearest player. Left cold, it just waits. Right-click it to see how close it is.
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
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof DragonEggBlockEntity egg)) return;
        egg.setPlacer(by instanceof Player && !(by instanceof FakePlayer) ? by.getUUID() : null); // a machine can put it down, but not bring it up
    }

    private static @Nullable UUID placerOf(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof DragonEggBlockEntity egg ? egg.placer() : null;
    }

    /** Warm, and far enough along: now and then something taps from inside. More often as it gets closer. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        int hatch = state.getValue(HATCH);
        if (hatch == 0 || random.nextInt(45) >= hatch || !isWarm(level, pos)) return;
        level.playLocalSound(pos, ModSounds.EGG_TICK.get(), SoundSource.BLOCKS, 0.3F + hatch * 0.1F, 0.9F + random.nextFloat() * 0.2F, false);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!isWarm(level, pos) || random.nextInt(2) != 0) return;
        int hatch = state.getValue(HATCH);
        if (hatch < 3) {
            level.setBlock(pos, state.setValue(HATCH, hatch + 1), Block.UPDATE_CLIENTS);
            // first it rocks; the shell only starts to go after that
            level.playSound(null, pos, (hatch == 0 ? ModSounds.EGG_TICK : ModSounds.EGG_CRACK).get(), SoundSource.BLOCKS, 1.0F, 0.9F + random.nextFloat() * 0.2F);
            if (hatch > 0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.2, 0.2, 0.2, 0);
        } else {
            hatch(level, pos, state);
        }
    }

    public static void hatch(ServerLevel level, BlockPos pos, BlockState state) {
        DragonSpecies species = DragonSpecies.byId(state.getValue(SPECIES));
        EggLineage lineage = level.getBlockEntity(pos) instanceof DragonEggBlockEntity be ? be.lineage() : null;
        UUID placer = placerOf(level, pos);
        level.removeBlock(pos, false);
        level.playSound(null, pos, ModSounds.EGG_HATCH.get(), SoundSource.BLOCKS, 1.0F, 0.95F + level.getRandom().nextFloat() * 0.1F);
        level.sendParticles(ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.02);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 24, 0.25, 0.25, 0.25, 0);
        DragonEntity baby = ModEntities.DRAGON.get().create(level, EntitySpawnReason.BREEDING);
        if (baby == null) return;
        baby.setSpecies(species);
        baby.inherit(lineage);
        baby.setBaby(true);
        baby.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.getRandom().nextFloat() * 360F, 0);
        Player owner = placer != null ? level.getServer().getPlayerList().getPlayer(placer)
                : level.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 24, false);
        if (owner != null) baby.tame(owner);
        else if (placer != null) { // not even in the game right now, but it's still theirs
            baby.setOwnerReference(EntityReference.of(placer));
            baby.setTame(true, true);
        }
        if (baby.isTame()) {
            baby.setTrust(45); // imprinted: it already half trusts you
            boolean there = owner != null && owner.level() == level && owner.distanceToSqr(baby) < 24 * 24;
            baby.remember(there ? "hatched" : "hatched_alone");
            if (owner != null) {
                dev.skyborne.progress.Achievements.grant(owner, "hatch");
                owner.sendSystemMessage(Component.translatable(there ? "egg.skyborne.hatched" : "egg.skyborne.hatched_alone", species.displayName()));
            }
        }
        level.addFreshEntity(baby);
        dev.skyborne.entity.YourName.firstWord(level, baby);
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
            player.sendOverlayMessage(Component.translatable("egg.skyborne.look", species.displayName(),
                    Component.translatable("egg.skyborne.stage." + state.getValue(HATCH)), Component.translatable(isWarm(level, pos) ? "egg.skyborne.warm" : "egg.skyborne.cold")));
        }
        return InteractionResult.SUCCESS;
    }

    /** Taking an egg out of a nest makes every wild dragon nearby furious with you. Picking up one that somebody put down is nobody's business. */
    @Override
    public BlockState playerWillDestroy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel server && !player.isCreative() && placerOf(level, pos) == null) DragonEntity.eggTaken(server, pos, player);
        return super.playerWillDestroy(level, pos, state, player);
    }
}
