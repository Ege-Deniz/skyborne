package dev.skyborne.entity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.network.NightPayload;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.ClockAdjustment;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Under the wing. Stand quietly beside a dragon that trusts you, in the rain or after dark, and it lifts the wing on your side
 * and holds it over you. A loyal one doesn't wait to be asked: if you're standing out in the rain it gets up and comes over.
 * Crouch under there at night and keep still, and you can sleep where you are.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class Shelter {
    public static final int NONE = 0, LEFT = 1, RIGHT = 2;
    /** How long it takes to fall asleep, and how long a night is. */
    private static final int DROWSY = 70, NIGHT = 110;
    /** Things worth dreaming about. Each has a line of its own. */
    private static final List<String> DREAMS = List.of("met_snare", "storm", "isle", "treasure", "leap", "star", "flutter", "grown", "caught_unasked", "fetch", "lanterns", "on_head");
    private static final Map<UUID, Shelter> SLEEPERS = new HashMap<>();

    public static void forget() {
        SLEEPERS.clear();
    }

    private final DragonEntity d;
    private @Nullable Player guest;
    private Vec3 lastAt = Vec3.ZERO;
    private int still, away, held, drowsy, asleep, coolOff, outInIt, walking;
    private boolean crouched;
    /** It lay down by itself, for this, and will get up again afterwards. */
    private boolean settled;
    private long lastTick;

    Shelter(DragonEntity d) {
        this.d = d;
    }

    /** It has somebody under its wing, or is on its way over. */
    boolean busy() {
        return this.guest != null || this.walking > 0;
    }

    /** Lying down because it wanted to, not because it was told. */
    boolean settled() {
        return this.settled;
    }

    // ================================================================ where you have to be

    /** How far out from its side the wing reaches, in blocks, by species. A Thornquill does what it can. */
    private static final float[] REACH = {2.8F, 2.8F, 2.8F, 2.8F, 2.8F, 1.0F, 2.4F, 2.6F, 1.8F};

    static double reach(DragonEntity d) {
        return REACH[d.getSpecies().ordinal()];
    }

    /** Which side of the dragon somebody is standing on, if they're close enough for that wing to cover them. Works on either side. */
    public static int sideOf(DragonEntity d, Vec3 at, double slack) {
        return side(d.yBodyRot, d.getBbWidth() / 2, reach(d), at.subtract(d.position()), slack);
    }

    /** to: from the dragon's feet to whoever it is. The wing covers a little more in front of the shoulder than behind it. */
    public static int side(float bodyYaw, double half, double reach, Vec3 to, double slack) {
        if (to.y < -1.6 || to.y > 1.6) return NONE;
        double yaw = Math.toRadians(bodyYaw), f = -to.x * Math.sin(yaw) + to.z * Math.cos(yaw), s = to.x * Math.cos(yaw) + to.z * Math.sin(yaw);
        if (f < -half * 0.75 - slack || f > half * 1.2 + slack) return NONE;
        double out = Math.abs(s);
        if (out < half * 0.3 || out > half + reach + slack) return NONE;
        return s > 0 ? LEFT : RIGHT;
    }

    private static boolean rainedOn(ServerLevel level, Player p) {
        return level.isRaining() && level.canSeeSky(p.blockPosition().above()) && level.precipitationAt(p.blockPosition().above()) != net.minecraft.world.level.biome.Biome.Precipitation.NONE;
    }

    /** Is this a moment for it? Rain, the dark, or somebody crouching down next to it. */
    private boolean wants(ServerLevel level, Player p) {
        if (rainedOn(level, p)) return this.still > 8;
        if (p.isCrouching()) return this.still > 12;
        return level.isDarkOutside() && this.still > 50;
    }

    // ================================================================ every tick

    /** Server. True while this is what the dragon is doing. */
    boolean tick(ServerLevel level) {
        this.lastTick = level.getGameTime();
        if (this.coolOff > 0) this.coolOff--;
        if (this.guest != null) {
            this.hold(level, this.guest);
            return true;
        }
        if (!this.d.isTame() || this.d.isBaby() || this.d.feeling() < 2 || this.coolOff > 0 || !this.d.atEase()) {
            this.walking = 0;
            return false;
        }
        if (this.walking > 0) {
            this.walkOver(level);
            return true;
        }
        LivingEntity owner = this.d.getOwner();
        if (!(owner instanceof Player p) || p.level() != level || p.isSpectator() || p.isPassenger() || !p.isAlive()) return false;
        double d2 = p.distanceToSqr(this.d);
        if (d2 > 22 * 22) return false;
        boolean quiet = p.position().distanceToSqr(this.lastAt) < 0.0009 && p.onGround();
        this.lastAt = p.position();
        this.still = quiet ? this.still + 1 : 0;
        if (this.crouched != p.isCrouching()) this.still = 0; // up and down is a hello. Settling in is only down
        this.crouched = p.isCrouching();
        this.outInIt = quiet && rainedOn(level, p) ? this.outInIt + 1 : 0;
        int side = sideOf(this.d, p.position(), 0);
        if (side != NONE) {
            if (this.wants(level, p)) this.begin(level, p, side);
            return false;
        }
        // you're getting wet, and you aren't going anywhere
        if (this.outInIt > 60 && this.d.feeling() >= 3 && !this.d.isOrderedToSit() && !this.d.isAsleep() && nobodyElse(level, p)) {
            this.walking = 160;
            this.d.playSound(ModSounds.PURR.get(), 0.7F, this.d.getVoicePitch());
        }
        return false;
    }

    private static boolean nobodyElse(ServerLevel level, Player p) {
        return level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(24), o -> o.shelter().guest == p || o.shelter().walking > 0 && o.isOwnedBy(p)).isEmpty();
    }

    /** Up beside you, and then round, so that it's between you and the weather. */
    private void walkOver(ServerLevel level) {
        this.walking--;
        if (!(this.d.getOwner() instanceof Player p) || p.level() != level || p.position().distanceToSqr(this.lastAt) > 1.5 || this.walking <= 0 || !level.isRaining()) {
            this.walking = 0;
            this.outInIt = 0;
            this.coolOff = 200;
            return;
        }
        Vec3 from = this.d.position().subtract(p.position()).multiply(1, 0, 1);
        Vec3 out = from.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : from.normalize();
        Vec3 spot = p.position().add(out.scale(this.d.getBbWidth() / 2 + Math.min(1.0, reach(this.d) * 0.6)));
        double gap = this.d.position().subtract(spot).horizontalDistance();
        if (gap > 1.0) {
            if (this.walking % 6 == 0) this.d.getNavigation().moveTo(spot.x, spot.y, spot.z, 1.15);
            return;
        }
        this.d.getNavigation().stop();
        // flank towards you, whichever way round is less of a turn
        float across = (float) Math.toDegrees(Math.atan2(-out.x, out.z)) + 90F;
        if (Math.abs(Mth.wrapDegrees(across - this.d.getYRot())) > 90) across += 180F;
        float yaw = Mth.approachDegrees(this.d.getYRot(), across, 7F);
        this.d.setYRot(yaw);
        this.d.setYBodyRot(yaw);
        this.d.setYHeadRot(yaw);
        if (Math.abs(Mth.wrapDegrees(across - yaw)) > 12) return;
        int side = sideOf(this.d, p.position(), 0.6);
        this.walking = 0;
        this.outInIt = 0;
        if (side == NONE) {
            this.coolOff = 100;
            return;
        }
        this.begin(level, p, side);
        if (this.guest != null && p instanceof ServerPlayer sp) {
            this.d.remember("came_over");
            Achievements.grant(sp, "wasnt_asked");
        }
    }

    private void begin(ServerLevel level, Player p, int side) {
        this.guest = p;
        this.away = this.held = this.drowsy = this.asleep = 0;
        this.d.getNavigation().stop();
        this.d.setYRot(this.d.yBodyRot);
        if (!this.d.isInSittingPose()) {
            this.settled = true;
            this.d.setOrderedToSit(true);
            this.d.setInSittingPose(true);
        }
        this.d.setRoof(side);
        this.d.playSound(ModSounds.FLAP.get(), 0.5F, 0.6F);
        this.d.playSound(ModSounds.PURR.get(), 0.8F, this.d.getVoicePitch() * 0.9F);
        this.d.remember("wing");
        Achievements.grant(p, "under_the_wing");
    }

    private void end() {
        if (this.asleep > 0) this.wake(false);
        this.d.setRoof(NONE);
        if (this.settled) {
            this.settled = false;
            this.d.setOrderedToSit(false);
            this.d.setInSittingPose(false);
        }
        this.guest = null;
        this.still = this.drowsy = this.outInIt = 0;
        this.coolOff = 30;
    }

    /** Something came up: out from under there. */
    void stop() {
        this.walking = 0;
        if (this.guest != null) this.end();
    }

    private void hold(ServerLevel level, Player p) {
        boolean here = p.isAlive() && !p.isSpectator() && p.level() == level && !p.isPassenger() && sideOf(this.d, p.position(), 0.7) != NONE;
        this.away = here ? 0 : this.away + 1;
        boolean up = this.d.hurtTime > 0 || this.d.getTarget() != null || this.d.isVehicle() || this.d.isFlyingNow() || !this.d.isOrderedToSit() && !this.d.isAsleep();
        if (this.away > 12 || up || p.level() != level) {
            this.end();
            if (up) this.coolOff = 160;
            return;
        }
        this.held++;
        boolean quiet = p.position().distanceToSqr(this.lastAt) < 0.0025;
        this.still = quiet ? this.still + 1 : 0;
        if (this.asleep == 0) this.lastAt = p.position();
        if (!this.d.isAsleep() && this.held % 50 < 30) this.d.getLookControl().setLookAt(p);
        if (this.held == 34 && !this.d.isAsleep()) this.d.act("nuzzle");
        if (this.held % 130 == 60) this.d.playSound(ModSounds.PURR.get(), 0.45F, this.d.getVoicePitch() * 0.85F);
        p.setTicksFrozen(0);
        if (this.held % 90 == 0 && p.getHealth() < p.getMaxHealth()) p.heal(1);
        if (this.held % 25 == 0) this.gatherYoung(level, p);
        if (p instanceof ServerPlayer sp) this.night(level, sp);
    }

    /** Anything small nearby comes in out of the rain as well. */
    private void gatherYoung(ServerLevel level, Player p) {
        for (DragonEntity young : level.getEntitiesOfClass(DragonEntity.class, this.d.getBoundingBox().inflate(9), o -> o.isBaby() && o.isTame() && o.isOwnedBy(p) && !o.isOrderedToSit() && !o.isCarried() && o.onGround())) {
            if (sideOf(this.d, young.position(), 0) == NONE || young.distanceToSqr(p) > 3) young.getNavigation().moveTo(p.getX(), p.getY(), p.getZ(), 1.1);
            else young.getNavigation().stop();
        }
    }

    // ================================================================ the night

    private void night(ServerLevel level, ServerPlayer p) {
        if (this.asleep > 0) {
            this.sleep(level, p);
            return;
        }
        boolean dark = level.isDarkOutside() || level.isThundering();
        if (!dark || !level.canSleepThroughNights() || level.dimensionType().defaultClock().isEmpty()) {
            this.drowsy = 0;
            return;
        }
        if (this.held == 60 && Journey.today(p, "sleepy")) {
            p.sendOverlayMessage(Component.translatable("shelter.skyborne.sleepy").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        this.drowsy = p.isCrouching() && this.still > 5 && this.held > 20 ? this.drowsy + 1 : Math.min(this.drowsy, 0);
        if (this.drowsy < DROWSY) return;
        this.drowsy = -120;
        List<Monster> about = p.isCreative() ? List.of() : level.getEntitiesOfClass(Monster.class, p.getBoundingBox().inflate(8, 5, 8), m -> m.isPreventingPlayerRest(level, p));
        if (!about.isEmpty()) {
            // it noticed before you did
            this.d.getLookControl().setLookAt(about.getFirst(), 60F, 60F);
            this.d.playSound(this.d.roarSound(), 0.5F, this.d.getVoicePitch() * 0.6F);
            p.sendOverlayMessage(Component.translatable("shelter.skyborne.not_yet", this.d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        this.asleep = 1;
        this.lastAt = p.position();
        SLEEPERS.put(p.getUUID(), this);
        p.setForcedPose(Pose.SLEEPING);
        PacketDistributor.sendToPlayer(p, new NightPayload(true, this.dream(), this.d.getDisplayName().getString()));
    }

    /** What you dream about: something the two of you did, or something only its kind would know. */
    private String dream() {
        List<String> had = this.d.getStory().all().stream().map(Memory::key).filter(DREAMS::contains).distinct().toList();
        if (!had.isEmpty() && this.d.getRandom().nextInt(5) < 3) return "dream.skyborne." + had.get(this.d.getRandom().nextInt(had.size()));
        return "dream.skyborne." + this.d.getSpecies().id + "." + this.d.getRandom().nextInt(2);
    }

    private void sleep(ServerLevel level, ServerPlayer p) {
        this.asleep++;
        if (!p.isAlive() || p.hurtTime > 0 || p.position().distanceToSqr(this.lastAt) > 0.2) {
            this.wake(false);
            return;
        }
        if (this.asleep % 45 == 0) level.sendParticles(ParticleTypes.POOF, this.d.getX(), this.d.getY() + this.d.getBbHeight() * 0.8, this.d.getZ(), 1, 0.2, 0.05, 0.2, 0.0);
        if (this.asleep < NIGHT) return;
        if (!level.isDarkOutside() && !level.isThundering()) {
            this.wake(true); // somebody else got us here
            return;
        }
        if (this.asleep % 10 == 0 && enoughAsleep(level)) {
            morning(level);
            this.wake(true);
        }
    }

    /** The same rule as for beds, counting both. */
    private static boolean enoughAsleep(ServerLevel level) {
        int awake = 0, asleep = 0;
        for (ServerPlayer o : level.players()) {
            if (o.isSpectator()) continue;
            Shelter s = SLEEPERS.get(o.getUUID());
            if (o.isSleepingLongEnough() || s != null && s.asleep >= NIGHT) asleep++;
            else awake++;
        }
        int needed = Math.max(1, Mth.ceil((awake + asleep) * level.getGameRules().get(GameRules.PLAYERS_SLEEPING_PERCENTAGE) / 100.0F));
        return asleep >= needed;
    }

    private static void morning(ServerLevel level) {
        var clock = level.dimensionType().defaultClock();
        if (level.getGameRules().get(GameRules.ADVANCE_TIME) && clock.isPresent()) {
            ClockAdjustment to = EventHooks.onSleepFinished(level, new ClockAdjustment.Marker(ClockTimeMarkers.WAKE_UP_FROM_SLEEP));
            if (to != null) to.apply(level.getServer().clockManager(), clock.get());
        }
        if (level.getGameRules().get(GameRules.ADVANCE_WEATHER) && level.isRaining()) level.resetWeatherCycle();
    }

    private void wake(boolean rested) {
        this.asleep = 0;
        this.drowsy = -200;
        if (!(this.guest instanceof ServerPlayer p)) return;
        SLEEPERS.remove(p.getUUID());
        p.setForcedPose(null);
        PacketDistributor.sendToPlayer(p, new NightPayload(false, rested ? "morning" : "", ""));
        if (!rested) return;
        p.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
        p.heal(4);
        this.d.addTrust(2);
        this.d.remember("night");
        this.d.act("nuzzle");
        this.d.playSound(ModSounds.PURR.get(), 0.9F, this.d.getVoicePitch());
        Achievements.grant(p, "night_under_the_wing");
    }

    /** If the dragon is suddenly gone, nobody should be left lying there asleep for good. */
    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (SLEEPERS.isEmpty() || !(event.getEntity() instanceof ServerPlayer p)) return;
        Shelter s = SLEEPERS.get(p.getUUID());
        if (s != null && (s.d.isRemoved() || Math.abs(p.level().getGameTime() - s.lastTick) > 5 || s.guest != p)) {
            s.asleep = 0;
            SLEEPERS.remove(p.getUUID());
            p.setForcedPose(null);
            PacketDistributor.sendToPlayer(p, new NightPayload(false, "", ""));
        }
    }
}
