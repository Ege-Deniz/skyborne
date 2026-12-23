package dev.skyborne.world;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.ElderEntity;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/** When the Elder comes by. Only for people who are already up there: above the clouds, on a dragon, in no hurry. */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class ElderSightings {
    private static final int EVERY = 20 * 30;          // look every half minute
    private static final int CHANCE = 7;               // so a few minutes of high flying, on average
    private static final long REST = 24000L * 2;       // then two days before it is seen again
    private static long restUntil;
    private static @Nullable ElderEntity current;

    static void forget() {
        restUntil = 0;
        current = null;
    }

    private ElderSightings() {}

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % EVERY != 0) return;
        if (current != null && (current.isRemoved() || !level.isPositionEntityTicking(current.blockPosition()))) {
            current.discard(); // it has flown out of the part of the world that is awake
            current = null;
        }
        if (resting(level)) return;
        RandomSource r = level.getRandom();
        for (ServerPlayer p : level.players()) {
            if (p.getY() < 185 || !(p.getVehicle() instanceof DragonEntity d) || !d.isFlyingNow() || r.nextInt(CHANCE) != 0) continue;
            if (summon(level, p)) restUntil = level.getGameTime() + REST;
            return;
        }
    }

    static boolean resting(ServerLevel level) {
        return level.getGameTime() < restUntil && restUntil - level.getGameTime() <= REST;
    }

    /** Somebody asked it to. It comes in low, not quite over them, and has a look at who that was. */
    static void visit(ServerLevel level, Vec3 from, Vec3 over) {
        ElderEntity elder = ModEntities.ELDER.get().create(level, EntitySpawnReason.EVENT);
        if (elder == null) return;
        Vec3 way = over.subtract(from).multiply(1, 0, 1).normalize(), at = from.add(way.yRot((float) Math.PI / 2).scale(34));
        while (from.distanceToSqr(over.with(net.minecraft.core.Direction.Axis.Y, from.y)) > 60 * 60 && !level.isPositionEntityTicking(BlockPos.containing(at))) {
            at = at.add(way.scale(16));
            from = from.add(way.scale(16));
        }
        elder.snapTo(at.x, from.y + 10, at.z, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), 0F);
        elder.comeLow(from.y);
        current = elder;
        restUntil = level.getGameTime() + REST;
        level.addFreshEntity(elder);
    }

    /** It comes out of the haze ahead and to one side, already on its way past. */
    public static boolean summon(ServerLevel level, ServerPlayer p) {
        ElderEntity elder = ModEntities.ELDER.get().create(level, EntitySpawnReason.EVENT);
        if (elder == null) return false;
        RandomSource r = level.getRandom();
        double far = Math.min(150, level.getServer().getPlayerList().getViewDistance() * 16 - 24);
        float side = r.nextBoolean() ? 1 : -1;
        Vec3 dir = Vec3.directionFromRotation(0, p.getYRot() + side * 32), at = p.position().add(dir.scale(far));
        while (far > 60 && !level.isPositionEntityTicking(BlockPos.containing(at))) at = p.position().add(dir.scale(far -= 16));
        elder.snapTo(at.x, 222, at.z, p.getYRot() - side * 38, 0F);
        current = elder;
        return level.addFreshEntity(elder);
    }
}
