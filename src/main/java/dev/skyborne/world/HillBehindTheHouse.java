package dev.skyborne.world;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.SpareNest;
import dev.skyborne.entity.TyrantEntity;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

/**
 * A few days after you let it go, you wake up and there's a hill behind the house. It's breathing.
 *
 * It lies down where there's room for all of it and nowhere else ({@link RoomToLie}): on ground nobody has built on, with nobody standing on it.
 * It doesn't mark the place, it doesn't push anybody, and once it has had its sleep out it goes. If there isn't room, it goes round the house
 * at sunrise instead until somebody looks up, and then over it, low, singing. Until somebody has seen it, it hasn't been.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class HillBehindTheHouse {
    /** Days: after you set it free, between one visit and the next, after it only flew over, and after nobody noticed. */
    private static final int FIRST = 3, AGAIN = 40, NO_ROOM = 8, MISSED = 3;

    private HillBehindTheHouse() {}

    // ================================================================ when

    @SubscribeEvent
    static void onMorning(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        boolean come = false;
        for (ServerPlayer p : List.copyOf(level.players())) {
            if (!p.isSleeping()) continue;
            boolean home = SpareNest.ownsHomeNear(level, p, p.blockPosition(), 48) || sleptHereBefore(p);
            Journey.note(p, "slept_at", String.valueOf(p.blockPosition().asLong()));
            boolean due = isDue(level, p); // always asked, because it starts counting the first time
            if (come || !home || !due || isTaken(level)) continue;
            RoomToLie.Spot s = find(level, p);
            come = (s == null || isUnseen(level, s)) && visit(level, p, s); // somebody else may be up already, and looking that way
        }
    }

    /** Whoever doesn't sleep gets it around four in the morning, when they aren't looking. */
    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % 200 != 60) return;
        long time = Math.floorMod(level.getDefaultClockTime(), 24000L);
        if (time < 22200 || time > 23500) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSleeping() || p.isSpectator() || !isDue(level, p) || !SpareNest.ownsHomeNear(level, p, p.blockPosition(), 48) || isTaken(level)) continue;
            if (p.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ()) - 14) continue; // down a mine, and none the wiser
            RoomToLie.Spot s = find(level, p);
            if ((s == null ? time >= 23300 : isUnseen(level, s)) && visit(level, p, s)) return;
        }
    }

    private static boolean sleptHereBefore(ServerPlayer p) {
        try {
            return BlockPos.of(Long.parseLong(Journey.noted(p, "slept_at"))).closerThan(p.blockPosition(), 12);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean isDue(ServerLevel level, ServerPlayer p) {
        if (!Journey.beatTyrant(p) || !p.isAlive()) return false;
        long day = Journey.day(level);
        String free = Journey.noted(p, "hill_free"), last = Journey.noted(p, "hill");
        try {
            if (!free.isEmpty()) {
                long gone = day - Long.parseLong(last.isEmpty() ? free : last.split(" ")[0]);
                if (gone >= 0) return gone >= (last.isEmpty() ? FIRST : last.endsWith("missed") ? MISSED : last.endsWith("lay") ? AGAIN : NO_ROOM); // less than nothing: somebody has turned the clock back
            }
        } catch (NumberFormatException ignored) {
            // start counting again
        }
        Journey.note(p, "hill_free", String.valueOf(day));
        Journey.forget(p, "hill");
        return false;
    }

    /** There's only one of it, and this morning it may be busy leading the others somewhere. */
    private static boolean isTaken(ServerLevel level) {
        return isHere(level) || !level.getEntities(ModEntities.CROSSING.get(), e -> true).isEmpty();
    }

    public static boolean isHere(ServerLevel level) {
        return TyrantEntity.find(level) != null;
    }

    // ================================================================ where

    private static RoomToLie.@Nullable Spot find(ServerLevel level, ServerPlayer p) {
        return RoomToLie.find(new Around(level, level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(145, 50, 145), LivingEntity::isAlive),
                new BlockPos.MutableBlockPos()), p.getX(), p.getZ(), level.getRandom());
    }

    private record Around(ServerLevel level, List<LivingEntity> about, BlockPos.MutableBlockPos m) implements RoomToLie.Land {
        @Override
        public int at(int x, int z) {
            if (this.level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return RoomToLie.nowhere(); // only what's there already
            int top = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), y = this.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), deep = 0;
            BlockState s = this.level.getBlockState(this.m.set(x, y - 1, z)), on = this.level.getBlockState(this.m.set(x, y, z));
            boolean trunk = grows(s) || on.is(BlockTags.LEAVES) || on.is(Blocks.SUGAR_CANE);
            if (grows(s)) for (int i = 0; i < 40 && (grows(s) || s.isAir() || s.is(BlockTags.LEAVES)); i++) s = this.level.getBlockState(this.m.set(x, --y - 1, z)); // down the tree
            for (; deep < 12 && s.getFluidState().is(FluidTags.WATER) && s.canBeReplaced(); deep++) s = this.level.getBlockState(this.m.set(x, --y - 1, z));
            return isGround(s) && (deep > 0 || trunk || isBare(on)) ? RoomToLie.column(y, top, deep, trunk) : RoomToLie.built(top);
        }

        @Override
        public boolean isFree(RoomToLie.Spot s) {
            if (!this.level.isPositionEntityTicking(BlockPos.containing(s.at()))) return false;
            for (LivingEntity e : this.about) for (double[] b : RoomToLie.BODY) {
                Vec3 c = s.part(b[0], b[1]);
                double dx = e.getX() - c.x, dz = e.getZ() - c.z, wide = b[2] + 1 + e.getBbWidth() * 0.5;
                if (dx * dx + dz * dz < wide * wide && Math.abs(e.getY() - c.y) < 12) return false;
            }
            return true;
        }
    }

    /** What the land is made of by itself. */
    private static boolean isGround(BlockState s) {
        return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.SNOW) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.BADLANDS_TERRACOTTA) || s.is(BlockTags.ICE) || s.is(Blocks.GRAVEL) || s.is(Blocks.CALCITE) || s.is(Blocks.CLAY)
                || s.is(BlockTags.COPPER_ORES) || s.is(BlockTags.IRON_ORES) || s.is(Blocks.COAL_ORE);
    }

    private static boolean grows(BlockState s) {
        return s.is(BlockTags.OVERWORLD_NATURAL_LOGS) || s.getBlock() instanceof HugeMushroomBlock || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS);
    }

    /** Nothing on it that anybody would miss. Somebody may have planted a sapling. */
    private static boolean isBare(BlockState on) {
        return on.isAir() || on.canBeReplaced() || on.is(BlockTags.SNOW) || on.is(BlockTags.FLOWERS) || on.is(Blocks.MOSS_CARPET) || on.is(Blocks.PALE_MOSS_CARPET)
                || on.getBlock() instanceof VegetationBlock && !on.is(BlockTags.SAPLINGS);
    }

    private static boolean isUnseen(ServerLevel level, RoomToLie.Spot s) {
        for (ServerPlayer p : level.players()) {
            if (p.isSleeping()) continue;
            Vec3 to = s.at().add(0, 4, 0).subtract(p.getEyePosition());
            if (to.length() > 150 || p.getLookAngle().dot(to.normalize()) < -0.2) continue;
            if (level.canSeeSky(p.blockPosition()) || level.clip(new ClipContext(p.getEyePosition(), s.at().add(0, 4, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return false; // or at the window
        }
        return true;
    }

    // ================================================================ and there it is

    /** Lies down, if there's room, and otherwise goes over. */
    private static boolean visit(ServerLevel level, ServerPlayer p, RoomToLie.@Nullable Spot s) {
        if (!(s != null ? lie(level, p, s) : over(level, p))) return false;
        for (ServerPlayer o : level.players()) { // it came to see everybody who lives here, and hasn't seen it lately
            if (o == p || o.distanceToSqr(p) < 64 * 64 && Journey.beatTyrant(o) && (Journey.noted(o, "hill").isEmpty() || isDue(level, o))) Journey.note(o, "hill", Journey.day(level) + " missed");
        }
        return true;
    }

    /** Somebody has had a proper look at it, lying there or going over. False if it hadn't come for them, or they'd seen it already. */
    public static boolean seen(ServerPlayer p, boolean lay) {
        String last = Journey.noted(p, "hill");
        if (lay && !last.isEmpty() && !last.endsWith("missed")) Journey.note(p, "hill", Journey.day(p.level()) + " lay"); // it came for somebody else in the house. From now on they wait together
        if (!last.endsWith("missed")) return false;
        Journey.note(p, "hill", last.split(" ")[0] + (lay ? " lay" : " over"));
        return true;
    }

    private static boolean lie(ServerLevel level, ServerPlayer p, RoomToLie.Spot s) {
        TyrantEntity t = ModEntities.TYRANT.get().create(level, EntitySpawnReason.EVENT);
        if (t == null) return false;
        t.snapTo(s.at().x, s.at().y, s.at().z, s.yaw(), 0F);
        t.rest(p, s.up(), s.over());
        return level.addFreshEntity(t);
    }

    /** No room for it. So it has a look round from up there, and then it goes over, low, on its way to somewhere else. */
    private static boolean over(ServerLevel level, ServerPlayer p) {
        double a = level.getRandom().nextDouble() * Math.PI * 2;
        for (int i = 0; i < 8; i++) for (int far = 130; far >= 60; far -= 14) {
            Vec3 dir = new Vec3(Math.cos(a + i * 0.785), 0, Math.sin(a + i * 0.785)), at = p.position().subtract(dir.scale(far)).add(-dir.z * 9, 0, dir.x * 9);
            if (!level.isPositionEntityTicking(BlockPos.containing(at))) continue;
            TyrantEntity t = ModEntities.TYRANT.get().create(level, EntitySpawnReason.EVENT);
            if (t == null) return false;
            int ground = Math.max(p.getBlockY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z)));
            t.snapTo(at.x, ground + 34, at.z, (float) Math.toDegrees(Math.atan2(-dir.x, dir.z)), 0F);
            t.passOver(p, dir);
            return level.addFreshEntity(t);
        }
        return false;
    }

    /** It was warm under there. A few things have come up. */
    public static void green(ServerLevel level, Vec3 at, float yaw) {
        RoomToLie.Spot s = new RoomToLie.Spot(at, yaw, 0F, 0F);
        RandomSource r = level.getRandom();
        for (int i = 0; i < 46; i++) {
            double[] b = RoomToLie.BODY[r.nextInt(RoomToLie.BODY.length)];
            double way = r.nextDouble() * Math.PI * 2, far = Math.sqrt(r.nextDouble()) * b[2];
            Vec3 c = s.part(b[0], b[1]).add(Math.cos(way) * far, 0, Math.sin(way) * far);
            int x = Mth.floor(c.x), z = Mth.floor(c.z);
            if (!level.hasChunkAt(x, z)) continue;
            BlockPos on = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
            if (!level.getBlockState(on).isAir() || !level.getBlockState(on.below()).is(Blocks.GRASS_BLOCK)) continue;
            Block grown = r.nextInt(5) > 1 ? Blocks.SHORT_GRASS : r.nextInt(3) == 0 ? Blocks.CORNFLOWER : Blocks.OXEYE_DAISY;
            if (grown.defaultBlockState().canSurvive(level, on)) level.setBlock(on, grown.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    // ================================================================ for looking at it

    /** Now, wherever there's room. False if there isn't any. */
    public static boolean show(ServerLevel level, ServerPlayer p) {
        RoomToLie.Spot s = level.dimension() == Level.OVERWORLD && !isTaken(level) ? find(level, p) : null;
        return s != null && lie(level, p, s);
    }

    /** As if it had been free for days, and hadn't been to see you yet. */
    public static void expect(ServerPlayer p) {
        Journey.markTyrant(p);
        for (String what : new String[] {"hill", "hill_line", "hill_hint", "hill_green", "hill_over"}) Journey.forget(p, what);
        Journey.note(p, "hill_free", String.valueOf(Journey.day(p.level()) - FIRST));
        Journey.note(p, "slept_at", String.valueOf(p.blockPosition().asLong()));
    }

    public static boolean showOver(ServerLevel level, ServerPlayer p) {
        return level.dimension() == Level.OVERWORLD && !isTaken(level) && over(level, p);
    }
}
