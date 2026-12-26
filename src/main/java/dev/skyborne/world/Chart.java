package dev.skyborne.world;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.Memory;
import dev.skyborne.network.ChartPayload;
import dev.skyborne.progress.Journey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * The map in the back of the book. Nobody fills it in: it gets drawn as you go, by where you've been, as far as you could see from
 * there, and from the back of a dragon you can see a long way. It has your way on it, the places you've come to, the ones you've
 * only heard about, and what happened where. {@code client.ChartScreen} does the drawing.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Chart {
    /** Blocks to a point, points to the side of a sheet, blocks to the side of a sheet. */
    public static final int POINT = 8, SIDE = 64, SHEET = POINT * SIDE;
    /** What a point can be; how high it is (or how deep) goes in the other half of the byte. Nothing at all means nobody's been. */
    public static final int DEEP = 1, WATER = 2, ICE = 3, SAND = 4, GRASS = 5, FOREST = 6, SNOW = 7, ROCK = 8, RED = 9, COLD_FOREST = 10, BUILT = 11, LAVA = 12, MUD = 13;
    /** Where one flight stops and another starts, in the trail. */
    public static final int GAP = Integer.MIN_VALUE;
    private static final int LONGEST = 6000, MOST = 400;
    /** What's worth a mark on a map. The rest is between the two of you. */
    private static final Set<String> WORTH = Set.of("met", "met_flying", "hatched", "came_back", "first_flight", "storm", "breach", "lava_skim", "treasure", "caught", "caught_unasked", "leap",
            "star", "elder", "egg", "home", "crossing", "isle", "eye", "needles", "valley", "wing", "undersea", "night", "goat_run", "lanterns", "fought", "nearly_lost", "stood_up", "struck", "let_go", "hill");

    private static final Map<ServerPlayer, Integer> shown = new java.util.WeakHashMap<>();

    private Chart() {}

    public record Mark(int x, int z, String who, Memory what) {
        static final Codec<Mark> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("x").forGetter(Mark::x), Codec.INT.fieldOf("z").forGetter(Mark::z),
                Codec.STRING.fieldOf("who").forGetter(Mark::who), Memory.CODEC.fieldOf("what").forGetter(Mark::what)).apply(i, Mark::new));
    }

    /** Somewhere with a name. {@code heard} if that's all: somebody has told you about it. */
    public record Place(String kind, String name, int x, int z, boolean heard) {}

    private record Kept(long at, int version, byte[] points) {
        static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.LONG.fieldOf("at").forGetter(Kept::at), Codec.INT.fieldOf("version").forGetter(Kept::version),
                Codec.BYTE_BUFFER.xmap(Chart::bytes, ByteBuffer::wrap).fieldOf("points").forGetter(Kept::points)).apply(i, Kept::new));
    }

    private static byte[] bytes(ByteBuffer b) {
        byte[] all = new byte[SIDE * SIDE];
        ByteBuffer from = b.duplicate();
        from.get(all, 0, Math.min(all.length, from.remaining()));
        return all;
    }

    private static final class Sheet {
        final byte[] points;
        int version;

        Sheet(byte[] points, int version) {
            this.points = points;
            this.version = version;
        }
    }

    static final class Drawn extends SavedData {
        static final Codec<Drawn> CODEC = RecordCodecBuilder.create(i -> i.group(
                Kept.CODEC.listOf().optionalFieldOf("sheets", List.of()).forGetter(d -> d.sheets.entrySet().stream().filter(e -> e.getValue().version > 0).map(e -> new Kept(e.getKey(), e.getValue().version, e.getValue().points.clone())).toList()),
                Codec.INT_STREAM.optionalFieldOf("trail").forGetter(d -> Optional.of(Arrays.stream(d.trail, 0, d.length))),
                Mark.CODEC.listOf().optionalFieldOf("marks", List.of()).forGetter(d -> List.copyOf(d.marks))).apply(i, Drawn::new));
        private final Map<Long, Sheet> sheets = new HashMap<>();
        private final List<Mark> marks;
        private int[] trail;
        private int length;

        Drawn(List<Kept> kept, Optional<IntStream> trail, List<Mark> marks) {
            for (Kept k : kept) this.sheets.put(k.at, new Sheet(k.points, k.version));
            this.trail = trail.map(IntStream::toArray).orElse(new int[0]);
            this.length = this.trail.length & ~1;
            this.marks = new ArrayList<>(marks);
        }

        private void went(int x, int z) {
            if (this.length + 2 > LONGEST) { // the oldest quarter of it has faded
                int gone = LONGEST / 4 & ~1;
                System.arraycopy(this.trail, gone, this.trail, 0, this.length - gone);
                this.length -= gone;
            }
            if (this.length + 2 > this.trail.length) this.trail = Arrays.copyOf(this.trail, Math.min(LONGEST, Math.max(64, this.trail.length * 2)));
            this.trail[this.length++] = x;
            this.trail[this.length++] = z;
            this.setDirty();
        }
    }

    private static Drawn of(ServerLevel level, UUID who) {
        return level.getDataStorage().computeIfAbsent(new SavedDataType<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "chart/" + who), () -> new Drawn(List.of(), Optional.empty(), List.of()), Drawn.CODEC));
    }

    public static long key(int sheetX, int sheetZ) {
        return (long) sheetX << 32 | sheetZ & 0xFFFFFFFFL;
    }

    // ================================================================ seeing it

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        for (ServerPlayer p : List.copyOf(level.players())) {
            if ((level.getGameTime() + p.getId()) % 10 == 0 && p.isAlive() && !p.isSpectator()) look(level, p, of(level, p.getUUID()));
        }
    }

    private static void look(ServerLevel level, ServerPlayer p, Drawn d) {
        boolean flying = p.getVehicle() instanceof DragonEntity r && r.isFlyingNow();
        // from the ground you see to the next hill, and from up there you see the lot
        int px = Math.floorDiv(p.getBlockX(), POINT), pz = Math.floorDiv(p.getBlockZ(), POINT), far = Math.clamp((int) (9 + (p.getY() - level.getSeaLevel() - 8) / 4), 7, 28), left = 700;
        boolean again = level.getGameTime() % 200 < 10;
        Sheet sheet = null;
        long at = 0;
        for (int i = -far; i <= far; i++) for (int j = -far; j <= far; j++) {
            if (i * i + j * j > far * far || left == 0) continue;
            int x = px + i, z = pz + j, idx = Math.floorMod(x, SIDE) * SIDE + Math.floorMod(z, SIDE);
            long key = key(Math.floorDiv(x, SIDE), Math.floorDiv(z, SIDE));
            if (sheet == null || key != at) {
                sheet = d.sheets.get(at = key);
                if (sheet == null) d.sheets.put(key, sheet = new Sheet(new byte[SIDE * SIDE], 0));
            }
            if (sheet.points[idx] != 0 && !(again && i * i + j * j < 36)) continue;
            int bx = x * POINT + POINT / 2, bz = z * POINT + POINT / 2;
            LevelChunk chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
            if (chunk == null) continue;
            left--;
            byte now = point(level, chunk, bx, bz);
            if (now == sheet.points[idx]) continue;
            sheet.points[idx] = now;
            sheet.version++;
            d.setDirty();
        }
        // and the way you came
        int n = d.length, x = p.getBlockX(), z = p.getBlockZ();
        boolean on = n > 0 && d.trail[n - 2] != GAP;
        if (!flying) {
            if (on) d.went(GAP, GAP);
        } else {
            double from = on ? Math.hypot(d.trail[n - 2] - x, d.trail[n - 1] - z) : 1000;
            if (on && from > 400) d.went(GAP, GAP);
            if (from > 28) d.went(x, z);
        }
    }

    private static byte point(ServerLevel level, LevelChunk chunk, int x, int z) {
        int top = TrappingsFeature.landUnder(level, x, z, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1) - 1, sea = level.getSeaLevel() - 1;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(x, top, z);
        BlockState s = chunk.getBlockState(m);
        for (int i = 0; i < 6 && s.getFluidState().isEmpty() && s.getMapColor(level, m) == MapColor.NONE; i++) s = chunk.getBlockState(m.setY(--top));
        if (s.getFluidState().is(FluidTags.LAVA)) return (byte) (LAVA << 4);
        if (!s.getFluidState().isEmpty()) {
            int deep = top - chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15);
            return (byte) ((deep > 17 ? DEEP : WATER) << 4 | Math.clamp(deep / 3, 0, 15));
        }
        int up = Math.clamp((top - sea) / 8, 0, 15), what;
        if (s.is(BlockTags.ICE)) what = top <= sea + 3 ? ICE : SNOW;
        else if (s.is(BlockTags.SNOW) || s.is(net.minecraft.world.level.block.Blocks.SNOW)) what = chunk.getBlockState(m.setY(top - 1)).getBlock() instanceof LeavesBlock ? COLD_FOREST : SNOW;
        else if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) what = FOREST;
        else if (s.is(BlockTags.PLANKS) || s.is(BlockTags.STAIRS) || s.is(BlockTags.SLABS) || s.is(BlockTags.WOOL) || s.is(BlockTags.STONE_BRICKS) || s.is(BlockTags.FENCES)) what = BUILT;
        else {
            MapColor c = s.getMapColor(level, m);
            if (c == MapColor.SAND) what = SAND;
            else if (c == MapColor.GRASS || c == MapColor.PLANT || c == MapColor.DIRT || c == MapColor.COLOR_GREEN || c == MapColor.PODZOL) what = GRASS;
            else if (c == MapColor.COLOR_ORANGE || c == MapColor.TERRACOTTA_ORANGE || c == MapColor.TERRACOTTA_RED || c == MapColor.TERRACOTTA_YELLOW || c == MapColor.TERRACOTTA_BROWN) what = RED;
            else if (c == MapColor.TERRACOTTA_CYAN) what = MUD;
            else what = ROCK;
        }
        return (byte) (what << 4 | up);
    }

    // ================================================================ what happened where

    /** The two of you will want to know where that was. */
    public static void mark(DragonEntity d, Memory what) {
        if (!WORTH.contains(what.key()) || !(d.level() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || !(d.getOwner() instanceof ServerPlayer p) || p.level() != level) return;
        Drawn drawn = of(level, p.getUUID());
        if (drawn.marks.stream().anyMatch(m -> m.what.key().equals(what.key()) && Math.hypot(m.x - d.getX(), m.z - d.getZ()) < 70)) return; // that's what that place is for, then
        if (drawn.marks.size() >= MOST) drawn.marks.removeFirst();
        drawn.marks.add(new Mark(d.getBlockX(), d.getBlockZ(), d.getDisplayName().getString(), what));
        drawn.setDirty();
    }

    /** Somebody has told you about this one. */
    public static void hear(ServerPlayer p, String mark) {
        Journey.once(p, "heard_" + mark);
    }

    // ================================================================ opening the book

    /** @param have which sheets they've got, and how new those are */
    public static void show(ServerPlayer p, Map<Long, Integer> have) {
        Integer before = shown.put(p, p.tickCount);
        if (before != null && p.tickCount >= before && p.tickCount - before < 10) return;
        ServerLevel level = p.level().getServer().overworld();
        Drawn d = of(level, p.getUUID());
        List<ChartPayload.Sheet> new_ = new ArrayList<>();
        for (var e : d.sheets.entrySet()) {
            if (e.getValue().version == 0 || have.getOrDefault(e.getKey(), -1) == e.getValue().version) continue;
            new_.add(new ChartPayload.Sheet(e.getKey(), e.getValue().version, ChartPayload.pack(e.getValue().points)));
            if (new_.size() == 64) {
                PacketDistributor.sendToPlayer(p, new ChartPayload(List.copyOf(new_), List.of(), List.of(), List.of(), false));
                new_.clear();
            }
        }
        List<Integer> trail = new ArrayList<>(d.length);
        for (int i = 0; i < d.length; i++) trail.add(d.trail[i]);
        PacketDistributor.sendToPlayer(p, new ChartPayload(new_, places(level, p), List.copyOf(d.marks), trail, true));
    }

    private static List<Place> places(ServerLevel level, ServerPlayer p) {
        List<Place> all = new ArrayList<>();
        BlockPos haven = HavenSite.where(level);
        if (haven != null && Journey.did(p, "haven_found")) all.add(new Place("haven", "place.skyborne.haven", haven.getX(), haven.getZ(), false));
        var bed = p.getRespawnConfig();
        if (bed != null && bed.respawnData().dimension() == Level.OVERWORLD) all.add(new Place("bed", "place.skyborne.bed", bed.respawnData().pos().getX(), bed.respawnData().pos().getZ(), false));
        for (String mark : Journey.all(p, "isle_")) isle(level, mark, false, all);
        for (String mark : Journey.all(p, "sea_")) sea(level, mark, false, all);
        for (String heard : Journey.all(p, "heard_")) {
            String mark = heard.substring(6);
            if (Journey.did(p, mark)) continue;
            isle(level, mark, true, all);
            sea(level, mark, true, all);
        }
        return all;
    }

    private static int @Nullable [] cell(String mark, String kind) {
        String[] part = mark.split("_");
        if (part.length != 3 || !part[0].equals(kind)) return null;
        try {
            return new int[] {Integer.parseInt(part[1]), Integer.parseInt(part[2])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void isle(ServerLevel level, String mark, boolean heard, List<Place> all) {
        int[] c = cell(mark, "isle");
        // it's written down by where the big one of them is, and that needn't be the square they all belong to
        for (int i = -1; c != null && i <= 1; i++) for (int j = -1; j <= 1; j++) {
            Isles.Cluster isle = Isles.cluster(level.getSeed(), c[0] + i, c[1] + j);
            if (isle == null || !Somewhere.mark(isle).equals(mark)) continue;
            all.add(new Place("isle", Landfall.key("isle", isle.seed()), (int) isle.main().x(), (int) isle.main().z(), heard));
            return;
        }
    }

    private static void sea(ServerLevel level, String mark, boolean heard, List<Place> all) {
        int[] c = cell(mark, "sea");
        if (c == null) return;
        Skerries.Place s = Seaward.in(level, (c[0] + 0.5) * Skerries.CELL, (c[1] + 0.5) * Skerries.CELL);
        if (s != null) all.add(new Place(Landfall.kind(s), Landfall.key(Landfall.kind(s), s.seed()), (int) s.x(), (int) s.z(), heard));
    }
}
