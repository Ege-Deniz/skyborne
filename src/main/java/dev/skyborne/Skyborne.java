package dev.skyborne;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.skyborne.config.SkyborneConfig;
import dev.skyborne.registry.ModBlockEntities;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModCreativeTabs;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModDataComponents;
import dev.skyborne.registry.ModItems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Entry point of Skyborne Dragons. Everything the mod adds is registered from here.
 */
@Mod(Skyborne.MODID)
public class Skyborne {
    public static final String MODID = "skyborne";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Skyborne(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModDataComponents.COMPONENTS.register(modEventBus);
        dev.skyborne.registry.ModFeatures.FEATURE_TYPES.register(modEventBus);
        dev.skyborne.registry.ModFeatures.GENERATORS.register(modEventBus);
        dev.skyborne.registry.ModSounds.SOUNDS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModCreativeTabs.TABS.register(modEventBus);

        modEventBus.addListener(this::commonSetup);
        modContainer.registerConfig(ModConfig.Type.SYNCED, SkyborneConfig.SPEC);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Skyborne Dragons loaded. Time to fly.");
    }
}
