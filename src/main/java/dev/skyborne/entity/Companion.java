package dev.skyborne.entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.progress.Journey;
import dev.skyborne.world.HollowRealm;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * You can lose each other for a while. You died, or walked through a gate it doesn't fit, or went off by boat; it was on a
 * hillside somewhere, looking about. It finds you. A minute or so later there's a shape over the trees, coming your way, and
 * it's yours.
 *
 * It is always the same animal, fetched from where it stood, never a copy made from notes.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Companion {
    /** Seconds it takes to notice you're gone, and how long the place it was last seen may take to load. */
    private static final int NOTICES = 25, GATE = 5, PATIENCE = 20;
    private static final Map<UUID, Search> SEARCHES = new HashMap<>();

    private static final class Search {
        int wait = NOTICES, looking;
        boolean called;
    }

    private Companion() {}

    public static void forget() {
        SEARCHES.clear();
    }

    /** It's with you, and it's here. */
    static void note(DragonEntity d, ServerPlayer p) {
        CompoundTag t = Journey.companion(p);
        t.store("id", UUIDUtil.CODEC, d.getUUID());
        t.store("at", GlobalPos.CODEC, GlobalPos.of(d.level().dimension(), d.blockPosition()));
        if (d.getHome() != null) t.store("bed", GlobalPos.CODEC, d.getHome());
        else t.remove("bed");
        t.putBoolean("stays", false);
    }

    static boolean has(ServerPlayer p) {
        return Journey.companion(p).contains("id");
    }

    /** It got tired of waiting and has gone home. */
    static void moved(DragonEntity d, ServerPlayer p) {
        CompoundTag t = Journey.companion(p);
        if (d.getUUID().equals(t.read("id", UUIDUtil.CODEC).orElse(null))) t.store("at", GlobalPos.CODEC, GlobalPos.of(d.level().dimension(), d.blockPosition()));
    }

    /** It isn't with you any more: you sent it home. */
    static void forget(ServerPlayer p, DragonEntity d) {
        CompoundTag t = Journey.companion(p);
        if (d.getUUID().equals(t.read("id", UUIDUtil.CODEC).orElse(null))) t.remove("id");
    }

    /** You whistled, and it's too far off to be seen. True if there's somebody out there to hear it. */
    public static boolean hurry(ServerPlayer p) {
        UUID id = Journey.companion(p).read("id", UUIDUtil.CODEC).orElse(null);
        if (id == null || near(p, id)) return false;
        Search s = SEARCHES.computeIfAbsent(p.getUUID(), u -> new Search());
        s.wait = Math.min(s.wait, 2);
        s.called = true;
        return true;
    }

    private static boolean near(ServerPlayer p, UUID id) {
        return p.level().getEntity(id) instanceof DragonEntity d && d.isAlive() && d.distanceToSqr(p) < 170 * 170;
    }

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 7) return;
        if (p.getVehicle() instanceof DragonEntity d && d.isOwnedBy(p)) {
            note(d, p);
            SEARCHES.remove(p.getUUID());
            if (!d.isFlyingNow() && p.tickCount % 200 < 20 && byGate(p.level(), d)) {
                p.sendOverlayMessage(Component.translatable("companion.skyborne.gate", d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            }
            return;
        }
        CompoundTag t = Journey.companion(p);
        UUID id = t.read("id", UUIDUtil.CODEC).orElse(null);
        GlobalPos at = t.read("at", GlobalPos.CODEC).orElse(null);
        if (id == null || at == null || !p.isAlive() || p.isSpectator() || p.isPassenger() || p.isSleeping() || near(p, id)) {
            SEARCHES.remove(p.getUUID());
            return;
        }
        Search s = SEARCHES.computeIfAbsent(p.getUUID(), u -> new Search());
        if (--s.wait > 0 || !s.called && (t.getBooleanOr("stays", false) || p.level().dimension() == HollowRealm.KEY)) return;
        if (!s.called && Waits.below(p, at)) return; // you're indoors, or down a hole. It's lying outside, and that'll do
        if (s.looking >= PATIENCE / 2) at = t.read("bed", GlobalPos.CODEC).orElse(at); // not there? Then at home, perhaps
        ServerLevel from = p.level().getServer().getLevel(at.dimension());
        if (from == null || ++s.looking > PATIENCE) { // it isn't where it was. Something's happened to it, or someone has moved it
            t.putBoolean("stays", true);
            SEARCHES.remove(p.getUUID());
            return;
        }
        from.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(at.pos()), 3);
        if (!(from.getEntity(id) instanceof DragonEntity d)) return;
        if (!d.isOwnedBy(p) || !d.isAlive() || !s.called && !d.wouldCome(from)) {
            t.putBoolean("stays", true); // it was told to wait there, or it's asleep
            SEARCHES.remove(p.getUUID());
            return;
        }
        if (d.isVehicle() || d.isLeashed() || d.isDown()) return;
        Vec3 to = arrival(p, d);
        if (to == null) {
            s.looking = 0; // nowhere it could come down. It'll keep trying
            s.wait = 5;
            return;
        }
        SEARCHES.remove(p.getUUID());
        d.beforeJourney();
        ServerLevel here = p.level();
        d.teleport(new TeleportTransition(here, to, Vec3.ZERO, p.getYRot(), 0F, Set.of(), arrived -> {
            if (!(arrived instanceof DragonEntity same)) return;
            same.foundYou(p);
            here.playSound(null, same.getX(), same.getY(), same.getZ(), same.callSound(), net.minecraft.sounds.SoundSource.NEUTRAL, 3.0F, same.getVoicePitch());
        }));
    }

    /** Out of sight behind you and up in the air, if there's sky; otherwise somewhere close with room to stand. */
    private static @Nullable Vec3 arrival(ServerPlayer p, DragonEntity d) {
        ServerLevel level = p.level();
        if (level.canSeeSky(p.blockPosition()) && level.dimension() != net.minecraft.world.level.Level.NETHER) {
            for (int i = 0; i < 8; i++) {
                Vec3 at = p.position().add(Vec3.directionFromRotation(0, p.getYRot() + 180 + (i % 2 == 0 ? i : -i) * 18).scale(58)).add(0, 26, 0);
                if (level.isLoaded(BlockPos.containing(at)) && level.noCollision(d, d.getDimensions(d.getPose()).makeBoundingBox(at))) return at;
            }
        }
        return d.roomNear(level, p.blockPosition());
    }

    /** It's looking at a gate that wasn't made with it in mind. */
    private static boolean byGate(ServerLevel level, DragonEntity d) {
        for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(d.getBoundingBox().getMinPosition()).offset(-1, 0, -1), BlockPos.containing(d.getBoundingBox().getMaxPosition()).offset(1, 0, 1))) {
            if (level.getBlockState(b).is(Blocks.NETHER_PORTAL)) return true;
        }
        return false;
    }

    /** Through a gate on foot: it's only a moment behind you. */
    @SubscribeEvent
    static void onTravel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Search s = SEARCHES.computeIfAbsent(p.getUUID(), u -> new Search());
        s.wait = GATE;
        s.looking = 0;
    }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        SEARCHES.remove(event.getEntity().getUUID());
    }

    /** Everybody who has a bed slept in it, whether or not the night went by in five seconds. */
    @SubscribeEvent
    static void onMorning(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        List<DragonEntity> all = new java.util.ArrayList<>();
        for (var e : level.getAllEntities()) if (e instanceof DragonEntity d && d.isTame()) all.add(d);
        all.forEach(d -> d.nightPassed(level));
    }
}
