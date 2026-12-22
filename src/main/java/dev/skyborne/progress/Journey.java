package dev.skyborne.progress;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.HavenFolkEntity;
import dev.skyborne.entity.Personality;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.world.TrappingsFeature;
import net.minecraft.ChatFormatting;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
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

    /** True once a day. */
    public static boolean today(Player p, String what) {
        CompoundTag root = root(p);
        long day = p.level().getGameTime() / 24000L + 1;
        if (root.getLongOr("day_" + what, 0L) == day) return false;
        root.putLong("day_" + what, day);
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
     * there. It only happens once, and only to people who haven't met a dragon yet.
     */
    private static boolean beginning(ServerLevel level, ServerPlayer p) {
        CompoundTag root = root(p);
        if (root.getBooleanOr("begun", false) || p.tickCount < 20 * 150 || !p.onGround() || stage(p) > 0) return false;
        RandomSource r = level.getRandom();
        for (int i = 0; i < 24; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 52 + r.nextDouble() * 34;
            int x = p.getBlockX() + (int) (Math.cos(a) * d), z = p.getBlockZ() + (int) (Math.sin(a) * d);
            if (!level.isPositionEntityTicking(new BlockPos(x, p.getBlockY(), z))) continue;
            BlockPos at = new BlockPos(x, TrappingsFeature.ground(level, x, z), z);
            if (Math.abs(at.getY() - p.getBlockY()) > 24 || !wild(level, at)) continue;
            root.putBoolean("begun", true);
            TrappingsFeature.build(level, r, at, "snare", null);
            Vec3 from = p.position().add(new Vec3(x - p.getX(), 0, z - p.getZ()).normalize().scale(20));
            level.playSound(null, from.x, p.getY() + 6, from.z, dev.skyborne.registry.ModSounds.HURT.get(), net.minecraft.sounds.SoundSource.NEUTRAL, 3.0F, 0.75F);
            p.sendSystemMessage(Component.translatable("journey.skyborne.cry", HavenFolkEntity.way(x - p.getX(), z - p.getZ())).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return true;
        }
        return false;
    }

    /** Nothing there that somebody might have built: only what grows, on only what lies there by itself. */
    private static boolean wild(ServerLevel level, BlockPos at) {
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-6, 0, -6), at.offset(6, 6, 6))) {
            var s = level.getBlockState(b);
            if (!s.isAir() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.DIRT) && !s.is(BlockTags.FLOWERS) || !s.getFluidState().isEmpty()) return false;
        }
        for (int[] c : new int[][] {{0, 0}, {-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) {
            int x = at.getX() + c[0], z = at.getZ() + c[1], y = TrappingsFeature.ground(level, x, z);
            var s = level.getBlockState(new BlockPos(x, y - 1, z));
            if (!s.is(BlockTags.DIRT) && !s.is(BlockTags.SAND) && !s.is(BlockTags.SNOW) && !s.is(BlockTags.BASE_STONE_OVERWORLD) && !s.is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) && !s.is(net.minecraft.world.level.block.Blocks.GRAVEL)) return false;
            if (Math.abs(y - at.getY()) > 3) return false;
        }
        return true;
    }

    /** Some of them come back. In daylight, when you're standing under open sky and not already flying. */
    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || level.getGameTime() % 200 != 0) return;
        if (!level.isBrightOutside() || level.isThundering()) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isPassenger() || p.isInWater() || !level.canSeeSky(p.blockPosition())) continue;
            if (beginning(level, p)) return;
            ListTag list = root(p).getListOrEmpty(FREED);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag t = list.getCompoundOrEmpty(i);
                if (t.getBooleanOr("back", false) || level.getGameTime() - t.getLongOr("since", 0L) < AWAY || level.getRandom().nextInt(4) != 0) continue;
                DragonEntity d = recall(level, p, i);
                if (d == null) return;
                t.putBoolean("back", true);
                double a = level.getRandom().nextDouble() * Math.PI * 2;
                Vec3 at = p.position().add(Math.cos(a) * 46, 34, Math.sin(a) * 46);
                d.snapTo(at.x, at.y, at.z, (float) Math.toDegrees(a) + 90F, 0F);
                d.setServerFlight(true, dev.skyborne.flight.FlightPose.GLIDE);
                d.returnTo(p);
                level.addFreshEntity(d);
                d.playSound(d.callSound(), 3.0F, d.getVoicePitch());
                p.sendSystemMessage(Component.translatable("journey.skyborne.returns").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                return;
            }
        }
    }
}
