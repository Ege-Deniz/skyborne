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
 */
public enum DragonSpecies {
    NIGHTGLIDE("nightglide", 1.15F, 1.2F, 40, 6, 1.0F, 0x7FA8FF, Breath.PLASMA, 17.4F, -1.2F, 14, 30),
    CINDERHORN("cinderhorn", 0.85F, 0.8F, 64, 4, 1.25F, 0xFF7A3A, Breath.LAVA, 22.6F, -1.0F, 10, 28),
    TIDEWYRM("tidewyrm", 1.0F, 1.0F, 46, 6, 1.1F, 0x3FD6C8, Breath.STEAM, 17.0F, -1.2F, 22, 34),
    RIMEBACK("rimeback", 0.95F, 0.9F, 44, 5, 1.05F, 0xCFF4FF, Breath.FROST, 21.2F, -1.0F, 30, 30),
    TWINSTORM("twinstorm", 1.1F, 1.1F, 42, 5, 1.0F, 0xF2E46B, Breath.LIGHTNING, 17.2F, -0.6F, 18, 28),
    THORNQUILL("thornquill", 0.95F, 1.05F, 40, 8, 0.9F, 0x9BD25A, Breath.SPINES, 16.4F, -0.4F, 11, 22),
    DUNESKATE("duneskate", 1.12F, 1.1F, 44, 5, 1.1F, 0xF0C274, Breath.SAND, 12.0F, -1.0F, 7, 23),
    MIREHOOD("mirehood", 0.9F, 0.95F, 58, 5, 1.15F, 0x9BE06A, Breath.SPORES, 14.4F, -0.6F, 20, 30),
    LUMENMOTH("lumenmoth", 1.0F, 1.25F, 34, 6, 0.95F, 0xFFE08A, Breath.GLIMMER, 17.4F, 0.2F, 14, 18);

    /** How each species' breath behaves. */
    public enum Breath { PLASMA, LAVA, STEAM, FROST, LIGHTNING, SPINES, SAND, SPORES, GLIMMER }

    public final String id;
    public final float speed, agility;
    public final int health, shots;
    public final float scale;
    public final int color;
    public final Breath breath;
    /** Where the saddle sits and where the mouth is when it stands, in model pixels. */
    public final float seatY, seatZ, mouthY, mouthZ;

    DragonSpecies(String id, float speed, float agility, int health, int shots, float scale, int color, Breath breath,
                  float seatY, float seatZ, float mouthY, float mouthZ) {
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

    /** Which species lives where. Anything that doesn't match a home gets a random one. */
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
        return random(random);
    }
}
