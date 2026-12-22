package dev.skyborne;

import dev.skyborne.client.DragonRenderer;
import dev.skyborne.client.FlightClient;
import dev.skyborne.config.SkyborneClientConfig;
import dev.skyborne.registry.ModEntities;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-only setup: renderers, the flight camera and HUD, and settings. Never loads on a dedicated server.
 */
@Mod(value = Skyborne.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public class SkyborneClient {
    public SkyborneClient(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, SkyborneClientConfig.SPEC);
        // Adds a "Config" button for this mod on the Mods screen.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        FlightClient.init();
        dev.skyborne.item.DragonCodexItem.openScreen = stack -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new dev.skyborne.client.CodexScreen(stack));
    }

    @SubscribeEvent
    static void registerPayloads(net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent event) {
        event.register(dev.skyborne.network.StoryPayload.TYPE, (msg, context) -> {
            var mc = net.minecraft.client.Minecraft.getInstance();
            if (mc.level != null && mc.level.getEntity(msg.dragon()) instanceof dev.skyborne.entity.DragonEntity dragon) {
                mc.gui.setScreen(new dev.skyborne.client.StoryScreen(msg, dragon));
            }
        });
    }

    @SubscribeEvent
    static void registerKeys(net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent event) {
        FlightClient.registerKeys(event);
    }

    @SubscribeEvent
    static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.DRAGON.get(), DragonRenderer::new);
        event.registerEntityRenderer(ModEntities.FALLING_STAR.get(), context -> new net.minecraft.client.renderer.entity.ThrownItemRenderer<>(context, 4.0F, true));
        event.registerEntityRenderer(ModEntities.ELDER.get(), dev.skyborne.client.ElderRenderer::new);
        event.registerEntityRenderer(ModEntities.DRAGON_BLAST.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
    }

    @SubscribeEvent
    static void registerHud(RegisterGuiLayersEvent event) {
        FlightClient.registerHud(event);
    }
}
