package dev.skyborne.entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.skyborne.Skyborne;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * Three small notes, and they're you. The first dragon you cut loose makes them up just before it goes. They come once more that
 * night, from somewhere out in the dark, and again when it comes back, and whoever sleeps near it for a few nights picks them up.
 * They're never said for nothing. Hearing your name ought to mean something.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class YourName {
    /** Steps of a five-note scale. The Elder's tune, up a fifth and down a step, isn't one of them: that one's taken. */
    private static final int[][] TUNES = {{0, 4, 2}, {0, 7, 4}, {4, 0, 7}, {7, 4, 0}, {0, 2, 7}, {4, 7, 0}, {7, 0, 4}, {0, 4, 9},
            {9, 4, 7}, {4, 9, 7}, {7, 2, 4}, {2, 0, 7}, {9, 7, 2}, {2, 9, 4}, {4, 4, 9}, {7, 7, 2}};
    /** How long after the first the second comes, and after that the third, in ticks. */
    private static final int[][] BEATS = {{6, 6}, {5, 11}, {11, 5}};
    private static final int NIGHTS = 3, NEAR = 24;
    /** More nights than anybody needs: the one that made it up. */
    private static final int ITS_OWN = 100;
    private static final List<Voice> SINGING = new ArrayList<>();

    private final DragonEntity d;
    /** The name it knows, if it knows one. */
    private int @Nullable [] tune;
    private int nights;

    YourName(DragonEntity d) {
        this.d = d;
    }

    /** One name on its way out, note by note. */
    private static final class Voice {
        final ServerLevel level;
        final @Nullable DragonEntity from;
        final Vec3 at;
        final SoundEvent note;
        final int[] tune;
        final float volume, pitch, pace;
        int wait, next;

        Voice(ServerLevel level, @Nullable DragonEntity from, Vec3 at, DragonSpecies kind, int[] tune, int wait, float volume, float pitch, float pace) {
            this.level = level;
            this.from = from;
            this.at = at;
            this.note = ModSounds.NAMES.get(kind).get();
            this.tune = tune;
            this.wait = wait;
            this.volume = volume;
            this.pitch = pitch;
            this.pace = pace;
        }

        /** False once it's been said. */
        boolean tick() {
            if (this.from != null && (this.from.isRemoved() || !this.from.isAlive() || this.from.isDown())) return false;
            if (--this.wait > 0) return true;
            if (this.next > 2) return false;
            float p = Mth.clamp(this.pitch * (float) Math.pow(2, (this.tune[this.next] - 4) / 12.0), 0.5F, 2.0F);
            if (this.from != null) this.from.playSound(this.note, this.volume, p);
            else this.level.playSound(null, this.at.x, this.at.y, this.at.z, this.note, SoundSource.NEUTRAL, this.volume, p);
            this.next++;
            this.wait = this.next > 2 ? 16 : Math.max(3, Math.round(this.tune[2 + this.next] * this.pace)); // and let the last one ring
            return true;
        }
    }

    public static void forget() {
        SINGING.clear();
    }

    // ================================================================ whose it is

    /** What they call somebody. Made up once, and then it stays. */
    private static int[] of(Player p) {
        String[] kept = Journey.noted(p, "name").split(" ");
        if (kept.length == 5) {
            try {
                return Arrays.stream(kept).mapToInt(Integer::parseInt).toArray();
            } catch (NumberFormatException ignored) {
                // then it's worked out again, and comes to the same
            }
        }
        UUID id = p.getUUID();
        long h = (id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 23)) * 0x9E3779B97F4A7C15L;
        int[] t = TUNES[Math.floorMod(h >>> 40, TUNES.length)], b = BEATS[Math.floorMod(h >>> 20 & 0xFFFFF, BEATS.length)];
        Journey.note(p, "name", t[0] + " " + t[1] + " " + t[2] + " " + b[0] + " " + b[1]);
        return new int[] {t[0], t[1], t[2], b[0], b[1]};
    }

    boolean knows(Player p) {
        return this.tune != null && Arrays.equals(this.tune, of(p));
    }

    void learn(Player p) {
        this.tune = of(p);
        this.nights = NIGHTS;
    }

    /** This is the one that came up with it. */
    void remembers(Player p) {
        this.learn(p);
        this.nights = ITS_OWN;
    }

    static boolean isFrom(Player p, int which) {
        return which >= 0 && Journey.noted(p, "named_by").equals(String.valueOf(which));
    }

    // ================================================================ saying it

    /** @param pace less than one is in a hurry */
    void say(int in, float volume, float pace) {
        if (this.tune != null && this.d.level() instanceof ServerLevel level) this.sing(level, this.tune, in, volume, pace);
        this.writeDown();
    }

    /** It goes in the book once it's yours, and not before you've had a chance to notice. */
    private void writeDown() {
        if (this.nights >= ITS_OWN && this.d.isTame()) this.d.remember("your_name");
    }

    private void sing(ServerLevel level, int[] what, int in, float volume, float pace) {
        if (!this.speaking()) SINGING.add(new Voice(level, this.d, Vec3.ZERO, this.d.getSpecies(), what, in, volume, this.d.isBaby() ? 1.5F : 1.0F, pace));
    }

    boolean speaking() {
        if (!this.d.level().isClientSide()) for (Voice v : SINGING) if (v.from == this.d) return true;
        return false;
    }

    /** The last rope is off, and it has roared. There's one more thing, and it's a good deal quieter. */
    void thank(Player p) {
        if (!Journey.once(p, "named")) return;
        Journey.note(p, "named_by", String.valueOf(Journey.freed(p) - 1));
        this.remembers(p);
        this.say(56, 1.2F, 1.2F);
    }

    /** Coming back. You hear who it is before you see it. False if it has nothing to call you, and will have to shout. */
    public boolean back(Player p, int which) {
        if (Journey.once(p, "named")) Journey.note(p, "named_by", String.valueOf(which)); // it was cut loose before they thought of this
        if (!isFrom(p, which)) return false;
        this.remembers(p);
        this.say(6, 6.0F, 1.2F);
        return true;
    }

    /** You've been away, and it's pleased. Not every time: once a day is a greeting, twice is a parrot. */
    boolean hello(net.minecraft.world.entity.LivingEntity owner) {
        if (!(owner instanceof Player p) || !this.knows(p) || !Journey.today(p, "name_hello")) return false;
        this.say(8, 0.9F, 1.0F);
        return true;
    }

    /** Got you. */
    void gotYou(Player p) {
        if (this.knows(p) && Journey.today(p, "name_catch")) this.say(12, 2.0F, 0.6F);
    }

    /** You whistled into the dark, and something a long way off knows who that was. */
    void answer(Player p) {
        double far = this.d.distanceTo(p);
        if (far < 32 || far > 160 || !this.knows(p) || !Journey.today(p, "name_whistle")) return;
        this.say(26, (float) Mth.clamp(far / 9, 3, 12), 1.0F);
    }

    // ================================================================ picking it up

    /** Morning. A few nights next to somebody who says it in their sleep, and it knows it too. The first try is a bit off. */
    void slept(ServerLevel level) {
        this.writeDown();
        if (!this.d.isTame() || !(this.d.getOwner() instanceof Player p) || this.knows(p)) return;
        DragonEntity teacher = whoKnows(level, this.d, p);
        if (teacher == null || ++this.nights < NIGHTS) return;
        this.learn(p);
        this.d.remember("learned_name", teacher.getDisplayName().getString());
        if (p.level() != level || p.distanceToSqr(this.d) > 48 * 48 || teacher.yourName().speaking()) return; // one lesson at a time
        int[] nearly = this.tune.clone();
        nearly[2] += nearly[2] >= 7 ? -3 : 3;
        this.sing(level, nearly, 50, 1.0F, 1.2F);
        teacher.yourName().say(100, 1.0F, 1.2F);
    }

    private static @Nullable DragonEntity whoKnows(ServerLevel level, DragonEntity near, Player p) {
        return level.getEntitiesOfClass(DragonEntity.class, near.getBoundingBox().inflate(NEAR), o -> o != near && o.isAlive() && o.yourName().knows(p)).stream()
                .min(Comparator.comparingDouble(o -> o.distanceToSqr(near))).orElse(null);
    }

    /** Fresh out of the egg. It has been hearing this through the shell for days. */
    public static void firstWord(ServerLevel level, DragonEntity baby) {
        if (!(baby.getOwner() instanceof Player p) || whoKnows(level, baby, p) == null) return;
        baby.yourName().learn(p);
        baby.remember("first_word");
        baby.yourName().say(60, 0.8F, 1.0F);
    }

    // ================================================================ that night

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!SINGING.isEmpty()) SINGING.removeIf(v -> v.level == level && !v.tick());
        if (level.dimension() != Level.OVERWORLD || level.getGameTime() % 100 != 40) return;
        long time = Math.floorMod(level.getDefaultClockTime(), 24000L);
        if (time < 12300 || time > 22000) return; // from dusk on, before anybody can be in bed
        for (ServerPlayer p : level.players()) {
            if (!Journey.did(p, "named") || Journey.did(p, "name_night") || p.isSpectator() || p.isSleeping() || Journey.sinceNoted(p, "named_by") < 1200) continue;
            if (p.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ()) - 14 || level.getRandom().nextInt(4) != 0) continue;
            Journey.once(p, "name_night");
            int which = Mth.clamp(Mth.getInt(Journey.noted(p, "named_by"), 0), 0, 9999);
            if (!Journey.cameBack(p, which)) fromTheDark(level, p, which); // it can say it itself by now
        }
    }

    /** Somewhere over the trees, once. You could tell yourself you imagined it. */
    private static boolean fromTheDark(ServerLevel level, ServerPlayer p, int which) {
        DragonEntity who = Journey.recall(level, p, which);
        if (who == null) return false;
        double a = level.getRandom().nextDouble() * Math.PI * 2;
        SINGING.add(new Voice(level, null, p.position().add(Math.cos(a) * 28, 16, Math.sin(a) * 28), who.getSpecies(), of(p), 1, 3.5F, 1.0F, 1.3F));
        return true;
    }

    // ================================================================ for looking at it

    /** Whoever is nearest says it, and knows it from now on. */
    public static boolean show(ServerLevel level, ServerPlayer p) {
        DragonEntity near = level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(48), o -> o.isAlive() && !o.isRoped()).stream()
                .min(Comparator.comparingDouble(o -> o.distanceToSqr(p))).orElse(null);
        if (near == null) return false;
        near.yourName().learn(p);
        near.yourName().say(4, 1.2F, 1.2F);
        return true;
    }

    public static boolean showNight(ServerLevel level, ServerPlayer p) {
        return fromTheDark(level, p, 0);
    }

    /** As if nobody had ever called you anything. The next one you cut loose will. */
    public static void startOver(ServerPlayer p) {
        for (String what : new String[] {"name", "named", "named_by", "name_night", "name_hello", "name_catch", "name_whistle"}) Journey.forget(p, what);
    }

    // ================================================================ saving

    void save(ValueOutput output) {
        if (this.tune != null) output.putIntArray("YourName", this.tune);
        if (this.nights > 0) output.putInt("NameNights", this.nights);
    }

    void load(ValueInput input) {
        this.tune = input.getIntArray("YourName").filter(t -> t.length == 5).orElse(null);
        this.nights = input.getIntOr("NameNights", 0);
    }
}
