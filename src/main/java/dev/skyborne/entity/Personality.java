package dev.skyborne.entity;

import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;

/**
 * Every dragon is born with a temperament. It shapes how fast it learns to trust you and how it flies.
 *
 * @param trustGain    multiplier on all trust earned
 * @param foodTrust    extra multiplier on trust earned from food
 * @param flightTrust  extra multiplier on trust earned by flying together
 * @param agility      steering multiplier on top of the species
 * @param power        flap power multiplier
 * @param regen        stamina regen multiplier
 * @param flowGain     how much flow each stunt gives
 * @param extraShots   extra breath shots
 * @param color        UI colour
 */
public enum Personality {
    BRAVE("brave", 1.0F, 1.0F, 1.5F, 1.0F, 1.03F, 1.0F, 1.0F, 1, 0xFF6B4A),
    SHY("shy", 0.75F, 1.0F, 1.0F, 1.12F, 1.0F, 1.0F, 1.0F, 0, 0xB9A7FF),
    PLAYFUL("playful", 1.0F, 1.0F, 1.25F, 1.05F, 1.0F, 1.0F, 1.35F, 0, 0xFFD45A),
    LAZY("lazy", 1.0F, 1.0F, 0.75F, 0.95F, 0.94F, 1.4F, 1.0F, 0, 0x8FD6A8),
    GREEDY("greedy", 1.0F, 2.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0, 0xFFC23D);

    public final String id;
    public final float trustGain, foodTrust, flightTrust, agility, power, regen, flowGain;
    public final int extraShots;
    public final int color;

    Personality(String id, float trustGain, float foodTrust, float flightTrust, float agility, float power, float regen, float flowGain,
                int extraShots, int color) {
        this.id = id;
        this.trustGain = trustGain;
        this.foodTrust = foodTrust;
        this.flightTrust = flightTrust;
        this.agility = agility;
        this.power = power;
        this.regen = regen;
        this.flowGain = flowGain;
        this.extraShots = extraShots;
        this.color = color;
    }

    public Component displayName() {
        return Component.translatable("personality.skyborne." + this.id);
    }

    public Component describe() {
        return Component.translatable("personality.skyborne." + this.id + ".desc");
    }

    public static Personality byId(int id) {
        Personality[] all = values();
        return all[Math.floorMod(id, all.length)];
    }

    public static Personality random(RandomSource random) {
        return byId(random.nextInt(values().length));
    }
}
