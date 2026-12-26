package dev.skyborne.client;

import dev.skyborne.Skyborne;
import dev.skyborne.config.SkyborneClientConfig;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.NetEntity;
import dev.skyborne.entity.TrapperEntity;
import dev.skyborne.entity.TyrantEntity;
import dev.skyborne.flight.QuietTop;
import dev.skyborne.network.SkyPayload;
import dev.skyborne.world.HollowRealm;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** What the sky needs to know from this side: which keys are down, and whether now is a bad moment. */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class SkyClient {
    /** Told already since the game was opened. The diary only keeps the first anyway. */
    private static final Set<UUID> TOLD = new HashSet<>();

    private SkyClient() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        QuietTop.keys = SkyClient::keys;
        QuietTop.unwelcome = SkyClient::badMoment;
        QuietTop.happened = d -> {
            if (TOLD.add(d.getUUID())) ClientPacketDistributor.sendToServer(new SkyPayload(SkyPayload.QUIET_TOP));
        };
    }

    private static int keys() {
        var o = Minecraft.getInstance().options;
        KeyMapping[] all = {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint, o.keyAttack, o.keyUse, o.keyPickItem, o.keyDrop,
                o.keySwapOffhand, o.keyInventory, o.keyTogglePerspective, FlightClient.SKILL_KEY, FlightClient.LEAP_KEY, FlightClient.CLAW_KEY};
        int down = 0;
        for (int i = 0; i < all.length; i++) if (all[i].isDown()) down |= 1 << i;
        return down;
    }

    private static boolean badMoment() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !SkyborneClientConfig.QUIET_TOP.get() || LetGo.leading() || FlightClient.racing(mc.level)) return true;
        if (mc.player.hurtTime > 0 || mc.player.getVehicle() instanceof DragonEntity d && d.hurtTime > 0) return true;
        // nobody stands still in the air in front of somebody with a net (this is only asked when it's about to happen, not all the time)
        if (!mc.level.getEntitiesOfClass(TrapperEntity.class, mc.player.getBoundingBox().inflate(64), t -> !t.gaveUp()).isEmpty()
                || !mc.level.getEntitiesOfClass(NetEntity.class, mc.player.getBoundingBox().inflate(48)).isEmpty()) return true;
        return mc.level.dimension() == HollowRealm.KEY && mc.level.getGameTime() < TyrantEntity.clientFightUntil;
    }

    @SubscribeEvent
    static void register(RegisterClientPayloadHandlersEvent event) {
        event.register(dev.skyborne.network.SeawardPayload.TYPE, (msg, context) -> Birds.onSeaward(msg));
        event.register(dev.skyborne.network.ChartPayload.TYPE, (msg, context) -> ChartScreen.onChart(msg));
        event.register(SkyPayload.TYPE, (msg, context) -> {
            if (msg.what().equals(SkyPayload.QUIET_TOP) && context.player().getVehicle() instanceof DragonEntity d) d.flight.top.ask();
            if (msg.what().equals(SkyPayload.CLOUD_LIGHT)) CloudLight.show();
        });
    }
}
