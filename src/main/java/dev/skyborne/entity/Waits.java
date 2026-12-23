package dev.skyborne.entity;

import java.util.UUID;

import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * You go in somewhere it doesn't fit: down a mine, or indoors. It goes to where you last had the sky over you, lies down a little
 * way off, so that it isn't in the door, and watches the hole. If you're only just under the grass it comes and lies on top of you
 * instead, and you can hear it purring through the stone. That way is up. Otherwise it keeps quiet. It'll be there.
 */
final class Waits {
    private enum Step { NONE, GO, LIE }

    /** Nobody lies outside a door for half a second. A mine is a mine at once; indoors, you may only have come in for a pickaxe. */
    private static final int DOWN = 60, INDOORS = 200;
    /** Further off than this and it would rather come and find you, wherever you are. */
    private static final int FAR = 320;

    private final DragonEntity d;
    private Step step = Step.NONE;
    /** Where you last had the sky over you, and where you were a moment after that. */
    private @Nullable Vec3 open, inside;
    private int shutFor;
    private Vec3 post = Vec3.ZERO, face = Vec3.ZERO;
    /** You're in the ground, not just in the house. And it's lying on top of you, not by the way in. */
    private boolean under, above;
    /** You've been in the ground at some point since it lay down. */
    private boolean mine;
    /** It lay down by itself, for this, and will get up again afterwards. */
    private boolean settled;
    /** It has tried on foot. */
    private boolean wings;
    /** Where it is flying to, if this is worth flying for. */
    @Nullable Vec3 to;
    private int age, tries, rest, since, coolOff, yard, stay, fidget;
    private int purrIn, purred;
    private double far;
    private @Nullable BlockPos barred;
    private long barredUntil, calledAt;
    private boolean called;

    Waits(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE && !this.d.isVehicle();
    }

    /** On its way there: no time for a nap. */
    boolean going() {
        return this.step == Step.GO;
    }

    /** Lying down because it wanted to, not because it was told. */
    boolean settled() {
        return this.settled;
    }

    // ================================================================ where you are

