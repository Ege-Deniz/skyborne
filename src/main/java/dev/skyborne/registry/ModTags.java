package dev.skyborne.registry;

import dev.skyborne.Skyborne;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

public final class ModTags {
    /** What dragons eat: tames wild dragons, heals tamed ones, makes them breed. data/skyborne/tags/item/dragon_food.json */
    public static final TagKey<Item> DRAGON_FOOD = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragon_food"));

    private ModTags() {}
}
