package dev.skyborne.progress;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.Personality;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.world.TrappingsFeature;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * How far someone's own story has come: the dragons they cut loose, whether they have found the Hollow, and what they did
 * there. Kept with the player, through death. Nothing here is ever shown as a number; other parts of the mod ask it
 * questions ("has this person ever freed a dragon?") and behave differently because of the answer.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Journey {
    private static final String ROOT = "skyborne_journey", FREED = "freed", HOLLOW = "hollow", TYRANT = "tyrant";
    /** About eight minutes between setting a dragon free and seeing it again. */
    private static final int AWAY = 20 * 60 * 8;

    private Journey() {}

    private static CompoundTag root(Player p) {
        CompoundTag persisted = p.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
        CompoundTag root = persisted.getCompoundOrEmpty(ROOT);
        persisted.put(ROOT, root); // getCompoundOrEmpty may hand back a fresh tag, so put both back where they belong
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        return root;
    }

    public static int freed(Player p) {
        return root(p).getListOrEmpty(FREED).size();
    }

    public static boolean foundHollow(Player p) {
        return root(p).getBooleanOr(HOLLOW, false);
    }

    public static boolean beatTyrant(Player p) {
        return root(p).getBooleanOr(TYRANT, false);
    }

    public static void markHollow(Player p) {
        root(p).putBoolean(HOLLOW, true);
    }

    public static void markTyrant(Player p) {
        root(p).putBoolean(TYRANT, true);
    }

    /** Where in this story someone is: 0 has no dragon yet, 1 flies, 2 has freed one, 3 has seen the Hollow, 4 has ended it. */
    public static int stage(Player p) {
        if (beatTyrant(p)) return 4;
        if (foundHollow(p)) return 3;
        if (freed(p) > 0) return 2;
        return hasFlown(p) ? 1 : 0;
    }

    public static void markFlown(Player p) {
        root(p).putBoolean("flown", true);
    }

    public static boolean hasFlown(Player p) {
        return root(p).getBooleanOr("flown", false);
    }

    /** Where to come out again: where you were when you went in. */
    public record Return(ResourceKey<Level> dimension, Vec3 pos, float yaw) {}

    public static void setReturn(Player p, ResourceKey<Level> dimension, Vec3 pos, float yaw) {
        CompoundTag t = new CompoundTag();
        t.putString("dim", dimension.identifier().toString());
        t.putDouble("x", pos.x);
        t.putDouble("y", pos.y);
        t.putDouble("z", pos.z);
        t.putFloat("yaw", yaw);
        root(p).put("return", t);
    }

    public static Return getReturn(ServerPlayer p) {
        CompoundTag t = root(p).getCompoundOrEmpty("return");
        Identifier id = Identifier.tryParse(t.getStringOr("dim", "minecraft:overworld"));
        ResourceKey<Level> dim = id == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, id);
        BlockPos spawn = p.level().getServer().overworld().getRespawnData().pos();
        return new Return(dim, new Vec3(t.getDoubleOr("x", spawn.getX() + 0.5), t.getDoubleOr("y", 200), t.getDoubleOr("z", spawn.getZ() + 0.5)), t.getFloatOr("yaw", 0F));
    }

    /** True the first time it is asked about something, and never again. */
    public static boolean once(Player p, String what) {
        CompoundTag root = root(p);
        if (root.getBooleanOr("once_" + what, false)) return false;
        root.putBoolean("once_" + what, true);
        return true;
    }

    /** Whether {@link #once} has already been used up. */
    public static boolean did(Player p, String what) {
        return root(p).getBooleanOr("once_" + what, false);
    }

    /** Everything {@link #once} has been used up for that starts like this. */
    public static java.util.List<String> all(Player p, String start) {
        return root(p).keySet().stream().filter(k -> k.startsWith("once_" + start)).map(k -> k.substring(5)).toList();
    }

    /** Keep a few words about something, and when it was. */
    public static void note(Player p, String what, String words) {
        CompoundTag root = root(p);
        root.putString("note_" + what, words);
        root.putLong("noted_" + what, p.level().getGameTime());
    }

    /** What was kept, or nothing. */
    public static String noted(Player p, String what) {
        return root(p).getStringOr("note_" + what, "");
    }

    /** How many ticks ago that was. */
    public static long sinceNoted(Player p, String what) {
        return p.level().getGameTime() - root(p).getLongOr("noted_" + what, 0L);
    }

    /** Which day it is by the sun, so that a night slept through counts. In the Hollow too, where you can't see it. */
    public static long day(Level level) {
        return Math.floorDiv(level.getOverworldClockTime(), 24000L) + 1;
    }

    /** True once a day. Where the sun stands still, once in as long as a day would have been. */
    public static boolean today(Player p, String what) {
        CompoundTag root = root(p);
        long day = day(p.level()), now = p.level().getGameTime();
        if (root.getLongOr("day_" + what, 0L) == day && now - root.getLongOr("dayat_" + what, 0L) < 24000L) return false;
        root.putLong("day_" + what, day);
        root.putLong("dayat_" + what, now);
        return true;
    }

    /** Remember a dragon this player cut loose, so that it can come back one day. */
    public static void remember(Player p, DragonEntity d) {
        CompoundTag t = new CompoundTag();
        t.putString("species", d.getSpecies().id);
        t.putInt("genes", d.getGenes());
        t.putInt("nature", d.getPersonality().ordinal());
        t.putLong("since", d.level().getGameTime());
        CompoundTag root = root(p);
        ListTag list = root.getListOrEmpty(FREED);
        list.add(t);
        root.put(FREED, list);
    }

    /** Make a dragon this player once freed: number {@code i}, wrapping around. Not yet in the world. */
    public static @org.jspecify.annotations.Nullable DragonEntity recall(ServerLevel level, Player p, int i) {
        ListTag list = root(p).getListOrEmpty(FREED);
        if (list.isEmpty()) return null;
        CompoundTag t = list.getCompoundOrEmpty(Math.floorMod(i, list.size()));
        DragonEntity d = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        if (d == null) return null;
        String id = t.getStringOr("species", "");
        for (DragonSpecies sp : DragonSpecies.values()) if (sp.id.equals(id)) d.setSpecies(sp);
        d.setGenes(t.getIntOr("genes", 0));
        d.setPersonality(Personality.byId(t.getIntOr("nature", 0)));
        return d;
    }

    /**
     * How it begins. A few minutes into a new world, in daylight, something cries out close by, and there really is something
     * there. It only happens once, and only to people who haven't met a dragon yet. Where there's no good place for it, it
     * looks a little further every time.
     */
    private static boolean beginning(ServerLevel level, ServerPlayer p) {
        CompoundTag root = root(p);
        if (root.getBooleanOr("begun", false) || p.tickCount < 20 * 150 || !p.onGround() || stage(p) > 0) return false;
        RandomSource r = level.getRandom();
        int missed = Math.min(8, root.getIntOr("missed", 0));
        double near = 52 - missed * 1.5, wide = 34 + missed * 6.5;
        for (int i = 0; i < 24; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = near + r.nextDouble() * wide;
            int x = p.getBlockX() + (int) (Math.cos(a) * d), z = p.getBlockZ() + (int) (Math.sin(a) * d);
            if (!level.isPositionEntityTicking(new BlockPos(x, p.getBlockY(), z))) continue;
            BlockPos at = new BlockPos(x, TrappingsFeature.ground(level, x, z), z);
            if (Math.abs(at.getY() - p.getBlockY()) > 24 + missed * 4 || !wild(level, at)) continue;
            root.putBoolean("begun", true);
            root.remove("missed");
            TrappingsFeature.build(level, r, at, "snare", null);
            Vec3 from = p.position().add(new Vec3(x - p.getX(), 0, z - p.getZ()).normalize().scale(20));
            level.playSound(null, from.x, p.getY() + 6, from.z, dev.skyborne.registry.ModSounds.HURT.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 3.0F, 0.75F);
            p.sendSystemMessage(Component.translatable("journey.skyborne.cry", HavenFolkEntity.way(x - p.getX(), z - p.getZ())).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return true;
        }
        root.putInt("missed", missed + 1);
        return false;
    }

    /** How steep it may be, from the middle to the edge. */
    private static final int SLOPE = 3;

    /** Nothing there that somebody might have built: only what grows, on only what lies there by itself. */
    private static boolean wild(ServerLevel level, BlockPos at) {
        // the ground first: that's only five looks, and it rules out most places that won't do
        int wet = 0;
        for (int[] c : new int[][] {{0, 0}, {-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) {
            int x = at.getX() + c[0], z = at.getZ() + c[1], y = TrappingsFeature.ground(level, x, z);
            BlockState s = level.getBlockState(new BlockPos(x, y - 1, z));
            if (Math.abs(y - at.getY()) > SLOPE) return false;
            // a corner of it may hang over the water: the edge of a beach, or a pool in a swamp
            boolean water = c[0] != 0 && y <= at.getY() && s.getFluidState().is(FluidTags.WATER);
            if (water ? ++wet > 2 : !lies(s)) return false;
        }
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-6, -1, -6), at.offset(6, 6, 6))) {
            int dx = b.getX() - at.getX(), dy = b.getY() - at.getY(), dz = b.getZ() - at.getZ();
            if (dx * dx + dz * dz > 40) continue;
            BlockState s = level.getBlockState(b);
            if (dy < 0 ? s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND) : !s.getFluidState().isEmpty() || !grows(s) && !(dy <= SLOPE && lies(s))) return false;
        }
        return true;
    }

    /** What the land is made of, from the beach to the mountains, where nobody has been at it. */
    private static boolean lies(BlockState s) {
        return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.SNOW) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.BADLANDS_TERRACOTTA) || s.is(Blocks.GRAVEL) || s.is(Blocks.CALCITE);
    }

    /** What stands on it by itself. Not what people grow in rows: cane, cactus, melons. */
    private static boolean grows(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.FLOWERS) || s.is(BlockTags.REPLACEABLE_BY_MUSHROOMS)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.LILY_PAD) || s.is(Blocks.COCOA) || s.is(Blocks.BEE_NEST);
    }

    /** You were busy. It'll come round again. */
    public static void notToday(Player p, int i) {
        CompoundTag t = root(p).getListOrEmpty(FREED).getCompoundOrEmpty(i);
        t.putBoolean("back", false);
        t.putLong("since", p.level().getGameTime());
    }

    /** Whether that one has been back since. */
    public static boolean cameBack(Player p, int i) {
        return root(p).getListOrEmpty(FREED).getCompoundOrEmpty(i).getBooleanOr("back", false);
    }

    /** It lives with you now. Nobody can come back twice. */
    public static void settled(Player p, int i) {
        ListTag list = root(p).getListOrEmpty(FREED);
        if (i >= 0 && i < list.size()) list.getCompoundOrEmpty(i).putBoolean("settled", true);
    }

    public static boolean hasSettled(Player p, int i) {
        return root(p).getListOrEmpty(FREED).getCompoundOrEmpty(i).getBooleanOr("settled", false);
    }

    /** As if it had never come up. For testing. */
    public static void forget(Player p, String what) {
        for (String as : new String[] {"once_", "note_", "noted_", "day_", "dayat_"}) root(p).remove(as + what);
    }

    /** Which dragon is with you, and where it was last. */
    public static CompoundTag companion(Player p) {
        CompoundTag root = root(p), t = root.getCompoundOrEmpty("companion");
        root.put("companion", t);
        return t;
    }

    /** Some of them come back. In daylight, when you're standing under open sky and not already flying. */
    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % 200 != 0) return;
        if (!level.isBrightOutside() || level.isThundering()) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isPassenger() || p.isInWater()) continue;
            // you hear it well enough from under the trees. The ones that come back need to see you
            if (level.getBrightness(LightLayer.SKY, p.blockPosition()) > 7 && beginning(level, p)) return;
            if (!level.canSeeSky(p.blockPosition())) continue;
            ListTag list = root(p).getListOrEmpty(FREED);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag t = list.getCompoundOrEmpty(i);
                if (t.getBooleanOr("back", false) || level.getGameTime() - t.getLongOr("since", 0L) < AWAY || level.getRandom().nextInt(4) != 0) continue;
                if (dev.skyborne.entity.SpareNest.sleptHere(p, i)) continue;
                DragonEntity d = recall(level, p, i);
                if (d == null) return;
                t.putBoolean("back", true);
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                Vec3 at = p.position().add(Math.cos(a) * 46, 34, Math.sin(a) * 46);
                d.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(a) + 90F, 0F);
                d.setServerFlight(true, dev.skyborne.flight.FlightPose.GLIDE);
                d.returnTo(p, i);
                level.addFreshEntity(d);
                if (!d.yourName().back(p, i)) d.playSound(d.callSound(), 5.0F, d.getVoicePitch()); // it's nearly sixty blocks off
                p.sendSystemMessage(Component.translatable("journey.skyborne.returns").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                return;
            }
        }
    }

    /** Whoever was further along than their recipe book when the book learned about dragons gets the pages they missed. */
    @SubscribeEvent
    static void onJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        for (AdvancementHolder a : p.level().getServer().getAdvancements().getAllAdvancements()) {
            if (!a.id().getNamespace().equals(Skyborne.MODID) || a.value().rewards().recipes().isEmpty()) continue;
            if (p.getAdvancements().getOrStartProgress(a).isDone()) p.awardRecipesByKey(a.value().rewards().recipes());
        }
    }
}
