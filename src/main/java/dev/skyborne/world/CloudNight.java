package dev.skyborne.world;

import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.ElderEntity;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Nights with hardly any moon and no weather. There's something in the clouds then that lights up when it's touched, the way the
 * sea does, and a wingtip leaves a line in it that hangs there for half a minute (see CloudLight, that part is only on the screen).
 *
 * And in the darkest of them, perhaps, something very big goes by underneath you and doesn't come up. You only see the light.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class CloudNight {
    private static final int EVERY = 20 * 30, CHANCE = 4;
    private static long lastNight = -1;

    private CloudNight() {}

    static void forget() {
        lastNight = -1;
    }

    /** Is this one of them? */
    public static boolean is(Level level, Vec3 at) {
        return tonight(level, at) && Math.floorMod(level.getOverworldClockTime(), 24000L) > 13400;
    }

    /** Is it now, or will it be when it gets dark? The night before the new moon and the one after will do as well. */
    public static boolean tonight(Level level, Vec3 at) {
        return level.dimension() == Level.OVERWORLD && level.getRainLevel(1F) <= 0.05F && Math.floorMod(level.getOverworldClockTime(), 24000L) < 22600
                && Math.abs(moon(level, at).index() - MoonPhase.NEW_MOON.index()) <= 1;
    }

    private static MoonPhase moon(Level level, Vec3 at) {
        return level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, at);
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % EVERY != EVERY / 2) return;
        if (Journey.day(level) == lastNight) return;
        for (ServerPlayer p : level.players()) {
            if (!(p.getVehicle() instanceof DragonEntity d) || !d.isFlyingNow() || !is(level, p.position()) || moon(level, p.position()) != MoonPhase.NEW_MOON) continue;
            double over = p.getY() - WeatherTop.deck(level, p.position());
            if (over < 0 || over > 40 || level.getRandom().nextInt(CHANCE) != 0) continue;
            if (pass(level, p)) lastNight = Journey.day(level);
            return;
        }
    }

    /** From behind, under you, and on. */
    public static boolean pass(ServerLevel level, ServerPlayer p) {
        ElderEntity elder = ModEntities.ELDER.get().create(level, EntitySpawnReason.EVENT);
        if (elder == null) return false;
        Vec3 v = p.getKnownMovement();
        Vec3 way = v.horizontalDistance() > 0.2 ? v.multiply(1, 0, 1).normalize() : Vec3.directionFromRotation(0, p.getYRot());
        double side = level.getRandom().nextBoolean() ? 30 : -30, far = 80;
        Vec3 at = p.position().subtract(way.scale(far)).add(-way.z * side, 0, way.x * side);
        for (; far > 40 && !level.isPositionEntityTicking(BlockPos.containing(at)); far -= 10) at = at.add(way.scale(10));
        elder.snapTo(at.x, WeatherTop.deck(level, at) + 1, at.z, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), 0F);
        elder.asLight(new Pass(p.getUUID()));
        return level.addFreshEntity(elder);
    }

    /** One of those. The Elder keeps this while it is only a light, and does what it says. */
    public static final class Pass {
        private final UUID under;
        private double speed = 1.2;
        private boolean by, sung;

        Pass(UUID under) {
            this.under = under;
        }

        public void tick(ElderEntity elder, ServerLevel level) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(this.under);
            Vec3 way = Vec3.directionFromRotation(0, elder.getYRot());
            if (p == null || p.level() != level || elder.tickCount > 20 * 25) this.by = true;
            float turn = (float) Math.sin(elder.tickCount * 0.013) * 0.12F;
            if (!this.by) {
                Vec3 to = p.position().add(p.getKnownMovement().scale(20)).subtract(elder.position()).multiply(1, 0, 1);
                double ahead = to.dot(way);
                if (ahead < 4 && to.length() < 60) this.by = true;
                turn = Mth.clamp(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z)) - elder.getYRot()), -0.7F, 0.7F);
                this.speed = Mth.lerp(0.04, this.speed, Mth.clamp(p.getKnownMovement().horizontalDistance() + 0.5, 1.0, 2.4)); // always a little faster than you
                if (!this.sung && to.length() < 45) {
                    this.sung = true;
                    level.playSound(null, elder.getX(), elder.getY(), elder.getZ(), ModSounds.ELDER_SONG.get(), SoundSource.NEUTRAL, 4.0F, 0.8F);
                }
            }
            elder.setYRot(elder.getYRot() + turn);
            way = Vec3.directionFromRotation(0, elder.getYRot());
            Vec3 v = new Vec3(way.x * this.speed, (WeatherTop.deck(level, elder.position()) + 1 - elder.getY()) * 0.05, way.z * this.speed);
            elder.setDeltaMovement(v);
            elder.setPos(elder.position().add(v));
            if (elder.tickCount > 20 * 45 || elder.tickCount % 20 == 0 && level.getNearestPlayer(elder, 260) == null) elder.discard();
        }
    }
}
