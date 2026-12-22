package dev.skyborne.world;

import java.util.ArrayDeque;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.skyborne.Skyborne;
import dev.skyborne.config.SkyborneConfig;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.TrapperEntity;
import dev.skyborne.haven.HavenBuilder;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * There is a village out there. Once somebody in this world has flown, a place is picked for it: flat, wild, a good way off, and
 * nowhere anybody has ever been. It is only built when somebody comes that way, a little at a time, before they can see it, so
 * that when they come over the last hill it has always been there.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class HavenSite {
    private static final int LOOKING = 0, CHOSEN = 1, BUILDING = 2, STANDING = 3;
    /** Never nearer than this to where the looking began. */
    private static final int NEAREST = 700, FURTHEST_TRY = 260;
    /** How near somebody has to come before the ground is got ready, and the most of a tick that building may take. */
    private static final int COMING = 800;
    private static final long BUDGET = 7_000_000L;
    /** Two minutes of somebody standing about in a chunk, and it is theirs. */
    private static final long LIVED_IN = 2400;
    private static final int CHUNKS = 4;

    /** One village to a world. */
    public static final class State extends SavedData {
        static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("phase", LOOKING).forGetter(s -> s.phase),
                BlockPos.CODEC.optionalFieldOf("at").forGetter(s -> Optional.ofNullable(s.at)),
                BlockPos.CODEC.optionalFieldOf("from").forGetter(s -> Optional.ofNullable(s.from)),
                Codec.INT.optionalFieldOf("tried", 0).forGetter(s -> s.tried)).apply(i, State::new));
        static final SavedDataType<State> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "haven"),
                () -> new State(LOOKING, Optional.empty(), Optional.empty(), 0), CODEC);
        private int phase, tried;
        private @Nullable BlockPos at, from;

        State(int phase, Optional<BlockPos> at, Optional<BlockPos> from, int tried) {
            this.phase = phase;
            this.at = at.orElse(null);
            this.from = from.orElse(null);
            this.tried = tried;
        }
    }

    private static @Nullable ArrayDeque<Runnable> todo;
    private static @Nullable Trying trying;
    private static @Nullable BlockPos best;
    private static int roughest = Integer.MAX_VALUE;
    private static int next = -1;

    private HavenSite() {}

    static void forget() {
        todo = null;
        trying = null;
        best = null;
        roughest = Integer.MAX_VALUE;
        next = -1;
    }

    private static State state(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(State.TYPE);
    }

    /** Where it is, or will be by the time you get there. */
    public static @Nullable BlockPos where(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD) return null;
        State s = state(level);
        return s.phase == LOOKING ? null : s.at;
    }

    public static boolean isStanding(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && state(level).phase == STANDING;
    }

    /** Somebody has put one up themselves, and that will do. */
    public static void raised(ServerLevel level, BlockPos at) {
        if (level.dimension() != Level.OVERWORLD) return;
        State s = state(level);
        s.phase = STANDING;
        s.at = at.immutable();
        s.setDirty();
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(at, 160)) Journey.once(p, "haven_found"); // it's hardly a surprise
        forget();
    }

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        State s = state(level);
        switch (s.phase) {
            case LOOKING -> {
                if (SkyborneConfig.HAVEN.get()) look(level, s);
            }
            case CHOSEN, BUILDING -> {
                if (todo != null) build(level, s);
                else if (level.getGameTime() % 20 == 0 && s.at != null) prepare(level, s);
            }
            default -> {
                if (level.getGameTime() % 20 == 0 && s.at != null) for (ServerPlayer p : level.players()) arrive(level, p, s.at);
            }
        }
    }

    // ================================================================ where

    /** One place after another, further and further out, and the flattest of the lot if none of them is flat. */
    private static void look(ServerLevel level, State s) {
        if (s.from == null) {
            if (level.getGameTime() % 40 != 0) return;
            for (ServerPlayer p : level.players()) if (Journey.hasFlown(p)) s.from = p.blockPosition();
            if (s.from == null) return;
            s.setDirty();
        }
        if (next < 0) next = s.tried;
        if (next >= FURTHEST_TRY && trying == null) { // nothing but sea: begin again from wherever somebody has got to
            for (ServerPlayer p : level.players()) {
                if (p.blockPosition().distSqr(s.from) < 1500.0 * 1500) continue;
                s.from = null;
                s.tried = 0;
                s.setDirty();
                forget();
                return;
            }
            return;
        }
        if (trying == null) {
            int i = next++;
            double a = i * 2.399963 + (level.getSeed() & 0xFF) * 0.0245, d = NEAREST + 40 + i * 9;
            trying = new Trying(s.from.getX() + (int) (Math.cos(a) * d), s.from.getZ() + (int) (Math.sin(a) * d));
        }
        if (!trying.step(level)) return;
        trying = null;
        int i = next - 1;
        if (best != null && roughest <= (i < 40 ? 4 : i < 120 ? 8 : i < FURTHEST_TRY - 1 ? 13 : 18)) {
            s.at = best;
            s.phase = CHOSEN;
            s.tried = next; // if this one turns out to be no good, go on from here
            s.setDirty();
            forget();
        } else if (next >= FURTHEST_TRY) {
            s.tried = next;
            s.setDirty();
        }
    }

    /**
     * One place being thought about. It asks the land what it will look like, without making it, and only in one spot at a time,
     * because that's slow enough to notice if it's all done at once.
     */
    static final class Trying {
        private final int x, z;
        private final int[] h = new int[25];
        private int n = -1, low, high;

        Trying(int x, int z) {
            this.x = x;
            this.z = z;
        }

        /** True once it's settled. If it's the smoothest so far, that's been remembered. */
        boolean step(ServerLevel level) {
            var chunks = level.getChunkSource();
            var gen = chunks.getGenerator();
            if (this.n < 0) {
                BlockPos spawn = level.getRespawnData().pos();
                if (Math.hypot(spawn.getX() - this.x, spawn.getZ() - this.z) < 500) return true;
                for (ServerPlayer p : level.players()) if (Math.hypot(p.getX() - this.x, p.getZ() - this.z) < 500) return true;
                Isles.Cluster above = Isles.nearest(level.getSeed(), this.x, this.z); // some of them pour water over the edge
                if (above != null && Math.hypot(above.main().x() - this.x, above.main().z() - this.z) < 200) return true;
                int middle = gen.getBaseHeight(this.x, this.z, Heightmap.Types.WORLD_SURFACE_WG, level, chunks.randomState());
                if (middle <= gen.getSeaLevel() + 1 || middle > 150 || !pleasant(level.getUncachedNoiseBiome(this.x >> 2, middle >> 2, this.z >> 2))) return true;
                this.low = this.high = middle;
                this.n = 0;
                return false;
            }
            int px = this.x + (this.n % 5 - 2) * 17, pz = this.z + (this.n / 5 - 2) * 17;
            int top = gen.getBaseHeight(px, pz, Heightmap.Types.WORLD_SURFACE_WG, level, chunks.randomState());
            if (top != gen.getBaseHeight(px, pz, Heightmap.Types.OCEAN_FLOOR_WG, level, chunks.randomState())) return true; // there's water on it
            this.low = Math.min(this.low, top);
            this.high = Math.max(this.high, top);
            if (this.high - this.low > 18 || this.high - this.low >= roughest) return true;
            this.h[this.n++] = top;
            if (this.n < this.h.length) return false;
            java.util.Arrays.sort(this.h);
            roughest = this.high - this.low;
            best = new BlockPos(this.x, this.h[12], this.z);
            return true;
        }
    }

    private static boolean pleasant(Holder<Biome> b) {
        return !b.is(BiomeTags.IS_OCEAN) && !b.is(BiomeTags.IS_RIVER) && !b.is(BiomeTags.IS_BEACH) && !b.is(BiomeTags.IS_BADLANDS) && !b.is(BiomeTags.IS_JUNGLE)
                && !b.is(Tags.Biomes.IS_DESERT) && !b.is(Tags.Biomes.IS_SWAMP) && !b.is(Tags.Biomes.IS_MUSHROOM) && !b.is(Tags.Biomes.IS_CAVE);
    }

    // ================================================================ building

    /** Somebody is coming: have the land made, look at it properly, and start. */
    private static void prepare(ServerLevel level, State s) {
        BlockPos at = s.at;
        double nearest = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) nearest = Math.min(nearest, Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()));
        if (nearest > COMING) return;
        ChunkPos mid = ChunkPos.containing(at);
        level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, mid, CHUNKS + 1); // lets go by itself after a while
        for (int i = -CHUNKS; i <= CHUNKS; i++) {
            for (int j = -CHUNKS; j <= CHUNKS; j++) {
                if (level.getChunkSource().getChunkNow(mid.x() + i, mid.z() + j) == null) return;
            }
        }
        if (s.phase == CHOSEN) {
            BlockPos ground = check(level, at, nearest);
            if (ground == null) { // somebody's, or something's: look elsewhere
                s.phase = LOOKING;
                s.at = null;
                s.setDirty();
                forget();
                return;
            }
            s.at = ground;
            s.phase = BUILDING;
            s.setDirty();
        }
        todo = HavenBuilder.found(level, s.at);
    }

    /** The real height of it, or nothing if anybody has lived here, or built here, or anything else already stands here. */
    private static @Nullable BlockPos check(ServerLevel level, BlockPos at, double nearest) {
        int r = HavenBuilder.RADIUS + HavenBuilder.EDGE;
        if (nearest < r + 24) return null;
        BoundingBox box = new BoundingBox(at.getX() - r, at.getY() - 14, at.getZ() - r, at.getX() + r, at.getY() + 40, at.getZ() + r);
        ChunkPos mid = ChunkPos.containing(at);
        boolean[] taken = {false};
        for (int i = -CHUNKS; i <= CHUNKS; i++) {
            for (int j = -CHUNKS; j <= CHUNKS; j++) {
                LevelChunk c = level.getChunkSource().getChunkNow(mid.x() + i, mid.z() + j);
                if (c == null || c.getInhabitedTime() > LIVED_IN) return null;
                c.getAllReferences().forEach((structure, where) -> level.structureManager().fillStartsForStructure(structure, where,
                        start -> taken[0] |= start.isValid() && start.getBoundingBox().intersects(box)));
                if (taken[0]) return null;
            }
        }
        AABB space = AABB.of(box);
        if (!level.getEntitiesOfClass(TrapperEntity.class, space).isEmpty() || !level.getEntitiesOfClass(DragonEntity.class, space, d -> d.isTame() || d.isRoped()).isEmpty()) return null;
        int[] h = new int[81];
        int n = 0;
        for (int i = -4; i <= 4; i++) {
            for (int j = -4; j <= 4; j++) h[n++] = TrappingsFeature.ground(level, at.getX() + i * 8, at.getZ() + j * 8);
        }
        java.util.Arrays.sort(h);
        if (h[76] - h[4] > 26) return null;
        return new BlockPos(at.getX(), h[40], at.getZ());
    }

    private static void build(ServerLevel level, State s) {
        if (level.getGameTime() % 40 == 0) level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(s.at), CHUNKS + 1);
        long until = System.nanoTime() + BUDGET;
        do {
            Runnable next = todo.poll();
            if (next == null) {
                todo = null;
                s.phase = STANDING;
                s.setDirty();
                return;
            }
            next.run();
        } while (System.nanoTime() < until);
    }

    // ================================================================ getting there

    /** The first time you see it. */
    private static void arrive(ServerLevel level, ServerPlayer p, BlockPos at) {
        if (p.isSpectator() || Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) > 84 || Journey.did(p, "haven_found")) return;
        if (!level.isPositionEntityTicking(at)) return;
        Journey.once(p, "haven_found");
        boolean flew = p.getVehicle() instanceof DragonEntity;
        p.sendSystemMessage(Component.translatable(level.isBrightOutside() ? "haven.skyborne.found" : "haven.skyborne.found_night").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        Achievements.grant(p, "haven");
        if (p.getVehicle() instanceof DragonEntity d) d.remember("haven_found", d.here());
        level.playSound(null, at, ModSounds.HORN.get(), SoundSource.NEUTRAL, 5.0F, 1.1F);
        level.playSound(null, at.offset(-5, 1, 11), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 4.0F, 1.0F);
        for (HavenFolkEntity f : level.getEntitiesOfClass(HavenFolkEntity.class, new AABB(at).inflate(60, 40, 60))) f.waveAt(p, flew);
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, new AABB(at).inflate(60, 40, 60), d -> d.getKeeper() != null && !d.isAsleep())) d.playSound(d.callSound(), 2.0F, d.getVoicePitch());
    }
}
