package dev.skyborne.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.skyborne.Skyborne;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.Personality;
import dev.skyborne.entity.Seats;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.haven.HavenBuilder;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * There are nine nests in Haven and four of them are empty. On Lantern Night the first four lanterns have a name on them, and
 * nobody says why. Those four are out there somewhere, in somebody's cage, and each still has a strip of blue cloth on its saddle
 * strap. Cut one loose and it doesn't circle and wander off like the others. It looks for the way home, and it has it.
 *
 * It's the world that keeps this, not a player: whoever finds one, everybody has it back, and there is one name less to write.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class FourNames {
    private static final String[] NAMES = {"Umbra", "Static", "Sirocco", "Wick"}, IDS = {"umbra", "static", "sirocco", "wick"};
    private static final DragonSpecies[] KINDS = {DragonSpecies.NIGHTGLIDE, DragonSpecies.TWINSTORM, DragonSpecies.DUNESKATE, DragonSpecies.LUMENMOTH};
    /** The cloth, and the paper: the same blue, more or less. */
    private static final int CLOTH = 0x4F86D8;
    static final int PAPER = 0x8FC0FF;
    private static final int MISSING = 0, COMING = 1, HOME = 2;
    /** Which of them it is, plus one, kept on the dragon. Below zero: it's been thought about, and it's nobody. */
    private static final String TAG = "skyborne_name";
    /** Somebody has had a look at it, so it's nobody for good. */
    private static final int LOOKED_AT = -1_000_000;
    /** A couple of minutes at the least, however near by it was. */
    private static final int AWAY = 20 * 120;
    /** Where Maren is: about her business, on her way back to it, or standing by that nest. */
    private static final int BUSY = -1, BACK = -2, STANDS = 1;
    /** Near enough to make out what's in the cage. */
    private static final double SEEN = 120;

    /** One of them. */
    private static final class One {
        static final Codec<One> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("where", MISSING).forGetter(o -> o.where),
                Codec.LONG.optionalFieldOf("since", 0L).forGetter(o -> o.since),
                Codec.INT.optionalFieldOf("genes", 0).forGetter(o -> o.genes),
                Codec.INT.optionalFieldOf("nature", 0).forGetter(o -> o.nature),
                Codec.STRING.optionalFieldOf("by", "").forGetter(o -> o.by)).apply(i, One::new));
        int where, genes, nature;
        long since;
        /** Who cut it loose. */
        String by;

        One(int where, long since, int genes, int nature, String by) {
            this.where = where;
            this.since = since;
            this.genes = genes;
            this.nature = nature;
            this.by = by;
        }
    }

    /** What the world remembers of it. A world from before this has all four still to find, which is true. */
    public static final class State extends SavedData {
        static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                One.CODEC.listOf().optionalFieldOf("names", List.of()).forGetter(s -> s.all),
                Codec.INT.optionalFieldOf("others", 0).forGetter(s -> s.others),
                Codec.BOOL.optionalFieldOf("written", false).forGetter(s -> s.written),
                Codec.BOOL.optionalFieldOf("last", false).forGetter(s -> s.last),
                Codec.INT.optionalFieldOf("maren", BUSY).forGetter(s -> s.maren),
                Codec.BOOL.optionalFieldOf("anyway", false).forGetter(s -> s.anyway)).apply(i, State::new));
        static final SavedDataType<State> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "four_names"),
                () -> new State(List.of(), 0, false, false, BUSY, false), CODEC);
        final List<One> all = new ArrayList<>();
        /** How many have been cut loose since the last time it was one of these. */
        int others;
        /** Whether anybody has seen the names go up, and whether there has been a night without any. */
        boolean written, last;
        int maren;
        /** For trying it out in a village that somebody raised. */
        boolean anyway;

        State(List<One> all, int others, boolean written, boolean last, int maren, boolean anyway) {
            this.all.addAll(all);
            while (this.all.size() < NAMES.length) this.all.add(new One(MISSING, 0, 0, 0, ""));
            this.others = others;
            this.written = written;
            this.last = last;
            this.maren = maren;
            this.anyway = anyway;
        }

        List<Integer> away() {
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < NAMES.length; i++) if (this.all.get(i).where == MISSING) out.add(i);
            return out;
        }
    }

    /** When each of them was last seen in the air, so that nobody is in two places. */
    private static final long[] FLYING = new long[NAMES.length];
    /** What's being written tonight, and whether it's the first night there was nothing to write. */
    private static List<String> tonight = List.of(), thanks = List.of();
    private static boolean nobody, first;
    /** The last cage one of them came into the world in. There's often another next to it. */
    private static @Nullable Vec3 cage;

    private FourNames() {}

    static void forget() {
        java.util.Arrays.fill(FLYING, 0L);
        tonight = thanks = List.of();
        nobody = first = false;
        cage = null;
    }

    private static State state(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(State.TYPE);
    }

    /** Only in the village that has always been there. In one you put up yourself all nine are home already. */
    private static boolean isOn(ServerLevel level) {
        return HavenSite.isStanding(level) && (HavenSite.isOld(level) || state(level).anyway);
    }

    /** Which of the four this is, or -1. */
    private static int which(DragonEntity d) {
        int i = d.getPersistentData().getIntOr(TAG, 0) - 1;
        return i < 0 || i >= NAMES.length ? -1 : i;
    }

    // ================================================================ in the cage

    /** Server, now and then, while it's tied down. Once anybody has been near enough for a look, it's whoever it was then. */
    public static void captive(DragonEntity d, ServerLevel level) {
        if (level.getNearestPlayer(d, SEEN) != null) {
            if (which(d) < 0) d.getPersistentData().putInt(TAG, LOOKED_AT);
        } else if (level.getNearestPlayer(d, level.getServer().getScaledTrackingDistance(160) + 8) == null) settle(d, level); // not while it's on somebody's screen
    }

    /**
     * It's coming into the world, cage and all, and nobody has been shown it yet. With a short view that's the only moment for it:
     * by the time it moves, you're too near. No looking at blocks from here, the ground may not be there yet.
     */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof DragonEntity d && d.isRoped()) settle(d, level);
    }

    /** Somebody who has been to Haven is about: is it one of theirs? It gets likelier with every one that turned out to be somebody else. */
    private static void settle(DragonEntity d, ServerLevel level) {
        int i = which(d), was = d.getPersistentData().getIntOr(TAG, 0);
        if (was == LOOKED_AT || level.dimension() != Level.OVERWORLD || !isOn(level)) return;
        State s = state(level);
        if (i >= 0) {
            if (s.all.get(i).where != MISSING) nobody(d); // two of a name, and the other one got home
            else cage = d.position();
            return;
        }
        if (was <= -1 - s.others) return;
        List<Integer> away = s.away();
        if (away.isEmpty() || !s.written && s.others < 3) return; // a name means nothing till you've seen it written down
        double reach = Math.max(260, 16 * (level.getServer().getPlayerList().getViewDistance() + 2));
        boolean known = false;
        for (net.minecraft.server.level.ServerPlayer p : level.players()) known |= !p.isSpectator() && p.distanceToSqr(d) < reach * reach && Journey.did(p, "haven_found") && Journey.freed(p) > 0;
        if (!known) return; // the first one you ever set free is yours to meet again. These go home
        RandomSource r = level.getRandom();
        int one = -1;
        for (int k : away) if (KINDS[k] == d.getSpecies()) one = k;
        boolean yes = one >= 0 ? r.nextInt(4) < 2 + s.others : s.others >= 2 && r.nextInt(3) < s.others - 1;
        if (yes) yes = (cage == null || cage.distanceTo(d.position()) > 48) && level.getEntitiesOfClass(DragonEntity.class, d.getBoundingBox().inflate(48), o -> o != d && which(o) >= 0).isEmpty(); // one to a camp
        if (!yes) {
            d.getPersistentData().putInt(TAG, -1 - s.others);
            return;
        }
        if (one < 0) {
            one = away.get(r.nextInt(away.size()));
            d.setSpecies(KINDS[one]);
        }
        is(d, one);
        cage = d.position();
    }

    /** What's left of its saddle, and the blue. */
    private static void is(DragonEntity d, int i) {
        d.getPersistentData().putInt(TAG, i + 1);
        d.setDragonSaddled(true);
        d.setCloth(CLOTH);
    }

    private static void nobody(DragonEntity d) {
        d.getPersistentData().putInt(TAG, LOOKED_AT);
        d.setDragonSaddled(false);
        d.setCloth(DragonEntity.PLAIN_CLOTH);
    }

    /** Server: the last rope is off. True if it was one of the four, and then it isn't going to come and find you: it has somewhere to be. */
    public static boolean freed(DragonEntity d, ServerLevel level, Player p) {
        if (level.dimension() != Level.OVERWORLD || !isOn(level)) return false;
        State s = state(level);
        int i = which(d);
        if (i < 0 || s.all.get(i).where != MISSING) {
            if (i >= 0) nobody(d);
            else if (!s.away().isEmpty() && Journey.did(p, "haven_found")) {
                s.others++;
                s.setDirty();
            }
            return false;
        }
        One o = s.all.get(i);
        o.where = COMING;
        o.since = level.getGameTime();
        o.genes = d.getGenes();
        o.nature = d.getPersonality().ordinal();
        o.by = p.getPlainTextName();
        s.others = 0;
        s.setDirty();
        FLYING[i] = level.getGameTime();
        d.setCustomName(Component.literal(NAMES[i]));
        d.setCustomNameVisible(true);
        d.setPermanentlyInvulnerable(true); // after all that, nothing is going to happen to it on the way
        p.sendSystemMessage(Component.translatable("names.skyborne.cloth", NAMES[i]).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        return true;
    }

    // ================================================================ in a straight line

    private static @Nullable Vec3 nest(ServerLevel level, int i) {
        HavenBuilder.Place bed = HavenSite.place(level, "roost", String.valueOf(KINDS[i].ordinal()));
        return bed == null ? null : Vec3.atBottomCenterOf(bed.pos()).add(0, 0.4, 0);
    }

    private static float yaw(Vec3 from, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z));
    }

    /**
     * Server, from the last rope on. {@code t} is how many ticks ago that was. It looks at you like any of them would, and then
     * past you, at something nobody else can see. False as long as it does what they all do.
     */
    public static boolean leaves(DragonEntity d, ServerLevel level, int t) {
        int i = which(d);
        if (i < 0 || t < 38 || level.dimension() != Level.OVERWORLD || !isOn(level)) return false;
        Vec3 nest = nest(level, i);
        if (nest == null) return false;
        if (state(level).all.get(i).where != COMING) { // it was a long way behind itself
            if (level.getNearestPlayer(d, 48) != null) return false;
            d.discard();
            return true;
        }
        FLYING[i] = level.getGameTime();
        d.getNavigation().stop();
        if (t < 78) {
            Vec3 far = d.position().add(nest.subtract(d.position()).multiply(1, 0, 1).normalize().scale(30)).add(0, 9, 0);
            d.getLookControl().setLookAt(far.x, far.y, far.z, 9F, 30F);
            if (t > 50) d.setYRot(Mth.approachDegrees(d.getYRot(), yaw(d.position(), nest), 7F));
            if (t == 58) d.playSound(d.callSound(), 1.6F, d.getVoicePitch());
            return true;
        }
        if (d.getPilot() == null) d.setPilot(new StraightHome(i, d.getY()));
        if (!d.isFlyingNow()) {
            d.setDeltaMovement(0, 0.9, 0);
            d.playSound(ModSounds.FLAP.get(), 0.9F, 1.1F);
        }
        d.setServerFlight(true, FlightPose.CLIMB);
        d.breakOut(level);
        return true;
    }

    /** Not fast, and not looking round. You could keep up with it, if you wanted to know. */
    private static final class StraightHome implements DragonEntity.Pilot {
        private final int i;
        private final double high;
        private boolean there, through;
        private int age;
        private final double from;

        StraightHome(int i, double from) {
            this.i = i;
            this.from = from;
            this.high = from + 24;
        }

        @Override
        public boolean active() {
            return !this.there;
        }

        @Override
        public void fly(DragonEntity d, ServerLevel level) {
            Vec3 nest = nest(level, this.i);
            if (this.there) return;
            if (nest == null || state(level).all.get(this.i).where != COMING) {
                d.discard();
                return;
            }
            FLYING[this.i] = level.getGameTime();
            Vec3 to = nest.subtract(d.position()).multiply(1, 0, 1);
            double far = to.length();
            if (far < 90 && !d.noPhysics && level.isPositionEntityTicking(BlockPos.containing(nest))) { // you came all the way with it
                this.there = true;
                moveIn(level, this.i, d);
                return;
            }
            Vec3 ahead = d.position().add(to.scale(28 / Math.max(28, far)));
            if (++this.age > 60 && level.getNearestPlayer(d, 96) == null || !level.isPositionEntityTicking(BlockPos.containing(ahead))) {
                FLYING[this.i] = 0;
                d.discard();
                return;
            }
            double up = d.getY() - this.from;
            if (this.age > 100 && up < 7 && !this.through) this.through = d.noPhysics = true; // a tree, or somebody's idea of a roof. It has waited long enough
            else if (d.noPhysics && up > 14 && level.noCollision(d)) this.through = d.noPhysics = false; // whoever it was that let it through the roof
            if (up < 7) ahead = d.position(); // out first, and then home
            FlightPhysics.steer(d, new Vec3(ahead.x, Math.max(this.high, nest.y + 12), ahead.z), 1.1, true);
        }
    }

    // ================================================================ home

    /** Its own nest, or if somebody's dragon is in that, another that's empty. Never turns anybody out. */
    private static HavenBuilder.@Nullable Place bed(ServerLevel level, int i) {
        for (int k = 0; k < NAMES.length; k++) {
            HavenBuilder.Place p = HavenSite.place(level, "roost", String.valueOf(KINDS[(i + k) % NAMES.length].ordinal()));
            if (p != null && level.isLoaded(p.pos()) && level.getBlockEntity(p.pos()) instanceof RoostBlockEntity roost && roost.dragonId() == null) return p;
        }
        return null;
    }

    /** From here on it's one of the dragons of Haven, and Maren's, if it's anybody's. */
    private static void moveIn(ServerLevel level, int i, DragonEntity d) {
        HavenBuilder.Place bed = bed(level, i);
        d.setKeeper(HavenFolkEntity.Who.MAREN);
        d.setCustomNameVisible(false);
        d.setPermanentlyInvulnerable(false); // nobody can hurt it now anyway
        if (bed != null && level.getBlockEntity(bed.pos()) instanceof RoostBlockEntity roost) {
            roost.setDragon(d.getUUID());
            d.setDragonHome(bed.pos(), roost.rescan().tier());
        }
        State s = state(level);
        s.all.get(i).where = HOME;
        s.all.get(i).since = level.getGameTime();
        s.maren = i;
        s.setDirty();
    }

    /** It got here while you were somewhere else. It's asleep in its nest, as if it had never been anywhere; or, if you're standing right there, it comes in over the hill. */
    private static void bringHome(ServerLevel level, int i, One o) {
        HavenBuilder.Place bed = bed(level, i);
        Vec3 at = bed != null ? Vec3.atBottomCenterOf(bed.pos()).add(0, 0.4, 0) : flat(level, HavenSite.green(level));
        if (at == null || !level.isPositionEntityTicking(BlockPos.containing(at))) return;
        boolean watched = level.getNearestPlayer(at.x, at.y, at.z, 56, false) != null;
        BlockPos mid = HavenSite.where(level);
        Vec3 out = mid == null ? Vec3.ZERO : at.subtract(Vec3.atCenterOf(mid)).multiply(1, 0, 1), from = at.add(out.normalize().scale(72)).add(0, 26, 0);
        if (watched && !level.isPositionEntityTicking(BlockPos.containing(from))) return;
        DragonEntity d = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        if (d == null) return;
        d.setSpecies(KINDS[i]);
        d.setGenes(o.genes);
        d.setPersonality(Personality.byId(o.nature));
        d.setCustomName(Component.literal(NAMES[i]));
        is(d, i);
        if (watched) d.snapTo(from.x, from.y, from.z, yaw(from, at), 0F);
        else d.snapTo(at.x, at.y, at.z, bed == null ? 0F : bed.yaw(), 0F);
        level.addFreshEntity(d);
        moveIn(level, i, d);
        if (watched) {
            d.setServerFlight(true, FlightPose.GLIDE);
            d.sendHome();
            d.playSound(d.callSound(), 3.0F, d.getVoicePitch());
        } else {
            d.sleepIn(20 * 60 * 5); // it was a long way
        }
    }

    /** Somewhere on the grass, a little way off, that a dragon could lie on. */
    private static @Nullable Vec3 flat(ServerLevel level, BlockPos near) {
        if (!level.isLoaded(near)) return null;
        for (int r = 7; r <= 19; r += 3) for (int k = 0; k < 12; k++) {
            int x = near.getX() + (int) Math.round(Math.cos(k * Math.PI / 6) * r), z = near.getZ() + (int) Math.round(Math.sin(k * Math.PI / 6) * r), y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            boolean good = Math.abs(y - near.getY()) <= 2 && level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty();
            for (int a = -2; a <= 2 && good; a++) for (int b = -2; b <= 2 && good; b++) good = Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + a, z + b) - y) <= 1;
            if (good) return new Vec3(x + 0.5, y, z + 0.5);
        }
        return null;
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % 40 != 7 || level.players().isEmpty()) return;
        State s = state(level);
        long now = level.getGameTime();
        for (int i = 0; i < NAMES.length; i++) {
            One o = s.all.get(i);
            if (o.where != COMING || now >= o.since && now - o.since < AWAY || now >= FLYING[i] && now - FLYING[i] < 100 || !isOn(level)) continue;
            bringHome(level, i, o);
            return; // the next one can have a moment of its own
        }
        if (s.maren != BUSY && isOn(level)) maren(level, s);
    }

    /** One of the four, if it lives here now and it's about. */
    private static @Nullable DragonEntity resident(ServerLevel level, int i) {
        BlockPos mid = HavenSite.where(level);
        if (mid == null) return null;
        List<DragonEntity> found = level.getEntitiesOfClass(DragonEntity.class, new AABB(mid).inflate(100, 90, 100), d -> which(d) == i && d.getKeeper() != null && d.isAlive());
        return found.isEmpty() ? null : found.getFirst();
    }

    /** She comes up with the broom every morning. This morning she's standing there with it, not sweeping. */
    private static void maren(ServerLevel level, State s) {
        BlockPos mid = HavenSite.where(level);
        if (mid == null) return;
        List<HavenFolkEntity> found = level.getEntitiesOfClass(HavenFolkEntity.class, new AABB(mid).inflate(100, 90, 100), f -> f.who() == HavenFolkEntity.Who.MAREN && f.isAlive() && !f.isPassenger());
        if (found.isEmpty()) return;
        HavenFolkEntity m = found.getFirst();
        HavenBuilder.Place own = HavenSite.place(level, "folk", "maren");
        if (own == null) return;
        if (s.maren < 0) {
            if (level.getNearestPlayer(m, 26) != null) return;
            m.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            m.setHomeTo(own.pos(), own.more());
            m.goHome(level);
            s.maren = BUSY;
            s.setDirty();
            return;
        }
        long since = level.getGameTime() - s.all.get(s.maren).since;
        if (since < 0 || since > 24000) { // a day of it, and then there's the washing
            s.maren = BACK;
            s.setDirty();
            return;
        }
        DragonEntity d = resident(level, s.maren);
        if (d == null || !d.onGround() || d.isFlyingNow()) return;
        if (m.getHomeRadius() != STANDS || m.distanceToSqr(d) > 11 * 11) {
            if (level.getNearestPlayer(m, 30) != null || level.getNearestPlayer(d, 30) != null) return;
            Vec3 spot = beside(level, d);
            if (spot == null) {
                s.maren = BACK;
                s.setDirty();
                return;
            }
            m.teleportTo(spot.x, spot.y, spot.z);
            m.setYRot(yaw(spot, d.position()));
            m.yBodyRot = m.yHeadRot = m.getYRot();
            m.setHomeTo(BlockPos.containing(spot), STANDS);
            m.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BRUSH));
            return;
        }
        m.getNavigation().stop();
        m.getLookControl().setLookAt(d, 30F, 30F);
        boolean told = false;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(m) > 9 * 9 || !m.hasLineOfSight(p)) continue;
            told = true;
            if (!Journey.once(p, "name_" + IDS[s.maren])) continue;
            m.playSound(ModSounds.MURMUR.get(), 0.9F, m.getVoicePitch());
            Seats.say(p, HavenFolkEntity.Who.MAREN, Component.translatable("names.skyborne.home." + IDS[s.maren]));
        }
        if (!told) return;
        s.maren = BACK;
        s.setDirty();
    }

    /** Somewhere next to it that a person can stand. */
    private static @Nullable Vec3 beside(ServerLevel level, DragonEntity d) {
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        AABB body = d.getBoundingBox().inflate(0.5, 0, 0.5);
        for (BlockPos p : BlockPos.betweenClosed(d.blockPosition().offset(-5, -2, -5), d.blockPosition().offset(5, 2, 5))) {
            Vec3 at = Vec3.atBottomCenterOf(p);
            double far = at.distanceToSqr(d.position());
            if (far >= least || body.contains(at.x, body.minY + 0.5, at.z)) continue;
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
                    || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) continue;
            least = far;
            best = at;
        }
        return best;
    }

    // ================================================================ what people say

    /** Whose lines it has: its own, if it's one of the four. */
    public static String voice(DragonEntity d, String keeper) {
        int i = which(d);
        return i < 0 ? keeper : IDS[i];
    }

    /** Something Maren has to tell you, if there's anything: that somebody is back, or that there's nothing left to sweep. */
    public static @Nullable Component news(ServerLevel level, Player p) {
        if (level.dimension() != Level.OVERWORLD || !isOn(level)) return null;
        State s = state(level);
        int home = 0;
        for (int i = 0; i < NAMES.length; i++) {
            if (s.all.get(i).where != HOME) continue;
            home++;
            if (!Journey.once(p, "name_" + IDS[i])) continue;
            if (s.maren == i) {
                s.maren = BACK;
                s.setDirty();
            }
            return Component.translatable("names.skyborne.home." + IDS[i]);
        }
        return home == NAMES.length && Journey.once(p, "names_broom") ? Component.translatable("names.skyborne.maren.broom") : null;
    }

    /** What she says about the empty nests, which isn't the same once some of them aren't. */
    public static Component nests(ServerLevel level, Player p, String otherwise) {
        int away = level.dimension() == Level.OVERWORLD && isOn(level) ? state(level).away().size() : NAMES.length;
        if (away == 0) Journey.once(p, "names_broom");
        return Component.translatable(away == NAMES.length ? otherwise : away > 0 ? "names.skyborne.maren.fewer" : "names.skyborne.maren.broom");
    }

    // ================================================================ on Lantern Night

    /** The first evening somebody spends in Haven they light them whatever the moon is doing. Somebody new ought to see it. */
    static boolean early(ServerLevel level, ServerPlayer p) {
        return isOn(level) && !state(level).written && Journey.did(p, "haven_found") && HavenSite.isHere(level, p.blockPosition());
    }

    static void nightBegins(ServerLevel level, BlockPos square) {
        tonight = thanks = List.of();
        nobody = first = false;
        if (level.dimension() != Level.OVERWORLD || !isOn(level) || !HavenSite.isHere(level, square)) return;
        State s = state(level);
        List<String> names = new ArrayList<>(), by = new ArrayList<>();
        for (int i : s.away()) names.add(NAMES[i]);
        for (One o : s.all) if (!o.by.isEmpty() && !by.contains(o.by)) by.add(o.by);
        tonight = names;
        nobody = names.isEmpty();
        first = nobody && !s.last;
        if (first) thanks = by;
        s.written = true;
        s.last |= nobody;
        s.setDirty();
    }

    /** What's written on this one. The first few have a name on; the rest are for everybody else. */
    static @Nullable Component onLantern(int gone) {
        if (gone < tonight.size()) return Component.literal(tonight.get(gone));
        int k = gone - 28; // just after Pip has owned up to it
        return k >= 0 && k < thanks.size() ? Component.literal(thanks.get(k)) : null;
    }

    /** One with a name on it is let go by somebody near you, so that it goes up past your shoulder. */
    static @Nullable Mob hand(ServerLevel level, List<HavenFolkEntity> folk, List<ServerPlayer> here, int gone, @Nullable Mob otherwise) {
        ServerPlayer p = here.get(gone % here.size());
        List<HavenFolkEntity> out = folk.stream().filter(f -> level.canSeeSky(BlockPos.containing(f.position().add(0, 1.7, 0))))
                .sorted(Comparator.comparingDouble(f -> gone >= tonight.size() && f.who() == HavenFolkEntity.Who.PIP ? 0 : f.distanceToSqr(p))).toList();
        return out.isEmpty() ? otherwise : out.get(gone < tonight.size() ? gone % Math.min(2, out.size()) : 0);
    }

    /** There's nobody left to write down. So where those four lanterns would have been, one after another, they go up themselves. */
    static boolean goesUp(ServerLevel level, BlockPos square, int gone) {
        if (!nobody || gone >= NAMES.length) return false;
        DragonEntity d = resident(level, gone);
        if (d == null || d.getPilot() != null || d.isVehicle()) return false;
        d.rouse();
        d.setPilot(new Round(Vec3.atCenterOf(square), gone));
        d.setServerFlight(true, FlightPose.CLIMB);
        d.setDeltaMovement(0, 0.9, 0);
        d.playSound(d.callSound(), 2.5F, d.getVoicePitch());
        return true;
    }

    /** A few slow turns over the village with the lights coming up all round them, and back to bed. */
    private static final class Round implements DragonEntity.Pilot {
        private final Vec3 mid;
        private final int place;
        private int age;

        Round(Vec3 mid, int place) {
            this.mid = mid;
            this.place = place;
        }

        @Override
        public boolean active() {
            return this.age < 20 * 100;
        }

        @Override
        public void fly(DragonEntity d, ServerLevel level) {
            double a = ++this.age * 0.017 + this.place * Math.PI / 2, r = 25 + this.place * 3;
            FlightPhysics.steer(d, this.mid.add(Math.cos(a) * r, 21 + this.place * 4 + Math.sin(this.age * 0.02) * 2, Math.sin(a) * r), 0.62, true);
        }
    }

    /** What they say when it isn't what they always say, or nothing. */
    static @Nullable Component says(ServerLevel level, ServerPlayer p, HavenFolkEntity.Who who) {
        if (who == HavenFolkEntity.Who.MAREN) {
            if (first) return Component.translatable("names.skyborne.maren.none");
            return !tonight.isEmpty() && Journey.stage(p) >= 4 ? Component.translatable("names.skyborne.maren.some") : null;
        }
        if (who != HavenFolkEntity.Who.PIP) return null;
        if (first && !thanks.isEmpty()) return Component.translatable(thanks.contains(p.getPlainTextName()) ? "names.skyborne.pip.you" : "names.skyborne.pip.left_over");
        if (tonight.isEmpty()) return null;
        if (Journey.once(p, "names_pip")) {
            MutableComponent all = Component.empty();
            for (int i = 0; i < tonight.size(); i++) all.append(Component.literal((i == 0 ? "" : ". ") + tonight.get(i)));
            return Component.translatable("names.skyborne.pip.writes", all);
        }
        State s = state(level);
        for (int i = 0; i < NAMES.length; i++) {
            if (s.all.get(i).where != MISSING && Journey.once(p, "names_less_" + IDS[i])) return Component.translatable("names.skyborne.pip.less", NAMES[i]);
        }
        return null;
    }

    // ================================================================ for trying it out

    /** /underwing names cage | home | all | reset. False if there's no village here with nests to fill. */
    public static boolean tryOut(ServerLevel level, ServerPlayer p, String what) {
        if (!HavenSite.isStanding(level)) return false;
        State s = state(level);
        if (what.equals("reset")) {
            for (int i = 0; i < NAMES.length; i++) {
                HavenBuilder.Place nest = HavenSite.place(level, "roost", String.valueOf(KINDS[i].ordinal()));
                DragonEntity d = resident(level, i);
                // in a village somebody raised, whoever is lying in that nest under that name
                if (d == null && !HavenSite.isOld(level) && nest != null && level.isLoaded(nest.pos()) && level.getBlockEntity(nest.pos()) instanceof RoostBlockEntity roost
                        && roost.findDragon(level) instanceof DragonEntity o && o.getSpecies() == KINDS[i] && NAMES[i].equals(o.getName().getString())) d = o;
                if (d != null) {
                    d.clearDragonHome();
                    d.discard();
                }
                s.all.set(i, new One(MISSING, 0, 0, 0, ""));
            }
            if (s.maren >= 0) s.maren = BACK;
            s.others = 0;
            s.written = s.last = false;
            s.anyway = !HavenSite.isOld(level);
            s.setDirty();
            return true;
        }
        if (!isOn(level)) return false;
        List<Integer> away = s.away();
        if (what.equals("cage")) {
            if (away.isEmpty()) return false;
            int i = away.getFirst();
            Vec3 dir = Vec3.directionFromRotation(0, p.getYRot());
            int x = p.getBlockX() + (int) (dir.x * 22), z = p.getBlockZ() + (int) (dir.z * 22);
            BlockPos at = new BlockPos(x, TrappingsFeature.ground(level, x, z), z);
            TrappingsFeature.build(level, level.getRandom(), at, "camp", KINDS[i]);
            List<DragonEntity> caught = level.getEntitiesOfClass(DragonEntity.class, new AABB(at).inflate(16), d -> d.isRoped() && d.getSpecies() == KINDS[i]);
            if (caught.isEmpty()) return false;
            caught.forEach(FourNames::nobody); // one of them may have been one already
            is(caught.getFirst(), i);
            return true;
        }
        long long_ago = level.getGameTime() - AWAY * 2L;
        if (what.equals("all")) for (int i : away) {
            s.all.set(i, new One(COMING, long_ago, dev.skyborne.entity.Coat.wild(level.getRandom()), i, p.getPlainTextName()));
        }
        boolean any = false;
        for (One o : s.all) {
            if (o.where != COMING) continue;
            o.since = long_ago;
            any = true;
        }
        s.setDirty();
        return any;
    }
}
