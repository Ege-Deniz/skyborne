package dev.skyborne.entity;

import net.minecraft.network.chat.Component;

/**
 * Each species' signature move, fired by the rider with the skill key (R by default) once the bond reaches
 * {@link #TRUST}. The flight half runs on the rider's client ({@code FlightPhysics.startSkill}); the world half
 * (damage, blocks, bolts) runs on the server ({@link SkillEffects}).
 */
public enum DragonSkill {
    /** Nightglide: melts into the dark. Dragon and rider turn invisible and the dragon surges forward. */
    SHADOW_VEIL("shadow_veil", 30 * 20),
    /** Cinderhorn: drops like a meteor. Where it lands the ground erupts. */
    MAGMA_QUAKE("magma_quake", 20 * 20),
    /** Tidewyrm: a roaring wave that throws enemies back, puts out fires and heals your side. */
    TIDAL_ROAR("tidal_roar", 25 * 20),
    /** Rimeback: for ten seconds it flies on frost alone. No stamina cost, water freezes under it, enemies slow. */
    WINTERS_WAKE("winters_wake", 30 * 20),
    /** Twinstorm: becomes lightning for a heartbeat and strikes where it lands. */
    STORM_BLINK("storm_blink", 12 * 20),
    /** Thornquill: shakes out every quill at once, a ring of spines in all directions. */
    QUILL_NOVA("quill_nova", 15 * 20),
    /** Duneskate: spins a whirlwind out of nothing. It carries you straight up and throws everything else about. */
    DUST_DEVIL("dust_devil", 18 * 20),
    /** Mirehood: breathes out the whole swamp. Whatever is hunting you wanders about in it, coughing. */
    MIRE_FOG("mire_fog", 28 * 20),
    /** Lumenmoth: hums something its mother hummed. Everything that wanted to hurt you sits down instead. */
    LULLABY("lullaby", 28 * 20);

    /** Trust needed before a dragon will use its skill for you. */
    public static final int TRUST = 80;

    public final String id;
    public final int cooldown;

    DragonSkill(String id, int cooldown) {
        this.id = id;
        this.cooldown = cooldown;
    }

    public Component displayName() {
        return Component.translatable("skill.skyborne." + this.id);
    }

    public Component describe() {
        return Component.translatable("skill.skyborne." + this.id + ".desc");
    }

    public static DragonSkill of(DragonSpecies species) {
        return switch (species) {
            case NIGHTGLIDE -> SHADOW_VEIL;
            case CINDERHORN -> MAGMA_QUAKE;
            case TIDEWYRM -> TIDAL_ROAR;
            case RIMEBACK -> WINTERS_WAKE;
            case TWINSTORM -> STORM_BLINK;
            case THORNQUILL -> QUILL_NOVA;
            case DUNESKATE -> DUST_DEVIL;
            case MIREHOOD -> MIRE_FOG;
            case LUMENMOTH -> LULLABY;
        };
    }
}
