package dev.skyborne.world;

import java.util.ArrayList;
import java.util.List;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.NoteBlockEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * All the music here is one tune, and it isn't a long one: up a fifth, down a step. Anybody who plays the start of it on note
 * blocks, in any key, will find that they weren't the first. Nothing in the game or the website says so.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class ThreeNotes {
    /** Ticks after the third note: when they look up, when it is heard far away, and when it gets here. */
    private static final int LISTEN = 20, ANSWER = 20 * 7, ARRIVES = 20 * 42;

    private record Struck(long at, int pitch, BlockPos where) {}

    private static final List<Struck> HEARD = new ArrayList<>();
    private static @Nullable BlockPos place;
    private static long asked, quietUntil;
    private static boolean coming;

    private ThreeNotes() {}

    static void forget() {
        HEARD.clear();
        place = null;
        asked = quietUntil = 0;
    }

    @SubscribeEvent
    static void onNote(NoteBlockEvent.Play event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || !event.getInstrument().isTunable()) return;
        long now = level.getGameTime();
        if (place != null) {
            if (now - asked < LISTEN) place = null; // that was the middle of some other song
            return;
        }
        HEARD.removeIf(n -> now - n.at > 120 || now < n.at);
        HEARD.add(new Struck(now, event.getVanillaNoteId(), event.getPos().immutable()));
        while (HEARD.size() > 3) HEARD.removeFirst();
        if (HEARD.size() < 3 || now < quietUntil && quietUntil - now < 20 * 60) return;
        Struck a = HEARD.get(0), b = HEARD.get(1), c = HEARD.get(2);
        if (b.pitch - a.pitch != 7 || c.pitch - b.pitch != -2 || b.at <= a.at + 2 || c.at <= b.at + 2 || b.at - a.at > 60 || c.at - b.at > 60) return;
        if (!a.where.closerThan(c.where, 24) || !b.where.closerThan(c.where, 24)) return;
        place = c.where;
        asked = now;
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (place == null || !(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        long t = level.getGameTime() - asked;
        Vec3 at = Vec3.atCenterOf(place);
        if (t < 0 || t > ARRIVES || !(level.getNearestPlayer(at.x, at.y, at.z, 80, false) instanceof ServerPlayer p)) {
            place = null;
            return;
        }
        Vec3 from = from(at);
        if (t == LISTEN) {
            quietUntil = level.getGameTime() + 20 * 60;
            coming = level.isDarkOutside() && !level.isRaining() && level.canSeeSky(place.above()) && !ElderSightings.resting(level);
            DragonEntity first = null;
            for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, new AABB(place).inflate(40), d -> d.isTame() && d.getTarget() == null && !d.isVehicle() && !d.isAsleep() && !d.isDown())) {
                d.gazeAt(coming ? from : at.add(0, 40, 0), p);
                if (first == null || d.isOwnedBy(p) && d.distanceToSqr(at) < first.distanceToSqr(at)) first = d;
            }
            if (first != null) {
                first.remember("three_notes");
                if (!coming) first.playSound(ModSounds.LULLABY.get(), 1.0F, 1.0F); // nobody up there to hear it tonight, but it knows how it goes on
            }
            if (!coming) place = null;
        } else if (t == ANSWER) {
            level.playSound(null, from.x, from.y, from.z, ModSounds.ELDER_SONG.get(), SoundSource.NEUTRAL, 14.0F, 1.0F);
        } else if (t == ARRIVES) {
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, place.getX(), place.getZ());
            ElderSightings.visit(level, from.with(net.minecraft.core.Direction.Axis.Y, Math.clamp(ground + 66.0, 130.0, 184.0)), at);
            place = null;
        }
    }

    /** Where it comes from. The same way every time, for any one place. */
    private static Vec3 from(Vec3 at) {
        float yaw = Math.floorMod(BlockPos.containing(at).hashCode() * 31, 360);
        return at.add(Vec3.directionFromRotation(0, yaw).scale(140)).with(net.minecraft.core.Direction.Axis.Y, 160);
    }
}
