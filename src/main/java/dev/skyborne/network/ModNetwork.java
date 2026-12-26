package dev.skyborne.network;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightPhysics;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = Skyborne.MODID)
public final class ModNetwork {
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("10");
        registrar.playToServer(RiderStatePayload.TYPE, RiderStatePayload.CODEC, RiderStatePayload::handle);
        registrar.playToServer(BreathPayload.TYPE, BreathPayload.CODEC, BreathPayload::handle);
        registrar.playToServer(SkillPayload.TYPE, SkillPayload.CODEC, SkillPayload::handle);
        registrar.playToServer(AchievePayload.TYPE, AchievePayload.CODEC, AchievePayload::handle);
        registrar.playToServer(LeapPayload.TYPE, LeapPayload.CODEC, LeapPayload::handle);
        registrar.playToServer(RollPayload.TYPE, RollPayload.CODEC, RollPayload::handle);
        registrar.playToServer(ClawPayload.TYPE, ClawPayload.CODEC, ClawPayload::handle);
        registrar.playToServer(LetGoPayload.TYPE, LetGoPayload.CODEC, LetGoPayload::handle);
        registrar.playToClient(SomewherePayload.TYPE, SomewherePayload.CODEC);
        registrar.playToClient(StoryPayload.TYPE, StoryPayload.CODEC);
        registrar.playToClient(RunPayload.TYPE, RunPayload.CODEC);
        registrar.playToClient(NightPayload.TYPE, NightPayload.CODEC);
        registrar.playToClient(SeawardPayload.TYPE, SeawardPayload.CODEC);
        registrar.playToClient(ChartPayload.TYPE, ChartPayload.CODEC);
        registrar.playToServer(ChartPayload.Ask.TYPE, ChartPayload.Ask.CODEC, ChartPayload.Ask::handle);
    }

    /**
     * Sneak is "dive" while flying, so it must not throw you off a dragon high in the air.
     * You can still get off once you are near the ground.
     */
    @SubscribeEvent
    static void onDismount(EntityMountEvent event) {
        if (dev.skyborne.world.HollowRealm.isTravelling()) return; // going through a gate means getting off and on again
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof DragonEntity dragon && event.getEntityMounting() instanceof Player player
                && player.isAlive() && dragon.isAlive() && player.isShiftKeyDown() && dragon.isFlyingNow()
                && FlightPhysics.gapBelow(dragon.level(), dragon.position(), 4) > 3) {
            event.setCanceled(true);
        }
    }

    private ModNetwork() {}
}
