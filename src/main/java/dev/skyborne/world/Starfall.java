package dev.skyborne.world;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.FallingStarEntity;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Some clear nights, about one in four, the stars come down. Which nights they are is written into the world's seed. */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Starfall {
    private static final Set<UUID> TOLD = new HashSet<>();
    private static long toldOn = -1;
    /** Set by the test command: starfall until this game time, whatever the night. */
    private static long forcedUntil = -1;

    static void forget() {
        TOLD.clear();
        toldOn = forcedUntil = -1;
    }

    private Starfall() {}

    public static boolean isStarfallNight(ServerLevel level) {
        if (level.getGameTime() < forcedUntil && forcedUntil - level.getGameTime() <= 20 * 600) return true;
        if (!level.isDarkOutside() || level.isRaining() || level.isThundering()) return false;
        return Isles.hash(level.getOverworldClockTime() / 24000L, 7, level.getSeed() ^ 0x57A2FA11L) < 0.26;
    }

    public static void force(ServerLevel level, int ticks) {
        forcedUntil = level.getGameTime() + ticks;
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % 20 != 0) return;
        if (level.players().isEmpty() || !isStarfallNight(level)) return;
        long day = level.getOverworldClockTime() / 24000L;
        if (day != toldOn) {
            TOLD.clear();
            toldOn = day;
        }
        RandomSource r = level.getRandom();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !level.canSeeSky(p.blockPosition().above())) continue;
            boolean flying = p.getVehicle() instanceof DragonEntity d && d.isFlyingNow();
            if (TOLD.add(p.getUUID())) {
                p.sendOverlayMessage(Component.translatable("starfall.skyborne.tonight").withStyle(ChatFormatting.ITALIC));
            } else if (r.nextInt(flying ? 4 : 9) != 0) {
                continue;
            }
            drop(level, p, flying, r);
        }
    }

    /** Sends one across the sky where this player will see it. For someone in the air it comes past ahead of them. */
    private static void drop(ServerLevel level, ServerPlayer p, boolean flying, RandomSource r) {
        FallingStarEntity star = ModEntities.FALLING_STAR.get().create(level, EntitySpawnReason.EVENT);
        if (star == null) return;
        double a = r.nextDouble() * Math.PI * 2, heading = r.nextDouble() * Math.PI * 2;
        Vec3 v = new Vec3(Math.cos(heading) * (0.9 + r.nextDouble() * 0.5), -0.55 - r.nextDouble() * 0.35, Math.sin(heading) * (0.9 + r.nextDouble() * 0.5));
        Vec3 meet; // where it will be, some seconds from now
        int in;
        if (flying) {
            Vec3 ahead = p.getVehicle().getDeltaMovement().multiply(1, 0, 1);
            in = 50 + r.nextInt(30);
            meet = p.position().add(ahead.scale(in)).add((r.nextDouble() - 0.5) * 34, (r.nextDouble() - 0.4) * 18, (r.nextDouble() - 0.5) * 34);
        } else {
            in = 45;
            double d = 30 + r.nextDouble() * 60;
            meet = p.position().add(Math.cos(a) * d, 28 + r.nextDouble() * 20, Math.sin(a) * d);
        }
        Vec3 from = meet.subtract(v.scale(in));
        // start closer in if the far end is outside the part of the world that is awake: it would hang there, frozen
        while (in > 15 && !level.isPositionEntityTicking(BlockPos.containing(from))) {
            in -= 10;
            from = meet.subtract(v.scale(in));
        }
        if (!level.isPositionEntityTicking(BlockPos.containing(from))) return;
        star.setPos(from.x, from.y, from.z);
        star.setDeltaMovement(v);
        level.addFreshEntity(star);
        level.playSound(null, meet.x, meet.y, meet.z, ModSounds.STAR_FALL.get(), SoundSource.AMBIENT, 3.0F, 0.9F + r.nextFloat() * 0.25F);
    }
}
