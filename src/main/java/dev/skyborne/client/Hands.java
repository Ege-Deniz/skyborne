package dev.skyborne.client;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Whether what you're holding has a use for the use button, up in the air. If it hasn't, the dragon can have it. */
public final class Hands {
    /** The kinds of item that do something of their own when used at nothing: throw, blow, open, call. */
    private static final ClassValue<Boolean> OWN_USE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("use", Level.class, Player.class, InteractionHand.class).getDeclaringClass() != Item.class;
            } catch (NoSuchMethodException e) {
                return true; // no telling, so leave it alone
            }
        }
    };

    private Hands() {}

    /** A sword, a pickaxe, a block or a stick does nothing up there. A spyglass, a bow, a snowball or your lunch does. */
    public static boolean busy(ItemStack main, ItemStack off, LivingEntity who) {
        if (!main.isEmpty() && (main.getUseDuration(who) > 0 || main.has(DataComponents.EQUIPPABLE) || OWN_USE.get(main.getItem().getClass()))) return true;
        return off.has(DataComponents.CONSUMABLE); // a shield, a torch or a totem is only being carried
    }
}
