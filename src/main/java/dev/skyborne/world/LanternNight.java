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
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Every full moon, once it's dark enough, the people of Haven come out and let lanterns go: one for each dragon that hasn't come
 * home, and that's hundreds. It starts with one, and then two, and by the end the whole valley is at it. Nobody makes a speech.
 * If you ended what was happening in the Hollow, they light them for a different reason.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class LanternNight {
    /**
     * How many go up, and how it goes: a few by themselves, then twos, then whole flurries of them, and the last few by themselves
     * again. That's four or five minutes, and since each burns for about two there are never many more than 150 of them in the sky.
     */
    private static final int MANY = 240, FIRST = 8, TWOS = 30, LAST = 10;
    /** When somebody says something: after this many. */
    private static final int[] SAY = {0, 26, 90, 180};
    /** The night isn't over when the last one leaves. It's over when they're nearly out of sight. */
    private static final int AFTER = 900;
    private static final double AROUND = 72;
    private static final int[] PAPER = {SkyLanternEntity.AMBER, SkyLanternEntity.AMBER, 0xFFC46B, 0xFF9A4D, 0xFFD98A, 0xFF8C6B, 0xF7A8C4, 0x9FD8FF};

    private static @Nullable BlockPos square;
    private static int left, spoken, alone;
    /** What's still to come of this flurry, how many of it by hand, and whose hands those were last. */
    private static int flurry, byHand, last = -1;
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
        spoken = alone = flurry = byHand = 0;
        next = level.getGameTime() + 60;
        FourNames.nightBegins(level, square);
        return true;
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (square != null) {
            if (level.getGameTime() >= next || next - level.getGameTime() > AFTER) light(level);
            return;
        }
        if (level.getGameTime() % 60 != 0 || level.players().isEmpty() || level.isRaining()) return;
        long time = level.getOverworldClockTime(), day = time / 24000L, hour = time % 24000L;
        if (hour < 12900 || hour > 15500 || day == lastNight) return;
        for (ServerPlayer p : level.players()) {
            if (level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, p.blockPosition()) != MoonPhase.FULL_MOON && !FourNames.early(level, p)) continue;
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
        int gone = MANY - left;
        boolean fresh = flurry <= 0;
        if (fresh) {
            flurry = gone < FIRST || left <= LAST ? 1 : gone < TWOS ? 2 : 2 + r.nextInt(3);
            byHand = 1 + r.nextInt(2);
        }
        // a few words, a good while apart
        if (spoken < SAY.length && gone >= SAY[spoken]) say(level, here, spoken++);
        flurry--;
        left--;
        next = level.getGameTime() + (left <= 0 ? AFTER : flurry > 0 ? 3 + r.nextInt(7) : gone < FIRST ? 50 + r.nextInt(40) : left <= LAST ? 60 + r.nextInt(50) : gone < TWOS ? 40 + r.nextInt(30) : 24 + r.nextInt(24));
        if (FourNames.goesUp(level, square, gone)) return;
        Component name = FourNames.onLantern(gone);
        Mob by = byHand-- > 0 ? somebody(level, mid, r) : null;
        if (name != null) by = FourNames.hand(level, folk, here, gone, by);
        Vec3 at = by != null ? by.position().add(Vec3.directionFromRotation(0, by.yBodyRot).scale(0.6)).add(0, 1.7, 0) : yard(level, r);
        if (at == null) return;
        SkyLanternEntity l = SkyLanternEntity.release(level, at, name != null ? FourNames.PAPER : PAPER[r.nextInt(PAPER.length)], name, null);
        if (l == null) return;
        if (by != null) {
            by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
            by.getLookControl().setLookAt(l, 30F, 60F);
        }
        // and the dragons watch it go
        if (fresh) for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, l.getBoundingBox().inflate(26), d -> d.onGround() && !d.isAsleep() && !d.isVehicle())) d.getLookControl().setLookAt(l, 30F, 60F);
    }

    private static void say(ServerLevel level, List<ServerPlayer> here, int which) {
        HavenFolkEntity.Who who = switch (which) {
            case 0 -> HavenFolkEntity.Who.MAREN;
            case 1 -> HavenFolkEntity.Who.PIP;
            case 2 -> HavenFolkEntity.Who.TOBB;
            default -> HavenFolkEntity.Who.OREN;
        };
        for (ServerPlayer p : here) {
            Component other = FourNames.says(level, p, who);
            Seats.say(p, who, other != null ? other : Component.translatable("lanterns.skyborne." + who.id + (Journey.stage(p) >= 4 ? ".after" : ".before")));
            if (which != 0) continue;
            ItemStack one = new ItemStack(ModItems.SKY_LANTERN.get(), 2);
            if (!p.getInventory().add(one)) p.spawnAtLocation(level, one);
        }
    }

    /** Somebody who is out of doors, and not whoever it was just now. */
    private static @Nullable Mob somebody(ServerLevel level, Vec3 mid, RandomSource r) {
        List<Mob> out = level.getEntitiesOfClass(Mob.class, new AABB(mid, mid).inflate(AROUND, 40, AROUND), m -> (m instanceof HavenFolkEntity || m instanceof AbstractVillager)
                && m.isAlive() && !m.isPassenger() && !m.isSleeping() && m.getId() != last && level.canSeeSky(BlockPos.containing(m.position().add(0, 1.7, 0))));
        if (out.isEmpty()) return null;
        Mob m = out.get(r.nextInt(out.size()));
        last = m.getId();
        return m;
    }

    /** Out of a back yard, or off somebody's roof: more people live here than you've met. */
    private static @Nullable Vec3 yard(ServerLevel level, RandomSource r) {
        for (int i = 0; i < 3; i++) {
            double a = r.nextDouble() * Math.PI * 2, far = 5 + Math.sqrt(r.nextDouble()) * 36;
            int x = Mth.floor(square.getX() + Math.cos(a) * far), z = Mth.floor(square.getZ() + Math.sin(a) * far);
            if (!level.isPositionEntityTicking(new BlockPos(x, square.getY(), z))) continue;
            double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 0.6;
            if (Math.abs(y - square.getY()) <= 24) return new Vec3(x + 0.5, y, z + 0.5);
        }
        return null;
    }
}
