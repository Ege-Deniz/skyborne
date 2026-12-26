package dev.skyborne.haven;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.Memory;
import dev.skyborne.progress.Journey;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Give Pip a sheet of paper with your dragon standing there, and he draws the two of you: whatever happened to you last that he
 * hasn't drawn yet, or just the two of you, if nothing did. What you get is an ordinary map that nothing will ever draw over
 * again, so it goes in a frame like any other, and everybody can see it. What it looks like is up to {@link Crayons}.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class PipDraws {
    /** How long it takes him, with his tongue out, and when he holds it up to have a look at it. */
    private static final int LONG = 130, LOOK = 24;
    private static final double NEAR = 14;
    private static final String DRAWN = "skyborne_drawn";

    private record Job(ServerLevel level, UUID player, UUID dragon, Vec3 ground, ItemStack picture, Component line, long until) {}

    /** By which Pip it is. There can be two, with a guest at a goat run. */
    private static final Map<UUID, Job> JOBS = new HashMap<>();

    private PipDraws() {}

    public static void forget() {
        JOBS.clear();
    }

    /** Server: somebody's holding something out to him. True if it was paper. */
    public static boolean paper(HavenFolkEntity pip, ServerLevel level, Player player) {
        ItemStack stack = player.getMainHandItem();
        if (!stack.is(Items.PAPER) || !(player instanceof ServerPlayer p) || pip.isPassenger()) return false;
        if (JOBS.containsKey(pip.getUUID())) return true; // shh
        DragonEntity d = yours(level, pip.position(), p, NEAR);
        if (d == null) {
            if (!pip.isTalking()) pip.tell(p, Component.translatable("pip.skyborne.nobody"), 30, true);
            return true;
        }
        if (!Journey.today(p, "pip_drew") && !Journey.today(p, "pip_drew_again")) {
            if (!pip.isTalking()) pip.tell(p, Component.translatable("pip.skyborne.tomorrow"), 30, true);
            return true;
        }
        if (!p.hasInfiniteMaterials()) stack.shrink(1);
        Crayons.Scene scene = choose(d);
        RandomSource r = pip.getRandom();
        ItemStack picture = picture(level, d, p, scene, r.nextLong());
        JOBS.put(pip.getUUID(), new Job(level, p.getUUID(), d.getUUID(), pip.position().lerp(d.position(), 0.35), picture, line(d, scene, r), level.getGameTime() + LONG));
        pip.tell(p, Component.translatable("pip.skyborne.start." + r.nextInt(3)), LONG + 10, false);
        pip.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.PAPER));
        pip.setPose(Pose.CROUCHING);
        d.sitFor(pip.getEyePosition(), p);
        return true;
    }

    private static @Nullable DragonEntity yours(ServerLevel level, Vec3 at, Player p, double r) {
        DragonEntity best = null;
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, net.minecraft.world.phys.AABB.ofSize(at, r * 2, r * 2, r * 2), d -> d.isAlive() && d.isOwnedBy(p))) {
            if (best == null || d.distanceToSqr(at) < best.distanceToSqr(at)) best = d;
        }
        return best;
    }

    // ================================================================ what to draw

    /** The newest thing that makes a picture and hasn't been one. */
    private static Crayons.Scene choose(DragonEntity d) {
        List<Memory> all = d.getStory().all();
        CompoundTag drawn = d.getPersistentData().getCompoundOrEmpty(DRAWN);
        for (int i = all.size() - 1; i >= 0; i--) {
            Memory m = all.get(i);
            Crayons.Scene s = scene(m.key());
            if (s == null || drawn.getIntOr(s.id, Integer.MIN_VALUE) >= m.day()) continue;
            drawn.putInt(s.id, m.day());
            d.getPersistentData().put(DRAWN, drawn);
            return s;
        }
        return Crayons.Scene.STANDING;
    }

    private static Crayons.@Nullable Scene scene(String memory) {
        if (memory.startsWith("passenger_")) return Crayons.Scene.RIDING;
        return switch (memory) {
            case "caught", "caught_unasked", "leap" -> Crayons.Scene.FALLING;
            case "lanterns" -> Crayons.Scene.LANTERNS;
            case "goat_run" -> Crayons.Scene.GOAT;
            case "elder", "old_friend", "seen_her", "three_notes" -> Crayons.Scene.FOOT;
            case "first_flight", "above_clouds", "crossing", "let_go", "showed_flock", "eye", "rising_air", "needles" -> Crayons.Scene.RIDING;
            case "storm" -> Crayons.Scene.STORM;
            case "wing", "came_over" -> Crayons.Scene.RAIN;
            case "night" -> Crayons.Scene.NIGHT;
            case "starlit" -> Crayons.Scene.SHINING;
            case "star" -> Crayons.Scene.STAR;
            case "fought" -> Crayons.Scene.FIGHT;
            case "treasure", "work_duneskate" -> Crayons.Scene.GOLD;
            case "egg" -> Crayons.Scene.EGG;
            case "fetch" -> Crayons.Scene.BALL;
            case "on_head", "too_big" -> Crayons.Scene.ON_HEAD;
            case "isle", "showed_isle" -> Crayons.Scene.ISLE;
            case "home" -> Crayons.Scene.HOME;
            default -> null;
        };
    }

    /** What he says it is. If it's the two of you standing there, he has something to say about the dragon. */
    private static Component line(DragonEntity d, Crayons.Scene scene, RandomSource r) {
        String what = scene != Crayons.Scene.STANDING ? "it." + scene.id : r.nextInt(2) == 0 ? "it.standing." + r.nextInt(3) : "kind." + d.getSpecies().id;
        MutableComponent c = Component.translatable("pip.skyborne." + what, d.getDisplayName());
        if (Crayons.runsOut(d.getSpecies().ordinal(), d.getCoat())) c.append(" ").append(Component.translatable("pip.skyborne.blue"));
        return c;
    }

    /** One finished drawing, as something you can hold. */
    private static ItemStack picture(ServerLevel level, DragonEntity d, ServerPlayer p, Crayons.Scene scene, long seed) {
        Crayons.Sitters who = new Crayons.Sitters(p.getPlainTextName(), p.getUUID().hashCode() >>> 1, !p.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),
                d.getPlainTextName(), d.getSpecies().ordinal(), d.getCoat(), d.isBaby());
        MapItemSavedData map = MapItemSavedData.createFresh(0, 0, (byte) 0, false, false, level.dimension());
        System.arraycopy(Crayons.draw(who, scene, seed), 0, map.colors, 0, map.colors.length);
        MapId id = level.getFreeMapId();
        level.setMapData(id, map.locked()); // so that no hillside is ever drawn over the top of it
        ItemStack stack = new ItemStack(Items.FILLED_MAP);
        stack.set(DataComponents.MAP_ID, id);
        stack.set(DataComponents.ITEM_NAME, Component.translatable("pip.skyborne.picture", d.getDisplayName()));
        return stack;
    }

    // ================================================================ drawing it

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (JOBS.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        for (Iterator<Map.Entry<UUID, Job>> it = JOBS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Job> e = it.next();
            Job job = e.getValue();
            if (job.level != level) continue;
            if (!(level.getEntity(e.getKey()) instanceof HavenFolkEntity pip) || !pip.isAlive()) {
                it.remove();
                continue;
            }
            long left = job.until - level.getGameTime();
            if (left > 0) scribble(pip, level, job, left);
            else {
                it.remove();
                done(pip, level, job);
            }
        }
    }

    private static void scribble(HavenFolkEntity pip, ServerLevel level, Job job, long left) {
        boolean up = left % 40 < 13;
        if (left > LOOK && up && level.getEntity(job.dragon) instanceof DragonEntity d) pip.getLookControl().setLookAt(d, 30F, 40F);
        else pip.getLookControl().setLookAt(job.ground.x, job.ground.y, job.ground.z, 30F, 60F);
        if (left == LOOK) {
            pip.setPose(Pose.STANDING);
            pip.setItemSlot(EquipmentSlot.MAINHAND, job.picture.copy());
            pip.playSound(SoundEvents.BOOK_PAGE_TURN, 0.6F, 1.1F);
        }
        if (left <= LOOK || up || left % 7 != 0) return;
        pip.playSound(SoundEvents.BRUSH_GENERIC, 0.3F, 1.5F + pip.getRandom().nextFloat() * 0.3F);
        if (left % 14 == 0) pip.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
    }

    private static void done(HavenFolkEntity pip, ServerLevel level, Job job) {
        putAway(pip);
        // gone already? Then it's on the grass where you were standing, more or less
        if (!(level.getPlayerByUUID(job.player) instanceof ServerPlayer p) || p.distanceToSqr(pip) > 24 * 24) {
            pip.spawnAtLocation(level, job.picture);
            return;
        }
        pip.tell(p, job.line, 50, true);
        pip.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        if (!p.getInventory().add(job.picture)) pip.spawnAtLocation(level, job.picture);
        pip.playSound(SoundEvents.ITEM_PICKUP, 0.5F, 0.9F);
    }

    private static void putAway(HavenFolkEntity pip) {
        pip.setPose(Pose.STANDING);
        pip.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    /** The game was closed while he was at it. He's put it away since. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && !event.getLevel().isClientSide() && event.getEntity() instanceof HavenFolkEntity pip
                && pip.who() == HavenFolkEntity.Who.PIP && !pip.getMainHandItem().isEmpty()) putAway(pip);
    }

    // ================================================================ for having a look

    /** For testing: a drawing of your nearest dragon, now, with this going on in it; or one of everything. */
    public static boolean tryOut(ServerLevel level, ServerPlayer p, String what) {
        DragonEntity d = yours(level, p.position(), p, 32);
        if (d == null) return false;
        boolean any = false;
        for (Crayons.Scene s : Crayons.Scene.values()) {
            if (!what.equals("all") && !what.equals(s.id)) continue;
            ItemStack stack = picture(level, d, p, s, level.getRandom().nextLong());
            if (!p.getInventory().add(stack)) p.spawnAtLocation(level, stack);
            p.sendSystemMessage(line(d, s, level.getRandom()));
            any = true;
        }
        return any;
    }
}
