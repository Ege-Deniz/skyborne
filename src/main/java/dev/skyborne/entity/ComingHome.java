package dev.skyborne.entity;

import java.util.Comparator;
import java.util.List;

import dev.skyborne.progress.Journey;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * You've been gone for a good while, and now there's something in the sky a long way off, and they know what it is. One of them
 * calls and sends up a light, and then another. They come out to meet you, fly the last bit home at your side, and go back to
 * whatever it was they were doing. Two of them. The others will see you when you get there.
 */
final class ComingHome {
    private enum Step { NONE, SOON, UP, OUT, BESIDE }

    /** How long is a good while, how far off they know you, and how long they'll fly about with you if you don't come down. */
    private static final int AGES = 20 * 60 * 8, SEES = 170, LONG = 20 * 60;
    private static final int MOST = 2;

    private final DragonEntity d;
    private Step step = Step.NONE;
    private @Nullable ServerPlayer who;
    private int wait, age, side, puffs;
    /** When it last saw you, by the world's own clock. Its home isn't there while you're away, so it can't very well count. */
    private long seen = -1;
    /** Where it is flying to, on the way out. */
    @Nullable Vec3 to;

    ComingHome(DragonEntity d) {
        this.d = d;
    }

    boolean busy() {
        return this.step != Step.NONE;
    }

    /** Close enough to turn round and fly along. */
    boolean beside() {
        return this.step == Step.BESIDE;
    }

    void save(ValueOutput output) {
        output.putLong("SeenYou", this.seen);
    }

    void load(ValueInput input) {
        this.seen = input.getLongOr("SeenYou", -1);
    }

    void stop() {
        this.step = Step.NONE;
        this.who = null;
        this.to = null;
    }

    // ================================================================ noticing

    /** Server, once a second. */
    void look(ServerLevel level, @Nullable LivingEntity owner) {
        long now = level.getGameTime();
        if (this.seen < 0 || this.seen > now) this.seen = now;
        if (!(owner instanceof ServerPlayer p) || p.level() != level) return;
        double far = p.position().subtract(this.d.position()).horizontalDistance();
        if (this.d.comesAlong()) this.seen = now;
        if (this.d.comesAlong() || far > SEES) return;
        if (now - this.seen > AGES && far > 45 && flying(p)) {
            if (!this.towards(p)) return; // only passing
            if (this.ready(level) && Journey.sinceNoted(p, "came_out") > AGES) welcome(level, p, this.d);
        }
        this.seen = now;
    }

    private static boolean flying(ServerPlayer p) {
        return p.isFallFlying() || p.getVehicle() instanceof DragonEntity on && on.isFlyingNow();
    }

    private boolean towards(ServerPlayer p) {
        Vec3 going = p.getKnownMovement().multiply(1, 0, 1), here = this.d.position().subtract(p.position()).multiply(1, 0, 1);
        return going.length() > 0.15 && going.normalize().dot(here.normalize()) > 0.75;
    }

    /** At home, with nothing on. Asleep is all right. Told to sit there isn't. */
    private boolean ready(ServerLevel level) {
        GlobalPos home = this.d.getHome();
        return this.step == Step.NONE && home != null && home.dimension().equals(level.dimension()) && home.pos().closerToCenterThan(this.d.position(), 48) && !this.d.isBaby() && !this.d.comesAlong()
                && this.d.atEase() && !this.d.down.spent() && !this.d.shelter().busy() && !this.d.fetch().busy() && (!this.d.isOrderedToSit() || this.d.isAsleep()) && this.d.feeling() >= 2;
    }

