package dev.skyborne.registry;

import dev.skyborne.Skyborne;
import dev.skyborne.block.DragonEggBlock;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Skyborne.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.skyborne"))
            .withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
            .icon(() -> ModItems.DRAGON_WHISTLE.get().getDefaultInstance())
            .displayItems((params, output) -> {
                ModItems.ITEMS.getEntries().forEach(item -> {
                    if (item.get() != ModItems.DRAGON_EGG.get()) output.accept(item.get());
                });
                for (DragonSpecies species : DragonSpecies.values()) output.accept(DragonEggBlock.eggStack(species));
            })
            .build());

    private ModCreativeTabs() {}
}
