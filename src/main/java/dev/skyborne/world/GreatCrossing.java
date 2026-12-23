package dev.skyborne.world;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.CrossingEntity;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.progress.Journey;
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
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Which mornings they come over. Not many. The first is early on, and there's always one soon after the giant has been let go. */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class GreatCrossing {
    private static final int CHANCE = 7;
    private static final long LITTLE_ONE_BACK = 24000L * 2;
    private static long lastDay = -1;

    private GreatCrossing() {}

    static void forget() {
        lastDay = -1;
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % 100 != 0) return;
        long clock = level.getOverworldClockTime(), time = Math.floorMod(clock, 24000L), day = Math.floorDiv(clock + 2000, 24000L);
        if (level.isBrightOutside()) for (ServerPlayer p : level.players()) littleOne(level, p);
        if (time > 1600 && time < 22600 || day == lastDay || level.isThundering()) return;
        if (HillBehindTheHouse.isHere(level)) return; // the one who goes in front is asleep behind somebody's house
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isSleeping() || Journey.stage(p) < 1 || !Journey.hasFlown(p) || !level.canSeeSky(p.blockPosition())) continue;
            lastDay = day;
            boolean owed = Journey.beatTyrant(p) && !Journey.did(p, "crossing_led"), first = !Journey.did(p, "crossing_seen") && day >= 3;
            if (!owed && level.getRandom().nextInt(first ? 2 : CHANCE) != 0) return;
            summon(level, p);
            return;
        }
    }

    /** Out of the sunrise, and right over the top of somebody. */
    public static boolean summon(ServerLevel level, ServerPlayer p) {
        CrossingEntity c = level.dimension() == Level.OVERWORLD ? ModEntities.CROSSING.get().create(level, EntitySpawnReason.EVENT) : null;
        if (c == null) return false;
        RandomSource r = level.getRandom();
        double far = Math.min(170, level.getServer().getPlayerList().getViewDistance() * 16 - 28);
        double a = (r.nextDouble() - 0.5) * 1.2; // the sun comes up in the east
        Vec3 from = new Vec3(Math.cos(a), 0, Math.sin(a)), at = p.position().add(from.scale(far));
        while (far > 40 && !level.isPositionEntityTicking(BlockPos.containing(at))) at = p.position().add(from.scale(far -= 12));
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ());
        // aimed a little to one side, so that you see it and not just its stomach
        Vec3 over = p.position().add(-from.z * 26, 0, from.x * 26).subtract(at);
        c.snapTo(at.x, Math.max(150, ground + 60), at.z, (float) Math.toDegrees(Math.atan2(-over.x, over.z)), 0F);
        if (!level.addFreshEntity(c)) return false;
        boolean led = Journey.beatTyrant(p) && !HillBehindTheHouse.isHere(level); // it can't lead them from your back garden
        c.gather(level, led);
        for (ServerPlayer o : level.players()) {
            if (o.distanceToSqr(p) > 200 * 200) continue;
            Journey.once(o, "crossing_seen");
            if (led) Journey.once(o, "crossing_led");
            o.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(ModSounds.CROSSING, SoundSource.NEUTRAL,
                    o.getX() + from.x * 20, o.getY() + 14, o.getZ() + from.z * 20, 2.0F, 0.9F, r.nextLong()));
            o.sendSystemMessage(Component.translatable("crossing.skyborne.coming").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        return true;
    }

    /** The one you carried. It has thought about it, and it would rather live here. */
    private static void littleOne(ServerLevel level, ServerPlayer p) {
        String who = Journey.noted(p, "little_one");
        if (who.isEmpty() || Journey.did(p, "little_back") || Journey.sinceNoted(p, "little_one") < LITTLE_ONE_BACK) return;
        if (p.isSpectator() || p.isPassenger() || p.isInWater() || !level.canSeeSky(p.blockPosition()) || level.getRandom().nextInt(5) != 0) return;
        DragonEntity d = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        if (d == null) return;
        String[] parts = who.split(":");
        for (DragonSpecies sp : DragonSpecies.values()) if (sp.id.equals(parts[0])) d.setSpecies(sp);
        d.setBaby(true);
        try {
            d.setGenes(Integer.parseInt(parts[1]));
        } catch (RuntimeException ignored) {
            // then it's whatever colour it is
        }
        Journey.once(p, "little_back");
        double a = level.getRandom().nextDouble() * Math.PI * 2;
        d.snapTo(p.getX() + Math.cos(a) * 34, p.getY() + 26, p.getZ() + Math.sin(a) * 34, (float) Math.toDegrees(a) + 90F, 0F);
        d.setServerFlight(true, FlightPose.GLIDE);
        d.returnTo(p);
        level.addFreshEntity(d);
        d.playSound(d.callSound(), 3.0F, 1.6F);
        p.sendSystemMessage(Component.translatable("crossing.skyborne.little_back").withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC));
    }
}
