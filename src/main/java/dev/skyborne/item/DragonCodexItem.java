package dev.skyborne.item;

import java.util.function.Consumer;
import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.registry.ModDataComponents;
import dev.skyborne.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * A field guide that fills itself in. Carry it and every species you get close to is written into it, with what it
 * breathes, where it lives and the trick it can learn. Right-click to read it.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public class DragonCodexItem extends Item {
    /** Set by the client to open the codex screen. A no-op on a dedicated server. */
    public static Consumer<ItemStack> openScreen = stack -> {};

    public DragonCodexItem(Properties properties) {
        super(properties);
    }

    public static int seen(ItemStack stack) {
        Integer bits = stack.get(ModDataComponents.CODEX_SEEN.get());
        return bits == null ? 0 : bits;
    }

    public static boolean hasSeen(ItemStack stack, DragonSpecies species) {
        return (seen(stack) & (1 << species.ordinal())) != 0;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) openScreen.accept(stack);
        player.playSound(SoundEvents.BOOK_PAGE_TURN, 1.0F, 1.0F);
        return InteractionResult.SUCCESS;
    }

    /** Twice a second: write down any species near a player carrying a codex. */
    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % 10 != 0) return;
        ItemStack codex = null;
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(ModItems.DRAGON_CODEX.get())) {
                codex = inv.getItem(i);
                break;
            }
        }
        if (codex == null) return;
        int bits = seen(codex), before = bits;
        DragonSpecies found = null;
        for (DragonEntity d : player.level().getEntitiesOfClass(DragonEntity.class, player.getBoundingBox().inflate(24), e -> e.isAlive())) {
            int bit = 1 << d.getSpecies().ordinal();
            if ((bits & bit) == 0 && player.hasLineOfSight(d)) {
                bits |= bit;
                found = d.getSpecies();
            }
        }
        if (bits == before) return;
        dev.skyborne.progress.Achievements.grant(player, "field_notes");
        codex.set(ModDataComponents.CODEX_SEEN.get(), bits);
        int count = Integer.bitCount(bits);
        player.sendSystemMessage(Component.translatable("codex.skyborne.new_entry", found.displayName().copy().withColor(found.color))
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.4F);
        if (count == DragonSpecies.values().length) {
            dev.skyborne.progress.Achievements.grant(player, "naturalist");
            player.sendSystemMessage(Component.translatable("codex.skyborne.complete").withStyle(ChatFormatting.GOLD));
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F, 1.0F);
        }
    }
}
