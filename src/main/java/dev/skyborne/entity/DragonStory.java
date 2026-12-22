package dev.skyborne.entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * What a dragon has been through with you. Firsts are remembered once and for good. A few things can happen again and
 * again (treasure, fights, catching you); of those it keeps the first time and the latest ones.
 */
public final class DragonStory {
    private static final Set<String> REPEATS = Set.of("treasure", "fought", "caught", "star", "egg");
    private static final int KEEP_REPEATS = 3;

    private final List<Memory> memories = new ArrayList<>();
    String mother = "", father = "";

    public boolean has(String key) {
        for (Memory m : this.memories) if (m.key().equals(key)) return true;
        return false;
    }

    /** True if this was worth writing down. */
    boolean add(String key, int day, String... details) {
        if (this.has(key)) {
            if (!REPEATS.contains(key)) return false;
            int seen = 0, second = -1;
            for (int i = 0; i < this.memories.size(); i++) {
                if (this.memories.get(i).key().equals(key) && ++seen == 2) second = i;
            }
            if (seen >= KEEP_REPEATS && second >= 0) this.memories.remove(second);
        }
        this.memories.add(new Memory(key, day, List.of(details)));
        return true;
    }

    public List<Memory> all() {
        return Collections.unmodifiableList(this.memories);
    }

    public String mother() {
        return this.mother;
    }

    public String father() {
        return this.father;
    }

    void save(ValueOutput output) {
        var list = output.list("Story", Memory.CODEC);
        for (Memory m : this.memories) list.add(m);
        output.putString("Mother", this.mother);
        output.putString("Father", this.father);
    }

    void load(ValueInput input) {
        this.memories.clear();
        for (Memory m : input.listOrEmpty("Story", Memory.CODEC)) this.memories.add(m);
        this.mother = input.getStringOr("Mother", "");
        this.father = input.getStringOr("Father", "");
    }
}
