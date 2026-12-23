package dev.skyborne.block;

import java.util.Comparator;
import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.skyborne.entity.DragonEntity;
import dev.skyborne.registry.ModBlockEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A dragon's bed. Put it down and the one with you that has none moves in. Right-click to hear what its dragon thinks of the
 * place; sneak + right-click to give it to another.
 * One dragon per roost, so a bigger flock needs a bigger aerie.
 */
public class RoostBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = BaseEntityBlock.box(0, 0, 0, 16, 6, 16);
    /** A dragon lies in the straw, not on top of it. That's also what gets a big one in and out under a ceiling three blocks up. */
    private static final VoxelShape SUNK = BaseEntityBlock.box(0, 0, 0, 16, 1, 16);

    public RoostBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // whoever doesn't say who's asking is usually a dragon's own legs, wondering whether to jump. It's lying in it already
        return context instanceof net.minecraft.world.phys.shapes.EntityCollisionContext c && c.getEntity() != null
                && !(c.getEntity() instanceof dev.skyborne.entity.DragonEntity) ? SHAPE : SUNK;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RoostBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, ModBlockEntities.ROOST.get(), RoostBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof RoostBlockEntity roost)) {
            return InteractionResult.SUCCESS;
        }
        if (!player.isShiftKeyDown() && roost.spare().hasGuest()) {
            player.sendSystemMessage(Component.translatable("nest.skyborne.guest").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown() && !claim(server, pos, player, roost)) return InteractionResult.SUCCESS;
        roost.rescan();
        DragonEntity sleeper = roost.findDragon(server);
        MutableComponent words = sleeper != null ? Component.translatable("roost.skyborne.home", sleeper.getDisplayName())
                : Component.translatable(roost.dragonId() != null ? "roost.skyborne.out" : "roost.skyborne.empty");
        if (sleeper != null) words.append(" ").append(roost.words((int) dev.skyborne.progress.Journey.day(level)));
        player.sendSystemMessage(words.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        return InteractionResult.SUCCESS;
    }

    /** The one that's with you, if it's here; otherwise whichever has nowhere to sleep. False if nobody moves in. */
    private static boolean claim(ServerLevel level, BlockPos pos, Player player, RoostBlockEntity roost) {
        List<DragonEntity> dragons = level.getEntitiesOfClass(DragonEntity.class, player.getBoundingBox().inflate(24),
                d -> d.isTame() && d.isOwnedBy(player) && !pos.equals(d.getHomePos()));
        DragonEntity dragon = dragons.stream()
                .min(Comparator.<DragonEntity>comparingInt(d -> d.isCompanion() ? 0 : d.getHomePos() == null ? 1 : 2).thenComparingDouble(d -> d.distanceToSqr(player)))
                .orElse(null);
        DragonEntity previous = roost.findDragon(level);
        // it lives here already, and nobody here needs the bed more
        if (previous != null && previous.isOwnedBy(player) && (dragon == null || previous.isCompanion() || !dragon.isCompanion() && dragon.getHomePos() != null)) return true;
        if (dragon == null) {
            player.sendOverlayMessage(Component.translatable("roost.skyborne.nobody").withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (previous != null && previous.getKeeper() != null) { // there are empty ones, and they were swept this morning
            player.sendOverlayMessage(Component.translatable("kept.skyborne.bed", previous.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (roost.dragonId() != null && roost.keeper() != null && !roost.keeper().equals(player.getUUID()) && !player.isCreative()) {
            player.sendOverlayMessage(Component.translatable("roost.skyborne.taken").withStyle(ChatFormatting.GRAY));
            return false;
        }
        if (previous != null && previous != dragon) previous.clearDragonHome();
        if (dragon.getHomePos() != null) dragon.clearDragonHome();
        roost.setDragon(dragon.getUUID());
        roost.setKeeper(player.getUUID());
        dragon.setDragonHome(pos, roost.rescan().tier());
        level.playSound(null, pos, dev.skyborne.registry.ModSounds.FLAP.get(), SoundSource.NEUTRAL, 0.6F, 1.4F);
        dev.skyborne.entity.LooksRound.shown(dragon, player, pos);
        return true;
    }

    /** Put down a bed, and whoever is with you and has none comes over to see what sort of place this is. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.@Nullable LivingEntity by, net.minecraft.world.item.ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel server && by instanceof net.minecraft.server.level.ServerPlayer p) dev.skyborne.entity.LooksRound.invite(server, p, pos);
    }
}
