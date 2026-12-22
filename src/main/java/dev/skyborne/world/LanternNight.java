package dev.skyborne.world;

import java.util.List;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.Seats;
import dev.skyborne.entity.SkyLanternEntity;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Every full moon, once it's dark enough, the people of Haven come out and let lanterns go: one for each dragon that hasn't come
 * home. Nobody makes a speech. If you ended what was happening in the Hollow, they light them for a different reason.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class LanternNight {
    private static final int MANY = 48;
    private static final double AROUND = 72;
    private static final int[] PAPER = {SkyLanternEntity.AMBER, SkyLanternEntity.AMBER, 0xFFC46B, 0xFF9A4D, 0xFFD98A, 0xFF8C6B, 0xF7A8C4, 0x9FD8FF};

    private static @Nullable BlockPos square;
    private static int left, spoken, alone;
    private static long next, lastNight = -1;

    private LanternNight() {}

    /** Lanterns are going up, and you're there. */
    public static boolean isOn(ServerLevel level, Vec3 at) {
        return square != null && level.dimension() == Level.OVERWORLD && near(at);
    }

    /** Over the village counts, however high: the whole point is to go up there with them. */
    private static boolean near(Vec3 at) {
        return square != null && Vec3.atCenterOf(square).subtract(at).horizontalDistance() < AROUND + 24;
    }

    /** That world is closed. The next one has its own nights. */
    static void forget() {
        square = null;
        lastNight = -1;
    }

    private static List<HavenFolkEntity> folk(ServerLevel level, Vec3 at) {
        return level.getEntitiesOfClass(HavenFolkEntity.class, new AABB(at, at).inflate(AROUND, 40, AROUND), f -> f.isAlive() && !f.isPassenger());
    }

    /** Start it here, tonight or not. False if there's nobody to light them. */
    public static boolean begin(ServerLevel level, ServerPlayer p) {
        List<HavenFolkEntity> folk = folk(level, p.position());
        if (folk.size() < 2) return false;
        double x = 0, y = 0, z = 0;
        for (HavenFolkEntity f : folk) {
            x += f.getX() / folk.size();
            y += f.getY() / folk.size();
            z += f.getZ() / folk.size();
        }
        square = BlockPos.containing(x, y, z);
        left = MANY;
        spoken = alone = 0;
        next = level.getGameTime() + 60;
        return true;
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (square != null) {
            if (level.getGameTime() >= next || next - level.getGameTime() > 200) light(level);
            return;
        }
        if (level.getGameTime() % 60 != 0 || level.players().isEmpty() || level.isRaining()) return;
        long time = level.getOverworldClockTime(), day = time / 24000L, hour = time % 24000L;
        if (hour < 12900 || hour > 15500 || day == lastNight) return;
        for (ServerPlayer p : level.players()) {
            if (level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, p.blockPosition()) != MoonPhase.FULL_MOON) return;
            if (!p.isSpectator() && begin(level, p)) {
                lastNight = day;
                return;
            }
        }
    }

    private static void light(ServerLevel level) {
        RandomSource r = level.getRandom();
        Vec3 mid = Vec3.atCenterOf(square);
        List<HavenFolkEntity> folk = folk(level, mid);
        List<ServerPlayer> here = level.players().stream().filter(p -> near(p.position())).toList();
        if (left > 0 && here.isEmpty() && ++alone <= 24) { // you've gone for a flight. They'll wait a couple of minutes
            next = level.getGameTime() + 100;
            return;
        }
        if (folk.isEmpty() || here.isEmpty() || left <= 0) {
            square = null;
            return;
        }
        alone = 0;
        next = level.getGameTime() + 34 + r.nextInt(60);
        // a few words, a good while apart
        int want = left > MANY - 1 ? 1 : left < MANY - 7 && spoken == 1 ? 2 : left < MANY - 18 && spoken == 2 ? 3 : left < MANY - 32 && spoken == 3 ? 4 : spoken;
        if (want > spoken) {
            spoken = want;
            HavenFolkEntity.Who who = switch (want) {
                case 1 -> HavenFolkEntity.Who.MAREN;
                case 2 -> HavenFolkEntity.Who.PIP;
                case 3 -> HavenFolkEntity.Who.TOBB;
                default -> HavenFolkEntity.Who.OREN;
            };
            for (ServerPlayer p : here) {
                Seats.say(p, who, Component.translatable("lanterns.skyborne." + who.id + (Journey.stage(p) >= 4 ? ".after" : ".before")));
                if (want != 1) continue;
                ItemStack one = new ItemStack(ModItems.SKY_LANTERN.get(), 2);
                if (!p.getInventory().add(one)) p.spawnAtLocation(level, one);
            }
        }
        HavenFolkEntity f = folk.get(r.nextInt(folk.size()));
        Vec3 at = f.position().add(Vec3.directionFromRotation(0, f.yBodyRot).scale(0.6)).add(0, 1.7, 0);
        if (!level.canSeeSky(BlockPos.containing(at))) {
            // whoever it is, they're indoors: theirs goes up from the square instead
            int x = square.getX() + r.nextInt(23) - 11, z = square.getZ() + r.nextInt(23) - 11;
            at = new Vec3(x + 0.5, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) + 1.4, z + 0.5);
            if (Math.abs(at.y - square.getY()) > 24) return;
        } else {
            f.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
        }
        SkyLanternEntity l = SkyLanternEntity.release(level, at, PAPER[r.nextInt(PAPER.length)], null, null);
        left--;
        if (l == null) return;
        f.getLookControl().setLookAt(l, 30F, 60F);
        // and the dragons watch it go
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, l.getBoundingBox().inflate(26), d -> d.onGround() && !d.isAsleep() && !d.isVehicle())) d.getLookControl().setLookAt(l, 30F, 60F);
    }
}
