package dev.skyborne.entity;

import java.util.Comparator;
import java.util.List;

import dev.skyborne.aerie.AerieScore;
import dev.skyborne.block.RoostBlock;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * You put down a bed, and the dragon that's with you comes in to see what you've done with the place. It goes up to two or three
 * things, has a good look, and then it lies down in the bed or it lies down next to it. A place that has nothing in it for its
 * kind it puts up with, mostly. Some nights it's found asleep by the pond.
 */
public final class LooksRound {
    private enum Step { NONE, WAIT, GO, LOOK, BED }

    private static final int EACH = 120, LOOKING = 44;

    private final DragonEntity d;
    private Step step = Step.NONE;
    private @Nullable ServerPlayer player;
    private BlockPos bed = BlockPos.ZERO;
    private List<AerieScore.Sight> sights = List.of();
    private int at, left, off;
    private boolean pleased, walked;
    private @Nullable Vec3 next;
    /** What it will have said about the place by the time it lies down. Null if you've been told already. */
    private @Nullable Component words;
    /** Only the one new thing: it isn't moving in, so it won't be lying down either. */
    private boolean passing;

    // ---- the nights it sleeps somewhere else
    private long decided = Long.MIN_VALUE, strayed = -10;
    private @Nullable Vec3 ownSpot;

    LooksRound(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE;
    }

    // ================================================================ being shown a place

