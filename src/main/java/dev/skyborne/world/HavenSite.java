package dev.skyborne.world;

import java.util.ArrayDeque;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.skyborne.Skyborne;
import dev.skyborne.config.SkyborneConfig;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.TrapperEntity;
import dev.skyborne.haven.HavenBuilder;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.CommonComponents;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * There is a village out there. Once somebody in this world has flown, a place is picked for it: by the sea if there's a coast
 * that will have it, flat country if there isn't, a good way off, and nowhere anybody has ever been. It is only built when
 * somebody comes that way, a little at a time, before they can see it, so that when they come over the last hill it has always
 * been there.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class HavenSite {
    private static final int LOOKING = 0, CHOSEN = 1, BUILDING = 2, STANDING = 3;
    /** Never nearer than this to where the looking began. */
    private static final int NEAREST = 700, FURTHEST_TRY = 260;
    /** How near somebody has to come before the ground is got ready, and the most of a tick that building may take. */
    private static final int COMING = 1000;
    private static final long BUDGET = 7_000_000L, HURRY = 22_000_000L;
    /** Two minutes of somebody standing about in a chunk, and it is theirs. */
    private static final long LIVED_IN = 2400;
    private static final int CHUNKS = 6;
    /** How many places are tried for a coast before anywhere flat will do. */
    private static final int COASTS = 170;

    /** One village to a world. */
    public static final class State extends SavedData {
        static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("phase", LOOKING).forGetter(s -> s.phase),
                BlockPos.CODEC.optionalFieldOf("at").forGetter(s -> Optional.ofNullable(s.at)),
                BlockPos.CODEC.optionalFieldOf("from").forGetter(s -> Optional.ofNullable(s.from)),
                Codec.INT.optionalFieldOf("tried", 0).forGetter(s -> s.tried),
                Codec.INT.optionalFieldOf("turn", 0).forGetter(s -> s.turn),
                UUIDUtil.CODEC.optionalFieldOf("by").forGetter(s -> Optional.ofNullable(s.by))).apply(i, State::new));
        static final SavedDataType<State> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "haven"),
                () -> new State(LOOKING, Optional.empty(), Optional.empty(), 0, 0, Optional.empty()), CODEC);
        private int phase, tried;
        /** Quarter turns, so that its mouth is where the sea is. */
        private int turn;
        private @Nullable BlockPos at, from;
        /** Who put it up, if somebody did. */
        private @Nullable UUID by;

        State(int phase, Optional<BlockPos> at, Optional<BlockPos> from, int tried, int turn, Optional<UUID> by) {
            this.phase = phase;
            this.at = at.orElse(null);
            this.from = from.orElse(null);
            this.tried = tried;
            this.turn = turn;
            this.by = by.orElse(null);
        }
    }

    private static @Nullable ArrayDeque<Runnable> todo;
    private static @Nullable Trying trying;
    private static @Nullable BlockPos best;
    private static int roughest = Integer.MAX_VALUE, bestTurn;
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
        return s.phase == LOOKING || unwanted(s) ? null : s.at;
    }

    /** A place has been picked but nothing stands there, and this world has since been told to do without. */
    private static boolean unwanted(State s) {
        return s.phase == CHOSEN && s.by == null && !SkyborneConfig.HAVEN.get();
    }

    /** Whether there's going to be one, and nobody can say where yet. */
    public static boolean isLooking(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && SkyborneConfig.HAVEN.get() && state(level).phase == LOOKING;
    }

    public static boolean isStanding(ServerLevel level) {
        return level.dimension() == Level.OVERWORLD && state(level).phase == STANDING;
    }

    /** It has always been there, and nobody put it up. There are nests in it that nobody is using. */
    public static boolean isOld(ServerLevel level) {
        return isStanding(level) && state(level).by == null;
    }

    /** Where one of the things in the plan has ended up: a nest by its number, somebody's doorstep by their name. */
    public static HavenBuilder.@Nullable Place place(ServerLevel level, String kind, String name) {
        State s = state(level);
        return s.at == null || !isStanding(level) ? null : HavenBuilder.place(s.at, s.turn, kind, name);
    }

    /** Somewhere to come down, on the green by the bell. */
    public static BlockPos green(ServerLevel level) {
        State s = state(level);
        return HavenBuilder.spot(s.at, s.turn, "arrive");
    }

    /** Somebody is putting one up themselves, round where they're standing, and that will do. It takes a few seconds. False if it can't be done here. */
    public static boolean raise(ServerLevel level, ServerPlayer p) {
        if (level.dimension() != Level.OVERWORLD) {
            p.sendSystemMessage(Component.translatable("haven.skyborne.not_here").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return false;
        }
        // on the ground under them, if they're up in the air
        BlockPos here = p.blockPosition().atY(Math.min(p.getBlockY(), TrappingsFeature.ground(level, p.getBlockX(), p.getBlockZ())));
        // its mouth to the sea, if that's anywhere near; if not, the hall is ahead of them and the harbour is a lake behind
        int turn = seaward(level, here), sea = level.getSeaLevel();
        if (turn >= 0 && Math.abs(here.getY() - sea) <= 12) here = here.atY(sea);
        else turn = turnFor(p.getDirection().getOpposite());
        p.sendSystemMessage(Component.translatable("haven.skyborne.raising").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        level.playSound(null, here, ModSounds.ROARS.get(DragonSpecies.CINDERHORN).get(), SoundSource.NEUTRAL, 3.0F, 0.6F);
        State s = state(level);
        s.phase = BUILDING;
        s.at = here.immutable();
        s.turn = turn;
        s.by = p.getUUID();
        s.setDirty();
        forget();
        Journey.once(p, "haven_found"); // it's hardly a surprise
        return true;
    }

    private static void raised(ServerLevel level, BlockPos at, ServerPlayer p) {
        level.playSound(null, at, ModSounds.HORN.get(), SoundSource.NEUTRAL, 5.0F, 1.1F);
        level.playSound(null, at, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.0F);
        p.sendSystemMessage(Component.translatable("haven.skyborne.raised").withStyle(ChatFormatting.GOLD).append(CommonComponents.SPACE)
                .append(Component.translatable("haven.skyborne.raised_more").withStyle(ChatFormatting.GRAY)));
    }

    /** Quarter turns clockwise, from its mouth being in the south. */
    private static int turnFor(Direction mouth) {
        return switch (mouth) {
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }

    /** Which way there's open water, as a turn, or -1. Only looks at what's loaded. */
    private static int seaward(ServerLevel level, BlockPos at) {
        int found = -1, most = 5;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int wet = 0;
            for (int far = 56; far <= 104; far += 12) {
                for (int side = -1; side <= 1; side++) {
                    int x = at.getX() + d.getStepX() * far + d.getStepZ() * side * 12, z = at.getZ() + d.getStepZ() * far + d.getStepX() * side * 12;
                    if (!level.hasChunk(x >> 4, z >> 4)) continue;
                    int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    if (top == level.getSeaLevel() && !level.getFluidState(new BlockPos(x, top - 1, z)).isEmpty()) wet++;
                }
            }
            if (wet > most) {
                most = wet;
                found = turnFor(d);
            }
        }
        return found;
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
                else if (level.getGameTime() % 20 == 0 && s.at != null && !unwanted(s)) prepare(level, s); // half a village is always finished
            }
            default -> {
                if (level.getGameTime() % 20 == 0 && s.at != null) {
                    for (ServerPlayer p : level.players()) {
                        arrive(level, p, s.at);
                        lookDown(level, p, s.at);
                    }
                    breathe(level, s);
                }
            }
        }
    }

    // ================================================================ where

    /** One place after another, further and further out: a coast it can lie on, or else the flattest of the lot. */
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
        int coast = trying.mouth;
        BlockPos shore = new BlockPos(trying.x, level.getSeaLevel(), trying.z);
        trying = null;
        int i = next - 1;
        if (coast >= 0 || best != null && i >= COASTS && roughest <= (i < 210 ? 8 : i < FURTHEST_TRY - 1 ? 13 : 20)) {
            s.at = coast >= 0 ? shore : best;
            s.turn = coast >= 0 ? coast : bestTurn;
            s.by = null;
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
        /** From the middle to the edge of the hill, more or less. */
        private static final int OUT = 28;
        private final int x, z;
        private final int[] h = new int[25];
        private int n = -1, low, high, dry, wet;
        private boolean flat = true, shore = true;
        /** The turn that puts its mouth to the sea, once that's known. */
        int mouth = -1;

        Trying(int x, int z) {
            this.x = x;
            this.z = z;
        }

        private static int top(ServerLevel level, int x, int z, Heightmap.Types what) {
            var chunks = level.getChunkSource();
            return chunks.getGenerator().getBaseHeight(x, z, what, level, chunks.randomState());
        }

        /** True once it's settled. If it's a coast, {@link #mouth} says so; if it's the smoothest so far, that's been remembered. */
        boolean step(ServerLevel level) {
            int sea = level.getSeaLevel();
            if (this.n < 0) {
                BlockPos spawn = level.getRespawnData().pos();
                if (Math.hypot(spawn.getX() - this.x, spawn.getZ() - this.z) < 500) return true;
                for (ServerPlayer p : level.players()) if (Math.hypot(p.getX() - this.x, p.getZ() - this.z) < 500) return true;
                Isles.Cluster above = Isles.nearest(level.getSeed(), this.x, this.z); // some of them pour water over the edge
                if (above != null && Math.hypot(above.main().x() - this.x, above.main().z() - this.z) < 220) return true;
                int middle = top(level, this.x, this.z, Heightmap.Types.WORLD_SURFACE_WG);
                Holder<Biome> b = level.getUncachedNoiseBiome(this.x >> 2, middle >> 2, this.z >> 2);
                this.flat = middle > sea + 1 && middle <= 150 && pleasant(b);
                this.shore = middle <= sea + 14 && (pleasant(b) || b.is(BiomeTags.IS_BEACH) || b.is(BiomeTags.IS_OCEAN) && !b.is(BiomeTags.IS_DEEP_OCEAN));
                this.low = this.high = middle;
                this.n = 0;
                return !this.flat && !this.shore;
            }
            if (this.n < this.h.length) {
                int px = this.x + (this.n % 5 - 2) * OUT, pz = this.z + (this.n / 5 - 2) * OUT;
                int top = top(level, px, pz, Heightmap.Types.WORLD_SURFACE_WG), floor = top(level, px, pz, Heightmap.Types.OCEAN_FLOOR_WG);
                boolean water = top != floor, corner = this.n % 5 % 4 == 0 && this.n / 5 % 4 == 0;
                if (water) this.wet++;
                else this.dry++;
                this.low = Math.min(this.low, top);
                this.high = Math.max(this.high, top);
                this.h[this.n++] = top;
                // on a coast: nothing much higher than the sea, and no water it couldn't stand up in
                if (!corner && (top > sea + 16 || floor < sea - 22 || water && top != sea)) this.shore = false;
                if (water || this.high - this.low > 24 || this.high - this.low >= roughest) this.flat = false;
                return !this.flat && !this.shore;
            }
            if (this.shore && this.wet >= 6 && this.dry >= 8) {
                this.mouth = this.open(level, sea);
                if (this.mouth >= 0) return true;
            }
            if (!this.flat) return true;
            java.util.Arrays.sort(this.h);
            roughest = this.high - this.low;
            best = new BlockPos(this.x, this.h[12], this.z);
            bestTurn = Math.floorMod(this.x * 31 + this.z, 4);
            return true;
        }

        /** Which side of it is the open sea, as a turn, or -1. */
        private int open(ServerLevel level, int sea) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                boolean all = true;
                for (int far : new int[] {64, 88, 120}) {
                    for (int side = -1; side <= 1 && all; side += 2) {
                        int px = this.x + d.getStepX() * far + d.getStepZ() * side * 9, pz = this.z + d.getStepZ() * far + d.getStepX() * side * 9;
                        all = top(level, px, pz, Heightmap.Types.WORLD_SURFACE_WG) == sea && top(level, px, pz, Heightmap.Types.OCEAN_FLOOR_WG) < sea - 1;
                    }
                }
                if (all) return turnFor(d);
            }
            return -1;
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
        ServerPlayer owner = s.by == null ? null : (ServerPlayer) level.getPlayerByUUID(s.by);
        if (s.by != null && owner == null) return;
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
        todo = HavenBuilder.pieces(level, s.at, s.turn, owner);
    }

    /** The real height of it, or nothing if anybody has lived here, or built here, or anything else already stands here. */
    private static @Nullable BlockPos check(ServerLevel level, BlockPos at, double nearest) {
        int r = HavenBuilder.RADIUS;
        boolean coast = at.getY() == level.getSeaLevel();
        if (nearest < r + 40) return null;
        BoundingBox box = new BoundingBox(at.getX() - r, at.getY() - 14, at.getZ() - r, at.getX() + r, at.getY() + 60, at.getZ() + r);
        ChunkPos mid = ChunkPos.containing(at);
        boolean[] taken = {false};
        for (int i = -CHUNKS; i <= CHUNKS; i++) {
            for (int j = -CHUNKS; j <= CHUNKS; j++) {
                LevelChunk c = level.getChunkSource().getChunkNow(mid.x() + i, mid.z() + j);
                if (c == null || c.getInhabitedTime() > LIVED_IN) return null;
                c.getAllReferences().forEach((structure, where) -> level.structureManager().fillStartsForStructure(structure, where,
                        start -> taken[0] |= start.isValid() && start.getBoundingBox().intersects(box) && big(start.getBoundingBox())));
                if (taken[0]) return null;
            }
        }
        AABB space = AABB.of(box);
        if (!level.getEntitiesOfClass(TrapperEntity.class, space).isEmpty() || !level.getEntitiesOfClass(DragonEntity.class, space, d -> d.isTame() || d.isRoped()).isEmpty()) return null;
        int[] h = new int[81];
        int n = 0;
        for (int i = -4; i <= 4; i++) {
            for (int j = -4; j <= 4; j++) h[n++] = TrappingsFeature.ground(level, at.getX() + i * 14, at.getZ() + j * 14);
        }
        java.util.Arrays.sort(h);
        if (coast) return h[74] > at.getY() + 22 ? null : at;
        if (h[76] - h[4] > 30) return null;
        return new BlockPos(at.getX(), h[40], at.getZ());
    }

    /** A village, or a temple, and not a wreck or a well that nobody has ever seen. */
    private static boolean big(BoundingBox b) {
        return Math.max(b.getXSpan(), b.getZSpan()) > 30;
    }

    private static void build(ServerLevel level, State s) {
        if (level.getGameTime() % 40 == 0) level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(s.at), CHUNKS + 1);
        long until = System.nanoTime() + (s.by == null ? BUDGET : HURRY);
        do {
            Runnable next = todo.poll();
            if (next == null) {
                todo = null;
                s.phase = STANDING;
                s.setDirty();
                if (s.by != null && level.getPlayerByUUID(s.by) instanceof ServerPlayer p) raised(level, s.at, p);
                return;
            }
            next.run();
        } while (System.nanoTime() < until);
    }

    // ================================================================ getting there

    /** Whether this is in the village, or near enough to talk about it. */
    public static boolean isHere(ServerLevel level, BlockPos pos) {
        BlockPos at = isStanding(level) ? state(level).at : null;
        return at != null && Math.hypot(at.getX() - pos.getX(), at.getZ() - pos.getZ()) < 110;
    }

    /** From high enough up, you can see what it is they all live on. */
    private static void lookDown(ServerLevel level, ServerPlayer p, BlockPos at) {
        if (p.isSpectator() || p.getY() < at.getY() + 62 || Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) > 110) return;
        if (p.getLookAngle().dot(Vec3.atCenterOf(at).subtract(p.getEyePosition()).normalize()) < 0.8) return; // it has to be her they're looking at
        if (!(p.getVehicle() instanceof DragonEntity d) || !Journey.did(p, "haven_found") || !Journey.once(p, "seen_her")) return;
        p.sendSystemMessage(Component.translatable("haven.skyborne.seen").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        Achievements.grant(p, "not_a_hill");
        d.remember("seen_her", d.here());
        d.playSound(d.callSound(), 1.0F, d.getVoicePitch() * 0.8F);
    }

    /** At night, now and then, there's the wind in her ribs. It's only the wind. */
    private static void breathe(ServerLevel level, State s) {
        if (level.isBrightOutside() || level.getRandom().nextInt(70) != 0) return;
        level.playSound(null, HavenBuilder.spot(s.at, s.turn, "bell"), ModSounds.TYRANT_BREATHE.get(), SoundSource.AMBIENT, 2.5F, 0.5F);
    }

    /** The first time you see it. */
    private static void arrive(ServerLevel level, ServerPlayer p, BlockPos at) {
        if (p.isSpectator() || Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) > 118 || Journey.did(p, "haven_found")) return;
        if (!level.isPositionEntityTicking(at)) return;
        Journey.once(p, "haven_found");
        boolean flew = p.getVehicle() instanceof DragonEntity;
        p.sendSystemMessage(Component.translatable(level.isBrightOutside() ? "haven.skyborne.found" : "haven.skyborne.found_night").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        Achievements.grant(p, "haven");
        if (p.getVehicle() instanceof DragonEntity d) d.remember("haven_found", d.here());
        level.playSound(null, at, ModSounds.HORN.get(), SoundSource.NEUTRAL, 5.0F, 1.1F);
        level.playSound(null, HavenBuilder.spot(at, state(level).turn, "bell"), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 4.0F, 1.0F);
        for (HavenFolkEntity f : level.getEntitiesOfClass(HavenFolkEntity.class, new AABB(at).inflate(80, 60, 80))) f.waveAt(p, flew);
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, new AABB(at).inflate(80, 60, 80), d -> d.getKeeper() != null && !d.isAsleep())) d.playSound(d.callSound(), 2.0F, d.getVoicePitch());
    }
}
