package dev.skyborne.world;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Carry;
import dev.skyborne.entity.Shelter;
import dev.skyborne.entity.SkyLanternEntity;
import dev.skyborne.entity.WildFlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Leaving one world and opening another doesn't restart the game, so whatever is only kept in memory has to be let go of here.
 * Otherwise a flock from the last world would still count as being in the sky of this one.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class WorldClosed {
    private WorldClosed() {}

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        WildFlock.forget();
        Carry.forget();
        Shelter.forget();
        dev.skyborne.entity.YourName.forget();
        dev.skyborne.entity.Companion.forget();
        SkyLanternEntity.forget();
        LanternNight.forget();
        GreatCrossing.forget();
        Starfall.forget();
        ElderSightings.forget();
        ThreeNotes.forget();
        HavenSite.forget();
        FourNames.forget();
        dev.skyborne.haven.PipDraws.forget();
        HollowRealm.forget();
        Somewhere.forget();
        CloudNight.forget();
        dev.skyborne.entity.UnderTheWater.forget();
    }
}
