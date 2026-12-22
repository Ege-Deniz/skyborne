package dev.skyborne.entity;

import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;

/**
 * Coats and how they are passed on. Every species comes in five (tools/coats.py paints them): the classic one, three
 * natural variants and a rare one.
 *
 * A dragon carries two coats, one from each parent, and wears the more common of the two. The other stays hidden and can
 * turn up in its young. So the rare coat only shows when both parents were carrying it, which is why two ordinary-looking
 * dragons can surprise you.
 *
 * The pair is packed into one int, {@code first * 5 + second}.
 */
public final class Coat {
    public static final int COUNT = 5, RARE = 4;
    /** How common each coat is among wild dragons, out of 100. */
    private static final int[] WILD = {30, 24, 20, 17, 9};
    private static final int MUTATION_PERCENT = 6;

    /** In DragonSpecies order, and in the same order as tools/coats.py. */
    private static final String[][] IDS = {
            {"midnight", "ashwing", "duskrose", "mosslight", "moonpale"},
            {"basalt", "ochre", "rust", "slate", "soulfire"},
            {"lagoon", "coral", "kelp", "abyss", "pearl"},
            {"snowfall", "stormcloud", "fawn", "glacier", "aurora"},
            {"thunderhead", "verdigris", "dustdevil", "nightstorm", "sunstorm"},
            {"meadow", "autumn", "berry", "cactus", "blossom"},
            {"dune", "redrock", "saltpan", "oasis", "mirage"},
            {"bog", "peat", "lily", "blackwater", "wisp"},
            {"luna", "rosy", "bark", "bluebell", "midnight_sun"}};

    private Coat() {}

    public static int pack(int a, int b) {
        return Math.floorMod(a, COUNT) * COUNT + Math.floorMod(b, COUNT);
    }

    private static int first(int genes) {
        return Math.floorMod(genes, COUNT * COUNT) / COUNT;
    }

    private static int second(int genes) {
        return Math.floorMod(genes, COUNT * COUNT) % COUNT;
    }

    /** The coat you see. */
    public static int visible(int genes) {
        return Math.min(first(genes), second(genes));
    }

    /** The coat it carries without showing (the same as the visible one when it carries nothing else). */
    public static int hidden(int genes) {
        return Math.max(first(genes), second(genes));
    }

    public static int wild(RandomSource random) {
        return pack(wildAllele(random), wildAllele(random));
    }

    private static int wildAllele(RandomSource random) {
        int roll = random.nextInt(100);
        for (int i = 0; i < COUNT; i++) {
            roll -= WILD[i];
            if (roll < 0) return i;
        }
        return 0;
    }

    /** One coat from each parent, and once in a while something neither of them had. */
    public static int child(int mother, int father, RandomSource random) {
        int a = random.nextBoolean() ? first(mother) : second(mother);
        int b = random.nextBoolean() ? first(father) : second(father);
        if (random.nextInt(100) < MUTATION_PERCENT) b = 1 + random.nextInt(COUNT - 1);
        return pack(a, b);
    }

    /** The end of the texture name: empty for the classic coat, "_ashwing" and so on for the others. */
    public static String textureSuffix(DragonSpecies species, int coat) {
        return coat == 0 ? "" : "_" + IDS[species.ordinal()][coat];
    }

    public static Component name(DragonSpecies species, int coat) {
        return Component.translatable("coat.skyborne." + species.id + "." + IDS[species.ordinal()][Math.floorMod(coat, COUNT)]);
    }
}
