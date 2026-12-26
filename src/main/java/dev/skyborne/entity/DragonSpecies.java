package dev.skyborne.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.Tags;

/**
 * The nine species from the field guide. One entity type, nine kinds: each has its own colours, size, flight
 * handling, breath and home biomes.
 *
 * @param speed    cruise speed multiplier
 * @param agility  steering multiplier
 * @param health   max health
 * @param shots    breath shots in a full set
 * @param scale    render size
 * @param color    accent colour for UI, eggs and banners (0xRRGGBB)
 * @param wings    how long a beat takes and how far they reach, see {@link Wings}
 */
public enum DragonSpecies {
    NIGHTGLIDE("nightglide", 1.15F, 1.2F, 40, 6, 1.0F, 0x7FA8FF, Breath.PLASMA, 17.4F, -1.2F, 14, 30, new Wings(14.4F, 11.0F, 0.95F, 3.18F)),
    CINDERHORN("cinderhorn", 0.85F, 0.8F, 64, 4, 1.25F, 0xFF7A3A, Breath.LAVA, 22.6F, -1.0F, 10, 28, new Wings(8.8F, 11.0F, 1.0F, 2.45F)),
    TIDEWYRM("tidewyrm", 1.0F, 1.0F, 46, 6, 1.1F, 0x3FD6C8, Breath.STEAM, 17.0F, -1.2F, 22, 34, new Wings(20.0F, 11.0F, 0.95F, 2.7F)),
    RIMEBACK("rimeback", 0.95F, 0.9F, 44, 5, 1.05F, 0xCFF4FF, Breath.FROST, 21.2F, -1.0F, 30, 30, new Wings(24.0F, 15.0F, 0.75F, 4.06F)),
    TWINSTORM("twinstorm", 1.1F, 1.1F, 42, 5, 1.0F, 0xF2E46B, Breath.LIGHTNING, 17.2F, -0.6F, 18, 28, new Wings(12.0F, 11.0F, 1.05F, 2.89F)),
    THORNQUILL("thornquill", 0.95F, 1.05F, 40, 8, 0.9F, 0x9BD25A, Breath.SPINES, 16.4F, -0.4F, 11, 22, new Wings(5.6F, 6.0F, 1.6F, 1.58F)),
    DUNESKATE("duneskate", 1.12F, 1.1F, 44, 5, 1.1F, 0xF0C274, Breath.SAND, 12.0F, -1.0F, 7, 23, new Wings(21.0F, 11.0F, 0.9F, 2.62F)),
    MIREHOOD("mirehood", 0.9F, 0.95F, 58, 5, 1.15F, 0x9BE06A, Breath.SPORES, 14.4F, -0.6F, 20, 30, new Wings(17.0F, 11.0F, 0.95F, 2.54F)),
    LUMENMOTH("lumenmoth", 1.0F, 1.25F, 34, 6, 0.95F, 0xFFE08A, Breath.GLIMMER, 17.4F, 0.2F, 14, 18, new Wings(9.2F, 6.8F, 1.3F, 2.14F));

    /** How each species' breath behaves. */
    public enum Breath { PLASMA, LAVA, STEAM, FROST, LIGHTNING, SPINES, SAND, SPORES, GLIMMER }

    /**
     * Measured from the animations (tools/gen_dragons.py: flap_len, hover_len), so change them together.
     *
     * @param flap   one beat of the flying loop, in ticks
     * @param hover  one beat of the hovering loop, in ticks
     * @param pitch  of the wingbeat sound: big wings low, small wings high
     * @param half   body to wingtip in a glide, in blocks, before the dragon's own scale
     */
    private record Wings(float flap, float hover, float pitch, float half) {}

    public final String id;
    public final float speed, agility;
    public final int health, shots;
    public final float scale;
    public final int color;
    public final Breath breath;
    /** Where the saddle sits and where the mouth is when it stands, in model pixels. */
    public final float seatY, seatZ, mouthY, mouthZ;
    /** One wing loop in ticks, flying and hovering, at normal speed. It starts at the top; the push is a fifth of the way in. */
    public final float flapTicks, hoverTicks;
    /** Pitch of its wingbeat. */
    public final float flapPitch;
    /** Body to wingtip in blocks at scale 1. Multiply by the entity's scale to get the real thing. */
    public final float halfSpan;

    DragonSpecies(String id, float speed, float agility, int health, int shots, float scale, int color, Breath breath,
                  float seatY, float seatZ, float mouthY, float mouthZ, Wings wings) {
        this.id = id;
        this.speed = speed;
        this.agility = agility;
        this.health = health;
        this.shots = shots;
        this.scale = scale;
        this.color = color;
        this.breath = breath;
        this.seatY = seatY;
        this.seatZ = seatZ;
        this.mouthY = mouthY;
        this.mouthZ = mouthZ;
        this.flapTicks = wings.flap;
        this.hoverTicks = wings.hover;
        this.flapPitch = wings.pitch;
        this.halfSpan = wings.half;
    }

    public Component displayName() {
        return Component.translatable("species.skyborne." + this.id);
    }

