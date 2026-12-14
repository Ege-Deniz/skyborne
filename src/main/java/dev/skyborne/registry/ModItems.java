package dev.skyborne.registry;

import dev.skyborne.Skyborne;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Skyborne.MODID);

    /** Calls your bonded dragon to you. Placeholder for now: the calling logic comes in the Bond phase. */
    public static final DeferredItem<Item> DRAGON_WHISTLE = ITEMS.registerSimpleItem("dragon_whistle", p -> p.stacksTo(1));

    public static final DeferredItem<SpawnEggItem> DRAGON_SPAWN_EGG = ITEMS.registerItem("dragon_spawn_egg",
            SpawnEggItem::new, p -> p.spawnEgg(ModEntities.DRAGON.get()));

    private ModItems() {}
}
