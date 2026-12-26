package dev.skyborne.registry;

import java.util.EnumMap;
import java.util.Locale;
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
    /** One small note each. Three of them, one after the other, are somebody's name. */
    public static final Map<DragonSpecies, DeferredHolder<SoundEvent, SoundEvent>> NAMES = new EnumMap<>(DragonSpecies.class);
    private static final Map<DragonSpecies.Breath, DeferredHolder<SoundEvent, SoundEvent>> BREATHS = new EnumMap<>(DragonSpecies.Breath.class);

    static {
        for (DragonSpecies sp : DragonSpecies.values()) {
            CALLS.put(sp, sound("dragon." + sp.id + ".call"));
            ROARS.put(sp, sound("dragon." + sp.id + ".roar"));
            NAMES.put(sp, sound("dragon." + sp.id + ".name"));
        }
        for (DragonSpecies.Breath kind : DragonSpecies.Breath.values()) {
            BREATHS.put(kind, sound("dragon.breath." + kind.name().toLowerCase(Locale.ROOT)));
        }
    }

    public static final DeferredHolder<SoundEvent, SoundEvent> PURR = sound("dragon.purr");
    public static final DeferredHolder<SoundEvent, SoundEvent> HURT = sound("dragon.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLAP = sound("dragon.flap");
    /** Asleep: one slow breath in, one out. A little over three seconds. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SNORE = sound("dragon.snore");
    /** Loose skin and drops, as long as the shake itself. */
    public static final DeferredHolder<SoundEvent, SoundEvent> WET_SHAKE = sound("dragon.wet_shake");
    /** Breathes in first. The sneeze is five ticks after the start. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SNEEZE = sound("dragon.sneeze");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHEW = sound("dragon.chew");
    /** All of it arriving at once, and then the wings being put away. */
    public static final DeferredHolder<SoundEvent, SoundEvent> THUD = sound("dragon.thud");
    /** Air torn by a wing, for a stunt. */
    public static final DeferredHolder<SoundEvent, SoundEvent> WING_SNAP = sound("dragon.wing_snap");
    public static final DeferredHolder<SoundEvent, SoundEvent> DIG_PAWS = sound("dragon.dig");
    /** A hatchling. Play it at the dragon's voice pitch, like any other call. */
    public static final DeferredHolder<SoundEvent, SoundEvent> PEEP = sound("dragon.peep");
    /** One low note, for the moment it truly trusts you. */
    public static final DeferredHolder<SoundEvent, SoundEvent> HUM = sound("dragon.hum");
    /** Something tapping in there, the first cracks, and out. */
    public static final DeferredHolder<SoundEvent, SoundEvent> EGG_TICK = sound("egg.tick");
    public static final DeferredHolder<SoundEvent, SoundEvent> EGG_CRACK = sound("egg.crack");
    public static final DeferredHolder<SoundEvent, SoundEvent> EGG_HATCH = sound("egg.hatch");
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
    /** Over the rocks at sea, and over the fields. */
    public static final DeferredHolder<SoundEvent, SoundEvent> GULL = sound("bird.gull"), KITE = sound("bird.kite");

    /** Quiet music for high, unhurried flying. */
    public static final DeferredHolder<SoundEvent, SoundEvent> HIGH_AIR = sound("music.high_air");

    /** What this kind of breath sounds like as it leaves the mouth. Made for the animal that has it, so play it around pitch 1. */
    public static SoundEvent breath(DragonSpecies.Breath kind) {
        return BREATHS.get(kind).get();
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(Skyborne.MODID, name)));
    }

    private ModSounds() {}
}
