package dev.skyborne.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.block.RoostBlock;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Always make one nest too many. If one has stood empty for a while, then on the first wet night somebody comes and sleeps in it:
 * one of those you cut loose, just passing. It's off again soon after sunrise. The next time the weather's bad it knows where to go.
 * And the time after that it doesn't come alone.
 *
 * It sleeps in until you've been to see who it is. If you never come, the nest is still warm for a while after it's gone, and the next
 * time is the same time over again.
 *
 * It never stays and it never asks to. Every nest keeps one of these; what's remembered about the guest is kept with the player,
 * so there is only ever one, whichever nest is free.
 */
public final class SpareNest {
    /** How long it has to have been empty, by the sun. */
    private static final long EMPTY = 24000;
    private static final double AROUND = 48;

    private final RoostBlockEntity nest;
    /** Since when it has been empty. */
    private long since = -1;
    private long clock = -1;
    private boolean wet;
    /** How long this bit of the world has been awake, up to five seconds: whoever was asleep in here is put back before you look. */
    private int young;
    private @Nullable Stay stay;
    /** Until when you can tell that somebody was here, if nobody saw them. */
    private long warm;

    public SpareNest(RoostBlockEntity nest) {
        this.nest = nest;
    }

    /** Somebody's in it, and they don't live here. */
    public boolean hasGuest() {
        return this.nest.dragonId() == null && this.stay != null && this.stay.isIn();
    }

    public void save(ValueOutput output) {
        if (this.since >= 0) output.putLong("EmptySince", this.since);
    }

    public void load(ValueInput input) {
        this.since = input.getLongOr("EmptySince", -1);
    }

    /** Server, every tick. Nearly always there's nothing to do. */
    public void tick(ServerLevel level, BlockPos pos) {
        if (this.nest.dragonId() != null) { // it belongs to somebody. If there was a guest, it finds that out for itself
            this.since = -1;
            this.stay = null;
            return;
        }
        if (this.warm > 0) this.cool(level, pos);
        long now = level.getDefaultClockTime(), before = this.clock;
        this.clock = now;
        if (this.stay != null) {
            if (this.stay.over || this.stay.guest.isRemoved()) this.stay = null;
            return;
        }
        if (this.since < 0 || this.since > now) {
            this.since = now;
            this.nest.setChanged();
        }
        // slept right through it: then it came in the night, and there it is
        if (this.wet && before >= 0 && Math.floorDiv(now, 24000L) > Math.floorDiv(before, 24000L) && Math.floorMod(now, 24000L) < 2000 && now - before > 1000) {
            this.wet = false;
            this.invite(level, pos, nightOf(before), true);
            return;
        }
        boolean waking = this.young < 100 && this.young++ % 10 == 9;
        if (!waking && (level.getGameTime() + Math.floorMod(pos.asLong(), 100L)) % 100 != 0) return;
        long time = Math.floorMod(now, 24000L);
        this.wet = level.isRaining() && rains(level, pos) && (time >= 12000 || level.isThundering()); // you can sleep through a thunderstorm at noon
        if ((this.wet || waking) && time >= 12600 && time < 22400) this.invite(level, pos, nightOf(now), false);
    }