    public static DragonSpecies byId(int id) {
        DragonSpecies[] all = values();
        return all[Math.floorMod(id, all.length)];
    }

    public static DragonSpecies random(RandomSource random) {
        return byId(random.nextInt(values().length));
    }

    /** Which species lives where. Somewhere we've never heard of goes by its name, its weather and how high up it is. */
    public static DragonSpecies forBiome(LevelReader level, BlockPos pos, RandomSource random) {
        Holder<Biome> b = level.getBiome(pos);
        if (b.is(Tags.Biomes.IS_SNOWY) || b.is(BiomeTags.IS_TAIGA) && b.is(Tags.Biomes.IS_COLD_OVERWORLD)) return RIMEBACK;
        if (b.is(Tags.Biomes.IS_DESERT)) return DUNESKATE;
        if (b.is(Tags.Biomes.IS_SWAMP) || b.is(BiomeTags.IS_JUNGLE)) return MIREHOOD;
        if (b.is(Tags.Biomes.IS_FLOWER_FOREST) || b.is(net.minecraft.world.level.biome.Biomes.CHERRY_GROVE) || b.is(net.minecraft.world.level.biome.Biomes.MEADOW)
                || b.is(Tags.Biomes.IS_LUSH) || b.is(Tags.Biomes.IS_BIRCH_FOREST)) return LUMENMOTH;
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_BEACH) || b.is(BiomeTags.IS_RIVER)) return TIDEWYRM;
        if (b.is(BiomeTags.IS_BADLANDS) || b.is(BiomeTags.IS_SAVANNA) || b.is(BiomeTags.IS_NETHER)) return CINDERHORN;
        if (b.is(Tags.Biomes.IS_WINDSWEPT) || b.is(BiomeTags.IS_MOUNTAIN) || b.is(Tags.Biomes.IS_MOUNTAIN)) return TWINSTORM;
        if (b.is(Tags.Biomes.IS_PLAINS)) return THORNQUILL;
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_HILL)) return random.nextBoolean() ? NIGHTGLIDE : THORNQUILL;
        if (b.is(BiomeTags.IS_END)) return random(random);
        DragonSpecies called = byName(b, random);
        return called != null ? called : byWeather(b.value(), pos.getY() - level.getSeaLevel(), random);
    }

    /** Words people name places with, and who'd live there. The first that fits wins; short ones have to be the whole word. */
    private static final java.util.Map<String, DragonSpecies> WORDS = new java.util.LinkedHashMap<>();

    static {
        words(CINDERHORN, "ash ashen volcan scorch burnt savanna badland mesa canyon basalt ember");
        words(RIMEBACK, "frost frozen snow ice icy glaci tundra arctic winter wintry");
        words(DUNESKATE, "desert dune arid wasteland outback");
        words(MIREHOOD, "swamp bog marsh fen bayou wetland mangrove jungle rainforest tropic");
        words(LUMENMOTH, "blossom cherry sakura lavender flower bloom orchard birch meadow mystic enchant");
        words(TIDEWYRM, "beach shore coast lagoon fjord river lake lakes ocean sea isles archipelago");
        words(TWINSTORM, "peak cliff crag highland mountain alpine summit spire windswept plateau");
        words(NIGHTGLIDE, "forest wood grove taiga pine autumn maple");
        words(THORNQUILL, "plain prairie steppe grass field shrub heath moor");
    }

    private static void words(DragonSpecies sp, String all) {
        for (String word : all.split(" ")) WORDS.put(word, sp);
    }

    /** Somebody else's world. What they've called the place says a good deal about it. */
    private static @org.jspecify.annotations.Nullable DragonSpecies byName(Holder<Biome> b, RandomSource random) {
        java.util.List<String> name = java.util.List.of(b.unwrapKey().map(k -> k.identifier().getPath()).orElse("").split("[^a-z]+"));
        for (var e : WORDS.entrySet()) {
            String word = e.getKey();
            if (name.contains(word) || word.length() > 4 && name.stream().anyMatch(n -> n.contains(word)) || word.length() == 4 && name.stream().anyMatch(n -> n.startsWith(word)))
                return e.getValue() == NIGHTGLIDE && random.nextBoolean() ? THORNQUILL : e.getValue();
        }
        return null;
    }

    private static DragonSpecies byWeather(Biome b, int up, RandomSource random) {
        float warm = b.getBaseTemperature(), wet = b.getModifiedClimateSettings().downfall();
        if (warm < 0.18F) return RIMEBACK;
        if (up > 70) return TWINSTORM;
        if (warm >= 1.2F) return wet < 0.1F && random.nextBoolean() ? DUNESKATE : CINDERHORN;
        if (warm > 0.75F && wet > 0.75F) return MIREHOOD;
        if (up < 5 && random.nextInt(3) == 0) return TIDEWYRM;
        if (wet > 0.65F) return random.nextInt(3) == 0 ? LUMENMOTH : NIGHTGLIDE;
        return random.nextInt(3) == 0 ? NIGHTGLIDE : THORNQUILL;
    }
}