    /** Server: somebody has put down a roost. If one of theirs is with them and has nowhere to sleep, it does now. */
    public static void invite(ServerLevel level, ServerPlayer p, BlockPos bed) {
        if (!(level.getBlockEntity(bed) instanceof RoostBlockEntity roost) || roost.dragonId() != null) return;
        DragonEntity d = level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(24, 12, 24),
                        o -> o.isTame() && o.isOwnedBy(p) && !o.isBaby() && !o.isVisitor() && o.getHome() == null).stream()
                .min(Comparator.<DragonEntity>comparingInt(o -> o.isCompanion() ? 0 : free(o) ? 1 : 2).thenComparingDouble(o -> o.distanceToSqr(p))).orElse(null);
        if (d == null) return;
        roost.setDragon(d.getUUID());
        roost.setKeeper(p.getUUID());
        d.setDragonHome(bed, roost.rescan().tier());
        if (d.waits.settled() || d.waits.busy()) d.waits.stop(); // it was only lying at the door because you were in here
        if (free(d)) d.looksRound().begin(level, p, bed, roost.score(), true);
    }

    private static boolean free(DragonEntity d) {
        return d.atEase() && !d.isBusy() && !d.isAsleep() && !d.isOrderedToSit() && !d.isBaby();
    }

    /** Server: you've given it this bed yourself, and heard what there is to hear. It would still like to see the place. */
    public static void shown(DragonEntity d, Player player, BlockPos bed) {
        if (d.waits.settled() || d.waits.busy()) d.waits.stop();
        if (player instanceof ServerPlayer p && d.level() instanceof ServerLevel level && free(d) && level.getBlockEntity(bed) instanceof RoostBlockEntity roost) {
            d.looksRound().begin(level, p, bed, roost.score(), false);
        }
    }

    /** Server: the roost has looked about it again. If there's something there now that this one always wanted, it goes over to see. Once a day, if that. */
    public static void notice(DragonEntity d, BlockPos bed, AerieScore before, AerieScore now) {
        int fresh = AerieScore.fresh(before, now);
        if (fresh == 0 || !(d.getOwner() instanceof ServerPlayer p) || !(d.level() instanceof ServerLevel level) || p.level() != level) return;
        if (!free(d) || DragonEntity.isNight(level)
                || !bed.closerToCenterThan(p.position(), 20) || !bed.closerToCenterThan(d.position(), 24) || othersAt(level, p)) return;
        AerieScore only = new AerieScore(0, 0, 0, 0, 0, 0, 0, fresh, now.kind());
        List<AerieScore.Sight> one = AerieScore.sights(level, bed, only, 1, true);
        if (one.isEmpty() || !Journey.today(p, "liked_" + d.getUUID())) return;
        LooksRound l = d.looksRound();
        l.begin(level, p, bed, now, false);
        l.sights = one;
        l.words = only.praise(0);
        l.passing = true;
    }

    private static boolean othersAt(ServerLevel level, ServerPlayer p) {
        return !level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(32), o -> o.looksRound().busy() && o.isOwnedBy(p)).isEmpty();
    }

    private void begin(ServerLevel level, ServerPlayer p, BlockPos bed, AerieScore score, boolean speak) {
        if (othersAt(level, p)) return; // one at a time, please
        this.player = p;
        this.bed = bed.immutable();
        this.pleased = score.likes() > 0 && !score.spoilt();
        this.sights = AerieScore.sights(level, bed, score, this.d.getPersonality() == Personality.LAZY ? 1 : 3, false);
        this.words = !speak ? null : this.pleased ? score.praise((int) Journey.day(level)) : score.wish((int) Journey.day(level));
        this.passing = false;
        this.next = null;
        this.at = this.off = 0;
        this.left = 30 + this.d.getRandom().nextInt(20);
        this.step = Step.WAIT;
    }

    void stop() {
        this.step = Step.NONE;
        this.player = null;
        this.sights = List.of();
        this.words = null;
    }

    // ================================================================ every tick

    /** Server. True while it's busy with this. */
    boolean tick(ServerLevel level) {
        if (this.step == Step.NONE) return false;
        ServerPlayer p = this.player;
        if (this.d.atEase()) this.off = 0;
        else if (!this.d.isInWater()) this.off++; // a hop down a step isn't the end of it, and nor is wading
        boolean over = p == null || p.isRemoved() || !p.isAlive() || p.level() != level || !this.bed.closerToCenterThan(p.position(), 30) || this.off > 15 || this.d.isVehicle()
                || this.d.isCalled() || this.d.isCatching() || this.d.isHeadingHome() || this.d.getTarget() != null || this.d.hurtTime > 0 || this.d.isOrderedToSit() || !(level.getBlockState(this.bed).getBlock() instanceof RoostBlock);
        if (over) {
            this.stop();
            return false;
        }
        switch (this.step) {
            case WAIT -> {
                if (this.left == 20) this.d.act("look");
                this.d.getNavigation().stop();
                this.d.getLookControl().setLookAt(Vec3.atCenterOf(this.bed));
                if (--this.left <= 0) this.next();
            }
            case GO -> {
                Vec3 there = Vec3.atCenterOf(this.sights.get(this.at).at());
                boolean arrived = this.walk(there, this.d.getBbWidth() * 0.5 + 2.4);
                if (!arrived && --this.left > 0) break;
                if (!arrived && this.d.position().distanceToSqr(there) > 9 * 9) { // it can't get in there. Never mind
                    this.at++;
                    this.next();
                    break;
                }
                this.step = Step.LOOK;
                this.left = LOOKING;
            }
            case LOOK -> this.look(level);
            case BED -> {
                Vec3 to = this.pleased ? Vec3.atBottomCenterOf(this.bed).add(0, 0.4, 0) : this.beside(p);
                double x = p.getX() - to.x, z = p.getZ() - to.z, room = this.d.getBbWidth() * 0.5 + 0.9;
                if (x * x + z * z < room * room) { // you're standing in it. It can wait
                    this.d.getNavigation().stop();
                    this.d.getLookControl().setLookAt(p);
                    Vec3 off = this.d.position().subtract(p.position()).multiply(1, 0, 1);
                    double far = this.d.noseReach() + 1.2;
                    if (off.lengthSqr() > 0.01 && off.lengthSqr() < far * far) Dread.walk(this.d, p.position().add(off.normalize().scale(far + 0.6)), 0.8, this.left % 10 == 0); // but not with its nose in your ear
                    if (--this.left <= 0) this.lieDown(level, p);
                    break;
                }
                boolean there = this.pleased ? this.d.stepUpTo(to, this.d.getBbWidth() * 0.35 + 0.3) : this.walk(to, 1.2);
                if (there || --this.left <= 0) this.lieDown(level, p);
            }
            default -> {}
        }
        return this.step != Step.NONE;
    }

    private void next() {
        this.walked = false;
        if (this.at < this.sights.size()) {
            this.step = Step.GO;
            this.left = EACH;
        } else if (this.passing) {
            if (this.player != null && this.words != null) this.tell(this.player, "looks.skyborne.new");
            this.stop();
        } else {
            this.step = Step.BED;
            this.left = EACH + 40;
        }
    }

    /** As far as a path will take it, and the last few steps by eye: something this wide tends to stop just short. */
    private boolean walk(Vec3 to, double reach) {
        double x = to.x - this.d.getX(), z = to.z - this.d.getZ(), flat = x * x + z * z;
        this.d.getLookControl().setLookAt(to);
        if (flat <= reach * reach && Math.abs(to.y - this.d.getY()) < 6) {
            this.d.getNavigation().stop();
            return true;
        }
        if (this.walked && flat < 6 * 6 && this.d.getNavigation().isDone()) {
            this.d.getMoveControl().setWantedPosition(to.x, this.d.getY(), to.z, 0.85);
        } else if (!this.walked || this.left % 20 == 0) {
            this.d.getNavigation().moveTo(to.x, to.y, to.z, 0.85);
            this.walked = true;
        }
        return false;
    }

    private void look(ServerLevel level) {
        AerieScore.Sight s = this.sights.get(this.at);
        Vec3 to = Vec3.atCenterOf(s.at());
        this.d.getNavigation().stop();
        this.d.getLookControl().setLookAt(to.x, to.y, to.z, 12F, 40F);
        this.d.setYRot(net.minecraft.util.Mth.approachDegrees(this.d.getYRot(), (float) Math.toDegrees(Math.atan2(this.d.getX() - to.x, to.z - this.d.getZ())), 4F));
        if (this.left == LOOKING - 14) {
            if (!s.good()) {
                this.d.act("sneeze");
                this.d.playSound(ModSounds.SNEEZE.get(), 0.6F, this.d.getVoicePitch());
            } else if (this.at == 0) { // the first one gets a rumble. The others it only looks at
                this.d.act("nuzzle");
                this.d.playSound(ModSounds.PURR.get(), 0.6F, this.d.getVoicePitch());
                level.sendParticles(ParticleTypes.HEART, this.d.getX(), this.d.getY() + this.d.getBbHeight() + 0.2, this.d.getZ(), 1, 0.3, 0.2, 0.3, 0);
            } else {
                this.d.act(this.d.getPersonality() == Personality.PLAYFUL ? "bow" : "look");
            }
        }
        if (--this.left > 0) return;
        this.at++;
        this.next();
    }

    /** Next to it, where you can see it from where you are, but not on top of you. */
    private Vec3 beside(ServerPlayer p) {
        if (this.next != null) return this.next;
        Vec3 mid = Vec3.atBottomCenterOf(this.bed), way = p.position().subtract(mid).multiply(1, 0, 1);
        Vec3 side = (way.lengthSqr() < 0.5 ? new Vec3(1, 0, 0) : way.normalize()).yRot((float) Math.PI / 2).scale(this.d.getBbWidth() * 0.5 + 1.2);
        Vec3 one = mid.add(side), other = mid.subtract(side);
        return this.next = one.distanceToSqr(this.d.position()) < other.distanceToSqr(this.d.position()) ? one : other;
    }

    private void lieDown(ServerLevel level, ServerPlayer p) {
        if (this.words != null) this.tell(p, this.pleased ? "looks.skyborne.in" : "looks.skyborne.beside");
        boolean night = DragonEntity.isNight(level), wet = level.isRaining();
        this.stop();
        if (night || wet) this.d.act("yawn"); // bedtime comes round by itself
        else this.d.nap(300 + this.d.getRandom().nextInt(300));
    }

    private void tell(ServerPlayer p, String key) {
        p.sendSystemMessage(Component.translatable(key, this.d.getDisplayName()).append(" ").append(this.words).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    // ================================================================ where it sleeps

    private static long nightOf(ServerLevel level) {
        return Math.floorDiv(level.getDefaultClockTime() - 12000L, 24000L);
    }

    /**
     * Where it lies down tonight: its bed. Unless there's nothing at all about the place for one of its kind, and there is, just
     * over there. Never two nights running, and never again once you've given it one thing it likes.
     */
    Vec3 tonight(ServerLevel level, Vec3 inBed, boolean bedtime) {
        if (!bedtime) return inBed;
        long night = nightOf(level);
        if (this.decided != night) {
            this.decided = night;
            this.ownSpot = Math.abs(night - this.strayed) > 1 && this.d.getRandom().nextInt(3) > 0 ? this.somewhereBetter(level) : null;
            if (this.ownSpot != null) this.strayed = night;
        }
        // somebody has built on it since, or moved the bed to the other side of the hill
        if (this.ownSpot != null && this.d.tickCount % 20 == 0 && !this.d.isAsleep() && (this.ownSpot.distanceToSqr(inBed) > 24 * 24 || !this.fits(level, BlockPos.containing(this.ownSpot)))) this.ownSpot = null;
        return this.ownSpot == null ? inBed : this.ownSpot;
    }

    /** Tonight's one of those nights. */
    boolean sleepsOut() {
        return this.ownSpot != null;
    }

    private @Nullable Vec3 somewhereBetter(ServerLevel level) {
        BlockPos home = this.d.getHomePos();
        if (home == null || this.d.getKeeper() != null || this.d.isBaby() || !level.isLoaded(home) || !(level.getBlockEntity(home) instanceof RoostBlockEntity roost) || roost.usedToIt()) return null;
        AerieScore score = roost.rescan();
        if (score.likes() > 0) return null;
        DragonSpecies kind = this.d.getSpecies();
        RandomSource r = this.d.getRandom();
        Vec3 best = null;
        double most = 0;
        for (int i = 0; i < 28; i++) {
            double way = r.nextDouble() * Math.PI * 2, far = 5 + r.nextDouble() * 10;
            int x = home.getX() + (int) Math.round(Math.cos(way) * far), z = home.getZ() + (int) Math.round(Math.sin(way) * far);
            if (!level.hasChunksAt(x - 4, z - 4, x + 4, z + 4)) continue;
            BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (Math.abs(p.getY() - home.getY()) > 9 || !this.fits(level, p)) continue;
            double suits = AerieScore.suits(level, p, kind) + switch (kind) {
                case TWINSTORM, RIMEBACK -> Math.min(1.5, (p.getY() - home.getY()) * 0.25); // the roof, for instance
                case NIGHTGLIDE -> level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > p.getY() + 1 ? 1 : 0;
                default -> 0;
            };
            if (suits < 1 || suits <= most) continue;
            most = suits;
            best = Vec3.atBottomCenterOf(p);
        }
        return best;
    }

    /** Firm ground, with nothing in it that burns or drowns, and room for all of it. The water's edge will do. The water won't. */
    private boolean fits(ServerLevel level, BlockPos p) {
        BlockState under = level.getBlockState(p.below());
        if (!level.getBlockState(p).getFluidState().isEmpty() || !under.isFaceSturdy(level, p.below(), Direction.UP) || under.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                || under.is(net.minecraft.tags.BlockTags.LEAVES)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos q = p.relative(side);
            BlockState s = level.getBlockState(q), b = level.getBlockState(q.below());
            if (s.is(net.minecraft.tags.BlockTags.FIRE) || s.is(net.minecraft.tags.BlockTags.CAMPFIRES) || s.getFluidState().is(FluidTags.LAVA) || b.getFluidState().is(FluidTags.LAVA)) return false;
        }
        Vec3 at = Vec3.atBottomCenterOf(p).add(0, 0.02, 0);
        return level.noCollision(this.d, this.d.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(at));
    }

    void save(ValueOutput output) {
        if (this.strayed >= 0) output.putLong("SleptOut", this.strayed);
    }

    void load(ValueInput input) {
        this.strayed = input.getLongOr("SleptOut", -10);
    }
}
