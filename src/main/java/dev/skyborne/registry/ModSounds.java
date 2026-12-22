package dev.skyborne.registry;

import java.util.EnumMap;
import java.util.Map;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Skyborne's own sounds. All of them are synthesised by tools/gen_sounds.py; none are recordings. */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, Skyborne.MODID);

    /** A quiet call and a full roar for every species. */
    public static final Map<DragonSpecies, DeferredHolder<SoundEvent, SoundEvent>> CALLS = new EnumMap<>(DragonSpecies.class);
    public static final Map<DragonSpecies, DeferredHolder<SoundEvent, SoundEvent>> ROARS = new EnumMap<>(DragonSpecies.class);

    static {
        for (DragonSpecies sp : DragonSpecies.values()) {
            CALLS.put(sp, sound("dragon." + sp.id + ".call"));
            ROARS.put(sp, sound("dragon." + sp.id + ".roar"));
        }
    }

    public static final DeferredHolder<SoundEvent, SoundEvent> PURR = sound("dragon.purr");
    public static final DeferredHolder<SoundEvent, SoundEvent> HURT = sound("dragon.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLAP = sound("dragon.flap");
    public static final DeferredHolder<SoundEvent, SoundEvent> STAR_FALL = sound("star.fall");
    public static final DeferredHolder<SoundEvent, SoundEvent> STAR_CHIME = sound("star.chime");
    public static final DeferredHolder<SoundEvent, SoundEvent> ELDER_SONG = sound("elder.song");
    public static final DeferredHolder<SoundEvent, SoundEvent> LULLABY = sound("dragon.lullaby");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROPE = sound("rope.cut");
    public static final DeferredHolder<SoundEvent, SoundEvent> NET = sound("net.throw");
    public static final DeferredHolder<SoundEvent, SoundEvent> MURMUR = sound("folk.murmur");
    public static final DeferredHolder<SoundEvent, SoundEvent> GATE = sound("gate.open");
    public static final DeferredHolder<SoundEvent, SoundEvent> HORN = sound("horn.call");
    public static final DeferredHolder<SoundEvent, SoundEvent> TYRANT_ROAR = sound("tyrant.roar");
    public static final DeferredHolder<SoundEvent, SoundEvent> TYRANT_INHALE = sound("tyrant.inhale");
    public static final DeferredHolder<SoundEvent, SoundEvent> TYRANT_BREATHE = sound("tyrant.breathe");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLLOW_MUSIC = sound("music.hollow");
    public static final DeferredHolder<SoundEvent, SoundEvent> TYRANT_MUSIC = sound("music.tyrant");
    /** Leather and claw, opening and closing. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CLAWS = sound("dragon.claws");
    /** Fiddles, for a goat run. */
    public static final DeferredHolder<SoundEvent, SoundEvent> GOAT_RUN_MUSIC = sound("music.goat_run");
    /** Several hundred of them going over at once, a long way up. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CROSSING = sound("ambient.crossing");
    /** What the big one sounds like now. */
    public static final DeferredHolder<SoundEvent, SoundEvent> TYRANT_SONG = sound("tyrant.song");
    /** What the Hollow sounds like when nothing is happening, and what you sometimes hear on the far side of it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLLOW_AIR = sound("ambient.hollow");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLLOW_FAR = sound("ambient.hollow_far");
    /** Wool on grass. */
    public static final DeferredHolder<SoundEvent, SoundEvent> BALL = sound("ball.bounce");
    /** Paper filling with warm air, and going. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LANTERN = sound("lantern.release");
    /** For the night of the lanterns. */
    public static final DeferredHolder<SoundEvent, SoundEvent> LANTERN_MUSIC = sound("music.lanterns");
    /** Quiet music for high, unhurried flying. */
    public static final DeferredHolder<SoundEvent, SoundEvent> HIGH_AIR = sound("music.high_air");

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(Skyborne.MODID, name)));
    }

    private ModSounds() {}
}