    /** Wet straw that somebody has slept on. */
    private void cool(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        if (now > this.warm) {
            this.warm = 0;
            return;
        }
        if (now % 30 != 0) return;
        Vec3 at = bed(pos);
        level.sendParticles(ParticleTypes.WHITE_SMOKE, at.x, at.y + 0.2, at.z, 2, 0.35, 0.05, 0.35, 0.004);
        if (!(level.getNearestPlayer(at.x, at.y, at.z, 4, false) instanceof ServerPlayer p)) return;
        this.warm = 0;
        p.sendOverlayMessage(Component.translatable("nest.skyborne.warm").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    /** One number from one dusk to the next. */
    private static long nightOf(long clock) {
        return Math.floorDiv(clock - 12000L, 24000L);
    }

    // ================================================================ who, and when

    /** What's kept about the guest: which of those you freed, how often it has been, when last and in which nest, whether you fed it, and whether you saw it at all. */
    private record Known(int which, int visits, long night, long nest, boolean fed, boolean seen) {
        static Known of(Player p) {
            String[] kept = Journey.noted(p, "guest").split(" ");
            try {
                if (kept.length >= 5) return new Known(Integer.parseInt(kept[0]), Integer.parseInt(kept[1]), Long.parseLong(kept[2]), Long.parseLong(kept[3]), kept[4].equals("1"), kept.length == 5 || kept[5].equals("1"));
            } catch (NumberFormatException ignored) {
                // nobody, then
            }
            return new Known(-1, 0, Long.MIN_VALUE / 2, 0, false, true);
        }

        void keep(Player p) {
            Journey.note(p, "guest", this.which + " " + this.visits + " " + this.night + " " + this.nest + " " + (this.fed ? "1" : "0") + " " + (this.seen ? "1" : "0"));
        }
    }

    private void invite(ServerLevel level, BlockPos pos, long night, boolean slept) {
        if (this.clock - this.since < EMPTY || !isFree(level, pos)) return;
        ServerPlayer host = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive() || Journey.freed(p) == 0 || p.distanceToSqr(Vec3.atCenterOf(pos)) > 64 * 64 || !livesHere(level, p, pos)) continue;
            if (host == null || p.distanceToSqr(Vec3.atCenterOf(pos)) < host.distanceToSqr(Vec3.atCenterOf(pos))) host = p;
        }
        if (host == null) return;
        Known g = Known.of(host);
        if (g.night == night) { // it was here tonight already, and then the world was put away for a bit
            if (g.nest == pos.asLong() && g.which >= 0 && DragonEntity.isNight(level)) this.arrive(level, pos, host, g, true);
            return;
        }
        if (!this.wet && !slept) return;
        if (!level.getEntitiesOfClass(DragonEntity.class, new AABB(pos).inflate(AROUND), d -> d.getPilot() instanceof Here).isEmpty()) return;
        boolean same = g.which >= 0 && g.which < Journey.freed(host) && !Journey.hasSettled(host, g.which);
        int which = same ? g.which : pick(level, host, pos), visits = !same ? 0 : g.seen ? g.visits : g.visits - 1; // one you never saw doesn't count
        if (which < 0) return;
        if (visits > 0 && Math.abs(night - g.night) < 3 || isAbout(level, host, which, pos)) return;
        // the first three times it comes as soon as it can. After that it's just somebody who knows the place
        if (visits >= 3 && !g.fed && RandomSource.create(night * 31 + pos.asLong()).nextInt(2) == 0) return;
        Known now = new Known(which, visits + 1, night, pos.asLong(), false, false);
        if (this.arrive(level, pos, host, now, slept)) now.keep(host);
    }

    /** Whether this is where somebody lives: they sleep here, or one of their dragons does. */
    static boolean livesHere(ServerLevel level, ServerPlayer p, BlockPos pos) {
        ServerPlayer.RespawnConfig bed = p.getRespawnConfig();
        if (bed != null && bed.respawnData().dimension() == level.dimension() && bed.respawnData().pos().closerThan(pos, AROUND)) return true;
        return ownsHomeNear(level, p, pos, AROUND);
    }

    /** One of their dragons has a bed near here. */
    public static boolean ownsHomeNear(ServerLevel level, ServerPlayer p, BlockPos pos, double within) {
        return !level.getEntitiesOfClass(DragonEntity.class, new AABB(pos).inflate(within + 32),
                d -> d.isTame() && d.isOwnedBy(p) && d.getHomePos() != null && d.getHomePos().closerThan(pos, within)).isEmpty();
    }

    /** The first you ever cut loose, if it's still out there. */
    private static int pick(ServerLevel level, ServerPlayer p, BlockPos pos) {
        for (int i = 0; i < Journey.freed(p); i++) if (!Journey.hasSettled(p, i) && !isAbout(level, p, i, pos)) return i;
        return -1;
    }

    /** It's here already, on a visit of its own. */
    private static boolean isAbout(ServerLevel level, ServerPlayer p, int which, BlockPos pos) {
        return !level.getEntitiesOfClass(DragonEntity.class, new AABB(pos).inflate(128), d -> d.isBackAs(p, which)).isEmpty();
    }

    /** This one spent the night with them, so it isn't also just coming back from somewhere. */
    public static boolean sleptHere(ServerPlayer p, int which) {
        Known g = Known.of(p);
        return g.which == which && g.night == nightOf(p.level().getOverworldClockTime());
    }

