package dev.skyborne.entity;

import java.util.ArrayList;
import java.util.List;

import dev.skyborne.block.RoostBlock;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * On a clear morning, if you're about, the ones that live at home get up and go round over the house a few times before breakfast.
 * Not every morning, and never more than four of them. One stays in bed. Whatever they leave on the roost for you is what they
 * came back with; and if nobody felt like flying, it's there anyway.
 */
public final class DawnFlight implements DragonEntity.Pilot {
    private enum Step { NONE, WAIT, OUT, UP, BACK }

    private static final int MOST = 4, ROUNDS = 20 * 24;

    private final DragonEntity d;
    private Step step = Step.NONE;
    private int age, left, slot;
    private Vec3 round = Vec3.ZERO;
    private @Nullable Vec3 door;
    /** What it is going to leave on the roost. Whatever else happens this morning, that gets there. */
    private final List<ItemStack> gifts = new ArrayList<>();
    /** It has one of them in its mouth, or it had when the world was put away. */
    private boolean mouthful;

    DawnFlight(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE;
    }

    /** Still down here and about to go: nothing else should be deciding where it walks. */
    boolean leaving() {
        return this.step == Step.WAIT || this.step == Step.OUT;
    }

    // ================================================================ getting up

    /** Server: it has just woken up at home. True if it's going out, and then the gifts are its business. */
    boolean up(ServerLevel level, List<ItemStack> gifts) {
        if (this.busy() || !this.fair(level) || !(this.d.getOwner() instanceof ServerPlayer p) || !this.feelsLikeIt(level, p)) return false;
        List<DragonEntity> others = this.others(level);
        if (others.size() >= MOST) return false;
        Personality mood = this.d.getPersonality();
        if (mood == Personality.LAZY && this.d.getRandom().nextInt(6) > 0) { // it has looked at the weather, and it's bed again
            this.d.nap(500 + this.d.getRandom().nextInt(300));
            return false;
        }
        this.gifts.addAll(gifts);
        this.slot = others.size();
        this.age = 0;
        this.left = 100 + this.slot * 30 + this.d.getRandom().nextInt(40) + (mood == Personality.SHY ? 80 : mood == Personality.BRAVE ? -30 : 0);
        this.step = Step.WAIT;
        return true;
    }

    private List<DragonEntity> others(ServerLevel level) {
        return level.getEntitiesOfClass(DragonEntity.class, new AABB(this.d.blockPosition()).inflate(72, 48, 72), o -> o != this.d && o.dawnFlight().busy());
    }

    /** Two mornings in three, and the same two for all of yours. The one that goes everywhere with you mostly waits for you instead. */
    private boolean feelsLikeIt(ServerLevel level, ServerPlayer p) {
        int morning = Math.floorMod((int) Math.floorDiv(level.getDefaultClockTime() + 1000L, 24000L) * 7 + p.getUUID().hashCode() % 1000, 12);
        if (!this.d.comesAlong()) return morning < 8;
        return morning < 4 && p.distanceToSqr(this.d) > 10 * 10;
    }

    /** Good flying weather, somebody to see it, and it's in a state to go. */
    private boolean fair(ServerLevel level) {
        BlockPos home = this.d.getHomePos();
        if (home == null || !this.d.homeHere(level) || !level.isLoaded(home) || !(level.getBlockState(home).getBlock() instanceof RoostBlock)) return false;
        long t = Math.floorMod(level.getDefaultClockTime(), 24000L);
        return (t > 23200 || t < 3000) && !level.isRaining() && this.d.isTame() && this.d.getKeeper() == null && !this.d.isBaby() && !this.d.isLeashed() && !this.d.isOrderedToSit()
                && this.d.feeling() >= 1 && home.closerToCenterThan(this.d.position(), 26) && this.watched(level, 96);
    }

    private boolean watched(ServerLevel level, double far) {
        BlockPos home = this.d.getHomePos();
        return home != null && this.d.getOwner() instanceof ServerPlayer p && p.level() == level && p.isAlive() && !p.isSpectator() && home.closerToCenterThan(p.position(), far);
    }

    // ================================================================ every tick

    /** Server. True while it's busy with this. */
    boolean tick(ServerLevel level) {
        if (this.step == Step.NONE) {
            this.letGo();
            if (!this.gifts.isEmpty() && this.d.tickCount % 20 == 0) this.deliver(level); // left over from a morning that was cut short
            return false;
        }
        this.age++;
        if (this.wanted()) {
            this.stop(level);
            return false;
        }
        switch (this.step) {
            case WAIT -> {
                if (!this.d.atEase() || !this.fair(level)) {
                    this.stop(level);
                    break;
                }
                if (this.left == 30) this.d.act("yawn");
                if (--this.left > 0) break;
                if (this.d.isOpen(level, this.d.getBlockX(), this.d.getBlockZ(), Mth.floor(this.d.getY()), false)) {
                    this.takeOff(level);
                    break;
                }
                // there's a roof on it. Out by the door, if there is one it fits through
                this.door = this.d.wayOutside(level);
                if (this.door == null) {
                    this.stop(level);
                    break;
                }
                this.step = Step.OUT;
                this.left = 240;
            }
            case OUT -> {
                if (--this.left <= 0 || this.door == null || this.d.isInWater()) {
                    this.stop(level);
                    break;
                }
                if (this.d.walkOut(level, this.door, 1.0)) this.takeOff(level);
            }
            case UP -> {
                boolean fell = !this.d.isFlyingNow() && this.age > 40; // or it never got off the ground
                if (fell || this.d.getPilot() != this || this.d.isHeadingHome() || this.age > ROUNDS || level.isRaining() || this.age % 20 == 0 && !this.watched(level, 128)) this.comeBack();
            }
            case BACK -> {
                if (this.d.isHeadingHome() && this.age < 20 * 40) break;
                if (this.d.onGround() && !this.d.isFlyingNow()) this.d.act("nuzzle");
                this.stop(level);
            }
            default -> {}
        }
        return this.leaving();
    }

