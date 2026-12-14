package dev.skyborne;

import dev.skyborne.client.DragonRenderer;
import dev.skyborne.registry.ModEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-only setup: renderers, key bindings and screens go here. Never loads on a dedicated server.
 */
@Mod(value = Skyborne.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public class SkyborneClient {
    public SkyborneClient(ModContainer container) {
        // Adds a "Config" button for this mod on the Mods screen.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.DRAGON.get(), DragonRenderer::new);
    }
}