    /** One look round, by whoever saw you first, and that settles who goes. */
    private static void welcome(ServerLevel level, ServerPlayer p, DragonEntity first) {
        Journey.note(p, "came_out", "");
        int with = level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(64), o -> o.isInFormationWith(p)).size();
        List<DragonEntity> about = level.getEntitiesOfClass(DragonEntity.class, first.getBoundingBox().inflate(48), o -> o == first || o.isTame() && o.isOwnedBy(p) && o.comingHome.ready(level));
        about.sort(Comparator.<DragonEntity>comparingInt(o -> -o.getTrust()).thenComparingInt(DragonEntity::getId));
        for (int i = 0; i < Math.min(MOST - with, about.size()); i++) about.get(i).comingHome.begin(p, i);
    }

    private void begin(ServerPlayer p, int i) {
        this.step = Step.SOON;
        this.who = p;
        this.side = i % 2 == 0 ? 1 : -1;
        this.wait = 5 + i * 34;
        this.age = this.puffs = 0;
    }

    // ================================================================ going out

    /** Server, every tick. True while it is up to this by itself; once it's beside you it flies like anybody else on your wing. */
    boolean tick(ServerLevel level) {
        this.to = null;
        ServerPlayer p = this.who;
        if (this.step == Step.NONE) return false;
        if (this.step == Step.SOON && --this.wait > 0) return false;
        if (p == null || this.d.comesAlong()) { // you whistled for it, so now it's with you
            this.stop();
            return false;
        }
        if (this.over(level, p)) {
            boolean left = this.step != Step.SOON;
            this.stop();
            if (left) this.d.goHomeAlone();
            return false;
        }
        this.age++;
        if (this.puffs < 13) this.breathe(level);
        switch (this.step) {
            case SOON -> {
                this.d.rouse();
                this.step = Step.UP;
                this.age = 0;
            }
            case UP -> {
                this.d.getNavigation().stop();
                this.d.getLookControl().setLookAt(p, 20F, 40F);
                if (this.age == 12) {
                    this.d.act("roar");
                    this.d.playSound(this.d.callSound(), 1.5F, this.d.getVoicePitch());
                    Waits.hear(p, this.d, this.d.getEyePosition(), 20, 2.5F);
                }
                if (this.age >= 26) this.step = Step.OUT;
            }
            case OUT -> {
                Vec3 v = p.getKnownMovement(), way = v.multiply(1, 0, 1);
                way = way.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0, p.getYRot()) : way.normalize();
                if (this.d.distanceToSqr(p) < 26 * 26 && this.d.isFlyingNow()) {
                    this.step = Step.BESIDE;
                    this.d.remember("came_out");
                    return false;
                }
                // to one side of where you're about to be. Never straight at you
                this.to = p.position().add(v.scale(12)).add(new Vec3(-way.z, 0, way.x).scale(this.side * 9)).add(0, 1, 0);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean over(ServerLevel level, ServerPlayer p) {
        if (p.isRemoved() || !p.isAlive() || p.level() != level || !flying(p) || this.age > LONG || this.d.isVehicle() || this.d.getTarget() != null || this.d.down.spent() || this.d.isLeashed() || this.d.isNetted()) return true;
        GlobalPos home = this.d.getHome();
        return home == null || home.pos().distToCenterSqr(p.position()) > 260 * 260;
    }

    /** What it breathes, straight up, as soon as there's nothing over it. In the dark you can see that from a long way off. */
    private void breathe(ServerLevel level) {
        if (this.step == Step.SOON || this.step == Step.BESIDE || this.step == Step.UP && this.age < 14 || this.d.tickCount % 2 != 0) return;
        double head = this.d.getY() + this.d.getBbHeight();
        if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, this.d.getBlockX(), this.d.getBlockZ()) > head) return;
        this.puffs++;
        double y = head + this.puffs * 1.1;
        level.sendParticles(breath(this.d.getSpecies()), true, true, this.d.getX(), y, this.d.getZ(), 9, 0.3, 0.5, 0.3, 0.015);
        if (this.puffs % 4 == 0) level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, 0xFF000000 | this.d.getSpecies().color), true, true, this.d.getX(), y, this.d.getZ(), 1, 0, 0, 0, 0);
    }

    private static SimpleParticleType breath(DragonSpecies sp) {
        return switch (sp) {
            case NIGHTGLIDE -> ParticleTypes.SOUL_FIRE_FLAME;
            case CINDERHORN -> ParticleTypes.FLAME;
            case TIDEWYRM -> ParticleTypes.CLOUD;
            case RIMEBACK -> ParticleTypes.SNOWFLAKE;
            case TWINSTORM -> ParticleTypes.ELECTRIC_SPARK;
            case THORNQUILL -> ParticleTypes.HAPPY_VILLAGER;
            case DUNESKATE -> ParticleTypes.DUST_PLUME;
            case MIREHOOD -> ParticleTypes.GLOW;
            case LUMENMOTH -> ParticleTypes.END_ROD;
        };
    }
}
