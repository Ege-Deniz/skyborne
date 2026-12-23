package dev.skyborne.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import dev.skyborne.Skyborne;
import dev.skyborne.block.HollowCrystalBlock;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.entity.SkyGateEntity;
import dev.skyborne.entity.TyrantEntity;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModBlocks;
import dev.skyborne.registry.ModEntities;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** What happens in the Hollow: how you get there and back, who lives there, and what changes when it's over. */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class HollowRealm {
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath(Skyborne.MODID, "the_hollow"));
    /** Rows of the crystal that wake up each tick once the light comes back. */
    private static final double CLIMB = 0.35;

    /** Whether the giant has been set free, and how far the light has climbed since. */
    public static final class State extends SavedData {
        static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.BOOL.optionalFieldOf("free", false).forGetter(s -> s.free),
                Codec.DOUBLE.optionalFieldOf("light", 0.0).forGetter(s -> s.light)).apply(i, State::new));
        static final SavedDataType<State> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "hollow"), () -> new State(false, 0), CODEC);
        private boolean free;
        private double light;

        State(boolean free, double light) {
            this.free = free;
            this.light = light;
        }
    }

    private static boolean travelling;

    private HollowRealm() {}

    /** True while people are being moved between here and there, which takes them off their dragons for an instant. */
    public static boolean isTravelling() {
        return travelling;
    }

    public static State state(ServerLevel hollow) {
        return hollow.getDataStorage().computeIfAbsent(State.TYPE);
    }

    public static boolean isFree(ServerLevel hollow) {
        return state(hollow).free;
    }

    /** People who got here after the end of it, and since when. */
    private static final Map<UUID, Long> LATE = new HashMap<>();
    /** Half a minute to look round first. */
    private static final int LOOK_ROUND = 20 * 30;

    static void forget() {
        LATE.clear();
    }

    /** The last chain is off. */
    public static void setFree(ServerLevel hollow) {
        State s = state(hollow);
        s.free = true;
        s.light = Math.max(s.light, 1);
        s.setDirty();
    }

    // ================================================================ there and back

    /** Take someone, whatever they are riding and whoever is flying with them, to the Hollow; or home again. */
    public static void travel(ServerPlayer player) {
        if (player.level().dimension() == KEY) home(player);
        else enter(player);
    }

    private static void enter(ServerPlayer player) {
        ServerLevel from = player.level(), hollow = from.getServer().getLevel(KEY);
        if (hollow == null) return;
        boolean riding = player.getVehicle() instanceof DragonEntity;
        Vec3 at = riding ? new Vec3(0.5, 96, 128) : new Vec3(0.5, Hollow.GATE_Y + 1, Hollow.GATE_Z + 4);
        List<ServerPlayer> crew = player.getRootVehicle().getSelfAndPassengers().filter(e -> e instanceof ServerPlayer).map(e -> (ServerPlayer) e).toList();
        for (ServerPlayer p : crew) Journey.setReturn(p, from.dimension(), player.position(), player.getYRot());
        move(player, hollow, at, 180F, riding);
        for (ServerPlayer p : crew) {
            if (!Journey.foundHollow(p)) {
                Journey.markHollow(p);
                p.sendSystemMessage(Component.translatable(isFree(hollow) ? "journey.skyborne.hollow_free" : "journey.skyborne.hollow").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
            Achievements.grant(p, "the_hollow");
        }
    }

    private static void home(ServerPlayer player) {
        var back = Journey.getReturn(player);
        ServerLevel level = player.level().getServer().getLevel(back.dimension());
        if (level == null || level.dimension() == KEY) level = player.level().getServer().overworld();
        Vec3 at = back.pos();
        boolean riding = player.getVehicle() instanceof DragonEntity;
        if (!riding) { // on foot you come out on the ground, wherever it was you left the sky
            int y = level.getChunk(BlockPos.containing(at)).getHeight(Heightmap.Types.MOTION_BLOCKING, (int) at.x & 15, (int) at.z & 15) + 1;
            at = new Vec3(at.x, Math.min(at.y, y), at.z);
        }
        else at = at.add(Vec3.directionFromRotation(0, back.yaw()).scale(20)); // out on the far side of where you went in
        move(player, level, at, back.yaw(), riding);
    }

    private static void move(ServerPlayer player, ServerLevel to, Vec3 at, float yaw, boolean riding) {
        ServerLevel from = player.level();
        Vec3 dir = Vec3.directionFromRotation(0, yaw);
        List<DragonEntity> wing = riding ? from.getEntitiesOfClass(DragonEntity.class, player.getBoundingBox().inflate(48), d -> d.isInFormationWith(player)) : List.of();
        Entity root = riding ? player.getVehicle() : player;
        root.getSelfAndPassengers().forEach(e -> e.setPortalCooldown(80));
        travelling = true;
        try {
            moveAll(root, wing, to, at, yaw, riding, dir);
        } finally {
            travelling = false;
        }
        to.playSound(null, at.x, at.y, at.z, dev.skyborne.registry.ModSounds.GATE.get(), net.minecraft.sounds.SoundSource.AMBIENT, 2.0F, 1.1F);
    }

    private static void moveAll(Entity root, List<DragonEntity> wing, ServerLevel to, Vec3 at, float yaw, boolean riding, Vec3 dir) {
        to.getChunk(BlockPos.containing(at)); // have the ground there before anyone needs it
        Vec3 speed = riding ? dir.scale(0.9) : Vec3.ZERO;
        root.teleport(new TeleportTransition(to, at, speed, yaw, 0F, Set.of(), arrived -> {
            if (arrived instanceof DragonEntity d) d.setServerFlight(true, FlightPose.GLIDE);
        }));
        int i = 0;
        for (DragonEntity d : wing) {
            Vec3 beside = at.add(new Vec3(-dir.z, 0, dir.x).scale(i % 2 == 0 ? 7 + i * 2 : -5 - i * 2)).subtract(dir.scale(6 + i));
            d.teleport(new TeleportTransition(to, beside, speed, yaw, 0F, Set.of(), arrived -> {
                if (arrived instanceof DragonEntity x) x.setServerFlight(true, FlightPose.GLIDE);
            }));
            i++;
        }
    }

    // ================================================================ life down there

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != KEY || level.players().isEmpty()) return;
        State s = state(level);
        if (s.free && s.light > 0 && s.light < 240) climb(level, s);
        if (level.getGameTime() % 5 != 0) return;
        // up the light and out
        for (ServerPlayer p : List.copyOf(level.players())) {
            if (p.getY() > 232 && !p.isOnPortalCooldown() && Math.hypot(p.getX() - Hollow.SHAFT_X, p.getZ() - Hollow.SHAFT_Z) < 24
                    && !(p.getVehicle() instanceof DragonEntity d && d.getControllingPassenger() != p)) home(p);
        }
        if (level.getGameTime() % 40 != 0) return;
        // the way home
        BlockPos arch = new BlockPos(0, Hollow.ARCH_Y, Hollow.ARCH_Z);
        if (level.isPositionEntityTicking(arch) && level.getEntitiesOfClass(SkyGateEntity.class, new AABB(arch).inflate(4)).isEmpty()) {
            SkyGateEntity.open(level, new Vec3(0.5, Hollow.ARCH_Y + 0.5, Hollow.ARCH_Z + 0.5), 180F, 0, 7F);
        }
        // the one who sleeps
        BlockPos lair = new BlockPos(Hollow.LAIR_X, Hollow.LAIR_Y, Hollow.LAIR_Z);
        if (!s.free && level.isPositionEntityTicking(lair) && TyrantEntity.find(level) == null) {
            TyrantEntity tyrant = ModEntities.TYRANT.get().create(level, EntitySpawnReason.EVENT);
            if (tyrant != null) {
                tyrant.snapTo(Hollow.LAIR_X + 0.5, lairHeight(), Hollow.LAIR_Z + 0.5, Hollow.LAIR_YAW, 0F);
                level.addFreshEntity(tyrant);
            }
        }
        if (s.free) late(level);
        populate(level, s);
    }

    /** Whoever comes down here when it's all over, or had to leave before the end, gets to meet it as well. */
    private static void late(ServerLevel level) {
        LATE.keySet().removeIf(id -> level.getPlayerByUUID(id) == null);
        long now = level.getGameTime();
        for (ServerPlayer p : level.players()) {
            if (Journey.beatTyrant(p) || p.isSpectator() || !p.isAlive()) continue;
            if (now - LATE.computeIfAbsent(p.getUUID(), id -> now) < LOOK_ROUND || TyrantEntity.find(level) != null) continue;
            LATE.remove(p.getUUID()); // if they miss it this time as well, it'll come again
            TyrantEntity.visit(level, p);
            return;
        }
    }

    /** How high the ground is, which may be the bottom of the lake. */
    public static double floor(double x, double z) {
        return Hollow.floor(x, z);
    }

    public static double lairHeight() {
        return Math.floor(Hollow.floor(Hollow.LAIR_X, Hollow.LAIR_Z)) + 1;
    }

    /** They keep to their ledges while it is here. Once it's gone you find out how many of them there were. */
    private static void populate(ServerLevel level, State s) {
        int want = s.free ? 18 : TyrantEntity.isAwake(level) ? 0 : 6, have = 0;
        for (Entity e : level.getAllEntities()) if (e instanceof DragonEntity d && d.livesInHollow()) have++;
        if (have >= want) return;
        int kind = level.getRandom().nextInt(9);
        double[] at = Hollow.ledge(kind);
        BlockPos pos = BlockPos.containing(at[0], at[1], at[2]);
        if (!level.isPositionEntityTicking(pos)) return;
        ServerPlayer near = (ServerPlayer) level.getNearestPlayer(at[0], at[1], at[2], 40, false);
        if (near != null) return; // never pop into being in front of someone
        DragonEntity d = ModEntities.DRAGON.get().create(level, EntitySpawnReason.EVENT);
        if (d == null) return;
        d.setSpecies(DragonSpecies.values()[kind]);
        d.setGenes(level.getRandom().nextInt(4) == 0 ? Coat.pack(Coat.RARE, Coat.RARE) : Coat.wild(level.getRandom()));
        d.snapTo(at[0] + 0.5, at[1] + 0.1, at[2] + 0.5, (float) Math.toDegrees(Math.atan2(at[0], -at[2])), 0F);
        d.liveInHollow(kind);
        level.addFreshEntity(d);
    }

    /** The light goes up the crystal from the bottom, a ring at a time, and then it's morning. */
    private static void climb(ServerLevel level, State s) {
        int from = (int) s.light;
        s.light += CLIMB;
        s.setDirty();
        int to = (int) s.light;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int k = from; k < to; k++) {
            int y = Hollow.LAKE - 6 + k;
            if (y >= Hollow.HEIGHT - 2) {
                s.light = 1000;
                return;
            }
            int reach = y < 118 ? 84 : 20;
            for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
                if (x * x + z * z > reach * reach || !level.isLoaded(pos.set(x, y, z))) continue;
                BlockState b = level.getBlockState(pos);
                if (!b.is(ModBlocks.HOLLOW_CRYSTAL.get()) || b.getValue(HollowCrystalBlock.LIT)) continue;
                level.setBlock(pos, b.setValue(HollowCrystalBlock.LIT, true), 2);
                if (level.getRandom().nextInt(16) == 0) level.sendParticles(ParticleTypes.END_ROD, x + 0.5, y + 0.5, z + 0.5, 2, 0.6, 0.6, 0.6, 0.06);
            }
        }
        if (level.getGameTime() % 30 == 0) {
            level.playSound(null, 0, Hollow.LAKE + s.light, 0, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.AMBIENT, 8.0F, (float) (0.6 + s.light / 240.0));
        }
    }
}
