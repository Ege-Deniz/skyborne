package dev.skyborne.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.skyborne.Skyborne;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jspecify.annotations.Nullable;

/**
 * Where the {@link Skerries} really are: only where there's open sea on every side, clear of the monuments, and never half of one
 * at the edge of somewhere people had already been before there were any. What was decided once is written down, because the
 * last of those can't be asked twice.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Seaward {
    private static final int NOTHING = 0;
    /** By world, then by cell: nothing, or one more than the {@link Skerries.Look}. */
    private static final Map<ServerLevel, Charted> CHARTED = new ConcurrentHashMap<>();
    /** Chunks that are this far along won't be built again. */
    private static final Set<String> BUILT = Set.of("minecraft:features", "minecraft:initialize_light", "minecraft:light", "minecraft:spawn", "minecraft:full");

    private Seaward() {}

    static final class Charted {
        final Map<Long, Integer> cells = new ConcurrentHashMap<>();
        final Map<Long, Skerries.Place> places = new ConcurrentHashMap<>();
        volatile @Nullable State saved;
    }

    private record Cell(long at, int what) {
        static final Codec<Cell> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.LONG.fieldOf("at").forGetter(Cell::at), Codec.INT.fieldOf("what").forGetter(Cell::what)).apply(i, Cell::new));
    }

    static final class State extends SavedData {
        static final Codec<State> CODEC = Cell.CODEC.listOf().fieldOf("cells").codec().xmap(State::new, s -> {
            List<Cell> all = new ArrayList<>();
            s.cells.forEach((at, what) -> all.add(new Cell(at, what)));
            return all;
        });
        static final SavedDataType<State> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "seaward"), () -> new State(List.of()), CODEC);
        private Map<Long, Integer> cells = new ConcurrentHashMap<>();

        State(List<Cell> all) {
            for (Cell c : all) this.cells.put(c.at, c.what);
        }
    }

    /** Has to be on the server's own thread, which the building of chunks isn't. */
    @SubscribeEvent
    static void onLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        State s = level.getDataStorage().computeIfAbsent(State.TYPE);
        Charted c = CHARTED.computeIfAbsent(level, k -> new Charted());
        c.cells.putAll(s.cells);
        s.cells = c.cells;
        c.saved = s;
        s.setDirty();
    }

    @SubscribeEvent
    static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) CHARTED.remove(level);
    }

    private static int cell(double at) {
        return Math.floorDiv((int) Math.floor(at), Skerries.CELL);
    }

    /** What's in the cell that this is in, near or not. From any thread. */
    public static Skerries.@Nullable Place in(ServerLevel level, double x, double z) {
        return level.dimension() != Level.OVERWORLD ? null : at(level, cell(x), cell(z));
    }

    /** Everything whose middle is less than this far away. */
    public static List<Skerries.Place> around(ServerLevel level, double x, double z, double far) {
        List<Skerries.Place> all = new ArrayList<>();
        if (level.dimension() != Level.OVERWORLD) return all;
        for (int i = cell(x - far); i <= cell(x + far); i++) for (int j = cell(z - far); j <= cell(z + far); j++) {
            Skerries.Spot spot = Skerries.spot(level.getSeed(), i, j);
            if (spot == null || Math.hypot(spot.x() - x, spot.z() - z) > far) continue;
            Skerries.Place p = at(level, i, j);
            if (p != null) all.add(p);
        }
        return all;
    }

    /** Whether you're inside the ring of one of the warm ones. */
    public static Skerries.@Nullable Place valley(ServerLevel level, double x, double z) {
        Skerries.Place p = in(level, x, z);
        return p != null && Skerries.within(p, x, z) ? p : null;
    }

    public static String mark(Skerries.Place p) {
        return "sea_" + cell(p.x()) + "_" + cell(p.z());
    }

    private static Skerries.@Nullable Place at(ServerLevel level, int cellX, int cellZ) {
        Charted c = CHARTED.computeIfAbsent(level, k -> new Charted());
        long key = ChunkPos.pack(cellX, cellZ);
        Skerries.Place known = c.places.get(key);
        if (known != null) return known;
        Integer what = c.cells.get(key);
        if (what != null && what == NOTHING) return null;
        Skerries.Spot spot = Skerries.spot(level.getSeed(), cellX, cellZ);
        if (spot == null) return null;
        if (what == null) {
            int found = decide(level, spot);
            Integer before = c.cells.putIfAbsent(key, found);
            what = before != null ? before : found;
            State s = c.saved;
            if (s != null) s.setDirty();
            if (what == NOTHING) return null;
        }
        Skerries.Place p = Skerries.place(spot, Skerries.Look.values()[Math.min(what, Skerries.Look.values().length) - 1], level.getSeaLevel() - 1);
        c.places.put(key, p);
        return p;
    }

    private static Holder<Biome> biome(ServerLevel level, double x, double z) {
        return level.getUncachedNoiseBiome((int) Math.floor(x) >> 2, level.getSeaLevel() >> 2, (int) Math.floor(z) >> 2);
    }

    private static int decide(ServerLevel level, Skerries.Spot spot) {
        Holder<Biome> mid = biome(level, spot.x(), spot.z());
        if (!mid.is(BiomeTags.IS_OCEAN)) return NOTHING;
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 4 + (i / 8) * 0.4, d = 55 + (i / 8) * 48;
            if (!biome(level, spot.x() + Math.cos(a) * d, spot.z() + Math.sin(a) * d).is(BiomeTags.IS_OCEAN)) return NOTHING;
        }
        Skerries.Look look = mid.is(Biomes.WARM_OCEAN) || mid.is(Biomes.LUKEWARM_OCEAN) || mid.is(Biomes.DEEP_LUKEWARM_OCEAN) || mid.is(Tags.Biomes.IS_HOT_OVERWORLD) ? Skerries.Look.PALE
                : mid.is(Tags.Biomes.IS_COLD_OVERWORLD) || mid.value().getBaseTemperature() < 0.3F ? Skerries.Look.DARK : Skerries.Look.GREY;
        if (monument(level, Skerries.place(spot, look, level.getSeaLevel() - 1)) || beenThere(level, spot)) return NOTHING;
        return look.ordinal() + 1;
    }

    /** Whether there could be an ocean monument under it. */
    private static boolean monument(ServerLevel level, Skerries.Place p) {
        var set = level.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET).get(BuiltinStructureSets.OCEAN_MONUMENTS);
        if (set.isEmpty() || !(set.get().value().placement() instanceof RandomSpreadStructurePlacement spread)) return false;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            ChunkPos at = spread.getPotentialStructureChunk(level.getSeed(), ((int) p.x() >> 4) + i * spread.spacing(), ((int) p.z() >> 4) + j * spread.spacing());
            BlockPos m = at.getMiddleBlockPosition(0);
            if (!biome(level, m.getX(), m.getZ()).is(BiomeTags.HAS_OCEAN_MONUMENT)) continue;
            if (p.kind() == Skerries.Kind.KETTLE && Math.hypot(m.getX() - p.x(), m.getZ() - p.z()) < p.radius() + 78) return true;
            for (Skerries.Stack s : p.stacks()) if (Math.hypot(m.getX() - s.x(), m.getZ() - s.z()) < s.round() + 46) return true;
        }
        return false;
    }

    /** Whether any of it has been built already, which it can only have been by a world without any of these in it. */
    private static boolean beenThere(ServerLevel level, Skerries.Spot spot) {
        var disk = level.getChunkSource().chunkScanner();
        for (int i = 0; i < 25; i++) {
            double a = i * Math.PI / 4 + (i / 8) * 0.4, d = i == 24 ? 0 : 45 + (i / 8) * 46;
            CollectFields status = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
            try {
                disk.scanChunk(new ChunkPos((int) (spot.x() + Math.cos(a) * d) >> 4, (int) (spot.z() + Math.sin(a) * d) >> 4), status).join();
            } catch (RuntimeException e) {
                return true; // there's something there, even if it can't be read
            }
            if (status.getResult() instanceof CompoundTag tag && BUILT.contains(tag.getStringOr("Status", ""))) return true;
        }
        return false;
    }
}
