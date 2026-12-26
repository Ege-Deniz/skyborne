package dev.skyborne.client;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.Memory;
import net.minecraft.client.Minecraft;

/**
 * An address that opens on this dragon: its kind, its coat, its cloth, its name and three lines from its diary, so you can
 * show it to somebody who has never played. The game contacts nobody. It only puts the address on the clipboard, and
 * everything about the dragon comes after the #, which a browser keeps to itself.
 *
 * Nothing in it says where you play: no places, no other names, no world. What each letter means is in docs/d/FORMAT.md, and
 * docs/d/read.js reads it.
 */
public final class SendDragon {
    private static final String PAGE = "https://ege-deniz.github.io/underwing/d/#";
    private static final int LONGEST_NAME = 24, LINES = 3;
    /** The ones worth telling first. After these, whatever happened last. */
    private static final List<String> BEST = List.of("caught_unasked", "met_snare", "starlit", "too_big", "came_back");
    /** Makes no sense without its details, or is nobody else's business. */
    private static final Set<String> KEEP = Set.of("struck", "favorite", "skill", "egg");

    private SendDragon() {}

    public static void copy(Minecraft minecraft, DragonEntity dragon, List<Memory> memories) {
        minecraft.keyboardHandler.setClipboard(address(dragon, memories));
    }

    public static String address(DragonEntity dragon, List<Memory> memories) {
        String coat = Coat.textureSuffix(dragon.getSpecies(), Coat.visible(dragon.getGenes()));
        return address(dragon.getSpecies().id, coat.isEmpty() ? "" : coat.substring(1), Coat.markingsId(dragon.getGenes()),
                dragon.hasDragonSaddle() ? dragon.getCloth() & 0xFFFFFF : -1,
                dragon.getCustomName() == null ? null : dragon.getCustomName().getString(),
                dragon.getPersonality().id, dragon.isBaby() ? dragon.getGrowth() : 1.0F, memories);
    }

    /** {@code coat} is empty for the classic one, {@code marks} for a plain one, {@code cloth} is below zero without a saddle, {@code growth} is 1 when it's grown. */
    static String address(String species, String coat, String marks, int cloth, @Nullable String name, String temper, float growth, List<Memory> memories) {
        StringBuilder s = new StringBuilder(PAGE).append("1&d=").append(species);
        if (!coat.isEmpty()) s.append("&c=").append(coat);
        if (!marks.isEmpty()) s.append("&s=").append(marks);
        if (cloth >= 0) s.append("&k=").append(String.format("%06x", cloth & 0xFFFFFF));
        String n = name == null ? "" : clean(name);
        if (!n.isEmpty()) s.append("&n=").append(URLEncoder.encode(n, StandardCharsets.UTF_8).replace("+", "%20"));
        s.append("&t=").append(temper);
        if (growth < 1.0F) s.append("&g=").append(Math.clamp((int) (growth * 100), 0, 99));
        List<Memory> best = best(memories);
        for (int i = 0; i < best.size(); i++) {
            s.append(i == 0 ? "&m=" : ",").append(best.get(i).key()).append('.').append(Math.max(1, best.get(i).day() + 1)); // the days in the book start at one
        }
        return s.toString();
    }

    /** Three at most, each kind once, told in the order they happened. */
    static List<Memory> best(List<Memory> memories) {
        List<Memory> out = new ArrayList<>();
        for (String key : BEST) {
            for (int i = memories.size() - 1; i >= 0 && out.size() < LINES; i--) {
                if (memories.get(i).key().equals(key)) {
                    out.add(memories.get(i));
                    break;
                }
            }
        }
        for (int i = memories.size() - 1; i >= 0 && out.size() < LINES; i--) {
            Memory m = memories.get(i);
            if (!KEEP.contains(m.key()) && out.stream().noneMatch(o -> o.key().equals(m.key()))) out.add(m);
        }
        out.sort(Comparator.comparingInt(Memory::day).thenComparingInt(memories::indexOf));
        return out;
    }

    /** Letters and spaces, nothing you can't see, and not too many of them. The page does the same again, because it can't trust us. */
    static String clean(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFC).replaceAll("\u00A7.", "").replaceAll("[\\p{Z}\\t\\r\\n]+", " ").replaceAll("\\p{C}", "").strip();
        return plain.codePoints().limit(LONGEST_NAME).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip();
    }
}
