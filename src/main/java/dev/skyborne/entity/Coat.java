package dev.skyborne.entity;

import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * Coats and how they are passed on. Every species comes in five (tools/coats.py paints them): the classic one, three
 * natural variants and a rare one.
 *
 * A dragon carries two coats, one from each parent, and wears the more common of the two. The other stays hidden and can
 * turn up in its young. So the rare coat only shows when both parents were carrying it, which is why two ordinary-looking
 * dragons can surprise you.
 *
 * On top of the coat go its markings (tools/marks.py): one from each parent, and it wears them both. White socks from its mother
 * and dark stripes from its father, or neither, or the same from both. There are more ways to put that together than there are
 * dragons, so no two need look alike.
 *
 * It's all packed into one int: {@code first * 5 + second}, and above that the two markings, {@code (one + 37 * other) * 25}. A
 * dragon from before there were markings has none.
 */
public final class Coat {
    public static final int COUNT = 5, RARE = 4;
    /** How common each coat is among wild dragons, out of 100. */
    private static final int[] WILD = {30, 24, 20, 17, 9};
    private static final int MUTATION_PERCENT = 6;

    /** In the same order as tools/marks.py. */
    private static final String[] MARKS = {"socks", "blaze", "stripes", "patches", "spots", "cape", "bands", "speckles", "lace"};
    /** What a marking is, against the coat it's on: lighter, darker, the colour of rust, or the colour that shines in its eyes. */
    private static final String[] TINTS = {"pale", "dark", "copper", "bright"};
    public static final int KINDS = MARKS.length, SHADES = TINTS.length;
    private static final int PAIRS = COUNT * COUNT, ONE = KINDS * SHADES + 1;
    /** Out of 100: how many wild dragons carry nothing on one side, how often each marking turns up otherwise, and each shade of it. */
    private static final int PLAIN = 42;
    private static final int[] OFTEN = {15, 12, 12, 11, 12, 10, 11, 9, 8}, SHADE = {42, 33, 17, 8};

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

    /** The same dragon with these two markings, each 0 for none or {@code 1 + kind * 4 + shade}. */
    public static int marked(int genes, int one, int other) {
        return Math.floorMod(genes, PAIRS) + PAIRS * (Math.floorMod(one, ONE) + ONE * Math.floorMod(other, ONE));
    }

    /** One of its two markings (0 or 1), or 0 if there's nothing there. */
    public static int marking(int genes, int side) {
        int both = Math.max(0, genes) / PAIRS;
        return side == 0 ? both % ONE : both / ONE % ONE;
    }

    /** Both of them, as one number: 0 for a plain dragon. */
    public static int markings(int genes) {
        return Math.max(0, genes) / PAIRS % (ONE * ONE);
    }

    public static int kind(int marking) {
        return (marking - 1) / SHADES;
    }

    public static int shade(int marking) {
        return (marking - 1) % SHADES;
    }

    private static int first(int genes) {
        return Math.floorMod(genes, PAIRS) / COUNT;
    }

    private static int second(int genes) {
        return Math.floorMod(genes, PAIRS) % COUNT;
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
        return marked(pack(wildAllele(random), wildAllele(random)), wildMarking(random), wildMarking(random));
    }

    private static int wildAllele(RandomSource random) {
        return pick(WILD, random);
    }

    private static int wildMarking(RandomSource random) {
        return random.nextInt(100) < PLAIN ? 0 : 1 + pick(OFTEN, random) * SHADES + pick(SHADE, random);
    }

    private static int pick(int[] often, RandomSource random) {
        int roll = random.nextInt(100);
        for (int i = 0; i < often.length; i++) {
            roll -= often[i];
            if (roll < 0) return i;
        }
        return 0;
    }

    /** One coat and one marking from each parent, and once in a while something neither of them had. */
    public static int child(int mother, int father, RandomSource random) {
        int a = random.nextBoolean() ? first(mother) : second(mother);
        int b = random.nextBoolean() ? first(father) : second(father);
        if (random.nextInt(100) < MUTATION_PERCENT) b = 1 + random.nextInt(COUNT - 1);
        int left = marking(mother, random.nextInt(2)), right = marking(father, random.nextInt(2));
        if (random.nextInt(100) < MUTATION_PERCENT) right = wildMarking(random);
        return marked(pack(a, b), left, right);
    }

    /** The end of the texture name: empty for the classic coat, "_ashwing" and so on for the others. */
    public static String textureSuffix(DragonSpecies species, int coat) {
        return coat == 0 ? "" : "_" + IDS[species.ordinal()][coat];
    }

    /** "Pale socks and dark stripes", or null if it hasn't any. */
    public static @Nullable Component markingsName(int genes) {
        int one = marking(genes, 0), other = marking(genes, 1);
        if (one == 0 || one != 0 && other != 0 && kind(one) == kind(other)) one = one == 0 ? other : one;
        else if (other != 0) return Component.translatable("marks.skyborne.both", markingName(one, "first."), markingName(other, ""));
        return one == 0 ? null : Component.translatable("marks.skyborne.one", markingName(one, "first."));
    }

    private static Component markingName(int marking, String where) {
        return Component.translatable("marks.skyborne." + MARKS[kind(marking)], Component.translatable("marks.skyborne.shade." + where + TINTS[shade(marking)]));
    }

    /** "socks.pale,lace.bright": what {@code docs/d/FORMAT.md} calls them, empty if it's plain. */
    public static String markingsId(int genes) {
        int one = marking(genes, 0), other = marking(genes, 1);
        String a = one == 0 ? "" : MARKS[kind(one)] + "." + TINTS[shade(one)], b = other == 0 || one != 0 && kind(one) == kind(other) ? "" : MARKS[kind(other)] + "." + TINTS[shade(other)];
        return a.isEmpty() || b.isEmpty() ? a + b : a + "," + b;
    }

    public static Component name(DragonSpecies species, int coat) {
        return Component.translatable("coat.skyborne." + species.id + "." + IDS[species.ordinal()][Math.floorMod(coat, COUNT)]);
    }
}
