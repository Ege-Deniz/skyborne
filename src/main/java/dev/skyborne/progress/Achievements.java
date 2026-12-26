package dev.skyborne.progress;

import dev.skyborne.Skyborne;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * The Skyborne advancement tree: vanilla advancements whose criteria are "impossible" and are awarded from code
 * when something memorable happens. Each one is a moment, not a chore.
 */
public final class Achievements {
    /** Moments only the rider's client sees (stunts); the server accepts just these from a client. */
    public static final java.util.Set<String> FROM_CLIENT = java.util.Set.of("above_clouds", "breach", "lava_skim", "sound_barrier", "needle", "slipstream", "rising_air");

    private Achievements() {}

    public static void grant(@Nullable Entity who, String id) {
        grant(who, id, "done");
    }

    public static void grant(@Nullable Entity who, String id, String criterion) {
        if (!(who instanceof ServerPlayer player)) return;
        AdvancementHolder holder = player.level().getServer().getAdvancements().get(Identifier.fromNamespaceAndPath(Skyborne.MODID, id));
        if (holder != null) player.getAdvancements().award(holder, criterion);
    }
}
