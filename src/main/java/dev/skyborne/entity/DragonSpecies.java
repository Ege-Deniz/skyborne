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
 * The six species from the field guide. One entity type, six kinds: each has its own colours, size, flight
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
    NIGHTGLIDE("nightglide", 1.15F, 1.2F, 40, 6, 1.0F, 0x7FA8FF, Breath.PLASMA),
    CINDERHORN("cinderhorn", 0.85F, 0.8F, 64, 4, 1.25F, 0xFF7A3A, Breath.LAVA),
    TIDEWYRM("tidewyrm", 1.0F, 1.0F, 46, 6, 1.1F, 0x3FD6C8, Breath.STEAM),
    RIMEBACK("rimeback", 0.95F, 0.9F, 44, 5, 1.05F, 0xCFF4FF, Breath.FROST),
    TWINSTORM("twinstorm", 1.1F, 1.1F, 42, 5, 1.0F, 0xF2E46B, Breath.LIGHTNING),
    THORNQUILL("thornquill", 0.95F, 1.05F, 40, 8, 0.9F, 0x9BD25A, Breath.SPINES);

    /** How each species' breath behaves. */
    public enum Breath { PLASMA, LAVA, STEAM, FROST, LIGHTNING, SPINES }

    public final String id;
    public final float speed, agility;
    public final int health, shots;
    public final float scale;
    public final int color;
    public final Breath breath;

    DragonSpecies(String id, float speed, float agility, int health, int shots, float scale, int color, Breath breath) {
        this.id = id;
        this.speed = speed;
        this.agility = agility;
        this.health = health;
        this.shots = shots;
        this.scale = scale;
        this.color = color;
        this.breath = breath;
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
        if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_BEACH) || b.is(BiomeTags.IS_RIVER)) return TIDEWYRM;
        if (b.is(BiomeTags.IS_BADLANDS) || b.is(BiomeTags.IS_SAVANNA) || b.is(BiomeTags.IS_NETHER)) return CINDERHORN;
        if (b.is(Tags.Biomes.IS_WINDSWEPT) || b.is(BiomeTags.IS_MOUNTAIN) || b.is(Tags.Biomes.IS_MOUNTAIN)) return TWINSTORM;
        if (b.is(Tags.Biomes.IS_PLAINS) || b.is(Tags.Biomes.IS_FLOWER_FOREST)) return THORNQUILL;
        if (b.is(BiomeTags.IS_FOREST) || b.is(BiomeTags.IS_TAIGA) || b.is(BiomeTags.IS_HILL)) return random.nextBoolean() ? NIGHTGLIDE : THORNQUILL;
        return random(random);
    }
}