    /** Not in a desert, and not up above the weather. */
    private static boolean rains(ServerLevel level, BlockPos pos) {
        return level.getBiome(pos).value().getPrecipitationAt(pos, level.getSeaLevel()) != net.minecraft.world.level.biome.Biome.Precipitation.NONE && !dev.skyborne.world.WeatherTop.above(level, pos);
    }

    /** Room to lie down, and nobody lying there. */
    private static boolean isFree(ServerLevel level, BlockPos pos) {
        for (int up = 1; up < 3; up++) if (!level.getBlockState(pos.above(up)).getCollisionShape(level, pos.above(up)).isEmpty()) return false;
        return level.getEntitiesOfClass(DragonEntity.class, new AABB(pos).inflate(1.5)).isEmpty();
    }

    // ================================================================ coming in

    private static Vec3 bed(BlockPos pos) {
        return Vec3.atBottomCenterOf(pos).add(0, 0.4, 0);
    }

    /** @param already it's lying there; nobody saw it come */
    private boolean arrive(ServerLevel level, BlockPos pos, ServerPlayer host, Known g, boolean already) {
        DragonEntity d = Journey.recall(level, host, g.which);
        if (d == null) return false;
        Vec3 bed = bed(pos), from = null;
        d.snapTo(bed.x, pos.getY() + 0.1, bed.z, 0F, 0F);
        if (!level.noCollision(d)) return false; // too big for this one
        if (!already) {
            from = isOpen(level, pos) ? outOfTheRain(level, bed) : null;
            d.snapTo(bed.x, bed.y, bed.z, 0F, 0F);
            if (from == null) { // no way in that anybody could watch, so it only comes if nobody does
                for (ServerPlayer p : level.players()) if (p.distanceToSqr(bed) < 14 * 14 || p.distanceToSqr(bed) < 48 * 48 && sees(p, d)) return false;
                already = true;
            }
        }
        Stay s = new Stay(this, bed, host.getUUID(), g, d);
        if (YourName.isFrom(host, g.which)) d.yourName().remembers(host);
        this.add(level, d, s, already ? bed : from, bed, already);
        if (g.visits >= 3 && g.visits <= 6) { // and there's somebody with it
            DragonEntity little = Journey.recall(level, host, g.which);
            if (little != null) {
                little.setBaby(true);
                Vec3 beside = beside(level, pos, bed);
                this.add(level, little, new Behind(s, beside), already ? beside : from.add(3, 2, 3), bed, already);
            }
        }
        this.stay = s;
        if (!already) d.playSound(d.callSound(), 7.0F, d.getVoicePitch()); // from sixty blocks off, through the rain
        return true;
    }

    private void add(ServerLevel level, DragonEntity d, Here why, Vec3 at, Vec3 bed, boolean already) {
        d.setVisitor();
        d.setPilot(why);
        float yaw = already ? level.getRandom().nextFloat() * 360F : (float) Math.toDegrees(Math.atan2(at.x - bed.x, bed.z - at.z));
        d.snapTo(at.x, at.y, at.z, yaw, 0F);
        d.yBodyRot = d.yHeadRot = yaw;
        if (already) d.bedDown();
        level.addFreshEntity(d);
        if (!already) d.setServerFlight(true, FlightPose.FLAP);
    }

    /** Through a window too. */
    private static boolean sees(ServerPlayer p, DragonEntity d) {
        return p.hasLineOfSight(d, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, d.getEyeY());
    }

