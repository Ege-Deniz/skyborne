package dev.skyborne.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.network.SeawardPayload;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/** Getting there. Places have names, and you hear them once, when you first come to them. */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Landfall {
    private static final int NAMES = 18;
    private static final double SEEN = 460;
    private static final Map<UUID, List<SeawardPayload.One>> TOLD = new HashMap<>();
    private static final Map<UUID, Vec3> WAS = new HashMap<>();

    private Landfall() {}

    /** What people call it, or would. {@code kind} is "needles", "valley" or "isle". */
    public static Component name(String kind, long seed) {
        return Component.translatable(key(kind, seed));
    }

    static String key(String kind, long seed) {
        return "place.skyborne." + kind + "." + (1 + Math.floorMod(Isles.mix(seed, 21, 8), NAMES));
    }

    public static String kind(Skerries.Place p) {
        return p.kind() == Skerries.Kind.KETTLE ? "valley" : "needles";
    }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        TOLD.remove(event.getEntity().getUUID());
        WAS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        boolean here = level.dimension() == Level.OVERWORLD;
        for (ServerPlayer p : List.copyOf(level.players())) {
            if ((level.getGameTime() + p.getId()) % 20 == 0) tell(level, p, here);
            if (!here || p.isSpectator()) continue;
            DragonEntity d = p.getVehicle() instanceof DragonEntity r && r.isFlyingNow() ? r : null;
            Vec3 now = p.position(), was = WAS.put(p.getUUID(), now);
            Skerries.Place place = Seaward.in(level, now.x, now.z);
            if (place == null) continue;
            if (d != null && was != null && was.distanceToSqr(now) < 100 && Skerries.throughEye(place, was.x, was.y, was.z, now.x, now.y, now.z)) {
                Achievements.grant(p, "eye");
                if (d.isOwnedBy(p)) d.remember("eye", "@" + key(kind(place), place.seed()));
            }
            if ((level.getGameTime() + p.getId()) % 20 == 10) arrive(p, d, place, now);
        }
    }

    private static void tell(ServerLevel level, ServerPlayer p, boolean here) {
        List<SeawardPayload.One> near = here ? Seaward.around(level, p.getX(), p.getZ(), SEEN).stream().map(SeawardPayload.One::of).toList() : List.of();
        if (near.equals(TOLD.getOrDefault(p.getUUID(), List.of()))) return;
        TOLD.put(p.getUUID(), near);
        PacketDistributor.sendToPlayer(p, new SeawardPayload(near));
    }

    private static void arrive(ServerPlayer p, @Nullable DragonEntity d, Skerries.Place place, Vec3 now) {
        boolean valley = place.kind() == Skerries.Kind.KETTLE;
        if (valley ? !Skerries.within(place, now.x, now.z) || now.y > place.sea() + 45 : Math.hypot(now.x - place.x(), now.z - place.z()) > 95 || now.y > place.sea() + 110) return;
        if (!Journey.once(p, Seaward.mark(place))) return;
        p.sendOverlayMessage(name(kind(place), place.seed()).copy().withStyle(ChatFormatting.WHITE));
        if (valley) Achievements.grant(p, "warm_valley");
        if (d != null && d.isOwnedBy(p)) d.remember(valley ? "valley" : "needles", "@" + key(kind(place), place.seed()));
    }
}
