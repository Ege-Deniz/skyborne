package dev.skyborne.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.WildFlock;
import dev.skyborne.network.SomewherePayload;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Let go of everything while you're flying, and it goes where it wants to. It always wants to go somewhere: to the village, to
 * land you haven't stood on yet, to one that's tied down and crying, home when it's getting dark. There is no map and there
 * is no arrow. There's a dragon that knows the way, and you can take over whenever you like.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Somewhere {
    /** Somewhere to go. {@code mark} is what gets written down once you've been. */
    public record Spot(String what, Vec3 at, float round, @Nullable String mark) {
        boolean land() {
            return this.what.equals("home") || this.what.equals("haven");
        }
    }

    private static final Map<UUID, Spot> GOING = new HashMap<>();
    private static final Map<UUID, Integer> ALOFT = new HashMap<>();

    private Somewhere() {}

    static void forget() {
        GOING.clear();
        ALOFT.clear();
    }

    /** The first of these that is true, which is also roughly how much it matters to a dragon. */
    public static Spot pick(ServerLevel level, ServerPlayer p, DragonEntity d) {
        Vec3 me = d.position();
        for (DragonEntity o : level.getEntitiesOfClass(DragonEntity.class, d.getBoundingBox().inflate(180, 120, 180), DragonEntity::isRoped)) {
            if (o.isAlive() && me.subtract(o.position()).horizontalDistance() > 24) return new Spot("caught", o.position(), 20F, null);
        }
        BlockPos home = d.getHomePos();
        if (home != null && level.isDarkOutside()) {
            double far = me.subtract(Vec3.atCenterOf(home)).horizontalDistance();
            if (far > 50 && far < 3000) return new Spot("home", Vec3.atBottomCenterOf(home), 0F, null);
        }
        BlockPos haven = HavenSite.where(level);
        if (haven != null && !Journey.did(p, "haven_found")) return new Spot("haven", Vec3.atBottomCenterOf(HavenSite.green(level)), 50F, null); // on the grass, by the bell
        Vec3 flock = WildFlock.near(level, me, 260);
        String today = "led_flock_" + Journey.day(level);
        if (flock != null && !Journey.did(p, today)) return new Spot("flock", flock, 38F, today);
        Isles.Cluster isle = unseen(level, p, me);
        Skerries.Place sea = unseenAtSea(level, p, me);
        if (sea != null && (isle == null || Math.hypot(sea.x() - me.x, sea.z() - me.z) < Math.hypot(isle.main().x() - me.x, isle.main().z() - me.z))) {
            boolean valley = sea.kind() == Skerries.Kind.KETTLE;
            return new Spot(valley ? "valley" : "needles", new Vec3(sea.x(), sea.sea() + (valley ? 84 : 58), sea.z()), valley ? 58F : 110F, "led_" + Seaward.mark(sea));
        }
        if (isle != null) return new Spot("isle", new Vec3(isle.main().x(), isle.main().y() + 6, isle.main().z()), (float) isle.main().radius() + 20F, mark(isle));
        // it's been everywhere it can smell from here, so it goes and looks at the sun
        double east = Math.floorMod(level.getOverworldClockTime(), 24000L) < 6000 ? 1 : -1;
        return new Spot("sun", me.add(east * 900, 0, 0), 0.01F, null);
    }

    public static String mark(Isles.Cluster c) {
        return "isle_" + Math.floorDiv((int) c.main().x(), Isles.CELL) + "_" + Math.floorDiv((int) c.main().z(), Isles.CELL);
    }

    private static Isles.@Nullable Cluster unseen(ServerLevel level, ServerPlayer p, Vec3 me) {
        int cx = Math.floorDiv((int) me.x, Isles.CELL), cz = Math.floorDiv((int) me.z, Isles.CELL);
        Isles.Cluster best = null;
        double near = Double.MAX_VALUE;
        for (int i = -3; i <= 3; i++) {
            for (int j = -3; j <= 3; j++) {
                Isles.Cluster c = Isles.cluster(level.getSeed(), cx + i, cz + j);
                if (c == null || Journey.did(p, mark(c))) continue;
                double d = Math.hypot(c.main().x() - me.x, c.main().z() - me.z);
                if (d < near) {
                    near = d;
                    best = c;
                }
            }
        }
        return best;
    }

    private static Skerries.@Nullable Place unseenAtSea(ServerLevel level, ServerPlayer p, Vec3 me) {
        Skerries.Place best = null;
        double near = Double.MAX_VALUE;
        for (Skerries.Place s : Seaward.around(level, me.x, me.z, 1500)) {
            double d = Math.hypot(s.x() - me.x, s.z() - me.z);
            if (d >= near || Journey.did(p, Seaward.mark(s)) || Journey.did(p, "led_" + Seaward.mark(s))) continue;
            near = d;
            best = s;
        }
        return best;
    }

    // ================================================================ going there

    /** Nobody's steering. */
    public static void lead(ServerPlayer p, DragonEntity d) {
        if (!(p.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || !d.isOwnedBy(p) || d.isNetted() || d.isBaby()) return;
        Spot was = GOING.get(p.getUUID());
        Spot to = was != null && was.what().equals("haven") && !moved(level, was) ? was : pick(level, p, d);
        Spot before = GOING.put(p.getUUID(), to);
        PacketDistributor.sendToPlayer(p, new SomewherePayload(to.at().x, to.at().y, to.at().z, to.round(), to.land()));
        if (before == null || !before.what().equals(to.what())) {
            p.sendOverlayMessage(Component.translatable("lead.skyborne." + to.what(), d.getDisplayName()).withStyle(ChatFormatting.GRAY));
            d.playSound(d.callSound(), 0.9F, d.getVoicePitch() * 1.1F);
        }
        Journey.once(p, "let_go");
        d.remember("let_go");
        Achievements.grant(p, "let_go");
    }

    private static boolean moved(ServerLevel level, Spot to) {
        if (!to.what().equals("haven")) return false;
        BlockPos now = HavenSite.where(level);
        return now == null || Vec3.atCenterOf(now).subtract(to.at()).horizontalDistance() > 30;
    }

    /** Somebody is again. */
    public static void taken(ServerPlayer p) {
        GOING.remove(p.getUUID());
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % 20 != 0) return;
        for (ServerPlayer p : List.copyOf(level.players())) {
            DragonEntity d = p.getVehicle() instanceof DragonEntity r && r.getControllingPassenger() == p && r.isOwnedBy(p) ? r : null;
            boolean up = d != null && d.isFlyingNow();
            beenTo(level, p);
            if (!up) {
                GOING.remove(p.getUUID());
                ALOFT.remove(p.getUUID());
                if (d == null) restless(level, p);
                continue;
            }
            arrived(level, p, d);
            tell(level, p, d, ALOFT.merge(p.getUUID(), 1, Integer::sum));
        }
    }

    private static void arrived(ServerLevel level, ServerPlayer p, DragonEntity d) {
        Spot to = GOING.get(p.getUUID());
        if (to != null && moved(level, to)) { // it won't be there after all: never mind, somewhere else then
            lead(p, d);
            return;
        }
        if (to == null || d.position().subtract(to.at()).horizontalDistance() > to.round() + 14) return;
        if (to.mark() != null && !Journey.once(p, to.mark())) return;
        if (to.what().equals("needles") || to.what().equals("valley")) {
            p.sendOverlayMessage(Component.translatable("lead.skyborne." + to.what() + ".there", d.getDisplayName()).withStyle(ChatFormatting.GRAY));
            d.addTrust(1);
        }
        if (to.what().equals("isle") || to.what().equals("flock")) {
            p.sendOverlayMessage(Component.translatable("lead.skyborne." + to.what() + ".there", d.getDisplayName()).withStyle(ChatFormatting.GRAY));
            d.remember(to.what().equals("isle") ? "showed_isle" : "showed_flock", d.here());
            d.addTrust(1);
        }
    }

    /** Land you found by yourself counts as well. */
    private static void beenTo(ServerLevel level, ServerPlayer p) {
        if (p.getY() < 195) return;
        Isles.Cluster c = Isles.nearest(level.getSeed(), p.getX(), p.getZ());
        if (c != null && Math.hypot(c.main().x() - p.getX(), c.main().z() - p.getZ()) < c.main().radius() + 10 && Math.abs(p.getY() - c.main().y()) < 40 && Journey.once(p, mark(c))) {
            p.sendOverlayMessage(Landfall.name("isle", c.seed()).copy().withStyle(ChatFormatting.WHITE));
        }
    }

    // ================================================================ things worth knowing, once each, when they'd be some use

    private static void tell(ServerLevel level, ServerPlayer p, DragonEntity d, int seconds) {
        if (seconds % 5 != 0) return;
        // better to say it once there's a village to be taken to. If nobody can find one a place, the sky isles will do
        boolean ready = seconds >= 180 || seconds >= 35 && (Journey.did(p, "haven_found") || !HavenSite.isLooking(level));
        if (ready && !Journey.did(p, "let_go") && !Journey.did(p, "told_let_go")) {
            Vec3 to = pick(level, p, d).at().subtract(d.position());
            if (Journey.once(p, "told_let_go")) whisper(p, Component.translatable("tell.skyborne.let_go", d.getDisplayName(), HavenFolkEntity.way(to.x, to.z)));
        } else if (seconds >= 60 && d.feeling() >= 3 && !d.getStory().has("leap") && dev.skyborne.flight.FlightPhysics.gapBelow(level, d.position(), 60) > 55 && Journey.once(p, "told_leap")) {
            whisper(p, Component.translatable("tell.skyborne.leap", Component.keybind("key.skyborne.leap"), d.getDisplayName()));
        }
    }

    private static void whisper(ServerPlayer p, Component what) {
        p.sendSystemMessage(what.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    /** Once a day, if you're standing about: it looks that way, and then at you, and then that way. */
    private static void restless(ServerLevel level, ServerPlayer p) {
        if (!level.isBrightOutside() || !p.onGround() || p.isSpectator() || !Journey.hasFlown(p) || level.getRandom().nextInt(45) != 0) return;
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(9), d -> d.isOwnedBy(p) && d.carries())) {
            if (d.isVehicle() || d.isFlyingNow() || d.isOrderedToSit() || d.isAsleep() || !level.canSeeSky(d.blockPosition()) || !Journey.today(p, "restless")) continue;
            Spot to = pick(level, p, d);
            if (to.what().equals("sun")) return;
            Vec3 way = to.at().subtract(d.position());
            d.gazeAt(d.getEyePosition().add(new Vec3(way.x, 0, way.z).normalize().scale(30)), p);
            whisper(p, Component.translatable("tell.skyborne.restless", d.getDisplayName(), HavenFolkEntity.way(way.x, way.z)));
            return;
        }
    }
}