    /** You've whistled, or got on, or fallen off something, or something is after one of you. Everything else can wait. */
    private boolean wanted() {
        return !this.d.isAlive() || this.d.isVehicle() || this.d.isCalled() || this.d.isCatching() || this.d.isInFormation() || this.d.getTarget() != null || this.d.hurtTime > 0 || this.d.isNetted() || this.d.isRoped()
                || this.d.isLeashed() || this.step != Step.WAIT && this.d.isOrderedToSit();
    }

    /** Server. Over, whatever it was doing. The gift is on the roost all the same. */
    void stop(@Nullable ServerLevel level) {
        if (this.step == Step.NONE) return;
        if (this.d.getPilot() == this) this.d.setPilot(null);
        this.step = Step.NONE;
        this.door = null;
        this.letGo();
        if (level != null) this.deliver(level);
    }

    private void letGo() {
        if (!this.mouthful) return;
        this.mouthful = false;
        this.d.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    private void deliver(ServerLevel level) {
        BlockPos home = this.d.getHomePos();
        if (home == null || !this.d.homeHere(level)) { // it has no bed to leave them on any more
            for (ItemStack gift : this.gifts) this.d.spawnAtLocation(level, gift);
            this.gifts.clear();
            return;
        }
        if (!level.isLoaded(home)) return;
        for (ItemStack gift : this.gifts) this.d.putGift(level, gift);
        this.gifts.clear();
    }

    // ================================================================ in the air

    private void takeOff(ServerLevel level) {
        List<DragonEntity> others = this.others(level);
        DragonEntity first = others.stream().filter(o -> o.getPilot() == o.dawnFlight()).findFirst().orElse(null);
        this.round = first != null ? first.dawnFlight().round : this.highest(level);
        this.step = Step.UP;
        this.age = 0;
        this.d.setPilot(this);
        this.d.takeOffIfGrounded();
        if (first == null) this.d.playSound(this.d.callSound(), 1.0F, this.d.getVoicePitch()); // the first one up says so
    }

    /** Over the highest bed there is here, and well clear of the roof. */
    private Vec3 highest(ServerLevel level) {
        BlockPos top = this.d.getHomePos();
        for (DragonEntity o : level.getEntitiesOfClass(DragonEntity.class, new AABB(top).inflate(40), o -> o != this.d && o.isTame() && o.homeHere(level))) {
            BlockPos p = o.getHomePos();
            if (p != null && p.getY() > top.getY() && p.closerThan(top, 40)) top = p;
        }
        int roof = level.isLoaded(top) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, top.getX(), top.getZ()) : top.getY();
        return new Vec3(top.getX() + 0.5, Math.max(roof, top.getY()) + 13, top.getZ() + 0.5);
    }

    @Override
    public boolean active() {
        return this.step == Step.UP;
    }

    @Override
    public void fly(DragonEntity d, ServerLevel level) {
        if (this.step != Step.UP) {
            d.setPilot(null);
            return;
        }
        // round and round, each a little further out and a little higher than the last
        double wide = 13 + this.slot * 3.5, a = Math.atan2(d.getZ() - this.round.z, d.getX() - this.round.x) + 0.55;
        double y = this.round.y + this.slot * 1.6 + Math.sin(this.age * 0.035 + this.slot) * 2.2;
        Vec3 to = new Vec3(this.round.x + Math.cos(a) * wide, y, this.round.z + Math.sin(a) * wide);
        if (!level.isLoaded(BlockPos.containing(to))) {
            this.comeBack();
            return;
        }
        if (this.age < 24 && d.getY() < this.round.y - 5) to = d.position().add(0, 9, 0); // straight up first, out of whatever yard this is
        FlightPhysics.steer(d, to, 0.95, true);
        if (this.age == 220 && d.getPersonality() == Personality.PLAYFUL) d.roll(level, this.slot % 2 == 0 ? 1 : -1);
    }

    /** That'll do. Down again, with whatever it found up there, and it walks in by itself. */
    private void comeBack() {
        if (this.d.getPilot() == this) this.d.setPilot(null);
        this.step = Step.BACK;
        this.age = 0;
        if (!this.gifts.isEmpty() && this.d.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) {
            this.d.setItemSlot(EquipmentSlot.MAINHAND, this.gifts.getFirst().copy());
            this.d.setDropChance(EquipmentSlot.MAINHAND, 0F); // the real one is still in the list
            this.mouthful = true;
        }
        this.d.goHomeAlone();
    }

    void save(ValueOutput output) {
        if (this.gifts.isEmpty()) return;
        var list = output.list("DawnGifts", ItemStack.CODEC);
        for (ItemStack gift : this.gifts) list.add(gift);
        output.putBoolean("DawnMouthful", this.mouthful);
    }

    void load(ValueInput input) {
        this.gifts.clear();
        for (ItemStack gift : input.listOrEmpty("DawnGifts", ItemStack.CODEC)) this.gifts.add(gift);
        this.mouthful = input.getBooleanOr("DawnMouthful", false);
    }
}
