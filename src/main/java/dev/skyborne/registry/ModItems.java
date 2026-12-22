package dev.skyborne.registry;

import dev.skyborne.Skyborne;
import dev.skyborne.item.DragonCodexItem;
import dev.skyborne.item.DragonEggItem;
import dev.skyborne.item.DragonWhistleItem;
import dev.skyborne.item.HavenCharterItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Skyborne.MODID);

    /** Right-click: your dragons fly to you. Sneak + right-click: they fly home to their roosts. */
    public static final DeferredItem<DragonWhistleItem> DRAGON_WHISTLE = ITEMS.registerItem("dragon_whistle", DragonWhistleItem::new, p -> p.stacksTo(1));

    /** Use on a tamed adult dragon so you can ride it. Shears take it off again. */
    public static final DeferredItem<Item> DRAGON_SADDLE = ITEMS.registerSimpleItem("dragon_saddle", p -> p.stacksTo(1));

    public static final DeferredItem<SpawnEggItem> DRAGON_SPAWN_EGG = ITEMS.registerItem("dragon_spawn_egg",
            SpawnEggItem::new, p -> p.spawnEgg(ModEntities.DRAGON.get()));

    /** All the eggs; the species is stored on the stack. */
    public static final DeferredItem<DragonEggItem> DRAGON_EGG = ITEMS.registerItem("dragon_egg",
            p -> new DragonEggItem(ModBlocks.DRAGON_EGG.get(), p), p -> p.stacksTo(16).useBlockDescriptionPrefix());

    /** Creative only: builds a whole dragon village around you, with a tamed dragon of every species. */
    public static final DeferredItem<HavenCharterItem> HAVEN_CHARTER = ITEMS.registerItem("haven_charter", HavenCharterItem::new, p -> p.stacksTo(1));

    /** A field guide that fills itself in as you meet each species. */
    public static final DeferredItem<DragonCodexItem> DRAGON_CODEX = ITEMS.registerItem("dragon_codex", DragonCodexItem::new,
            p -> p.stacksTo(1));

    /** A dragon's idea of a perfect snack. Every dragon loves these, wild or tame. */
    public static final DeferredItem<Item> DRAGON_TREAT = ITEMS.registerSimpleItem("dragon_treat", p -> p.stacksTo(64));

    /** What a falling star leaves behind. Give it to a dragon you love, or put it in a lantern. */
    public static final DeferredItem<Item> FALLEN_STAR = ITEMS.registerSimpleItem("fallen_star",
            p -> p.stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE).fireResistant());

    /** Hang them behind the saddle. Sneak and use an empty hand on the back half of the dragon to open them. */
    public static final DeferredItem<Item> SADDLEBAGS = ITEMS.registerSimpleItem("saddlebags", p -> p.stacksTo(1));

    /** What trappers throw. Works on them too. */
    public static final DeferredItem<dev.skyborne.item.NetItem> NET = ITEMS.registerItem("net", dev.skyborne.item.NetItem::new, p -> p.stacksTo(16));

    /** Made from what the Tyrant left behind. Opens the way to the Hollow, from anywhere with a sky. */
    public static final DeferredItem<dev.skyborne.item.HollowHornItem> HOLLOW_HORN = ITEMS.registerItem("hollow_horn", dev.skyborne.item.HollowHornItem::new,
            p -> p.stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC).fireResistant());

    /** For throwing. What happens next is up to your dragon. */
    public static final DeferredItem<dev.skyborne.item.BallItem> BALL = ITEMS.registerItem("woolly_ball", dev.skyborne.item.BallItem::new, p -> p.stacksTo(16));

    /** Light it, let go. */
    public static final DeferredItem<dev.skyborne.item.SkyLanternItem> SKY_LANTERN = ITEMS.registerItem("sky_lantern", dev.skyborne.item.SkyLanternItem::new, p -> p.stacksTo(16));

    /** Six flowers on a string. Put it on your dragon; shears take it off again. */
    public static final DeferredItem<Item> FLOWER_GARLAND = ITEMS.registerSimpleItem("flower_garland", p -> p.stacksTo(16));

    static {
        ITEMS.registerSimpleBlockItem(ModBlocks.GOAT_BASKET);
        ITEMS.registerSimpleBlockItem(ModBlocks.HOLLOW_CRYSTAL);
        ITEMS.registerSimpleBlockItem(ModBlocks.SKYSTONE);
        ITEMS.registerSimpleBlockItem(ModBlocks.SKYSTONE_BRICKS);
        ITEMS.registerSimpleBlockItem(ModBlocks.SKY_SOIL);
        ITEMS.registerSimpleBlockItem(ModBlocks.SKY_TURF);
        ITEMS.registerSimpleBlockItem(ModBlocks.STAR_LANTERN);
        ITEMS.registerSimpleBlockItem(ModBlocks.ROOST);
        ITEMS.registerSimpleBlockItem(ModBlocks.FEEDING_TROUGH);
        ITEMS.registerSimpleBlockItem(ModBlocks.FISH_TRAP);
        ITEMS.registerSimpleBlockItem(ModBlocks.UPDRAFT_VENT);
        ITEMS.registerSimpleBlockItem(ModBlocks.GALE_RING);
    }

    private ModItems() {}
}