    /** A roof, or rock: not a tree, not water, and not one of the isles going over. */
    private static boolean roofed(Level level, int x, int y, int z) {
        int top = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z));
        if (top <= y + 2) return false;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int k = y + 2; k < Math.min(top, y + 40); k++) if (solid(level, at.set(x, k, z))) return true;
        return false;
    }

    private static boolean solid(Level level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return !s.isAir() && !s.is(BlockTags.LEAVES) && !s.getCollisionShape(level, at).isEmpty();
    }

    /** Sky, but only a small square of it, a long way up. */
    private static boolean hole(Level level, BlockPos at) {
        int walls = 0;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            if ((i != 0 || j != 0) && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX() + i * 3, at.getZ() + j * 3) > at.getY() + 4) walls++;
        }
        return walls >= 7;
    }

    private static boolean shut(Level level, Player p) {
        BlockPos at = p.blockPosition();
        return roofed(level, at.getX(), at.getY(), at.getZ()) || hole(level, at);
    }

    /** Mostly rock overhead, all the way up. An upstairs doesn't count. */
    private static boolean deep(Level level, Player p) {
        BlockPos at = p.blockPosition();
        if (!roofed(level, at.getX(), at.getY(), at.getZ())) return hole(level, at);
        int top = Math.min(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()), at.getY() + 40), from = at.getY() + 2, rock = 0;
        BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();
        for (int k = from; k < top; k++) if (solid(level, b.set(at.getX(), k, at.getZ()))) rock++;
        return rock >= 3 && rock * 5 >= (top - from) * 2;
    }

    private boolean down(ServerLevel level, ServerPlayer p) {
        return deep(level, p) || this.open != null && p.getY() < this.open.y - 6;
    }

    /** Every half second, whatever else is going on: where you last had the sky over you, and which way you went from there. */
    void watch(ServerLevel level, @Nullable LivingEntity owner) {
        if (!(owner instanceof ServerPlayer p) || p.level() != level || !this.d.isCompanion() || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            this.shutFor = 0;
            this.open = null;
            return;
        }
        if (!shut(level, p)) {
            this.shutFor = 0;
            if (p.onGround() || p.isInWater() || p.isPassenger()) this.open = p.position();
            return;
        }
        if (this.shutFor == 0) {
            this.inside = p.position();
            if (this.open != null && this.open.distanceToSqr(this.inside) > 24 * 24) this.open = null; // that was somewhere else
        }
        this.shutFor += 10;
    }

    /** There's already one that's with you, even if you've gone in somewhere and it's lying outside a long way off. The rest needn't all come and see. */
    static boolean another(DragonEntity d, ServerPlayer p) {
        CompoundTag t = Journey.companion(p);
        UUID id = t.read("id", UUIDUtil.CODEC).orElse(null);
        if (id == null || id.equals(d.getUUID())) return false;
        if (d.distanceToSqr(p) > 96 * 96) return true; // too far off to see who's with you, so it goes by what it knows
        if (p.level().getEntity(id) instanceof DragonEntity o) return o.isCompanion() && (o.waits.shutFor > 0 || !o.isOrderedToSit());
        GlobalPos at = t.read("at", GlobalPos.CODEC).orElse(null);
        return at != null && below(p, at);
    }

    /** You're down there or in there, and it's outside, not so very far off. It'll see you when you come out. */
    static boolean below(ServerPlayer p, GlobalPos at) {
        return at.dimension().equals(p.level().dimension()) && at.pos().distToCenterSqr(p.position()) < FAR * FAR
                && p.level().dimensionType().hasSkyLight() && !p.level().dimensionType().hasCeiling() && shut(p.level(), p);
    }

    // ================================================================ every tick

    /** Server, while it has nothing else on. True while this is what it's doing. No owner: nobody to wait for. */
    boolean tick(ServerLevel level, @Nullable LivingEntity owner) {
        this.to = null;
        if (this.coolOff > 0) this.coolOff--;
        if (this.yard > 0) this.yard--;
        if (this.step == Step.LIE && !this.d.isOrderedToSit()) { // somebody told it to get up
            this.clear();
            this.coolOff = 200;
            return false;
        }
        if (this.step == Step.GO && this.d.isOrderedToSit()) { // told to stay, on the way there. Then this is where it stays
            this.d.getNavigation().stop();
            this.clear();
            return false;
        }
        if (!(owner instanceof ServerPlayer p) || this.shutFor == 0 || !p.isAlive() || p.getVehicle() instanceof DragonEntity || this.d.getTarget() != null
                || this.d.hurtTime > 0 || this.d.isLeashed() || this.d.isNetted() || this.trouble(p)) {
            if (this.step != Step.NONE) this.up(owner != null && this.shutFor == 0);
            return false;
        }
        if (this.step == Step.NONE) {
            if (this.coolOff > 0 || this.shutFor < DOWN || (this.d.tickCount + this.d.getId()) % 20 != 0 || this.d.isOrderedToSit() || !this.d.atEase()) return false;
            this.under = this.down(level, p);
            if (!this.under && (this.yard > 0 || this.shutFor < INDOORS)) return false;
            if (this.fits(level, p) || !this.choose(level, p)) {
                this.coolOff = 100;
                return false;
            }
            this.since = 0;
            this.mine = this.under;
            this.setOff();
        }
        this.since++;
        this.mind(level, p);
        if (this.step == Step.GO) this.go(level, p);
        else this.rest(level, p);
        return this.step != Step.NONE;
    }

    /** Something has got hold of you, and it can see that from here. */
    private boolean trouble(ServerPlayer p) {
        int by = p.tickCount - p.getLastHurtByMobTimestamp(), of = p.tickCount - p.getLastHurtMobTimestamp();
        return (by >= 0 && by < 60 && p.getLastHurtByMob() != null || of >= 0 && of < 60 && p.getLastHurtMob() != null) && this.d.distanceToSqr(p) < 20 * 20 && this.d.hasLineOfSight(p);
    }

    /** Whether it could come in with you: a barn, a big enough cave. Then it does that, as it always has. */
    private boolean fits(ServerLevel level, ServerPlayer p) {
        BlockPos me = this.d.blockPosition();
        if (this.d.distanceToSqr(p) < 14 * 14 && roofed(level, me.getX(), me.getY(), me.getZ()) && this.d.hasLineOfSight(p)) return true;
        if (this.d.isAbove(p)) return false;
        Path path = this.d.getNavigation().createPath(p, 1);
        if (path == null || path.getNodeCount() == 0) return false;
        if (path.canReach()) return true;
        BlockPos end = path.getNodePos(path.getNodeCount() - 1);
        Vec3 from = Vec3.atCenterOf(end).add(0, 1, 0);
        return from.distanceToSqr(p.getEyePosition()) < 10 * 10 && roofed(level, end.getX(), end.getY(), end.getZ()) && this.clear(level, from, p.getEyePosition());
    }

    private boolean clear(ServerLevel level, Vec3 a, Vec3 b) {
        return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.d)).getType() == HitResult.Type.MISS;
    }

    private void setOff() {
        this.rise();
        this.step = Step.GO;
        this.age = this.tries = 0;
        this.wings = false;
    }

    private void rise() {
        if (this.settled) {
            this.settled = false;
            this.d.setOrderedToSit(false);
            this.d.setInSittingPose(false);
        }
    }

    private void clear() {
        this.step = Step.NONE;
        this.settled = this.above = false;
        this.to = null;
    }

    /** Something came up. */
    void stop() {
        this.rise();
        if (this.step == Step.GO) this.d.getNavigation().stop();
        this.clear();
    }

    /** There you are. Or there's something else that can't wait. */
    private void up(boolean out) {
        boolean ages = this.since > 1200;
        if (out && this.mine && !this.above && this.since > 6000) this.d.remember("waited");
        this.stop();
        if (!out) {
            this.coolOff = 200;
        } else if (ages) {
            if (this.d.onGround()) this.d.act("stretch");
            this.d.missed();
        }
    }

    /** You whistled. It's coming, as near as it can get. If you're in there somewhere it answers first, from the way out. */
    void whistled(Player p) {
        if (this.step != Step.NONE) this.stop();
        if (this.shutFor == 0) return;
        this.coolOff = 600;
        if (this.open != null && this.open.distanceToSqr(this.d.position()) < 48 * 48 && p instanceof ServerPlayer sp && this.d.distanceToSqr(p) > 10 * 10) this.answer(sp);
    }

    // ================================================================ where to lie

    private boolean choose(ServerLevel level, ServerPlayer p) {
        Vec3 over = this.under ? this.overhead(level, p) : null;
        if (over != null) {
            this.above = true;
            this.post = over;
            this.face = this.column(level, p);
            return true;
        }
        Vec3 by = this.byTheWayIn(level, p);
        if (by == null) return false;
        this.above = false;
        this.post = by;
        return true;
    }

    private @Nullable Vec3 byTheWayIn(ServerLevel level, ServerPlayer p) {
        BlockPos me = this.d.blockPosition();
        boolean out = !roofed(level, me.getX(), me.getY(), me.getZ());
        if (this.open == null || this.inside == null) { // it didn't see you go. Here will do
            if (out) this.face = p.getEyePosition();
            return out ? this.d.position() : null;
        }
        Vec3 door = this.doorway(level, this.open, this.inside), way = this.open.subtract(this.inside).multiply(1, 0, 1);
        double half = this.d.getBbWidth() * 0.5;
        Vec3 spot = this.spot(level, door, way.lengthSqr() < 0.25 ? null : way.normalize(), half + 3.5, half + 9, false);
        double off = this.d.position().subtract(door).horizontalDistance();
        if (spot == null && out && off > half + 3 && off < 30) spot = this.d.position();
        if (spot != null) this.face = door.add(0, this.under ? -0.5 : 1, 0);
        return spot;
    }

    /** The first step that hadn't any sky over it, or that was a good way down. */
    private Vec3 doorway(ServerLevel level, Vec3 open, Vec3 inside) {
        for (int i = 1; i <= 16; i++) {
            Vec3 at = open.lerp(inside, i / 16.0);
            int x = Mth.floor(at.x), z = Mth.floor(at.z);
            if (roofed(level, x, Mth.floor(at.y + 0.01), z) || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) < open.y - 1.5) return new Vec3(at.x, open.y, at.z);
        }
        return new Vec3(inside.x, open.y, inside.z);
    }

    private Vec3 column(ServerLevel level, ServerPlayer p) {
        return new Vec3(p.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getBlockX(), p.getBlockZ()), p.getZ());
    }

    /** On the grass over your head, with its nose about where yours would come out. Null if you're too deep, too far, or there's no walking there. */
    private @Nullable Vec3 overhead(ServerLevel level, ServerPlayer p) {
        Vec3 top = this.column(level, p);
        double down = top.y - p.getY();
        if (down < 4 || down > (this.above ? 26 : 18) || Math.abs(top.y - this.d.getY()) > 12 || top.subtract(this.d.position()).horizontalDistance() > 28) return null;
        BlockPos at = BlockPos.containing(top);
        if (!roofed(level, at.getX(), p.getBlockY(), at.getZ())) return null; // still in the shaft. That's a hole, not a roof
        if (this.barred != null && level.getGameTime() < this.barredUntil && Math.max(Math.abs(this.barred.getX() - at.getX()), Math.abs(this.barred.getZ() - at.getZ())) < 6) return null;
        DragonSpecies sp = this.d.getSpecies();
        double nose = Math.max(this.d.getBbWidth() * 0.5 + 1.4, sp.mouthZ * sp.scale * DragonEntity.ADULT_SIZE / 16.0 * 0.9);
        Vec3 spot = wild(level.getBlockState(at.below())) ? this.spot(level, top, null, nose, nose + 4, true) : null;
        if (spot != null && this.open != null && this.inside != null && spot.subtract(this.doorway(level, this.open, this.inside)).horizontalDistance() < this.d.getBbWidth() * 0.5 + 3.5) return null; // and that's the way out
        Path path = spot == null ? null : this.d.getNavigation().createPath(spot.x, spot.y, spot.z, 1);
        if (path != null && (path.canReach() || path.getDistToTarget() < 3)) return spot;
        this.bar(level, at);
        return null;
    }

    private void bar(ServerLevel level, BlockPos at) {
        this.barred = at;
        this.barredUntil = level.getGameTime() + 600;
    }

    /** What the land is made of. Nobody's roof, and nobody's floor. */
    private static boolean wild(BlockState s) {
        return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.SNOW) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BADLANDS_TERRACOTTA) || s.is(Blocks.GRAVEL);
    }

    /** Somewhere to lie, between so near and so far from a place. Beside the way out of it, for choice, not across it. */
    private @Nullable Vec3 spot(ServerLevel level, Vec3 round, @Nullable Vec3 way, double near, double far, boolean wild) {
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        int cx = Mth.floor(round.x), cz = Mth.floor(round.z);
        for (int i = -12; i <= 12; i++) for (int j = -12; j <= 12; j++) {
            int x = cx + i, z = cz + j;
            Vec3 off = new Vec3(x + 0.5 - round.x, 0, z + 0.5 - round.z);
            double flat = off.length();
            if (flat < near || flat > far || !level.hasChunk(x >> 4, z >> 4)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            double step = Math.abs(y - round.y);
            if (step > (this.under ? 5 : 2.5)) continue;
            double score = flat + step * 1.5 + Math.hypot(x + 0.5 - this.d.getX(), z + 0.5 - this.d.getZ()) * 0.06;
            if (way != null) {
                double ahead = off.dot(way) / flat;
                score += ahead > 0.75 ? 6 : ahead < -0.2 ? 3 : 0;
            }
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > y + 1) score += 3; // under a tree, if it must
            if (score >= least) continue;
            int on = this.bed(level, x, y, z, wild);
            if (on == Integer.MIN_VALUE) continue;
            Vec3 at = new Vec3(x + 0.5, on, z + 0.5);
            if (!this.clear(level, at.add(0, 1.4, 0), round.add(0, 1.4, 0))) score += 5;
            if (score >= least) continue;
            least = score;
            best = at;
        }
        return best;
    }

    /** How high it would lie there, if there's room and it isn't somebody's garden. */
    private int bed(ServerLevel level, int x, int y, int z, boolean wild) {
        int low = y, high = y;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + i, z + j);
            low = Math.min(low, h);
            high = Math.max(high, h);
            if (high - low > 1) return Integer.MIN_VALUE;
            BlockState s = level.getBlockState(new BlockPos(x + i, h - 1, z + j));
            if (!s.getFluidState().isEmpty() || s.is(Blocks.MAGMA_BLOCK) || s.is(BlockTags.CAMPFIRES)) return Integer.MIN_VALUE;
        }
        for (BlockPos b : BlockPos.betweenClosed(x - 2, low - 1, z - 2, x + 2, high - 1, z + 2)) if (level.getBlockState(b).getBlock() instanceof FarmlandBlock) return Integer.MIN_VALUE;
        BlockPos ground = new BlockPos(x, y - 1, z);
        BlockState s = level.getBlockState(ground);
        if (!s.isFaceSturdy(level, ground, Direction.UP) || wild && !wild(s)) return Integer.MIN_VALUE;
        return level.noCollision(this.d, this.d.getDimensions(this.d.getPose()).makeBoundingBox(new Vec3(x + 0.5, high + 0.02, z + 0.5))) ? high : Integer.MIN_VALUE;
    }

    // ================================================================ going there

    private void go(ServerLevel level, ServerPlayer p) {
        this.age++;
        double flat = this.post.subtract(this.d.position()).horizontalDistance();
        if (this.d.isFlyingNow()) {
            if (this.age < 900) this.to = this.post;
            return;
        }
        if (!this.d.atEase() && !this.d.isInWater()) return; // it's still saying hello
        if (flat < 0.6 || this.tries > 3 && flat < 3.5) {
            this.turn();
            return;
        }
        if (this.age >= 900) { // never mind, then
            this.stop();
            this.coolOff = 600;
            return;
        }
        if (flat > 26 || this.wings && flat > 3.5) {
            this.to = this.post;
            return;
        }
        boolean done = this.d.getNavigation().isDone();
        if (done && this.age % 10 == 0 && ++this.tries > 6) { // it isn't getting there like this
            if (this.above) {
                this.bar(level, BlockPos.containing(this.face));
                if (this.choose(level, p)) this.setOff();
                else this.up(false);
                return;
            }
            this.wings = true;
        }
        if (done && flat < 4) this.d.getMoveControl().setWantedPosition(this.post.x, this.post.y, this.post.z, 0.9);
        else if (this.age % (done ? 10 : 20) == 0) this.d.getNavigation().moveTo(this.post.x, this.post.y, this.post.z, this.above ? 0.8 : 0.95);
    }

    /** Round to face it, and down. */
    private void turn() {
        this.d.getNavigation().stop();
        Vec3 way = this.face.subtract(this.d.position());
        if (way.horizontalDistanceSqr() > 0.1) {
            float want = (float) Math.toDegrees(Math.atan2(-way.x, way.z)), yaw = Mth.approachDegrees(this.d.getYRot(), want, 6F);
            this.d.setYRot(yaw);
            this.d.setYBodyRot(yaw);
            this.d.setYHeadRot(yaw);
            if (Math.abs(Mth.wrapDegrees(want - yaw)) > 10) return;
        }
        this.step = Step.LIE;
        this.settled = true;
        this.d.setOrderedToSit(true);
        this.d.setInSittingPose(true);
        this.rest = 0;
        this.stay = 1500 + this.d.getRandom().nextInt(1500);
        this.fidget = 400 + this.d.getRandom().nextInt(800);
        this.purrIn = 30;
        this.purred = 0;
        this.far = 0;
    }

    // ================================================================ being there

    private void rest(ServerLevel level, ServerPlayer p) {
        this.rest++;
        this.d.getNavigation().stop();
        if (!this.d.isInSittingPose()) this.d.setInSittingPose(true); // the game's own pets jump up when you're hurt close by
        boolean window = !this.under && p.distanceToSqr(this.d) < 14 * 14; // it can't see you through the wall, but it knows perfectly well where you are
        Vec3 look = window ? p.getEyePosition() : this.face;
        this.d.getLookControl().setLookAt(look.x, look.y, look.z, 6F, 30F);
        if (this.above) this.purr(p);
        if (--this.fidget <= 0) {
            this.fidget = 900 + this.d.getRandom().nextInt(1500);
            this.d.act(this.d.getRandom().nextInt(3) == 0 ? "yawn" : "look");
        }
        if (this.rest % 40 != 0) return;
        this.under = this.down(level, p);
        this.mine |= this.under;
        if (!this.under) {
            if (this.above) this.move(level, p);
            else if (this.rest > this.stay && this.home(level, p)) { // it lives here. It has things to do, and then it'll look in again
                this.stop();
                this.yard = 3600 + this.d.getRandom().nextInt(3600);
            }
            return;
        }
        if (this.rest < 240) return;
        Vec3 top = this.column(level, p);
        if (this.above && top.subtract(this.face).horizontalDistance() < (top.y - p.getY() <= 6 ? 3.5 : 7) && top.y - p.getY() <= 26) return;
        if (this.above || this.overhead(level, p) != null) this.move(level, p);
    }

    private void move(ServerLevel level, ServerPlayer p) {
        Vec3 was = this.post;
        if (this.choose(level, p) && this.post.distanceToSqr(was) > 2.5 * 2.5) this.setOff();
    }

    private boolean home(ServerLevel level, ServerPlayer p) {
        GlobalPos home = this.d.getHome();
        return home != null && home.dimension().equals(level.dimension()) && home.pos().closerToCenterThan(p.position(), 40);
    }

    /** Now and then. A little sooner, if you're coming the right way. */
    private void purr(ServerPlayer p) {
        double now = p.distanceTo(this.d);
        this.purrIn--;
        this.purred++;
        this.far = Math.max(this.far, now);
        if (this.purrIn > 0 && (this.purred < 300 || now > this.far - 4) || now > 26) return;
        this.d.playSound(ModSounds.PURR.get(), now > 14 ? 1.9F : 1.2F, this.d.getVoicePitch());
        this.purrIn = 700 + this.d.getRandom().nextInt(500);
        this.purred = 0;
        this.far = now;
    }

    /** It can tell when you're in a bad way. It says so once, from the way out, and doesn't go on about it. */
    private void mind(ServerLevel level, ServerPlayer p) {
        if (this.called) {
            if (level.getGameTime() - this.calledAt > 6000 && p.getHealth() >= p.getMaxHealth() * 0.9F) this.called = false;
            return;
        }
        if (p.hurtTime <= 0 || p.getHealth() > p.getMaxHealth() * 0.35F) return;
        this.called = true;
        this.calledAt = level.getGameTime();
        this.answer(p);
        this.d.act("look");
    }

    private void answer(ServerPlayer p) {
        hear(p, this.d, this.open != null ? this.open.add(0, 1, 0) : this.d.getEyePosition(), 14, 2.5F);
    }

    /** Its voice, from over there, loud enough to reach you and nobody else. */
    static void hear(ServerPlayer p, DragonEntity d, Vec3 from, double near, float volume) {
        Vec3 ear = p.getEyePosition(), way = from.subtract(ear), at = way.length() <= near ? from : ear.add(way.normalize().scale(near));
        p.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(d.callSound()), SoundSource.NEUTRAL, at.x, at.y, at.z, volume, d.getVoicePitch(), d.getRandom().nextLong()));
    }
}
