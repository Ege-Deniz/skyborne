package dev.skyborne.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * It keeps things. A tuft of wool, a boot, a bit of paper: something small from what the two of you did, carried home in its
 * mouth one evening and put down by the bed. One a night, one for each thing, and seven at the most. None of it is worth
 * anything to anybody else.
 */
public final class Keepsakes {
    /** One thing, and what it is from. */
    public record Kept(String memory, ItemStack item) {
        public static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("memory").forGetter(Kept::memory), ItemStack.CODEC.fieldOf("item").forGetter(Kept::item)).apply(i, Kept::new));

        /** What it says on it, for anybody who picks it up, and what you're told about it at the roost. */
        public String words() {
            return WORDS + this.memory;
        }
    }

    public static final int MOST = 7;
    private static final String WORDS = "keeps.skyborne.";

    /** What there is to bring home, the rarest first. With seven of them there it takes the least of them away for something better. */
    private static final List<String> THINGS = List.of("elder", "crossing", "star", "goat_run", "lanterns", "haven_found", "valley", "isle", "eye", "breach", "lava_skim",
            "storm", "caught", "garland", "treasure", "above_clouds", "fetch", "first_flight");

    private static ItemStack thing(String memory) {
        ItemStack stack = switch (memory) {
            case "elder" -> new ItemStack(Items.TURTLE_SCUTE);
            case "crossing" -> new ItemStack(Items.FEATHER);
            case "star" -> new ItemStack(Items.GLOWSTONE_DUST);
            case "goat_run" -> new ItemStack(Items.WOOL.pick(DyeColor.WHITE));
            case "lanterns" -> new ItemStack(Items.PAPER);
            case "haven_found" -> new ItemStack(Items.CORNFLOWER);
            case "isle" -> new ItemStack(ModBlocks.SKYSTONE.get());
            case "valley" -> new ItemStack(Items.GLOW_BERRIES);
            case "eye" -> new ItemStack(Items.POINTED_DRIPSTONE);
            case "breach" -> new ItemStack(Items.NAUTILUS_SHELL);
            case "lava_skim" -> new ItemStack(Items.BASALT);
            case "storm" -> new ItemStack(Items.CHARCOAL);
            case "caught" -> new ItemStack(Items.LEATHER_BOOTS);
            case "garland" -> new ItemStack(Items.PINK_PETALS);
            case "treasure" -> new ItemStack(Items.GOLD_NUGGET);
            case "above_clouds" -> new ItemStack(Items.SNOWBALL);
            case "fetch" -> new ItemStack(Items.STRING);
            default -> new ItemStack(Items.STICK);
        };
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable(WORDS + memory).withStyle(ChatFormatting.GRAY))));
        return stack;
    }

    private final DragonEntity d;
    /** Everything it has ever brought home. It doesn't go back for a second one, whatever became of the first. */
    private final Set<String> brought = new HashSet<>();
    /** Between one bed and the next. */
    private final List<Kept> packed = new ArrayList<>();
    /** The last night it saw to all this. */
    private long night = Long.MIN_VALUE;
    private @Nullable String inMouth;
    /** It had something in its mouth when the world was put away. */
    private boolean leftOver;
    private int puttingDown;
    private boolean nodded;

    Keepsakes(DragonEntity d) {
        this.d = d;
    }

    private static long nightOf(ServerLevel level) {
        return Math.floorDiv(level.getDefaultClockTime() - 12000L, 24000L);
    }

    private boolean keepsThings() {
        return this.d.isTame() && !this.d.isBaby() && this.d.getKeeper() == null && !this.d.isVisitor() && this.d.getOwnerReference() != null;
    }

    /** Server, now and then. On its way home for the night it has something with it, and you can see it has. */
    void tick(ServerLevel level) {
        if (this.puttingDown > 0) this.puttingDown--;
        if ((this.d.tickCount + this.d.getId()) % 20 != 0) return;
        if (this.leftOver) {
            this.leftOver = false;
            if (this.inMouth == null) this.empty();
        }
        boolean homeward = this.d.isHeadingHome() && DragonEntity.isNight(level) && !this.d.looksRound().sleepsOut();
        if (this.inMouth == null) {
            if (homeward) this.take(level);
        } else if (!homeward && this.puttingDown <= 0) {
            this.stop(); // something came up. Another night
        }
    }

    private boolean take(ServerLevel level) {
        if (this.night == nightOf(level) || !this.keepsThings() || !this.d.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) return false;
        RoostBlockEntity roost = this.roost(level);
        String next = roost == null ? null : this.next(roost);
        if (next == null) return false;
        this.inMouth = next;
        this.nodded = false;
        this.d.setItemSlot(EquipmentSlot.MAINHAND, thing(next));
        this.d.setDropChance(EquipmentSlot.MAINHAND, 0F); // it isn't lost, it just hasn't been brought yet
        return true;
    }

    void stop() {
        if (this.inMouth == null) return;
        this.inMouth = null;
        this.puttingDown = 0;
        this.empty();
    }

    private void empty() {
        this.d.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    private @Nullable RoostBlockEntity roost(ServerLevel level) {
        BlockPos at = this.d.getHomePos();
        return at != null && this.d.homeHere(level) && level.isLoaded(at) && level.getBlockEntity(at) instanceof RoostBlockEntity r && this.d.getUUID().equals(r.dragonId()) ? r : null;
    }

    private @Nullable String next(RoostBlockEntity roost) {
        for (String t : THINGS) {
            if (this.brought.contains(t) || !this.d.getStory().has(t)) continue;
            if (roost.kept().size() < MOST) return t;
            return THINGS.indexOf(t) < THINGS.indexOf(least(roost).memory()) ? t : null;
        }
        return null;
    }

    private static Kept least(RoostBlockEntity roost) {
        Kept least = roost.kept().getFirst();
        for (Kept k : roost.kept()) if (THINGS.indexOf(k.memory()) > THINGS.indexOf(least.memory())) least = k;
        return least;
    }

    // ================================================================ by the bed

    /** Standing at its bed with something in its mouth: down it goes, just so. True while it's at it, and bed can wait. */
    boolean putDown(ServerLevel level) {
        BlockPos bed = this.d.getHomePos();
        if (bed == null || !DragonEntity.isNight(level) || !bed.closerToCenterThan(this.d.position(), 5) || this.inMouth == null && !this.take(level)) return false;
        if (this.puttingDown <= 0) { // it stands there with it for a moment, in case you hadn't seen
            this.puttingDown = 66;
            return true;
        }
        if (this.puttingDown <= 44 && !this.nodded) {
            this.nodded = true;
            this.d.act("nuzzle");
        }
        if (this.puttingDown > 24) return true;
        RoostBlockEntity roost = this.roost(level);
        if (roost != null) {
            this.lay(level, roost, this.inMouth);
            this.d.playSound(ModSounds.PURR.get(), 0.5F, this.d.getVoicePitch());
        }
        this.stop();
        return false;
    }

    /** It's in for the night. If nobody saw it come, there may be something by the bed that wasn't there yesterday. */
    void home(ServerLevel level) {
        BlockPos bed = this.d.getHomePos();
        if (bed == null || !this.keepsThings() || !bed.closerToCenterThan(this.d.position(), 3)) {
            this.stop();
            return;
        }
        RoostBlockEntity roost = this.roost(level);
        if (roost == null) return;
        this.unpack(roost);
        long tonight = nightOf(level);
        if (this.night != tonight) {
            String next = this.inMouth != null ? this.inMouth : this.next(roost);
            if (next != null) this.lay(level, roost, next);
            this.gather(level, roost);
            this.night = tonight;
        }
        this.stop();
    }

    private void lay(ServerLevel level, RoostBlockEntity roost, String memory) {
        this.night = nightOf(level);
        if (!this.brought.add(memory)) return;
        if (roost.kept().size() >= MOST) {
            Kept least = least(roost);
            roost.kept().remove(least);
            BlockPos p = roost.getBlockPos();
            ItemEntity off = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5, least.item().copy());
            off.setDefaultPickUpDelay();
            level.addFreshEntity(off);
        }
        roost.lay(new Kept(memory, thing(memory)), this.d);
        this.say(level, roost);
    }

    /** One word about it, the first time any of them does this. After that you'll see for yourself. */
    private void say(ServerLevel level, RoostBlockEntity roost) {
        if (this.d.getOwner() instanceof ServerPlayer p && p.level() == level && roost.getBlockPos().closerToCenterThan(p.position(), 32) && Journey.once(p, "keepsake")) {
            p.sendOverlayMessage(Component.translatable("keeps.skyborne.first", this.d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    /** Its own things, lying about near the bed because somebody moved it, or because you gave them back. */
    private void gather(ServerLevel level, RoostBlockEntity roost) {
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(roost.getBlockPos()).inflate(8, 4, 8), i -> i.isAlive() && i.onGround())) {
            String from = from(e.getItem());
            if (from == null || !this.brought.contains(from) || roost.kept().size() >= MOST || roost.kept().stream().anyMatch(k -> k.memory().equals(from))) continue;
            roost.lay(new Kept(from, e.getItem().copyWithCount(1)), this.d);
            ItemStack rest = e.getItem().copy();
            rest.shrink(1);
            if (rest.isEmpty()) e.discard();
            else e.setItem(rest);
        }
    }

    static @Nullable String from(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null || lore.lines().isEmpty() || !(lore.lines().getFirst().getContents() instanceof TranslatableContents t) || !t.getKey().startsWith(WORDS)) return null;
        String memory = t.getKey().substring(WORDS.length());
        return THINGS.contains(memory) ? memory : null;
    }

    // ================================================================ moving house

    /** It's leaving this bed, and what's round it is its own. */
    public void pack(RoostBlockEntity roost) {
        if (roost.kept().isEmpty()) return;
        this.packed.addAll(roost.kept());
        roost.kept().clear();
        roost.show();
    }

    /** And out it all comes again, before it has so much as lain down. */
    public void unpack(RoostBlockEntity roost) {
        for (Kept k : this.packed) if (roost.kept().size() < MOST) roost.lay(k, this.d);
        this.packed.clear();
    }

    // ================================================================ saving

    void save(ValueOutput output) {
        if (!this.brought.isEmpty()) {
            var list = output.list("Brought", Codec.STRING);
            for (String s : this.brought) list.add(s);
            output.putLong("BroughtNight", this.night);
        }
        if (!this.packed.isEmpty()) {
            var list = output.list("PackedThings", Kept.CODEC);
            for (Kept k : this.packed) list.add(k);
        }
        output.putBoolean("BringingThing", this.inMouth != null || this.leftOver);
    }

    void load(ValueInput input) {
        this.brought.clear();
        for (String s : input.listOrEmpty("Brought", Codec.STRING)) this.brought.add(s);
        this.night = input.getLongOr("BroughtNight", Long.MIN_VALUE);
        this.packed.clear();
        for (Kept k : input.listOrEmpty("PackedThings", Kept.CODEC)) this.packed.add(k);
        this.leftOver = input.getBooleanOr("BringingThing", false);
    }
}