    private static boolean isOpen(ServerLevel level, BlockPos pos) {
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() + i, pos.getZ() + j) > pos.getY() + 2) return false;
        return true;
    }

    private static @Nullable Vec3 outOfTheRain(ServerLevel level, Vec3 bed) {
        double way = level.getRandom().nextDouble() * Math.PI * 2;
        for (int far = 60; far >= 40; far -= 10) for (int i = 0; i < 8; i++) {
            Vec3 at = bed.add(Math.cos(way + i * 0.785) * far, 0, Math.sin(way + i * 0.785) * far);
            if (!level.isPositionEntityTicking(BlockPos.containing(at))) continue;
            return new Vec3(at.x, Math.max(bed.y + 24, level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z)) + 12), at.z);
        }
        return null;
    }

    /** Somewhere small, next to somebody big. */
    private static Vec3 beside(ServerLevel level, BlockPos pos, Vec3 bed) {
        for (Direction way : Direction.Plane.HORIZONTAL) for (int down = 0; down < 3; down++) {
            BlockPos p = pos.relative(way, 2).below(down - 1);
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p).getFluidState().isEmpty() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                return Vec3.atBottomCenterOf(p);
            }
        }
        return bed.add(0.9, 0, 0);
    }

    // ================================================================ the guest

    /** Here for the night. Never saved: the nest remembers, and puts it back. */
    interface Here extends DragonEntity.Pilot {
        InteractionResult offered(DragonEntity d, Player p, ItemStack stack);
    }

    private enum Part { COMING, IN, ASLEEP, UP, GOODBYE, OUT }

    private static final class Stay implements Here {
        private final SpareNest spare;
        private final RoostBlockEntity nest;
        private final Vec3 bed;
        private final UUID host;
        private final Known known;
        private final DragonEntity guest;
        private final List<DragonEntity> watching = new ArrayList<>();
        private Part part;
        private int time, light, seen, meals;
        /** How light it was when the one it came to first saw it. */
        private int met = -1;
        private @Nullable BlockPos trough;
        private @Nullable Vec3 door;
        /** How often in a row it couldn't find the way out. */
        private int lost;
        /** The second is for one that has been up and can't get out: it goes back to bed until nobody's looking. */
        private boolean over, stuck;

        Stay(SpareNest spare, Vec3 bed, UUID host, Known known, DragonEntity guest) {
            this.spare = spare;
            this.nest = spare.nest;
            this.bed = bed;
            this.host = host;
            this.known = known;
            this.guest = guest;
            if (known.seen) this.met = 0;
            this.part = Part.COMING;
        }

        boolean isIn() {
            return !this.over && this.part != Part.COMING && !this.guest.isRemoved();
        }

        private void go(Part next) {
            this.part = next;
            this.time = 0;
        }

        @Override
        public boolean active() {
            return !this.over;
        }

        @Override
        public void fly(DragonEntity d, ServerLevel level) {
            Vec3 to = this.bed.subtract(d.position());
            double flat = to.horizontalDistance();
            if (this.part == Part.COMING && (flat < 1.3 && Math.abs(to.y) < 1.4 || d.onGround() && flat < 4 || this.time > 900)) {
                d.setServerFlight(false, FlightPose.GROUNDED);
                d.setDeltaMovement(Vec3.ZERO);
                if (flat > 4) d.snapTo(this.bed.x, this.bed.y, this.bed.z, d.getYRot(), 0F);
                this.land(d, level);
                return;
            }
            FlightPhysics.steer(d, flat > 9 ? this.bed.add(0, 7, 0) : this.bed, flat > 24 ? 0.8 : 0.45, flat > 9);
        }

        /** Whoever lives here has a look at who that is. One of them says something about it. */
        private void land(DragonEntity d, ServerLevel level) {
            this.go(Part.IN);
            for (DragonEntity o : level.getEntitiesOfClass(DragonEntity.class, d.getBoundingBox().inflate(26), o -> o.isTame() && !o.isVehicle() && !o.isFlyingNow() && !o.isDown() && !o.isVisitor())) {
                if (this.watching.size() < 3) this.watching.add(o);
            }
        }

        @Override
        public void tick(DragonEntity d, ServerLevel level) {
            this.time++;
            if (this.nest.isRemoved() || this.nest.dragonId() != null) { // somebody lives here after all
                this.leave(d, level);
                return;
            }
            switch (this.part) {
                case COMING -> {
                    if (d.isFlyingNow() || this.time < 2) return;
                    if (d.isInSittingPose()) this.go(Part.ASLEEP);
                    else this.land(d, level);
                }
                case IN -> this.settle(d, level);
                case ASLEEP -> this.sleep(d, level);
                case UP -> this.breakfast(d, level);
                case GOODBYE -> this.goodbye(d, level);
                case OUT -> this.walkOut(d, level);
            }
            if (this.time % 10 == 0 && this.part != Part.COMING && !this.over) this.notice(d, level);
        }

        private void settle(DragonEntity d, ServerLevel level) {
            if (this.time < 30 || this.time > 64 && this.time < 118) d.getMoveControl().setWantedPosition(this.bed.x, this.bed.y, this.bed.z, 1.0);
            if (this.time == 34) {
                d.act("shake");
                d.playSound(ModSounds.WET_SHAKE.get(), 0.9F, 1.0F);
                level.sendParticles(ParticleTypes.SPLASH, d.getX(), d.getY() + d.getBbHeight() * 0.7, d.getZ(), 60, 1.3, 0.5, 1.3, 0.3);
            }
            for (int i = 0; i < this.watching.size(); i++) {
                DragonEntity o = this.watching.get(i);
                if (o.isRemoved() || o.isBusy() || o.isVehicle() || o.isFlyingNow()) continue;
                if (this.time == 12 + i * 15) {
                    o.stir(110);
                    if (i == 0) o.playSound(o.callSound(), 0.8F, o.getVoicePitch() * 0.9F);
                }
                if (this.time > 12 + i * 15) o.getLookControl().setLookAt(d, 14F, 30F);
            }
            if (this.time < 120) return;
            if (d.position().distanceToSqr(this.bed) > 0.6) d.snapTo(this.bed.x, this.bed.y, this.bed.z, d.getYRot(), 0F);
            d.bedDown();
            this.go(Part.ASLEEP);
        }

        /** Until you've been to see who it is, and a bit after that. If you don't come, it has slept in for long enough after five minutes. */
        private void sleep(DragonEntity d, ServerLevel level) {
            if (!d.isInSittingPose()) d.setInSittingPose(true); // with somebody else steering, its own sitting down is switched off, and that stands it up again
            long now = Math.floorMod(level.getDefaultClockTime(), 24000L);
            if (now >= 12000 && now < 23600) return;
            this.light++;
            boolean late = this.light >= 6000;
            if (this.light < 260 || this.met < 0 && !late) return;
            if (this.stuck) { // no way out that it can find, so it's gone when you next look
                if (this.light % 20 == 0 && isUnseen(level, d)) this.vanish(d);
                return;
            }
            if (this.time % 10 == 0 && level.getNearestPlayer(d, 9) != null) this.seen += 10;
            if (!late && this.seen < 240 && this.light < this.met + 1600) return;
            d.rouse();
            this.go(Part.UP);
        }

        /** There's always somebody who comes for the breakfast. */
        private void breakfast(DragonEntity d, ServerLevel level) {
            Player p = level.getNearestPlayer(d, 16);
            if (this.time < 50 || this.meals > 0) {
                if (p != null) d.getLookControl().setLookAt(p);
                if (this.time > 70) this.go(Part.GOODBYE);
                return;
            }
            if (this.time == 50) {
                double best = Double.MAX_VALUE;
                for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(this.bed).offset(-10, -3, -10), BlockPos.containing(this.bed).offset(10, 3, 10))) {
                    var s = level.getBlockState(b);
                    if (!(s.getBlock() instanceof FeedingTroughBlock) || s.getValue(FeedingTroughBlock.FOOD) <= 0 || b.distSqr(d.blockPosition()) >= best) continue;
                    best = b.distSqr(d.blockPosition());
                    this.trough = b.immutable();
                }
            }
            if (this.trough == null || this.time > 340) {
                this.go(Part.GOODBYE);
                return;
            }
            Vec3 at = Vec3.atBottomCenterOf(this.trough);
            d.getLookControl().setLookAt(at.x, at.y + 0.5, at.z);
            if (d.position().subtract(at).horizontalDistance() > d.getBbWidth() * 0.5 + 1.7) {
                if (this.time % 10 == 0) d.getNavigation().moveTo(at.x, at.y, at.z, 1.0);
                return;
            }
            d.getNavigation().stop();
            if (FeedingTroughBlock.takeFood(level, this.trough)) this.eat(d, level);
            this.go(Part.GOODBYE);
        }

        private void eat(DragonEntity d, ServerLevel level) {
            this.meals++;
            d.act("eat");
            d.playSound(ModSounds.CHEW.get(), 0.9F, d.getVoicePitch());
        }

        private void goodbye(DragonEntity d, ServerLevel level) {
            d.getNavigation().stop();
            Player p = level.getNearestPlayer(d, 32);
            if (p != null) d.getLookControl().setLookAt(p);
            if (this.time == 40) {
                if (p != null && d.yourName().knows(p)) d.yourName().say(1, 1.4F, 1.2F);
                else d.playSound(d.callSound(), 0.8F, d.getVoicePitch());
            }
            if (this.time < 90) return;
            if (isOpen(level, d.blockPosition())) {
                this.depart(d, level);
                return;
            }
            this.door = null;
            this.lost = 0;
            this.go(Part.OUT);
        }

        /** From under a roof it goes out by the door, if there is one. */
        private void walkOut(DragonEntity d, ServerLevel level) {
            if (this.door == null) {
                if (this.time % 10 != 1 || !d.onGround()) return;
                this.door = d.wayOutside(level);
                if (this.door != null || ++this.lost < 3) return;
            } else if (d.walkOut(level, this.door, 1.0)) {
                this.depart(d, level);
                return;
            } else if (this.time < 400) return;
            this.door = null;
            this.stuck = true;
            d.bedDown();
            this.go(Part.ASLEEP);
        }

        private void depart(DragonEntity d, ServerLevel level) {
            this.remembered();
            this.leave(d, level);
        }

        /** What's left when it has gone: a line in the diary of whoever was at home, and if you missed it, a warm nest. */
        private void remembered() {
            for (DragonEntity o : this.watching) if (!o.isRemoved()) o.remember("guest");
            if (this.met < 0) this.spare.warm = this.guest.level().getGameTime() + 6000;
        }

        private static boolean isUnseen(ServerLevel level, DragonEntity d) {
            for (ServerPlayer p : level.players()) if (p.distanceToSqr(d) < 12 * 12 || p.distanceToSqr(d) < 64 * 64 && sees(p, d)) return false;
            return true;
        }

        private void vanish(DragonEntity d) {
            this.over = true;
            this.remembered();
            d.discard();
        }

        private void leave(DragonEntity d, ServerLevel level) {
            this.over = true;
            d.setPilot(null);
            d.rouse();
            if (d.isFlyingNow()) d.setServerFlight(true, FlightPose.CLIMB);
            Player p = level.getNearestPlayer(d, 48);
            Vec3 away = p == null ? Vec3.directionFromRotation(0, d.getYRot()) : d.position().subtract(p.position());
            d.leave((float) Math.toDegrees(Math.atan2(-away.x, away.z)));
        }

        /** You've come close enough to see who it is. Only now has it been to see you. */
        private void notice(DragonEntity d, ServerLevel level) {
            if (this.met >= 0 || !(level.getPlayerByUUID(this.host) instanceof ServerPlayer p) || p.isSleeping() || p.distanceToSqr(d) > 14 * 14) return;
            Vec3 to = d.getBoundingBox().getCenter().subtract(p.getEyePosition());
            if (to.lengthSqr() > 9 && to.normalize().dot(p.getLookAngle()) < 0.6 || !sees(p, d)) return;
            this.met = this.light;
            Known g = Known.of(p);
            if (!g.seen && g.night == this.known.night && g.which == this.known.which) new Known(g.which, g.visits, g.night, g.nest, g.fed, true).keep(p);
            if (this.known.visits <= 3) p.sendOverlayMessage(Component.translatable("nest.skyborne." + this.known.visits).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }

        /** It wouldn't say no. */
        @Override
        public InteractionResult offered(DragonEntity d, Player p, ItemStack stack) {
            if (this.over || this.part == Part.COMING || !d.isFood(stack) || !(d.level() instanceof ServerLevel level)) return InteractionResult.PASS;
            if (this.meals >= 2) return InteractionResult.PASS;
            stack.consume(1, p);
            if (this.part == Part.ASLEEP) d.stir(70);
            d.getLookControl().setLookAt(p, 30F, 30F);
            this.eat(d, level);
            level.sendParticles(ParticleTypes.HEART, d.getX(), d.getY() + d.getBbHeight() * 0.9, d.getZ(), 1, 0.4, 0.2, 0.4, 0);
            if (p.getUUID().equals(this.host)) {
                Known g = Known.of(p);
                if (g.which >= 0 && !g.fed) new Known(g.which, g.visits, g.night, g.nest, true, true).keep(p);
            }
            return InteractionResult.SUCCESS;
        }
    }

    // ================================================================ and whoever is with it

    /** Does what the big one does, a moment later and not as well. */
    private static final class Behind implements Here {
        private final Stay stay;
        private final Vec3 bed;
        private int late, tries, meals;

        Behind(Stay stay, Vec3 bed) {
            this.stay = stay;
            this.bed = bed;
        }

        @Override
        public boolean active() {
            return true; // it goes when the big one's gone, see below
        }

        @Override
        public void tick(DragonEntity d, ServerLevel level) {
            DragonEntity big = this.stay.guest;
            if (big.isRemoved()) {
                d.discard();
                return;
            }
            boolean up = big.isFlyingNow();
            if (!up && big.isAsleep() && !d.isFlyingNow()) {
                if (!d.isInSittingPose()) d.bedDown();
                return;
            }
            if (d.isInSittingPose() && !big.isInSittingPose()) d.rouse();
            if (!up) {
                if (!d.isFlyingNow()) d.getLookControl().setLookAt(big);
                if (d.tickCount % 10 == 0 && !d.isFlyingNow() && d.distanceToSqr(big) > 4.5 * 4.5) d.getNavigation().moveTo(big, 1.15);
                this.late = 0;
            } else if (!d.isFlyingNow() && ++this.late > 14) {
                if (this.stay.door == null || this.late > 200 || isOpen(level, d.blockPosition())) d.takeOffIfGrounded();
                else if (d.walkOut(level, this.stay.door, 1.15)) d.takeOffIfGrounded(); // wait for me
            }
        }

        @Override
        public void fly(DragonEntity d, ServerLevel level) {
            DragonEntity big = this.stay.guest;
            Vec3 to = this.bed.subtract(d.position());
            if (big.isFlyingNow()) {
                Vec3 f = Vec3.directionFromRotation(0, big.getYRot());
                FlightPhysics.steer(d, big.position().add(f.x * -3 - f.z * 2, 0.6 + Math.sin(d.tickCount * 0.21) * 0.9, f.z * -3 + f.x * 2), 1.1, false);
            } else if (to.lengthSqr() < 1.6 || d.onGround() && to.horizontalDistance() < 4 || ++this.tries > 300) {
                d.setServerFlight(false, FlightPose.GROUNDED);
                d.setDeltaMovement(Vec3.ZERO);
                d.snapTo(this.bed.x, this.bed.y, this.bed.z, d.getYRot(), 0F);
                d.playSound(d.callSound(), 0.6F, d.getVoicePitch());
            } else FlightPhysics.steer(d, this.bed, 0.4, false);
        }

        @Override
        public InteractionResult offered(DragonEntity d, Player p, ItemStack stack) {
            if (d.isFlyingNow() || this.meals > 0 || !d.isFood(stack) || !(d.level() instanceof ServerLevel level)) return InteractionResult.PASS;
            this.meals++;
            stack.consume(1, p);
            if (d.isAsleep()) d.stir(70);
            d.act("eat");
            d.playSound(ModSounds.CHEW.get(), 0.7F, d.getVoicePitch());
            level.sendParticles(ParticleTypes.HEART, d.getX(), d.getY() + d.getBbHeight(), d.getZ(), 1, 0.2, 0.1, 0.2, 0);
            return InteractionResult.SUCCESS;
        }
    }

    // ================================================================ for looking at it

    /** Tonight, now, whatever the weather. Nothing about it is remembered. False if there's no empty nest near, or nobody to come. */
    public static boolean show(ServerLevel level, ServerPlayer p, int visits) {
        BlockPos best = null;
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-24, -10, -24), p.blockPosition().offset(24, 10, 24))) {
            if (!(level.getBlockState(b).getBlock() instanceof RoostBlock) || !(level.getBlockEntity(b) instanceof RoostBlockEntity roost) || roost.dragonId() != null || roost.spare().stay != null || !isFree(level, b)) continue;
            if (best == null || b.distSqr(p.blockPosition()) < best.distSqr(p.blockPosition())) best = b.immutable();
        }
        if (best == null || Journey.freed(p) == 0 || !(level.getBlockEntity(best) instanceof RoostBlockEntity roost)) return false;
        return roost.spare().arrive(level, best, p, new Known(Math.max(0, pick(level, p, best)), visits, Long.MIN_VALUE, best.asLong(), false, false), false);
    }
}
