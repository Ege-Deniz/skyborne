package dev.skyborne.entity;

import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import com.geckolib.util.GeckoLibUtil;

import dev.skyborne.block.FeedingTroughBlock;
import dev.skyborne.block.RoostBlock;
import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.flight.FlightInput;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.flight.FlightState;
import dev.skyborne.progress.Achievements;
import dev.skyborne.registry.ModEntities;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.registry.ModTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.pathfinder.Path;
import java.util.ArrayList;

/**
 * A Skyborne dragon.
 *
 * On the ground it is a loyal pet: follows, sits, defends you, breeds. Saddle it and it becomes a mount with the
 * flight model in {@link FlightPhysics}. Give it a roost and it gets a life: it flies home at dusk, sleeps, eats from
 * the trough in the morning, and the better its aerie the stronger it flies. Whistle and it comes; take off on another
 * dragon (or with an elytra) and your flock forms up on your wings.
 */
public class DragonEntity extends TamableAnimal implements GeoEntity {
    // ---- animations
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.dragon.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.dragon.walk");
    private static final RawAnimation SIT = RawAnimation.begin().thenLoop("animation.dragon.sit");
    private static final RawAnimation ROOF_RIGHT = RawAnimation.begin().thenLoop("animation.dragon.roof_right");
    private static final RawAnimation ROOF_LEFT = RawAnimation.begin().thenLoop("animation.dragon.roof_left");
    private static final RawAnimation FURL_RIGHT = RawAnimation.begin().thenLoop("animation.dragon.furl_right");
    private static final RawAnimation FURL_LEFT = RawAnimation.begin().thenLoop("animation.dragon.furl_left");
    private static final RawAnimation FLY = RawAnimation.begin().thenLoop("animation.dragon.fly");
    private static final RawAnimation GLIDE = RawAnimation.begin().thenLoop("animation.dragon.glide");
    private static final RawAnimation DIVE = RawAnimation.begin().thenLoop("animation.dragon.dive");
    private static final RawAnimation HOVER = RawAnimation.begin().thenLoop("animation.dragon.hover");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.dragon.run");
    private static final RawAnimation SLEEP = RawAnimation.begin().thenLoop("animation.dragon.sleep");
    private static final RawAnimation BLINK = RawAnimation.begin().thenLoop("animation.dragon.blink");
    private static final RawAnimation EYES_SHUT = RawAnimation.begin().thenLoop("animation.dragon.eyes_shut");
    private static final RawAnimation EYES_HALF = RawAnimation.begin().thenLoop("animation.dragon.eyes_half");
    private static final RawAnimation NUZZLE = RawAnimation.begin().thenPlay("animation.dragon.nuzzle");
    /** Only a Duneskate has the first of these, and only a Mirehood the other two. */
    private static final RawAnimation BURIED = RawAnimation.begin().thenLoop("animation.dragon.buried");
    private static final RawAnimation HOOD_UP = RawAnimation.begin().thenLoop("animation.dragon.hood_up");
    private static final RawAnimation HOOD_DOWN = RawAnimation.begin().thenLoop("animation.dragon.hood_down");
    /** Things it does once, on top of whatever else it is doing. */
    private static final String[] ACTIONS = {"roar", "roar_air", "blast", "land", "spring", "shake", "nuzzle", "stretch", "grab", "eat", "eat_sit", "yawn", "dig", "sneeze", "snatch", "bow", "bow_sit", "look"};
    /** What its eyes do during a movement that has something for them to do. As long as the movement itself. */
    private static final java.util.Map<RawAnimation, RawAnimation> EYES_FOR = new java.util.HashMap<>();
    /** Its head is down for something, and shouldn't be following you about. */
    private static final java.util.Set<RawAnimation> HEAD_BUSY = new java.util.HashSet<>();
    static {
        for (String name : new String[]{"yawn", "eat", "eat_sit", "dig", "sneeze", "bow", "bow_sit", "stretch"}) {
            EYES_FOR.put(RawAnimation.begin().thenPlay("animation.dragon." + name), RawAnimation.begin().thenPlayAndHold("animation.dragon.eyes_" + name));
        }
        for (String name : new String[]{"eat", "eat_sit", "dig", "snatch", "bow", "bow_sit"}) HEAD_BUSY.add(RawAnimation.begin().thenPlay("animation.dragon." + name));
    }

    // ---- synced state
    private static final EntityDataAccessor<Boolean> DATA_SADDLED = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_FLYING = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DATA_POSE = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_HOME_TIER = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_RESTED = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_FED = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_SHOTS = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SPECIES = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TRUST = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_PERSONALITY = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SKILL_CD = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_WILD_FLOCK = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_COAT = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_STARLIT = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    /** 0 when it has just hatched, 100 when it is about to be grown. */
    private static final EntityDataAccessor<Integer> DATA_GROWTH = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_FLUTTER = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_CLOTH = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_BAGS = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    /** Ropes still holding it down. 0 for a free dragon. */
    private static final EntityDataAccessor<Byte> DATA_ROPES = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_BURIED = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_DOWN = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_ASLEEP = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_NETTED = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    /** Flowers round its neck, from winning, from Pip, or because you felt like it. */
    /** Which wing it is holding out over somebody: see {@link Shelter}. */
    private static final EntityDataAccessor<Byte> DATA_ROOF = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BYTE);
    /** Whose head it is sitting on, or 0: see {@link Carry}. */
    private static final EntityDataAccessor<Integer> DATA_CARRIER = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_GARLAND = SynchedEntityData.defineId(DragonEntity.class, EntityDataSerializers.BOOLEAN);
    public static final int PLAIN_CLOTH = 0xC24A3E;

    // ---- the bond: trust needed before a dragon will do each thing for you
    public static final int TRUST_RIDE = 30, TRUST_BREATH = 50, TRUST_MAX = 100;

    private static final int TAME_CHANCE = 3;

    private final AnimatableInstanceCache geoCache = GeckoLibUtil.createInstanceCache(this);
    public final FlightState flight = new FlightState();
    private boolean flightInitialised;

    // ---- server-side mind
    private enum Mode { NONE, CALLED, HOME, CAMP, FORMATION, CATCH }
    private Mode mode = Mode.NONE;
    private int modeTimer;
    private @Nullable UUID callerId;
    /** Which way whoever called was facing when they did, and which of their dragons this is, so that each has a spot of its own. */
    private float callYaw;
    private int place = 3;
    /** When you last rode it. The latest is the one that comes with you; the others have homes and lives of their own, until you whistle. */
    private long withYou;
    private boolean companion, whistled, comes;
    /** Not ready for bed: it's just been ridden, or called, or hurt. And how long whoever it's with has been standing still, or gone. */
    private int restless, ownerStill, ownerGone, digTicks, sneezeTicks;
    private @Nullable Vec3 ownerWas, lastGround;
    /** With no roost to go back to, it stays about where you last left it. */
    private net.minecraft.core.@Nullable GlobalPos camp;
    private net.minecraft.resources.@Nullable ResourceKey<Level> homeDim;
    private @Nullable BlockPos trough;
    private int afoot, grudge, friend = -1;
    private double afootFar;
    private boolean wasNight;
    final Down down = new Down(this);
    final Waits waits = new Waits(this);
    final ComingHome comingHome = new ComingHome(this);
    private @Nullable Vec3 flightTarget;
    private @Nullable Entity formationLeader;
    private int formationSlot;
    private @Nullable BlockPos homePos;
    private boolean sleepingAtHome;
    private int mindTimer;
    /** Where it comes down to get to its nest, how long it's been trying to, and where it goes to get out from under a roof. */
    private @Nullable Vec3 wayIn, wayOut;
    private int homeward, indoors;
    private final dev.skyborne.flight.WayThrough wayThrough = new dev.skyborne.flight.WayThrough(this);

    // ---- breath (server)
    private int blastCooldown;
    private int shotRecharge;
    private @Nullable Vec3 volleyTarget;
    private int volleyDelay;

    // ---- bond and skill (server)
    private int skillActive;
    private int foodTrustCooldown;
    private int flightTrustTimer;
    private boolean ownerAway;
    private int greetTicks;
    private boolean greeted;

    // ---- wild life (server)
    private @Nullable WildFlock wildFlock;
    private @Nullable UUID curiousOf;
    private int curiousTicks;
    private int napTicks;
    private @Nullable DragonEntity playmate;
    private int playTicks;
    private @Nullable BlockPos nestPos;
    private int favorite;
    private boolean favoriteKnown;
    private int favoriteCooldown;
    private int flutterTicks;

    // ---- what it remembers, and catching you when you fall (server)
    private final DragonStory story = new DragonStory();
    private @Nullable Player falling;
    private int catchTicks, swoopTicks, catchCooldown;
    private boolean leapt;

    // ---- ropes, nets, bags, and the slow business of being trusted (server)
    @Nullable Vec3 skillAt;
    private final net.minecraft.world.SimpleContainer bags = new net.minecraft.world.SimpleContainer(27) {
        @Override
        public boolean stillValid(Player p) {
            DragonEntity d = DragonEntity.this;
            return d.isAlive() && !d.isRemoved() && d.hasBags() && p.level() == d.level() && p.distanceToSqr(d) < 10 * 10;
        }
    };
    private float ropeWork;
    private int leavingTicks;
    /** It was tied up until just now, and whatever was built round it is still standing. */
    private boolean cutLoose, letThrough;
    private float leavingYaw;
    private boolean oldFriend;
    private int netTicks;
    private int handTicks, handHint;
    private int buriedRest = 60, crept;
    private boolean wasWet;
    private @Nullable Entity allyAgainst;
    private int hollowLedge = -1, hollowRest, hollowTime;
    private boolean hollowHome;
    private @Nullable Vec3 hollowGoal;
    private double allyPhase;
    private final YourName yourName = new YourName(this);
    /** Lying in bed with its eyes open and its head up, for this long, because something has just come in. */
    private int stirs;

    // ---- claws, passengers, and dragons that are only here for the afternoon (server)
    int reaching, carried, rolled;
    /** Somebody else is deciding where it flies: a rider from Haven in a goat run, or the crossing it belongs to. */
    private @Nullable Pilot pilot;
    private boolean visitor;
    /** One of Haven's: who it flies with. It belongs to nobody, and neither do they. */
    private HavenFolkEntity.@Nullable Who keeper;
    private final HomeWork homeWork = new HomeWork(this);
    private final Shelter shelter = new Shelter(this);
    private final Fetch fetch = new Fetch(this);
    private final Supper supper = new Supper(this);
    private final LooksRound looksRound = new LooksRound(this);
    private final Keepsakes keepsakes = new Keepsakes(this);
    private final DawnFlight dawnFlight = new DawnFlight(this);
    final Nod nod = new Nod(this);
    final Dread dread = new Dread(this);
    final Watch watch = new Watch(this);
    final Stand stand = new Stand(this);
    private boolean wasCarried;
    /** On the screen only: the wing that was out last, and when it will have folded. */
    private int lastRoof, furledAt;

    /** Flies a dragon instead of its own mind. Called once a tick on the server while it is in the air. */
    public interface Pilot {
        void fly(DragonEntity d, ServerLevel level);

        /** False once whatever this was for is over; then the dragon says goodbye and leaves. */
        boolean active();

        /** Once a tick, in the air or not. */
        default void tick(DragonEntity d, ServerLevel level) {}
    }

    /** What a dragon might love most. Each one has its own favourite; you find out by trying. */
    private static final net.minecraft.world.item.Item[] FAVORITES = {
            Items.COD, Items.SALMON, Items.TROPICAL_FISH, Items.PUFFERFISH, Items.COOKED_COD, Items.COOKED_SALMON,
            Items.BEEF, Items.COOKED_BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN, Items.DRIED_KELP, Items.GLOW_BERRIES, Items.SWEET_BERRIES};

    public DragonEntity(EntityType<? extends DragonEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Animal.createAnimalAttributes()
                .add(Attributes.MAX_HEALTH, 40.0)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ATTACK_DAMAGE, 6.0)
                .add(Attributes.FOLLOW_RANGE, 32.0)
                .add(Attributes.STEP_HEIGHT, 1.1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SADDLED, false);
        builder.define(DATA_FLYING, false);
        builder.define(DATA_POSE, (byte) 0);
        builder.define(DATA_HOME_TIER, 0);
        builder.define(DATA_RESTED, false);
        builder.define(DATA_FED, false);
        builder.define(DATA_SHOTS, 6);
        builder.define(DATA_SPECIES, 0);
        builder.define(DATA_TRUST, 0);
        builder.define(DATA_PERSONALITY, 0);
        builder.define(DATA_SKILL_CD, 0);
        builder.define(DATA_WILD_FLOCK, false);
        builder.define(DATA_COAT, 0);
        builder.define(DATA_STARLIT, false);
        builder.define(DATA_GROWTH, 0);
        builder.define(DATA_FLUTTER, false);
        builder.define(DATA_CLOTH, PLAIN_CLOTH);
        builder.define(DATA_BAGS, false);
        builder.define(DATA_GARLAND, false);
        builder.define(DATA_ROOF, (byte) 0);
        builder.define(DATA_CARRIER, 0);
        builder.define(DATA_ROPES, (byte) 0);
        builder.define(DATA_DOWN, false);
        builder.define(DATA_ASLEEP, false);
        builder.define(DATA_NETTED, false);
        builder.define(DATA_BURIED, false);
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new WideNavigation(this, level);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new FloatGoal(this));
        this.goalSelector.addGoal(1, new TamableAnimal.TamableAnimalPanicGoal(1.5, DamageTypeTags.PANIC_ENVIRONMENTAL_CAUSES));
        this.goalSelector.addGoal(2, new SitWhenOrderedToGoal(this) {
            @Override
            public boolean canUse() { // the usual pet sits down whenever its owner is away. These have things to do
                return DragonEntity.this.isOrderedToSit() && super.canUse();
            }
        });
        this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.2, true));
        this.goalSelector.addGoal(3, new GiveRoomGoal(this));
        this.goalSelector.addGoal(4, new TemptGoal(this, 1.0, stack -> stack.is(ModTags.DRAGON_FOOD), false, 3.5) {
            @Override
            public boolean canUse() { // one fish doesn't bring the whole village running
                return super.canUse() && (!DragonEntity.this.isTame() || DragonEntity.this.comesAlong() || this.player != null && DragonEntity.this.distanceToSqr(this.player) < 8 * 8);
            }
        });
        this.goalSelector.addGoal(5, new KeepUpGoal(this));
        this.goalSelector.addGoal(6, new BreedGoal(this, 1.0));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8) {
            @Override
            public boolean canUse() { // not while it's on its way back to where you told it to stay
                return !DragonEntity.this.stand.wasTold() && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return !DragonEntity.this.stand.wasTold() && super.canContinueToUse();
            }
        });
        this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 10.0F));
        this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new OwnerHurtTargetGoal(this));
        this.targetSelector.addGoal(3, new HurtByTargetGoal(this));
    }

    // ================================================================ saving

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("Saddled", this.hasDragonSaddle());
        output.putBoolean("Flying", this.entityData.get(DATA_FLYING));
        output.putInt("HomeTier", this.entityData.get(DATA_HOME_TIER));
        output.putBoolean("Rested", this.entityData.get(DATA_RESTED));
        output.putBoolean("Fed", this.entityData.get(DATA_FED));
        output.putBoolean("SleepingAtHome", this.sleepingAtHome);
        output.putInt("Shots", this.getShots());
        output.putString("Species", this.getSpecies().id);
        output.putInt("Trust", this.getTrust());
        output.putString("Personality", this.getPersonality().id);
        output.putInt("SkillCooldown", this.getSkillCooldown());
        output.putBoolean("Napping", this.napTicks > 0 || this.shelter.settled() || this.waits.settled());
        output.putInt("Favorite", this.favorite);
        this.supper.save(output);
        output.putBoolean("FavoriteKnown", this.favoriteKnown);
        this.dread.save(output);
        output.putInt("Coat", this.getGenes());
        output.putBoolean("Starlit", this.isStarlit());
        output.putInt("Cloth", this.getCloth());
        output.putBoolean("Bags", this.hasBags());
        output.putBoolean("Garland", this.hasGarland());
        this.yourName.save(output);
        if (this.hasBags()) net.minecraft.world.ContainerHelper.saveAllItems(output, this.bags.getItems());
        output.putInt("Ropes", this.getRopes());
        output.putBoolean("OldFriend", this.oldFriend);
        output.putBoolean("Visitor", this.visitor);
        output.putLong("WithYou", this.withYou);
        output.putBoolean("Whistled", this.whistled);
        output.storeNullable("Camp", net.minecraft.core.GlobalPos.CODEC, this.camp);
        output.storeNullable("HomeDim", Level.RESOURCE_KEY_CODEC, this.homeDim);
        this.down.save(output);
        this.comingHome.save(output);
        output.putInt("LeavingTicks", this.leavingTicks);
        if (this.cutLoose) output.putBoolean("CutLoose", true);
        output.putFloat("LeavingYaw", this.leavingYaw);
        output.storeNullable("CuriousOf", net.minecraft.core.UUIDUtil.CODEC, this.curiousOf);
        output.putInt("CuriousTicks", this.curiousTicks);
        output.putInt("Friend", this.friend);
        if (this.keeper != null) output.putString("Keeper", this.keeper.id);
        this.story.save(output);
        this.looksRound.save(output);
        this.keepsakes.save(output);
        this.dawnFlight.save(output);
        output.storeNullable("NestPos", BlockPos.CODEC, this.nestPos);
        output.storeNullable("HomePos", BlockPos.CODEC, this.homePos);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.entityData.set(DATA_SADDLED, input.getBooleanOr("Saddled", false));
        this.entityData.set(DATA_FLYING, input.getBooleanOr("Flying", false));
        this.entityData.set(DATA_HOME_TIER, input.getIntOr("HomeTier", 0));
        this.entityData.set(DATA_RESTED, input.getBooleanOr("Rested", false));
        this.entityData.set(DATA_FED, input.getBooleanOr("Fed", false));
        this.sleepingAtHome = input.getBooleanOr("SleepingAtHome", false);
        String speciesId = input.getStringOr("Species", DragonSpecies.NIGHTGLIDE.id);
        for (DragonSpecies sp : DragonSpecies.values()) {
            if (sp.id.equals(speciesId)) this.entityData.set(DATA_SPECIES, sp.ordinal());
        }
        // dragons from before the bond existed keep most of their trust; a personality is picked from their UUID
        this.entityData.set(DATA_TRUST, input.getIntOr("Trust", this.isTame() ? 60 : 0));
        String pid = input.getStringOr("Personality", "");
        int personality = Math.floorMod(this.getUUID().hashCode(), Personality.values().length);
        for (Personality p : Personality.values()) {
            if (p.id.equals(pid)) personality = p.ordinal();
        }
        this.entityData.set(DATA_PERSONALITY, personality);
        this.entityData.set(DATA_SKILL_CD, input.getIntOr("SkillCooldown", 0));
        this.favorite = Math.floorMod(input.getIntOr("Favorite", this.getUUID().hashCode() >>> 3), FAVORITES.length);
        this.favoriteKnown = input.getBooleanOr("FavoriteKnown", false);
        this.supper.load(input);
        this.dread.load(input);
        // dragons from before coats existed keep the look they had, and carry something you can't see yet
        this.entityData.set(DATA_COAT, input.getIntOr("Coat", Coat.pack(0, Coat.hidden(Coat.wild(RandomSource.create(this.getUUID().getLeastSignificantBits()))))));
        this.entityData.set(DATA_STARLIT, input.getBooleanOr("Starlit", false));
        this.entityData.set(DATA_CLOTH, input.getIntOr("Cloth", PLAIN_CLOTH));
        this.entityData.set(DATA_BAGS, input.getBooleanOr("Bags", false));
        this.entityData.set(DATA_GARLAND, input.getBooleanOr("Garland", false));
        if (this.hasBags()) net.minecraft.world.ContainerHelper.loadAllItems(input, this.bags.getItems());
        this.entityData.set(DATA_ROPES, (byte) input.getIntOr("Ropes", 0));
        this.oldFriend = input.getBooleanOr("OldFriend", false);
        this.yourName.load(input);
        this.visitor = input.getBooleanOr("Visitor", false);
        String with = input.getStringOr("Keeper", "");
        for (HavenFolkEntity.Who who : HavenFolkEntity.Who.values()) if (who.id.equals(with)) this.keeper = who;
        if (this.keeper != null) this.setTame(true, false); // it has nobody's name in its collar, and the game takes that for wild
        this.story.load(input);
        this.updateGrowth();
        this.nestPos = input.read("NestPos", BlockPos.CODEC).orElse(null);
        if (input.getBooleanOr("Napping", false)) {
            this.setOrderedToSit(false); // a nap doesn't survive a reload
            this.setInSittingPose(false);
        }
        this.entityData.set(DATA_SHOTS, input.getIntOr("Shots", this.getMaxShots()));
        this.applySpeciesSize();
        this.withYou = input.getLongOr("WithYou", 0);
        this.whistled = input.getBooleanOr("Whistled", false);
        this.camp = input.read("Camp", net.minecraft.core.GlobalPos.CODEC).orElse(null);
        this.homeDim = input.read("HomeDim", Level.RESOURCE_KEY_CODEC).orElse(null);
        this.down.load(input);
        this.comingHome.load(input);
        this.looksRound.load(input);
        this.keepsakes.load(input);
        this.dawnFlight.load(input);
        this.leavingTicks = input.getIntOr("LeavingTicks", 0);
        this.cutLoose = input.getBooleanOr("CutLoose", false);
        this.leavingYaw = input.getFloatOr("LeavingYaw", 0F);
        this.curiousOf = input.read("CuriousOf", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        this.curiousTicks = input.getIntOr("CuriousTicks", 0);
        this.friend = input.getIntOr("Friend", -1);
        this.homePos = input.read("HomePos", BlockPos.CODEC).orElse(null);
        if (this.homePos != null) this.setHomeTo(this.homePos, 24);
    }

    // ================================================================ flight state

    public DragonSpecies getSpecies() {
        return DragonSpecies.byId(this.entityData.get(DATA_SPECIES));
    }

    /** Sets the species and its stats (health, shots). Call right after creating a dragon. */
    public void setSpecies(DragonSpecies species) {
        this.entityData.set(DATA_SPECIES, species.ordinal());
        this.entityData.set(DATA_PERSONALITY, Personality.random(this.random).ordinal());
        this.favorite = this.random.nextInt(FAVORITES.length);
        this.setGenes(Coat.wild(this.random));
        this.applySpeciesSize();
        var health = this.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(species.health);
        this.setHealth(this.getMaxHealth());
        this.entityData.set(DATA_SHOTS, this.getMaxShots());
    }

    /**
     * How big a grown dragon is next to the base model: big enough to read as a mount, not a pet. Babies are
     * half of this (vanilla's baby scale), so a hatchling looks like the old adult.
     */
    public static final float ADULT_SIZE = 1.75F;

    /** Sizes the hitbox, model, rider seat and mouth together through the vanilla scale attribute. */
    private void applySpeciesSize() {
        var scale = this.getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(this.getSpecies().scale * ADULT_SIZE);
    }

    // ================================================================ coat and growing up

    /** Both of its coats, packed. See {@link Coat}. */
    public int getGenes() {
        return this.entityData.get(DATA_COAT);
    }

    public void setGenes(int genes) {
        this.entityData.set(DATA_COAT, genes);
    }

    /** The coat you see, 0 to 4. */
    public int getCoat() {
        return Coat.visible(this.getGenes());
    }

    public boolean isStarlit() {
        return this.entityData.get(DATA_STARLIT);
    }

    public void setStarlit(boolean starlit) {
        this.entityData.set(DATA_STARLIT, starlit);
    }

    /** 0 for a hatchling, 1 for a grown dragon. */
    public float getGrowth() {
        return this.isBaby() ? this.entityData.get(DATA_GROWTH) / 100.0F : 1.0F;
    }

    public void setGrowth(float growth) {
        this.entityData.set(DATA_GROWTH, Mth.clamp(Math.round(growth * 100), 0, 100));
    }

    private void updateGrowth() {
        if (this.isBaby() && !this.level().isClientSide()) this.setGrowth(1.0F + this.getAge() / (float) -AgeableMob.BABY_START_AGE);
    }

    /** It grows a little all the time instead of being small one day and huge the next. */
    @Override
    public float getAgeScale() {
        return this.isBaby() ? 0.32F + 0.6F * this.getGrowth() : 1.0F;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (DATA_GROWTH.equals(accessor)) this.refreshDimensions();
    }

    @Override
    protected void ageBoundaryReached() {
        super.ageBoundaryReached();
        if (!(this.level() instanceof ServerLevel level) || this.isBaby()) return;
        this.entityData.set(DATA_FLUTTER, false);
        if (!this.isTame()) return;
        this.remember("grown");
        level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.3, this.getZ(), 24, 1.2, 0.2, 1.2, 0.08);
        if (this.getOwner() instanceof ServerPlayer owner) {
            owner.sendSystemMessage(Component.translatable("growth.skyborne.grown", this.getDisplayName()).withStyle(ChatFormatting.GOLD));
            if (!Companion.has(owner)) this.withYou = level.getGameTime(); // it followed you all this way, and there's nobody else
        }
    }

    public boolean isFluttering() {
        return this.entityData.get(DATA_FLUTTER);
    }

    /** Older hatchlings practise. They run, jump, flap like mad, hang there for a moment, and come down in a heap. */
    private void growTick(ServerLevel level) {
        if (!this.isBaby()) return;
        if (this.tickCount % 40 == 0) this.updateGrowth();
        if (this.isCarried()) return;
        if (this.flutterTicks > 0) {
            this.flutterTicks--;
            Vec3 fwd = Vec3.directionFromRotation(0, this.getYRot());
            Vec3 v = this.getDeltaMovement();
            float skill = this.getGrowth();
            double y = this.flutterTicks > 14 ? 0.16 + 0.16 * skill : Math.max(v.y, -0.14);
            this.setDeltaMovement(fwd.x * 0.16, y, fwd.z * 0.16);
            this.resetFallDistance();
            if (this.flutterTicks % 6 == 0) this.playSound(ModSounds.FLAP.get(), 0.35F, 1.7F);
            if (this.flutterTicks == 0) {
                this.entityData.set(DATA_FLUTTER, false);
                if (this.random.nextFloat() > skill) { // face first
                    level.sendParticles(ParticleTypes.POOF, this.getX() + fwd.x, this.getY() + 0.2, this.getZ() + fwd.z, 8, 0.3, 0.1, 0.3, 0.03);
                    this.playSound(SoundEvents.PLAYER_SMALL_FALL, 0.8F, 1.3F);
                }
                this.remember("flutter");
            }
            return;
        }
        if (this.getGrowth() > 0.4F && this.onGround() && !this.isInWater() && !this.isOrderedToSit() && this.random.nextInt(500) == 0) {
            this.flutterTicks = 24 + Math.round(20 * this.getGrowth());
            this.entityData.set(DATA_FLUTTER, true);
            this.getNavigation().stop();
        }
    }

    // ================================================================ its story

    public DragonStory getStory() {
        return this.story;
    }

    /** Server: write something down, if it's a first or worth keeping. Only tamed dragons keep a story. */
    public boolean remember(String key, String... details) {
        if (!(this.level() instanceof ServerLevel level) || !this.isTame()) return false;
        int day = (int) (level.getOverworldClockTime() / 24000L);
        if (!this.story.add(key, day, details)) return false;
        dev.skyborne.world.Chart.mark(this, new Memory(key, day, List.of(details)));
        return true;
    }

    /** The biome it is standing in, as a translation key for {@link #remember}. */
    public String here() {
        return this.level().getBiome(this.blockPosition()).unwrapKey()
                .map(k -> "@" + net.minecraft.util.Util.makeDescriptionId("biome", k.identifier())).orElse("@story.skyborne.somewhere");
    }

    /** Server: show this dragon's page to someone. */
    public void openStory(ServerPlayer reader) {
        String fav = this.favoriteKnown ? FAVORITES[this.favorite].getDescriptionId() : "";
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(reader,
                new dev.skyborne.network.StoryPayload(this.getId(), fav, this.story.mother(), this.story.father(), List.copyOf(this.story.all())));
    }

    /** An egg of its own: what the young one inherits, and who its parents are. */
    public void inherit(dev.skyborne.block.@Nullable EggLineage lineage) {
        if (lineage == null) return;
        this.setGenes(lineage.genes());
        this.story.mother = lineage.mother();
        this.story.father = lineage.father();
    }

    // ================================================================ ropes

    public int getRopes() {
        return this.entityData.get(DATA_ROPES);
    }

    public boolean isRoped() {
        return this.getRopes() > 0;
    }

    /** Tie it down. Trappers do this; people with shears undo it. */
    public void rope(int ropes) {
        this.entityData.set(DATA_ROPES, (byte) ropes);
        this.setPersistenceRequired();
        this.getNavigation().stop();
        this.setServerFlight(false, FlightPose.GROUNDED);
    }

    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || this.isRoped() || this.isCarried() || this.isBuried() && !this.isTame();
    }

    @Override
    public boolean isPushable() {
        return !this.isRoped() && !this.isBuried() && !this.isCarried() && super.isPushable();
    }

    // ================================================================ close by

    Shelter shelter() {
        return this.shelter;
    }

    Supper supper() {
        return this.supper;
    }

    Fetch fetch() {
        return this.fetch;
    }

    LooksRound looksRound() {
        return this.looksRound;
    }

    public Keepsakes keepsakes() {
        return this.keepsakes;
    }

    DawnFlight dawnFlight() {
        return this.dawnFlight;
    }

    /** Which wing is out over somebody, if any: {@link Shelter#LEFT}, {@link Shelter#RIGHT} or neither. */
    public int getRoof() {
        return this.entityData.get(DATA_ROOF);
    }

    void setRoof(int side) {
        this.entityData.set(DATA_ROOF, (byte) side);
    }

    public boolean isCarried() {
        return this.entityData.get(DATA_CARRIER) != 0;
    }

    /** Whose head it is on. */
    public @Nullable Player getCarrier() {
        int id = this.entityData.get(DATA_CARRIER);
        return id != 0 && this.level().getEntity(id) instanceof Player p ? p : null;
    }

    void setCarrier(int id) {
        this.entityData.set(DATA_CARRIER, id);
        if (id == 0) this.entityData.set(DATA_FLUTTER, false);
    }

    void setFluttering(boolean flutter) {
        this.entityData.set(DATA_FLUTTER, flutter);
    }

    /** Nothing on its mind: it could do something for you if it felt like it. */
    boolean atEase() {
        return this.isAlive() && !this.isVehicle() && this.onGround() && !this.entityData.get(DATA_FLYING) && !this.isRoped() && !this.isNetted() && !this.isInWater()
                && !this.isCarried() && this.getTarget() == null && this.greetTicks <= 0 && this.mode == Mode.NONE && this.curiousOf == null && this.skillActive <= 0
                && this.pilot == null && !this.visitor && !this.isLeashed();
    }

    public YourName yourName() {
        return this.yourName;
    }

    /** One of those this player cut loose, back again: is it that one? */
    boolean isBackAs(Player p, int which) {
        return this.friend == which && (this.isOwnedBy(p) || p.getUUID().equals(this.curiousOf));
    }

    /** In somebody else's nest, for the night. */
    void bedDown() {
        this.getNavigation().stop();
        this.sleepingAtHome = true;
        this.setOrderedToSit(true);
        this.setInSittingPose(true);
    }

    void stir(int ticks) {
        this.stirs = ticks;
    }

    /** Down it goes, for a while. */
    void nap(int ticks) {
        this.napTicks = ticks;
        this.getNavigation().stop();
        this.setOrderedToSit(true);
        this.setInSittingPose(true);
    }

    /** On somebody's head it isn't in the way of anything they point at. */
    @Override
    public boolean isPickable() {
        return !this.isCarried() && super.isPickable();
    }

    @Override
    protected void pushEntities() {
        if (!this.isCarried()) super.pushEntities();
    }

    /** Something this size doesn't shoulder people about, unless it means to. */
    @Override
    protected void doPush(Entity entity) {
        if (!(entity instanceof Player) || this.getTarget() == entity) super.doPush(entity);
    }

    /** And if you walk into it, it's the one that moves. */
    @Override
    public void push(Entity entity) {
        if (!(entity instanceof Player) || this.getTarget() == entity) {
            super.push(entity);
            return;
        }
        if (this.noPhysics || entity.noPhysics || this.isVehicle() || !this.isPushable() || this.isPassengerOfSameVehicle(entity)
                || this.isInSittingPose() || this.isAsleep() || this.getRoof() != Shelter.NONE) return;
        Vec3 away = new Vec3(this.getX() - entity.getX(), 0, this.getZ() - entity.getZ());
        if (away.lengthSqr() > 1.0E-4) this.push(away.normalize().scale(0.05));
    }

    /** Server: someone is working at the knots. */
    private void cutRopes(ServerLevel level, Player player, ItemStack tool) {
        boolean blade = tool.is(Items.SHEARS) || tool.is(net.minecraft.tags.ItemTags.SWORDS) || tool.is(net.minecraft.tags.ItemTags.AXES);
        this.ropeWork += blade ? 1.0F : 0.25F;
        if (blade) tool.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.HAY_BLOCK.defaultBlockState()),
                this.getX(), this.getY() + this.getBbHeight() * 0.6, this.getZ(), 6, 0.7, 0.4, 0.7, 0.05);
        if (this.ropeWork < 1.0F) {
            this.playSound(SoundEvents.LEAD_TIED, 0.8F, 0.7F + this.ropeWork * 0.4F);
            return;
        }
        this.ropeWork = 0;
        this.playSound(ModSounds.ROPE.get(), 1.2F, 0.9F + this.random.nextFloat() * 0.2F);
        int left = this.getRopes() - 1;
        this.entityData.set(DATA_ROPES, (byte) left);
        if (left > 0) {
            this.act("shake"); // it felt that one go
            this.playSound(this.callSound(), 0.8F, this.getVoicePitch() * 0.8F);
            return;
        }
        this.freed(level, player);
    }

    /** The last rope falls. It could do anything it wants to you now. */
    private void freed(ServerLevel level, Player player) {
        Vec3 to = player.position().subtract(this.position()).multiply(1, 0, 1).normalize();
        this.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
        this.yBodyRot = this.yHeadRot = this.getYRot();
        this.act("roar");
        this.playSound(this.roarSound(), 2.0F, this.getVoicePitch());
        player.push(to.x * 0.9, 0.35, to.z * 0.9);
        player.needsSync = true;
        level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.3, this.getZ(), 40, 1.4, 0.3, 1.4, 0.12);
        boolean theirs = dev.skyborne.world.FourNames.freed(this, level, player); // one of Haven's goes back to Haven, not to you
        if (!theirs) {
            dev.skyborne.progress.Journey.remember(player, this);
            this.yourName.thank(player);
        }
        Achievements.grant(player, "cut_loose");
        if (!theirs) player.sendSystemMessage(Component.translatable("journey.skyborne.freed").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        this.leavingTicks = 20 * 40;
        this.cutLoose = true;
        this.leavingYaw = this.getYRot() + 180F + (this.random.nextFloat() - 0.5F) * 80F;
        this.setTarget(null);
    }

    /** A freed dragon looks at you for a moment longer than it needs to. Then it goes. */
    private void tickLeaving(ServerLevel level) {
        this.leavingTicks--;
        int t = 20 * 40 - this.leavingTicks;
        if (dev.skyborne.world.FourNames.leaves(this, level, t)) return;
        if (t == 55 && this.yourName.speaking()) this.leavingTicks++; // one more thing
        if (t < 56) {
            Player p = level.getNearestPlayer(this, 16);
            if (p != null) this.getLookControl().setLookAt(p);
            this.getNavigation().stop();
            return;
        }
        boolean up = this.breakOut(level);
        Vec3 dir = Vec3.directionFromRotation(0, this.leavingYaw);
        this.flightTarget = this.position().add(dir.scale(up ? 0 : 60)).add(0, 26, 0);
        this.takeOffIfGrounded();
        if (this.leavingTicks <= 0 || t > 120 && level.getNearestPlayer(this, 90) == null) this.discard();
    }

    /**
     * A cage with the door open is still a cage if you're wider than the door. So the roof comes off. Only what trappers build
     * with, and only on the way out. True until there's sky over it.
     */
    public boolean breakOut(ServerLevel level) {
        if (!this.cutLoose) return false;
        net.minecraft.world.phys.AABB round = this.getBoundingBox().inflate(0.2, 0, 0.2).expandTowards(0, 1.6, 0);
        boolean may = net.neoforged.neoforge.event.EventHooks.canEntityGrief(level, this), broke = false, shut = false;
        for (BlockPos p : BlockPos.betweenClosed(round)) {
            net.minecraft.world.level.block.state.BlockState s = level.getBlockState(p);
            if (!s.is(net.minecraft.world.level.block.Blocks.SPRUCE_FENCE) && !s.is(net.minecraft.world.level.block.Blocks.IRON_BARS)) continue;
            if (may) broke |= level.destroyBlock(p, false, this);
            else shut = true;
        }
        if (broke) this.playSound(SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, 0.9F, 0.7F + this.random.nextFloat() * 0.2F);
        if (shut != this.letThrough) this.noPhysics = this.letThrough = shut; // where nothing may be broken, it has to be let through
        if (!shut && level.canSeeSky(BlockPos.containing(this.getX(), this.getY() + this.getBbHeight() + 1.7, this.getZ())) && !this.onGround() && this.leavingTicks < 20 * 40 - 80) this.cutLoose = false;
        return this.cutLoose && this.leavingTicks > 20 * 40 - 200;
    }

    /** Someone it knows. It circles, lands, and waits to see whether you remember. */
    public void returnTo(Player player) {
        this.returnTo(player, -1);
    }

    /** @param which its place in the list of those you've set free, so that it can try again another day */
    public void returnTo(Player player, int which) {
        this.friend = which;
        this.oldFriend = true;
        this.curiousOf = player.getUUID();
        this.curiousTicks = 20 * 60 * 6;
    }

    // ================================================================ nets

    public boolean isNetted() {
        return this.entityData.get(DATA_NETTED);
    }

    /** Server: a net has gone over its wings. */
    public void net(int ticks) {
        if (this.isRoped()) return;
        this.netTicks = Math.max(this.netTicks, ticks);
        this.entityData.set(DATA_NETTED, true);
        this.playSound(this.hurtCry(), 1.2F, this.getVoicePitch());
        if (this.getControllingPassenger() instanceof ServerPlayer rider) {
            rider.sendOverlayMessage(Component.translatable("journey.skyborne.netted").withStyle(ChatFormatting.GRAY));
        }
    }

    /** Server: it has just rolled. Everybody else gets to see it, and for a moment nobody can take anything off it. */
    public void roll(ServerLevel level, int dir) {
        if (this.rolled > 16) return;
        this.rolled = 30;
        level.broadcastEntityEvent(this, dir > 0 ? ROLL_LEFT : ROLL_RIGHT);
        this.shakeOffNet(level);
        for (Entity p : this.getPassengers()) if (p instanceof HavenFolkEntity folk) folk.ride().rolled = true;
    }

    /** Rolled a moment ago. */
    public boolean isSlippery() {
        return this.rolled > 0;
    }

    private static final byte ROLL_LEFT = 101, ROLL_RIGHT = 102;

    @Override
    public void handleEntityEvent(byte id) {
        if (id != ROLL_LEFT && id != ROLL_RIGHT) {
            super.handleEntityEvent(id);
        } else if (!this.isLocallySteered()) { // whoever is flying it has seen it already
            this.flight.barrelTicks = 14;
            this.flight.barrelDir = id == ROLL_LEFT ? 1 : -1;
        }
    }

    // ================================================================ visitors

    public void setPilot(@Nullable Pilot pilot) {
        this.pilot = pilot;
    }

    public @Nullable Pilot getPilot() {
        return this.pilot;
    }

    /** Belongs to somebody else and will be going home later. Can't be hurt, tamed or fed. */
    public boolean isVisitor() {
        return this.visitor;
    }

    public void setVisitor() {
        this.visitor = true;
        this.setPersistenceRequired();
    }

    /** Lives at Haven, and flies with one of the people there. Can't be hurt, ridden, bred or taken away. It can be patted. */
    public HavenFolkEntity.@Nullable Who getKeeper() {
        return this.keeper;
    }

    public void setKeeper(HavenFolkEntity.Who who) {
        this.keeper = who;
        this.setTame(true, false);
        this.setTrust(TRUST_MAX);
        this.setPersistenceRequired();
    }

    /** Server: stand and look that way, then at them, then that way again. */
    public void gazeAt(Vec3 far, Player who) {
        this.gaze = far;
        this.gazeWith = who;
        this.gazeTicks = 170;
        this.getNavigation().stop();
    }

    /** Server: somebody wants it to hold still, and it will if it hasn't got anything on. */
    public void sitFor(Vec3 artist, Player who) {
        if (this.atEase() && !this.isBusy() && !this.isAsleep()) this.gazeAt(artist, who);
    }

    private void tickGaze() {
        if (this.gazeTicks <= 0) return;
        this.gazeTicks--;
        if (this.isVehicle() || this.isFlyingNow() || this.isInSittingPose() || !this.gazeWith.isAlive()) this.gazeTicks = 0;
        boolean back = this.gazeTicks > 60 && this.gazeTicks < 105;
        Vec3 at = back ? this.gazeWith.getEyePosition() : this.gaze;
        this.getNavigation().stop();
        this.getLookControl().setLookAt(at.x, at.y, at.z, 12F, 40F);
        if (!back) this.setYRot(Mth.approachDegrees(this.getYRot(), (float) Math.toDegrees(Math.atan2(this.getX() - at.x, at.z - this.getZ())), 3F));
        if (this.gazeTicks == 150) this.playSound(this.callSound(), 0.8F, this.getVoicePitch() * 1.1F);
    }

    private Vec3 gaze = Vec3.ZERO;
    private Player gazeWith;
    private int gazeTicks;

    /** Server: somebody has jumped on and wants to go. */
    public void rouse() {
        this.sleepingAtHome = false;
        this.setOrderedToSit(false);
        this.setInSittingPose(false);
        this.mode = Mode.NONE;
    }

    /** It leans into your hand, or eats what's in it, and that's all it is: a nice animal that isn't yours. */
    private void patted(ServerLevel level, Player player, ItemStack stack) {
        if (this.patRest > level.getGameTime() && level.getGameTime() - this.patRest > -40) return;
        this.patRest = level.getGameTime() + 24;
        this.getLookControl().setLookAt(player, 40F, 40F);
        boolean fed = this.isFood(stack);
        if (fed) {
            stack.consume(1, player);
            this.act("eat");
            this.playSound(ModSounds.CHEW.get(), 0.9F, this.getVoicePitch());
        }
        if (this.isAsleep()) this.playSound(ModSounds.SNORE.get(), 0.9F, this.getVoicePitch());
        else if (!fed) this.act("nuzzle");
        level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() * 0.9, this.getZ(), fed ? 3 : 1, 0.4, 0.2, 0.4, 0);
        player.sendOverlayMessage(Component.translatable("kept.skyborne." + dev.skyborne.world.FourNames.voice(this, this.keeper.id) + "." + (this.isAsleep() ? "asleep" : fed ? "fed" : String.valueOf(this.random.nextInt(2))),
                this.getDisplayName()).withStyle(ChatFormatting.GRAY));
    }

    private long patRest;

    @Override
    public boolean canBeLeashed() {
        return this.keeper == null && super.canBeLeashed();
    }

    /** Server: off it goes, that way, until nobody can see it. */
    public void leave(float yaw) {
        this.leavingTicks = 20 * 40 - 56;
        this.leavingYaw = yaw;
        this.takeOffIfGrounded();
    }

    private void tickVisitor(ServerLevel level) {
        if (this.pilot != null && this.pilot.active()) return;
        this.pilot = null;
        if (this.leavingTicks > 0) return;
        for (Entity p : List.copyOf(this.getPassengers())) {
            if (p instanceof DragonEntity) continue; // its own little one
            p.stopRiding();
            if (p instanceof HavenFolkEntity folk) folk.goHome(level);
        }
        this.leave(this.getYRot());
    }

    /** Server: one good roll loosens it, the second throws it off. */
    public void shakeOffNet(ServerLevel level) {
        if (!this.isNetted()) return;
        this.netTicks -= 70;
        level.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY() + 1, this.getZ(), 14, 1.0, 0.5, 1.0, 0.2);
        this.playSound(ModSounds.ROPE.get(), 1.0F, 1.2F);
    }

    private SoundEvent hurtCry() {
        return ModSounds.HURT.get();
    }

    // ================================================================ under the sand

    /** Lying just under the sand with only its eyes out. Only a Duneskate does this. */
    public boolean isBuried() {
        return this.entityData.get(DATA_BURIED);
    }

    /**
     * A Duneskate with nothing to do shuffles down into the sand. A wild one stays there until somebody walks into it, and
     * then everybody gets a fright; crouch, and it lets you come close enough to see its eyes. Yours does it when told to sit.
     */
    private void tickSand(ServerLevel level) {
        boolean calm = this.onGround() && !this.entityData.get(DATA_FLYING) && !this.isVehicle() && !this.isRoped() && !this.isNetted() && !this.isInWater()
                && this.getTarget() == null && this.mode == Mode.NONE && this.hurtTime == 0 && !this.isLeashed();
        boolean told = this.isTame() && this.isOrderedToSit() && this.isInSittingPose() && !this.isAsleep() && !this.shelter.busy() && !this.waits.busy();
        if (!this.isBuried()) {
            if (this.buriedRest > 0) {
                this.buriedRest--;
                return;
            }
            if (!calm || this.tickCount % 10 != 0 || !this.onLooseSand(level)) return;
            boolean wild = !this.isTame() && !this.isBaby() && this.nestPos == null && this.curiousOf == null && this.wildFlock == null && this.leavingTicks <= 0
                    && this.allyAgainst == null && !this.livesInHollow();
            if (told || wild && this.random.nextInt(12) == 0 && level.getNearestPlayer(this, 13) == null) {
                this.getNavigation().stop();
                this.crept = 0;
                this.entityData.set(DATA_BURIED, true);
                this.throwSand(level, 40, 0.06);
                this.playSound(SoundEvents.SAND_BREAK, 1.0F, 0.6F);
            }
            return;
        }
        if (this.isTame()) {
            if (!calm || !told) this.comeUp(level, false);
            return;
        }
        // now and then it breathes out, and a little sand goes up: that's all there is to see
        if (this.tickCount % 70 == this.getId() % 70) {
            Vec3 nose = this.position().add(Vec3.directionFromRotation(0, this.yBodyRot).scale(this.getBbWidth() * 0.8));
            level.sendParticles(ParticleTypes.DUST_PLUME, nose.x, nose.y + 0.2, nose.z, 3, 0.15, 0.02, 0.15, 0.01);
        }
        Player p = level.getNearestPlayer(this, 9);
        if (!calm || !this.onLooseSand(level)) this.comeUp(level, false);
        else if (p != null && !p.isSpectator() && !p.isShiftKeyDown() && this.distanceToSqr(p) < 4.2 * 4.2) this.comeUp(level, true);
        else if (p != null && p.isShiftKeyDown() && this.distanceToSqr(p) < 7 * 7) {
            if (++this.crept > 70) this.comeUp(level, false); // you went quietly, so it comes up to have a look at you
        } else this.crept = 0;
    }

    private void comeUp(ServerLevel level, boolean fright) {
        this.entityData.set(DATA_BURIED, false);
        this.buriedRest = 20 * (fright ? 90 : 25);
        this.throwSand(level, fright ? 160 : 50, fright ? 0.28 : 0.08);
        this.playSound(SoundEvents.SAND_BREAK, fright ? 2.0F : 1.0F, fright ? 0.5F : 0.7F);
        if (this.isDeadOrDying()) return;
        this.act("shake");
        if (!fright) return;
        this.playSound(this.callSound(), 1.4F, this.getVoicePitch() * 1.25F);
        this.setDeltaMovement(this.getDeltaMovement().add(0, 0.6, 0));
        this.needsSync = true;
    }

    private void throwSand(ServerLevel level, int n, double speed) {
        net.minecraft.world.level.block.state.BlockState under = level.getBlockState(this.blockPosition().below());
        if (under.isAir()) under = net.minecraft.world.level.block.Blocks.SAND.defaultBlockState();
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, under), this.getX(), this.getY() + 0.3, this.getZ(), n, 1.7, 0.25, 1.7, speed);
    }

    /** Flat enough, and sand all the way across. */
    private boolean onLooseSand(ServerLevel level) {
        BlockPos at = this.blockPosition();
        for (int[] c : new int[][] {{0, 0}, {-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
            BlockPos b = at.offset(c[0], 0, c[1]);
            if (!level.getBlockState(b.below()).is(net.minecraft.tags.BlockTags.SAND) || !level.getBlockState(b).getCollisionShape(level, b).isEmpty()) return false;
        }
        return true;
    }

    // ================================================================ being trusted, by hand

    /**
     * You crouch down with nothing in your hand, and look somewhere else. It thinks about that. It comes a step closer.
     * Stare at it and it stops; hurry and it backs off. Returns true while it is busy making up its mind.
     */
    private boolean tickHand(ServerLevel level) {
        if (this.keeper != null || this.getTarget() != null || this.entityData.get(DATA_FLYING) || this.isLeashed()) return false;
        Player p = level.getNearestPlayer(this, 11);
        if (this.nestPos != null) { // it isn't that she doesn't like you
            if (p != null && p.isShiftKeyDown() && p.getMainHandItem().isEmpty() && this.distanceToSqr(p) < 8 * 8) {
                this.getLookControl().setLookAt(p);
                this.hint(p, "eggs");
            }
            return false;
        }
        boolean offered = p != null && !p.isSpectator() && !p.isPassenger() && p.isShiftKeyDown() && p.getMainHandItem().isEmpty()
                && this.distanceToSqr(p) < 10 * 10;
        if (this.handHint > 0) this.handHint--;
        if (!offered) {
            this.handTicks = Math.max(0, this.handTicks - 1);
            return false;
        }
        Vec3 toMe = this.getEyePosition().subtract(p.getEyePosition()).normalize();
        boolean staring = p.getLookAngle().dot(toMe) > 0.93;
        boolean moving = p.getKnownMovement().horizontalDistanceSqr() > 0.0012;
        double d = this.distanceTo(p), reach = this.getBbWidth() * 0.5 + 1.5;
        this.getLookControl().setLookAt(p);
        if (staring && this.handTicks > 6) {
            this.handTicks -= 2;
            if (this.handTicks % 24 < 2) {
                Vec3 back = this.position().subtract(p.position()).multiply(1, 0, 1).normalize().scale(2.5).add(this.position());
                this.getNavigation().moveTo(back.x, back.y, back.z, 0.7);
            }
            this.hint(p, "stare");
            return true;
        }
        if (!moving) this.handTicks++;
        if (this.handTicks == 24) this.hint(p, "watching");
        if (this.handTicks == 90) this.hint(p, "closer");
        double want = Mth.clampedLerp(this.handTicks / 130.0, 7.0, reach);
        if (d > want + 0.4) this.getNavigation().moveTo(p, 0.55);
        else this.getNavigation().stop();
        if (this.handTicks > 130 && d < reach + 0.9) this.touch(level, p);
        return true;
    }

    private void hint(Player p, String key) {
        if (this.handHint > 0 && key.equals("stare")) return;
        this.handHint = 80;
        p.sendOverlayMessage(Component.translatable("trust.skyborne." + key).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    /** Its nose against your palm. */
    private void touch(ServerLevel level, Player p) {
        this.handTicks = 0;
        if (net.neoforged.neoforge.event.EventHooks.onAnimalTame(this, p)) return;
        boolean known = this.oldFriend && p.getUUID().equals(this.curiousOf);
        this.settleWith(p, known ? 55 : 35);
        this.remember(known ? this.isBaby() ? "came_back" : "met_snare" : "met_hand", this.here());
        this.setOrderedToSit(false);
        this.act("nuzzle");
        this.playSound(ModSounds.PURR.get(), 1.0F, this.getVoicePitch());
        level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() + 0.2, this.getZ(), 5, 0.6, 0.3, 0.6, 0);
        Achievements.grant(p, "open_hand");
        if (known && !this.isBaby()) Achievements.grant(p, "it_came_back");
    }

    private void settleWith(Player player, int trust) {
        this.tame(player);
        this.withYou = this.level().getGameTime();
        this.clearHome(); // the nest was somebody else's
        this.grudge = 0;
        this.setTrust(trust);
        if (this.friend >= 0 && player.getUUID().equals(this.curiousOf)) dev.skyborne.progress.Journey.settled(player, this.friend);
        Achievements.grant(player, "tame");
        this.curiousOf = null;
        this.oldFriend = false;
        this.nestPos = null;
        this.setWildFlock(null);
        this.navigation.stop();
        this.setTarget(null);
    }

    // ================================================================ standing beside you when it counts

    /** One of the dragons you cut loose, come to help. It circles whatever you are fighting and lets it have it. */
    public void fightBeside(Entity enemy, double phase) {
        this.allyAgainst = enemy;
        this.allyPhase = phase;
        this.setPersistenceRequired();
        this.setServerFlight(true, FlightPose.FLAP);
    }

    public boolean isAlly() {
        return this.allyAgainst != null;
    }

    private void tickAlly(ServerLevel level) {
        Entity foe = this.allyAgainst;
        if (foe == null || !foe.isAlive() || foe.level() != level || foe instanceof TyrantEntity t && !t.isFighting()) {
            this.allyAgainst = null; // it's over, and there's room for everyone here now
            if (level.dimension() == dev.skyborne.world.HollowRealm.KEY) this.liveInHollow(this.getSpecies().ordinal());
            return;
        }
        double a = this.allyPhase + this.tickCount * 0.018;
        this.flightTarget = foe.position().add(Math.cos(a) * 26, 12 + Math.sin(a * 2.3) * 7, Math.sin(a) * 26);
        this.takeOffIfGrounded();
        if (this.random.nextInt(36) == 0 && this.distanceToSqr(foe) < 48 * 48) {
            this.fireBlast(level, foe.getBoundingBox().getCenter().subtract(this.mouthPos()).normalize());
        }
    }

    // ================================================================ living in the Hollow

    /** This one has a ledge in the Hollow. It is never saved: there are always more of them than you can count. */
    public void liveInHollow(int ledge) {
        this.hollowLedge = Math.floorMod(ledge, 9);
        this.hollowRest = 40 + this.random.nextInt(300);
        this.hollowGoal = null;
    }

    public boolean livesInHollow() {
        return this.hollowLedge >= 0 && !this.isTame();
    }

    @Override
    public boolean shouldBeSaved() {
        if (this.pilot instanceof SpareNest.Here) return false; // the nest remembers
        return !this.livesInHollow() && this.wildFlock == null && super.shouldBeSaved(); // a flock passing over isn't from here
    }

    /** Fly somewhere, fly somewhere else, go home and sit down for a bit. */
    private void tickHollow(ServerLevel level) {
        if (this.hollowRest > 0 && !this.isInWater()) {
            this.hollowRest--;
            this.flightTarget = null;
            return;
        }
        this.hollowRest = 0;
        if (this.hollowGoal == null) {
            this.hollowHome = this.random.nextInt(4) == 0;
            this.hollowGoal = this.pickHollow();
            this.hollowTime = 20 * 30;
            if (this.hollowGoal == null) {
                this.hollowRest = 60;
                return;
            }
        }
        this.flightTarget = this.hollowGoal;
        this.takeOffIfGrounded();
        double d2 = this.distanceToSqr(this.hollowGoal);
        if (this.hollowHome ? d2 < 5 * 5 : d2 < 15 * 15 || --this.hollowTime <= 0) {
            if (this.hollowHome) this.hollowRest = 300 + this.random.nextInt(900);
            this.hollowGoal = null;
        }
    }

    /** Somewhere it can see from here, that isn't on the other side of the crystal. */
    private @Nullable Vec3 pickHollow() {
        Vec3 from = this.position();
        for (int i = 0; i < 16; i++) {
            double[] l = dev.skyborne.world.Hollow.ledge(this.hollowLedge);
            double a = this.random.nextDouble() * Math.PI * 2, r = 36 + this.random.nextDouble() * 105;
            Vec3 to = this.hollowHome && i < 4 ? new Vec3(l[0], l[1] + 0.5, l[2]) : new Vec3(Math.cos(a) * r, 66 + this.random.nextDouble() * 115, Math.sin(a) * r);
            boolean home = this.hollowHome && i < 4, clear = true;
            for (int k = 1; k < 14 && clear; k++) {
                Vec3 p = from.lerp(to, k / 14.0);
                clear = (home && k > 11 || k < 3 || dev.skyborne.world.Hollow.open(p.x, p.y, p.z)) && p.horizontalDistance() > 26;
            }
            if (!clear) continue;
            this.hollowHome = home;
            return to;
        }
        return null;
    }

    // ================================================================ what it wears

    public int getCloth() {
        return this.entityData.get(DATA_CLOTH);
    }

    public void setCloth(int rgb) {
        this.entityData.set(DATA_CLOTH, rgb & 0xFFFFFF);
    }

    public boolean hasBags() {
        return this.entityData.get(DATA_BAGS);
    }

    public boolean hasGarland() {
        return this.entityData.get(DATA_GARLAND);
    }

    public void setGarland(boolean garland) {
        this.entityData.set(DATA_GARLAND, garland);
        if (garland && this.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CHERRY_LEAVES, this.getX(), this.getY() + this.getBbHeight() * 0.9, this.getZ(), 40, 0.9, 0.6, 0.9, 0.02);
            this.playSound(SoundEvents.CHERRY_LEAVES_PLACE, 1.0F, 1.2F);
            this.act("nuzzle");
        }
    }

    public void setBags(boolean bags) {
        this.entityData.set(DATA_BAGS, bags);
    }

    private void openBags(Player player) {
        player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, who) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory, this.bags),
                Component.translatable("container.skyborne.saddlebags", this.getDisplayName())));
        this.playSound(SoundEvents.BUNDLE_DROP_CONTENTS, 0.7F, 0.8F);
    }

    private void dropBags(ServerLevel level) {
        for (ItemStack stack : this.bags.removeAllItems()) this.spawnAtLocation(level, stack);
        this.spawnAtLocation(level, new ItemStack(ModItems.SADDLEBAGS.get()));
        this.setBags(false);
    }

    public boolean isAsleep() {
        return this.entityData.get(DATA_ASLEEP);
    }

    /** Play one of its one-off movements: roar, blast, land, shake, nuzzle or stretch. Works from either side. */
    public void act(String name) {
        // the roar on the ground throws its folded wings open, which is no good if they're open already
        if (name.equals("roar") && this.isFlyingNow()) name = "roar_air";
        else if ((name.equals("eat") || name.equals("bow")) && this.isInSittingPose()) name += "_sit"; // lying down, only its neck has to move
        this.triggerAnim("action", name);
    }

    /** Server, every tick, even while it is tied down (its mind doesn't run then). */
    private void serverMoments(ServerLevel level) {
        if (this.isCarried()) {
            Carry.tick(this, level);
            this.growTick(level);
            return;
        }
        Claws.tick(this, level);
        if (this.pilot != null) this.pilot.tick(this, level);
        if (this.visitor) this.tickVisitor(level);
        else if (this.keeper != null && (this.pilot != null ? !this.pilot.active() : this.isVehicle())) { // the goats are in: back to bed
            this.pilot = null;
            for (Entity p : List.copyOf(this.getPassengers())) {
                p.stopRiding();
                if (p instanceof HavenFolkEntity folk) folk.goHome(level);
            }
            if (this.homePos != null) this.mode = Mode.HOME;
        }
        if (this.sleepingAtHome && this.homePos != null) this.homeWork.watch(level, this.homePos);
        boolean asleep = this.down.lying() || (this.sleepingAtHome || this.napTicks > 0) && this.isInSittingPose() && !this.isVehicle();
        if (this.stirs > 0 && this.stirs-- > 0 && !this.down.lying()) asleep = false;
        if (asleep != this.isAsleep()) {
            this.entityData.set(DATA_ASLEEP, asleep);
            if (!asleep && this.onGround() && !this.isVehicle()) this.act("stretch");
        }
        if (this.getSpecies() == DragonSpecies.DUNESKATE) this.tickSand(level);
        // out of the water, or the rain has stopped: everyone nearby gets wet instead
        boolean wet = this.isInWaterOrRain();
        if (this.wasWet && !wet && this.onGround() && !this.isRoped() && !asleep) {
            this.act("shake");
            level.sendParticles(ParticleTypes.SPLASH, this.getX(), this.getY() + this.getBbHeight() * 0.7, this.getZ(), 60, 1.3, 0.5, 1.3, 0.3);
            this.playSound(ModSounds.WET_SHAKE.get(), 0.9F, 0.95F + this.random.nextFloat() * 0.1F);
            this.wasWet = false;
        } else if (wet) {
            this.wasWet = true;
        }
        if (this.netTicks > 0 && --this.netTicks <= 0 || this.netTicks <= 0 && this.isNetted()) {
            this.netTicks = 0;
            this.entityData.set(DATA_NETTED, false);
        }
        if (!this.isRoped()) return;
        // tied down: it watches whoever is near, and every so often it tries again
        Player p = level.getNearestPlayer(this, 14);
        if (p != null) {
            Vec3 to = p.position().subtract(this.position());
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            float want = this.getYRot() + Mth.clamp(Mth.wrapDegrees(yaw - this.getYRot()), -60F, 60F);
            this.yHeadRot = Mth.approachDegrees(this.yHeadRot, want, 5F);
        }
        if (this.tickCount % 90 == this.getId() % 90) {
            dev.skyborne.world.FourNames.captive(this, level);
            this.act("shake");
            boolean cry = this.random.nextInt(3) == 0; // one in three carries a long way, so that somebody might hear it
            this.playSound(cry ? this.callSound() : ModSounds.HURT.get(), cry ? 5.0F : 0.7F, this.getVoicePitch() * 0.8F);
        }
    }

    // ================================================================ catching you

    /**
     * Server: the rider jumped off in mid-air. A loyal dragon folds its wings and drops beside you, and catches you before
     * the ground does (or as soon as you ask).
     */
    public void riderLeap(ServerLevel level, Player rider) {
        if (!this.entityData.get(DATA_FLYING) || this.isBaby()) return;
        if (this.feeling() < 3) {
            rider.sendOverlayMessage(Component.translatable("bond.skyborne.need_leap", this.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return;
        }
        if (FlightPhysics.gapBelow(level, this.position(), 24) < 20) {
            rider.sendOverlayMessage(Component.translatable("bond.skyborne.leap_low").withStyle(ChatFormatting.GRAY));
            return;
        }
        Vec3 v = rider.getKnownMovement();
        rider.stopRiding();
        if (rider.isPassenger()) return;
        Vec3 look = Vec3.directionFromRotation(0, rider.getYRot());
        rider.setDeltaMovement(v.x * 0.6 + look.x * 0.35, 0.75, v.z * 0.6 + look.z * 0.35);
        rider.syncVelocity = true;
        this.leapt = true;
        this.startCatch(rider);
        this.remember("leap");
        Achievements.grant(rider, "leap_of_faith");
        this.playSound(this.roarSound(), 0.8F, this.getVoicePitch() * 1.15F);
    }

    /** Server: "catch me now", pressed in free fall. */
    public static void catchNow(ServerLevel level, Player player) {
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, player.getBoundingBox().inflate(96), e -> e.falling == player)) {
            if (d.swoopTicks == 0) d.swoopTicks = 10;
        }
    }

    private void startCatch(Player player) {
        this.shelter.stop();
        this.fetch.stop((ServerLevel) this.level());
        this.supper.stop();
        this.falling = player;
        this.catchTicks = 0;
        this.swoopTicks = 0;
        this.mode = Mode.CATCH;
        this.setOrderedToSit(false);
        this.setInSittingPose(false);
        this.sleepingAtHome = false;
        this.napTicks = 0;
        this.getNavigation().stop();
        this.setServerFlight(true, FlightPose.DIVE);
    }

    /** You fell off something. If a dragon that loves you is close enough, it is already on its way. */
    private void watchForFall(ServerLevel level) {
        if (this.catchCooldown > 0) {
            this.catchCooldown--;
            return;
        }
        if (this.mode == Mode.CATCH || this.tickCount % 2 != 0 || !this.carries() || this.hasRider()
                || this.feeling() < 3 || this.isLeashed()) return;
        if (!(this.getOwner() instanceof ServerPlayer p) || p.level() != level || !isFalling(p) || p.fallDistance < 7 || this.distanceToSqr(p) > 96 * 96) return;
        if (this.down.spent() || !this.companion && p.fallDistance < (this.sleepingAtHome ? 16 : 11)) return; // the one that's with you goes first
        // told to stay means stay, unless it would follow you anywhere
        boolean told = this.toldToStay();
        if (told && this.feeling() < 4) return;
        double gap = FlightPhysics.gapBelow(level, p.position(), 40);
        if (gap < 9 || p.fallDistance + gap < 16) return; // too late, or not worth a rescue
        for (DragonEntity other : level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(96), e -> e.falling == p)) {
            if (other != this) return; // somebody's got you
        }
        if (this.distanceToSqr(p) > 26 * 26) {
            // it was already coming: bring it in from behind you, out of sight
            Vec3 back = Vec3.directionFromRotation(0, p.getYRot()).scale(-22);
            Vec3 at = p.position().add(back).add(0, -4, 0);
            if (level.getBlockState(BlockPos.containing(at)).isAir()) this.snapTo(at.x, at.y, at.z, p.getYRot(), 40F);
        }
        this.leapt = false;
        this.startCatch(p);
        this.swoopTicks = 12;
        if (told) this.remember("caught_unasked");
        this.playSound(this.roarSound(), 1.0F, this.getVoicePitch());
    }

    private static boolean isFalling(Player p) {
        return p.isAlive() && !p.onGround() && !p.isPassenger() && !p.isFallFlying() && !p.isInWater() && !p.getAbilities().flying && !p.isSpectator()
                && !p.onClimbable();
    }

    private void tickCatch(ServerLevel level) {
        Player p = this.falling;
        this.catchTicks++;
        if (p == null || p.level() != level || !isFalling(p) || this.catchTicks > 20 * 30 || this.distanceToSqr(p) > 160 * 160) {
            this.endCatch();
            this.startCall(p != null && p.level() == level ? p : null, 200);
            return;
        }
        Vec3 fall = p.getKnownMovement();
        Vec3 seat = new Vec3(0, this.getBbHeight() * 0.8, 0);
        double gap = FlightPhysics.gapBelow(level, p.position(), 72);
        double soon = gap / Math.max(0.3, -fall.y);
        if (this.swoopTicks == 0 && this.catchTicks > 6 && (soon < 18 || gap < 14)) this.swoopTicks = 9;

        Vec3 move;
        if (this.swoopTicks > 0) {
            Vec3 aim = p.position().add(fall.scale(Math.min(this.swoopTicks, 3))).subtract(seat);
            move = aim.subtract(this.position()).scale(1.0 / this.swoopTicks);
            this.swoopTicks--;
            if (this.swoopTicks == 0 || p.position().subtract(seat).distanceToSqr(this.position()) < 2.0 * 2.0) {
                this.caught(level, p);
                return;
            }
        } else {
            // falling together: it holds off your shoulder and looks at you
            Vec3 beside = p.position().add(Vec3.directionFromRotation(0, p.getYRot() + 55).scale(4.5 + this.getBbWidth() * 0.5)).subtract(0, 1.0, 0);
            Vec3 to = beside.subtract(this.position()).scale(0.25);
            move = fall.add(to.length() > 1.2 ? to.normalize().scale(1.2) : to);
        }
        float yaw = Mth.approachDegrees(this.getYRot(), p.getYRot(), 12F);
        this.setYRot(yaw);
        this.yBodyRot = this.yHeadRot = yaw;
        this.setXRot(Mth.approach(this.getXRot(), this.swoopTicks > 0 ? 10F : 55F, 9F));
        this.setDeltaMovement(move);
        this.needsSync = true;
        this.resetFallDistance();
        this.setServerFlight(true, this.swoopTicks > 0 ? FlightPose.GLIDE : FlightPose.DIVE);
    }

    private void caught(ServerLevel level, Player p) {
        this.endCatch();
        this.catchCooldown = 100;
        p.resetFallDistance();
        this.snapTo(p.getX(), p.getY() - this.getBbHeight() * 0.8, p.getZ(), p.getYRot(), 5F);
        this.setDeltaMovement(Vec3.directionFromRotation(0, p.getYRot()).scale(0.9));
        this.setServerFlight(true, FlightPose.GLIDE);
        p.startRiding(this, true, true);
        level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(), p.getZ(), 24, 1.0, 0.3, 1.0, 0.12);
        this.playSound(ModSounds.FLAP.get(), 1.2F, 0.8F);
        if (!this.leapt) {
            this.remember("caught", this.here());
            Achievements.grant(p, "caught_you");
        }
        this.yourName.gotYou(p);
        this.addTrust(this.leapt ? 1 : 3);
        this.leapt = false;
    }

    private void endCatch() {
        this.falling = null;
        this.swoopTicks = 0;
        this.mode = Mode.NONE;
    }

    public int getMaxShots() {
        return this.getSpecies().shots + this.getPersonality().extraShots;
    }

    // ================================================================ the bond

    public Personality getPersonality() {
        return Personality.byId(this.entityData.get(DATA_PERSONALITY));
    }

    public void setPersonality(Personality p) {
        this.entityData.set(DATA_PERSONALITY, p.ordinal());
    }

    public int getTrust() {
        return this.entityData.get(DATA_TRUST);
    }

    public void setTrust(int trust) {
        this.entityData.set(DATA_TRUST, Mth.clamp(trust, 0, TRUST_MAX));
    }

    public DragonSkill getSkill() {
        return DragonSkill.of(this.getSpecies());
    }

    public int getSkillCooldown() {
        return this.entityData.get(DATA_SKILL_CD);
    }

    /**
     * Server: earn (or lose) trust. The personality scales gains. Crossing a milestone tells the owner what the
     * dragon will now do for them.
     */
    public void addTrust(float amount) {
        if (!this.isTame() || !(this.level() instanceof ServerLevel level)) return;
        int before = this.getTrust();
        int gain = amount > 0 ? Math.max(1, Math.round(amount * this.getPersonality().trustGain)) : Math.round(amount);
        this.setTrust(before + gain);
        int after = this.getTrust();
        if (after == before) return;
        if (gain > 0) {
            level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() + 0.2, this.getZ(), 1, 0.4, 0.2, 0.4, 0);
        } else {
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, this.getX(), this.getY() + this.getBbHeight() + 0.2, this.getZ(), 2, 0.4, 0.2, 0.4, 0);
        }
        String milestone = null;
        if (before < TRUST_RIDE && after >= TRUST_RIDE) milestone = "ride";
        else if (before < TRUST_BREATH && after >= TRUST_BREATH) milestone = "breath";
        else if (before < DragonSkill.TRUST && after >= DragonSkill.TRUST) milestone = "skill";
        else if (before < TRUST_MAX && after >= TRUST_MAX) milestone = "max";
        if (after >= TRUST_MAX) {
            Achievements.grant(this.getOwner(), "bonded");
            this.remember("devoted");
        }
        if (milestone != null && this.getOwner() instanceof ServerPlayer owner) {
            Component msg = milestone.equals("skill")
                    ? Component.translatable("bond.skyborne.skill", this.getDisplayName(), this.getSkill().displayName())
                    : Component.translatable("bond.skyborne." + milestone, this.getDisplayName());
            owner.sendSystemMessage(msg.copy().withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() * 0.7, this.getZ(), 12, 1.0, 0.6, 1.0, 0);
            // no fanfare. It looks at you, and it says so
            this.getLookControl().setLookAt(owner, 40F, 40F);
            if (!this.isVehicle()) this.act("bow");
            if (milestone.equals("max")) this.playSound(ModSounds.HUM.get(), 1.4F, 1.05F / this.getSpecies().scale);
            else this.playSound(ModSounds.PURR.get(), 1.0F, this.getVoicePitch());
        }
    }

    /** One line about this dragon for its owner: name, kind, temperament and trust. */
    public Component bondSummary() {
        int t = this.getTrust();
        ChatFormatting trustColor = t >= DragonSkill.TRUST ? ChatFormatting.GOLD : t >= TRUST_BREATH ? ChatFormatting.AQUA
                : t >= TRUST_RIDE ? ChatFormatting.GREEN : ChatFormatting.GRAY;
        return Component.empty()
                .append(this.getDisplayName().copy().withStyle(ChatFormatting.WHITE))
                .append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY))
                .append(this.getPersonality().displayName().copy().withColor(this.getPersonality().color))
                .append(Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY))
                .append(Component.translatable("bond.skyborne.feeling." + this.feeling()).withStyle(trustColor))
                .append(this.favoriteKnown ? Component.literal("  ·  ").withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.translatable("bond.skyborne.loves_short", new ItemStack(FAVORITES[this.favorite]).getHoverName()).withStyle(ChatFormatting.GRAY))
                        : Component.empty());
    }

    /** How it feels about you, in words: 0 wary, 1 warming up, 2 trusting, 3 loyal, 4 devoted. */
    public int feeling() {
        int t = this.getTrust();
        return t >= TRUST_MAX ? 4 : t >= DragonSkill.TRUST ? 3 : t >= TRUST_BREATH ? 2 : t >= TRUST_RIDE ? 1 : 0;
    }

    /** Server: the rider pressed the skill key. */
    public void riderSkill(ServerLevel level, Player rider) {
        if (this.isBaby() || this.getSkillCooldown() > 0 || this.skillActive > 0) return;
        if (this.getTrust() < DragonSkill.TRUST) {
            rider.sendOverlayMessage(Component.translatable("bond.skyborne.need_skill", this.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return;
        }
        this.entityData.set(DATA_SKILL_CD, this.getSkill().cooldown);
        this.skillActive = SkillEffects.start(this, level, rider);
        this.act(this.entityData.get(DATA_FLYING) ? "roar_air" : "roar");
        this.remember("skill", "@skill.skyborne." + this.getSkill().id);
        Achievements.grant(rider, "signature_move");
        Achievements.grant(rider, "every_trick", this.getSpecies().id);
    }

    /** Server: a timed skill finished early (the quake landed). */
    void endSkill() {
        this.skillActive = 0;
    }

    private void bondTick(ServerLevel level) {
        if (this.getSkillCooldown() > 0) this.entityData.set(DATA_SKILL_CD, this.getSkillCooldown() - 1);
        if (this.skillActive > 0) {
            SkillEffects.tick(this, level, this.skillActive);
            if (this.skillActive > 0) this.skillActive--;
        }
        if (this.foodTrustCooldown > 0) this.foodTrustCooldown--;
        if (this.favoriteCooldown > 0) this.favoriteCooldown--;
        // flying together builds trust: a point every 30 seconds in the air with you
        if (this.isTame() && this.hasRider() && this.entityData.get(DATA_FLYING) && ++this.flightTrustTimer >= 600) {
            this.flightTrustTimer = 0;
            this.addTrust(this.getPersonality().flightTrust);
        }
        this.growTick(level);
        this.watchForFall(level);
        this.greetTick(level);
        this.elementTick(level);
        if (this.watch.busy() || this.dread.tick(level) || this.nod.tick(level)) return; // nothing else matters just now
        this.keepsakes.tick(level);
        if (!this.dawnFlight.tick(level) && !this.looksRound.tick(level) && !this.shelter.tick(level) && !this.fetch.tick(level) && !this.supper.tick(level)) this.habitTick(level);
        // playful dragons bounce around you when they're happy
        if (this.isTame() && this.getPersonality() == Personality.PLAYFUL && !this.isVehicle() && !this.isOrderedToSit() && this.onGround()
                && !this.entityData.get(DATA_FLYING) && this.random.nextInt(400) == 0 && this.getOwner() != null && this.distanceToSqr(this.getOwner()) < 12 * 12) {
            this.setDeltaMovement(this.getDeltaMovement().add(0, 0.55, 0));
            level.sendParticles(ParticleTypes.NOTE, this.getX(), this.getY() + this.getBbHeight() + 0.3, this.getZ(), 3, 0.5, 0.2, 0.5, 1);
        }
    }

    /**
     * When you come back after being away, a dragon that trusts you comes over to say hello: it trots up, rumbles
     * and nuzzles you. A wary one just watches.
     */
    private void greetTick(ServerLevel level) {
        if (!this.isTame() || this.isBaby() || this.isVehicle() || this.tickCount % 10 != 0) return;
        LivingEntity owner = this.getOwner();
        if (owner == null || owner.level() != level) return;
        double d2 = this.distanceToSqr(owner);
        if (d2 > 40 * 40) {
            this.ownerAway = true;
            return;
        }
        if (this.greetTicks > 0) {
            this.greetTicks -= 10;
            if (d2 > 3.5 * 3.5) {
                this.getNavigation().moveTo(owner, 1.2);
            } else {
                this.getNavigation().stop();
                this.getLookControl().setLookAt(owner);
                if (!this.greeted) this.act("nuzzle");
                this.greeted = true;
                if (this.greetTicks % 20 == 0) {
                    level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() + 0.2, this.getZ(), 1, 0.3, 0.2, 0.3, 0);
                }
            }
            return;
        }
        if (this.ownerAway && d2 < 14 * 14 && this.onGround() && !this.entityData.get(DATA_FLYING) && this.mode == Mode.NONE && !this.sleepingAtHome) {
            this.ownerAway = false;
            if (this.feeling() >= 1 && !this.isOrderedToSit() && this.companion) {
                this.greetTicks = 80;
                this.greeted = false;
                if (this.yourName.hello(owner)) return;
                this.playSound(ModSounds.PURR.get(), 0.9F, this.getVoicePitch());
            } else {
                this.getLookControl().setLookAt(owner); // a wary dragon only watches you come back, and so do the rest: nine at once is a stampede
            }
        }
    }

    // ================================================================ wild life

    public boolean isInWildFlock() {
        return this.entityData.get(DATA_WILD_FLOCK);
    }

    @Nullable WildFlock getWildFlock() {
        return this.wildFlock;
    }

    void setWildFlock(@Nullable WildFlock flock) {
        this.wildFlock = flock;
        this.entityData.set(DATA_WILD_FLOCK, flock != null);
    }

    /** A wild dragon that flew with you follows you for a while. Offer it a fish and it's yours. */
    void becomeCuriousOf(Player player) {
        this.curiousOf = player.getUUID();
        this.curiousTicks = 20 * 150;
    }

    private void tickCurious(ServerLevel level) {
        Player p = level.getPlayerByUUID(this.curiousOf);
        if (p == null && this.oldFriend) { // it came all this way. It can wait
            this.flightTarget = null;
            return;
        }
        if (p == null || --this.curiousTicks <= 0 && !(this.oldFriend && this.friend < 0)) {
            if (this.oldFriend && p != null) { // not today, then. It'll try again another morning
                dev.skyborne.progress.Journey.notToday(p, this.friend);
                this.leavingTicks = 20 * 40 - 40;
                this.leavingYaw = this.getYRot() + 180F;
            }
            this.curiousOf = null;
            this.flightTarget = null;
            return;
        }
        boolean playerAirborne = (p.getVehicle() instanceof DragonEntity m && m.isFlyingNow()) || p.isFallFlying();
        double d2 = this.distanceToSqr(p);
        if (playerAirborne) {
            Vec3 side = Vec3.directionFromRotation(0, p.getYRot() - 110).scale(7);
            this.flightTarget = p.position().add(side).add(0, 1, 0);
            this.takeOffIfGrounded();
        } else if (d2 > 16 * 16) {
            Vec3 side = Vec3.directionFromRotation(0, p.getYRot() + 60).scale(6);
            this.flightTarget = p.position().add(side);
            this.takeOffIfGrounded();
        } else {
            this.flightTarget = null; // glide down and land near you
            if (!this.entityData.get(DATA_FLYING)) {
                if (d2 > 6 * 6) this.getNavigation().moveTo(p, 1.0);
                else this.getNavigation().stop();
                this.getLookControl().setLookAt(p);
                if (this.tickCount % 60 == 0) {
                    level.sendParticles(ParticleTypes.NOTE, this.getX(), this.getY() + this.getBbHeight() + 0.3, this.getZ(), 1, 0.3, 0.2, 0.3, 1);
                }
            }
        }
    }

    /** Each species is at home somewhere, and shares a little of it with its rider. */
    private void elementTick(ServerLevel level) {
        DragonSpecies sp = this.getSpecies();
        if (this.getControllingPassenger() instanceof Player rider && this.tickCount % 20 == 0) {
            switch (sp) {
                case TIDEWYRM -> {
                    if (this.isInWater()) rider.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.CONDUIT_POWER, 100, 0, true, false));
                }
                case CINDERHORN -> rider.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 60, 0, true, false));
                case RIMEBACK -> rider.setTicksFrozen(0);
                case MIREHOOD -> {
                    rider.removeEffect(net.minecraft.world.effect.MobEffects.POISON); // you get used to it
                    if (this.isInWater()) rider.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WATER_BREATHING, 100, 0, true, false));
                }
                case LUMENMOTH -> {
                    if (level.isDarkOutside() || level.dimension() != Level.OVERWORLD) {
                        rider.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION, 260, 0, true, false));
                    }
                }
                default -> {}
            }
        }
        if (this.getControllingPassenger() instanceof Player rider && this.tickCount % 40 == 0) {
            if (this.entityData.get(DATA_FLYING) && level.isThundering() && level.canSeeSky(this.blockPosition())) this.remember("storm");
            if (!this.entityData.get(DATA_FLYING) && this.onGround() && dev.skyborne.world.SkyIsleFeature.isIsle(level, this.blockPosition())
                    && this.remember("isle")) {
                Achievements.grant(rider, "sky_isle");
            }
        }
        // a Rimeback frosts the water it walks on, so it never has to swim
        if (sp == DragonSpecies.RIMEBACK && !this.entityData.get(DATA_FLYING) && this.tickCount % 4 == 0 && (this.onGround() || this.isInWater())) {
            BlockPos c = this.blockPosition().below();
            for (BlockPos p : BlockPos.betweenClosed(c.offset(-2, -1, -2), c.offset(2, 0, 2))) {
                if (p.distSqr(c) <= 5 && level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.WATER) && level.getFluidState(p).isSource()
                        && level.getBlockState(p.above()).isAir()) {
                    level.setBlockAndUpdate(p, net.minecraft.world.level.block.Blocks.FROSTED_ICE.defaultBlockState());
                    level.scheduleTick(p, net.minecraft.world.level.block.Blocks.FROSTED_ICE, 60 + this.random.nextInt(60));
                }
            }
        }
        // a Twinstorm in a thunderstorm crackles, gets its skill back fast, and now and then calls the lightning down on itself
        if (sp == DragonSpecies.TWINSTORM && level.isThundering() && level.canSeeSky(this.blockPosition())) {
            if (this.entityData.get(DATA_FLYING) && this.tickCount % 20 == 0) Achievements.grant(this.getControllingPassenger(), "storm_rider");
            if (this.getSkillCooldown() > 1) this.entityData.set(DATA_SKILL_CD, this.getSkillCooldown() - 2);
            if (this.tickCount % 5 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + this.getBbHeight() * 0.7, this.getZ(), 2, 0.8, 0.5, 0.8, 0.2);
            }
            if (this.random.nextInt(900) == 0) {
                net.minecraft.world.entity.LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
                if (bolt != null) {
                    bolt.snapTo(this.getX(), this.getY(), this.getZ());
                    bolt.setVisualOnly(true);
                    level.addFreshEntity(bolt);
                }
                this.heal(6.0F);
                this.entityData.set(DATA_SHOTS, this.getMaxShots());
            }
        }
    }

    /**
     * Small things dragons do when nobody asks them to: sneeze, nap in the sun, catch a fish, chase each other
     * around. None of it is a feature you have to use; it's just there if you watch.
     */
    private void habitTick(ServerLevel level) {
        if (this.sneezeTicks > 0) {
            if (--this.sneezeTicks == 5) this.playSound(ModSounds.SNEEZE.get(), 0.9F, this.getVoicePitch());
            if (this.sneezeTicks == 0) this.sneezed(level);
        }
        if (this.napTicks > 0) {
            this.tickNap(level);
            return;
        }
        if (this.waits.going() || this.comingHome.busy()) return;
        boolean idle = !this.isVehicle() && this.onGround() && !this.entityData.get(DATA_FLYING) && this.mode == Mode.NONE
                && this.getTarget() == null && !this.sleepingAtHome && this.greetTicks <= 0 && this.curiousOf == null;
        if (!idle) {
            this.digTicks = 0;
            return;
        }
        if (this.digTicks > 0) {
            this.tickDig(level);
            return;
        }
        if (this.random.nextInt(2400) == 0) this.sneeze(level);
        if (this.playTicks > 0) {
            this.tickPlay(level);
            return;
        }
        if (this.isBaby() || this.isOrderedToSit()) return;
        if (this.isTame() && this.homePos != null && this.feeling() >= 2 && level.isBrightOutside() && this.homeWork.tick(level, this.homePos)) return;
        // a nap in the sun
        int napChance = this.getPersonality() == Personality.LAZY ? 700 : 2400;
        if (this.isTame() && level.isBrightOutside() && !level.isRaining() && level.canSeeSky(this.blockPosition()) && this.random.nextInt(napChance) == 0
                && (!this.comes || this.ownerStill >= 200)) {
            this.napTicks = 600 + this.random.nextInt(900);
            this.getNavigation().stop();
            this.setOrderedToSit(true);
            this.setInSittingPose(true);
            return;
        }
        // fishing
        if (!this.isFed() && this.tickCount % 100 == 0 && this.random.nextInt(this.getSpecies() == DragonSpecies.TIDEWYRM ? 3 : 10) == 0) {
            this.tryFishing(level);
        }
        // dig: a bonded dragon sometimes noses something up out of the ground for you
        int digChance = this.getPersonality() == Personality.GREEDY ? 2500 : 5000;
        if (this.isTame() && this.feeling() >= 2 && this.random.nextInt(digChance) == 0) this.dig(level);
        // play with another of your dragons
        if (this.isTame() && this.random.nextInt(3000) == 0) {
            for (DragonEntity other : level.getEntitiesOfClass(DragonEntity.class, this.getBoundingBox().inflate(12),
                    o -> o != this && o.isTame() && o.getOwnerReference() != null && o.getOwnerReference().equals(this.getOwnerReference())
                            && !o.isOrderedToSit() && !o.isVehicle() && o.onGround() && !o.isBaby())) {
                this.playmate = other;
                other.playmate = this;
                this.playTicks = other.playTicks = 160;
                break;
            }
        }
    }

    private void tickNap(ServerLevel level) {
        LivingEntity owner = this.getOwner();
        boolean woken = !this.isOrderedToSit() || this.comes && owner != null && owner.level() == level && this.distanceToSqr(owner) > 18 * 18 || this.isVehicle() || this.getTarget() != null || level.isRaining() || isNight(level)
                || (owner != null && this.distanceToSqr(owner) < 3 * 3 && this.random.nextInt(40) == 0);
        if (--this.napTicks <= 0 || woken) {
            this.napTicks = 0;
            this.setOrderedToSit(false);
            this.setInSittingPose(false);
            this.act("yawn");
            this.playSound(this.callSound(), 0.4F, this.getVoicePitch() * 0.8F);
            return;
        }
        this.getNavigation().stop();
        if (this.tickCount % 70 == 0) { // slow breaths
            level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + this.getBbHeight() * 0.8, this.getZ(), 1, 0.2, 0.05, 0.2, 0.0);
        }
    }

    private void tickPlay(ServerLevel level) {
        DragonEntity mate = this.playmate;
        if (mate == null || !mate.isAlive() || mate.isVehicle() || --this.playTicks <= 0 || this.distanceToSqr(mate) > 24 * 24) {
            if (this.playTicks <= 0 && mate != null) {
                level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() + 0.2, this.getZ(), 1, 0.3, 0.2, 0.3, 0);
            }
            this.playTicks = 0;
            this.playmate = null;
            return;
        }
        // tag: the chaser swaps every two seconds
        boolean chasing = (this.playTicks / 40) % 2 == (this.getId() < mate.getId() ? 0 : 1);
        if (chasing) {
            this.getNavigation().moveTo(mate, 1.5);
        } else if (this.tickCount % 10 == 0) {
            Vec3 away = this.position().add(this.position().subtract(mate.position()).normalize().scale(6));
            this.getNavigation().moveTo(away.x, away.y, away.z, 1.4);
        }
        if (this.onGround() && this.random.nextInt(30) == 0) {
            this.setDeltaMovement(this.getDeltaMovement().add(0, 0.45, 0));
            level.sendParticles(ParticleTypes.NOTE, this.getX(), this.getY() + this.getBbHeight() + 0.3, this.getZ(), 1, 0.3, 0.2, 0.3, 1);
        }
    }

    /** A wild mother: never strays far from her nest, and circles back to it. */
    public void guardNest(BlockPos nest) {
        this.nestPos = nest.immutable();
        this.setHomeTo(nest, 10);
        this.setPersistenceRequired();
    }

    private void tickGuard(ServerLevel level) {
        this.flightTarget = null;
        if (this.getTarget() != null) return; // she's busy with you
        double d2 = this.distanceToSqr(Vec3.atCenterOf(this.nestPos));
        if (d2 > 40 * 40) {
            this.flightTarget = Vec3.atCenterOf(this.nestPos).add(5, 1, 0);
            this.takeOffIfGrounded();
        } else if (d2 > 9 * 9 && this.tickCount % 40 == 0) {
            this.getNavigation().moveTo(this.nestPos.getX() + 5.5, this.nestPos.getY(), this.nestPos.getZ() + 0.5, 1.0);
        }
    }

    /** Server: someone took an egg. Every wild dragon close by turns on them, and nest mothers roar. */
    public static void eggTaken(ServerLevel level, BlockPos pos, Player thief) {
        boolean guarded = false;
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(24),
                e -> !e.isTame() && !e.isBaby() && e.isAlive())) {
            d.grudge = 20 * 50;
            d.setTarget(thief);
            d.setPersistenceRequired();
            guarded = true;
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, d.getX(), d.getY() + d.getBbHeight() + 0.3, d.getZ(), 4, 0.6, 0.3, 0.6, 0);
            d.act("roar");
            d.playSound(d.roarSound(), 1.4F, d.getVoicePitch());
        }
        if (guarded) {
            thief.sendOverlayMessage(Component.translatable("nest.skyborne.angry").withStyle(ChatFormatting.RED));
            Achievements.grant(thief, "egg_thief");
        }
    }

    /** Digs a little hole and comes up with something. Usually small, now and then wonderful. */
    private void dig(ServerLevel level) {
        BlockPos below = this.blockPosition().below();
        var ground = level.getBlockState(below);
        if (!(ground.is(net.minecraft.tags.BlockTags.SUBSTRATE_OVERWORLD) || ground.is(net.minecraft.tags.BlockTags.DIRT) || ground.is(net.minecraft.tags.BlockTags.SAND)
                || ground.is(net.minecraft.world.level.block.Blocks.GRAVEL) || ground.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK))) return;
        this.digTicks = 30;
        this.act("dig");
        this.playSound(ModSounds.DIG_PAWS.get(), 1.0F, 0.95F + this.random.nextFloat() * 0.1F);
    }

    /** Both paws at once and earth everywhere, and then it looks at what it's got. */
    private void tickDig(ServerLevel level) {
        this.getNavigation().stop();
        BlockPos below = this.blockPosition().below();
        var ground = level.getBlockState(below);
        Vec3 fwd = Vec3.directionFromRotation(0, this.yBodyRot).scale(this.getBbWidth() * 0.5);
        if (this.digTicks % 4 == 0 && !ground.isAir()) {
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ground),
                    this.getX() + fwd.x, this.getY() + 0.2, this.getZ() + fwd.z, 10, 0.4, 0.2, 0.4, 0.2);
            level.playSound(null, below, ground.getSoundType().getBreakSound(), SoundSource.NEUTRAL, 0.6F, 0.8F);
        }
        if (--this.digTicks > 0) return;
        int roll = this.random.nextInt(100);
        ItemStack find;
        if (roll < 18) find = new ItemStack(Items.BONE, 1 + this.random.nextInt(3));
        else if (roll < 36) find = new ItemStack(Items.GOLD_NUGGET, 3 + this.random.nextInt(6));
        else if (roll < 50) find = new ItemStack(Items.IRON_NUGGET, 4 + this.random.nextInt(6));
        else if (roll < 60) find = new ItemStack(Items.EMERALD, 1 + this.random.nextInt(2));
        else if (roll < 68) find = new ItemStack(Items.AMETHYST_SHARD, 2 + this.random.nextInt(3));
        else if (roll < 74) find = new ItemStack(Items.RAW_GOLD, 1 + this.random.nextInt(2));
        else if (roll < 79) find = new ItemStack(Items.NAUTILUS_SHELL);
        else if (roll < 84) find = new ItemStack(Items.NAME_TAG);
        else if (roll < 88) find = new ItemStack(ModItems.DRAGON_TREAT.get(), 2);
        else if (roll < 92) find = new ItemStack(Items.DIAMOND);
        else if (roll < 95) find = new ItemStack(Items.MUSIC_DISC_PIGSTEP);
        else if (roll < 98) find = dev.skyborne.block.DragonEggBlock.eggStack(DragonSpecies.random(this.random));
        else find = new ItemStack(Items.HEART_OF_THE_SEA);
        level.addFreshEntity(new ItemEntity(level, this.getX() + fwd.x, this.getY() + 0.5, this.getZ() + fwd.z, find));
        if (this.getOwner() instanceof ServerPlayer owner && owner.distanceToSqr(this) < 24 * 24) {
            owner.sendOverlayMessage(Component.translatable("habit.skyborne.dug_up", this.getDisplayName(), find.getHoverName())
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            this.remember("treasure", find.has(net.minecraft.core.component.DataComponents.BLOCK_STATE) ? "@block.skyborne.dragon_egg" : "@" + find.getItem().getDescriptionId());
            Achievements.grant(owner, "buried_treasure");
        }
    }

    /** A puff of whatever it breathes, from the nose. */
    private void sneeze(ServerLevel level) {
        this.sneezeTicks = 20; // a long breath in, and it goes off at one second exactly
        this.act("sneeze");
    }

    private void sneezed(ServerLevel level) {
        Vec3 fwd = Vec3.directionFromRotation(0, this.yHeadRot);
        Vec3 nose = this.position().add(0, this.getBbHeight() * 0.7, 0).add(fwd.scale(this.getBbWidth() * 0.7 + 0.4));
        var particle = switch (this.getSpecies()) {
            case NIGHTGLIDE -> ParticleTypes.SOUL_FIRE_FLAME;
            case CINDERHORN -> ParticleTypes.FLAME;
            case TIDEWYRM -> ParticleTypes.SPLASH;
            case RIMEBACK -> ParticleTypes.SNOWFLAKE;
            case TWINSTORM -> ParticleTypes.ELECTRIC_SPARK;
            case THORNQUILL -> ParticleTypes.HAPPY_VILLAGER;
            case DUNESKATE -> ParticleTypes.DUST_PLUME;
            case MIREHOOD -> ParticleTypes.ITEM_SLIME;
            case LUMENMOTH -> ParticleTypes.END_ROD;
        };
        level.sendParticles(particle, nose.x, nose.y, nose.z, 8, 0.1, 0.1, 0.1, 0.05);
        level.sendParticles(ParticleTypes.POOF, nose.x, nose.y, nose.z, 3, 0.1, 0.1, 0.1, 0.02);
    }

    /** Hungry with water nearby: it snaps a fish out of the shallows. Sometimes it brings you one. */
    private void tryFishing(ServerLevel level) {
        BlockPos c = this.blockPosition();
        BlockPos spot = null;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-6, -3, -6), c.offset(6, 1, 6))) {
            if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.WATER) && level.getBlockState(p.above()).isAir()) {
                spot = p.immutable();
                break;
            }
        }
        if (spot == null) return;
        this.getLookControl().setLookAt(Vec3.atCenterOf(spot));
        level.sendParticles(ParticleTypes.SPLASH, spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 0.5, 20, 0.4, 0.2, 0.4, 0.2);
        level.sendParticles(ParticleTypes.FISHING, spot.getX() + 0.5, spot.getY() + 1, spot.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.05);
        level.playSound(null, spot, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.8F, 0.8F);
        this.act("snatch");
        this.playSound(ModSounds.CHEW.get(), 0.9F, this.getVoicePitch());
        this.entityData.set(DATA_FED, true);
        this.heal(4.0F);
        LivingEntity owner = this.getOwner();
        if (this.isTame() && owner instanceof ServerPlayer sp && this.distanceToSqr(owner) < 16 * 16 && this.random.nextInt(3) == 0) {
            Vec3 at = owner.position().add(0, 0.5, 0);
            level.addFreshEntity(new ItemEntity(level, at.x, at.y, at.z, new ItemStack(this.random.nextBoolean() ? Items.COD : Items.SALMON)));
            sp.sendOverlayMessage(Component.translatable("habit.skyborne.shares_catch", this.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    public boolean loves(ItemStack stack) {
        return stack.is(FAVORITES[this.favorite]) || stack.is(ModItems.DRAGON_TREAT.get());
    }

    /** The first time you offer its favourite, it lights up, and you learn what it loves. */
    private void discoverFavorite(Player player, ItemStack stack) {
        if (!(this.level() instanceof ServerLevel level)) return;
        level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() * 0.8, this.getZ(), 10, 0.9, 0.5, 0.9, 0);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY() + this.getBbHeight() * 0.6, this.getZ(), 14, 1.0, 0.5, 1.0, 0);
        this.playSound(this.callSound(), 0.9F, this.getVoicePitch() * 1.25F);
        this.setDeltaMovement(this.getDeltaMovement().add(0, 0.5, 0));
        if (!this.favoriteKnown && !stack.is(ModItems.DRAGON_TREAT.get())) {
            this.favoriteKnown = true;
            player.sendSystemMessage(Component.translatable("bond.skyborne.loves", this.getDisplayName(), stack.getHoverName())
                    .withStyle(ChatFormatting.GOLD));
            this.remember("favorite", "@" + stack.getItem().getDescriptionId());
            Achievements.grant(player, "way_to_its_heart");
        }
    }

    /** Trust from food: a little each time, at most once a minute. Its favourite food is worth far more. */
    private boolean trustFromFood(Player player, ItemStack stack) {
        if (this.loves(stack) && this.favoriteCooldown <= 0) {
            this.favoriteCooldown = 1200;
            this.discoverFavorite(player, stack);
            this.addTrust(8 * this.getPersonality().foodTrust);
            return true;
        }
        if (this.foodTrustCooldown > 0) return false;
        this.foodTrustCooldown = 1200;
        this.addTrust(3 * this.getPersonality().foodTrust);
        return true;
    }

    /**
     * Something to eat, from you. If it's hungry, or hurt, or hasn't had anything from you for a while, it takes it. If it isn't, it
     * says so, and you keep your fish. Its favourite, when it already has everything it needs, is how two of them come to have an egg.
     */
    private InteractionResult offerFood(Player player, ItemStack stack) {
        if (!(this.level() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        boolean glad = this.trustFromFood(player, stack), hungry = this.getHealth() < this.getMaxHealth() || !this.isFed() || this.isBaby();
        boolean courting = !glad && !hungry && this.loves(stack) && this.feeling() >= 3 && this.getAge() == 0 && this.canFallInLove() && player instanceof ServerPlayer;
        if (!glad && !hungry && !courting) {
            this.getLookControl().setLookAt(player.position().add(Vec3.directionFromRotation(0, player.getYRot() + 90).scale(3)));
            this.playSound(ModSounds.PURR.get(), 0.6F, this.getVoicePitch());
            player.sendOverlayMessage(Component.translatable("bond.skyborne.full", this.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return InteractionResult.SUCCESS;
        }
        var food = stack.get(net.minecraft.core.component.DataComponents.FOOD);
        this.heal(food != null ? 2.0F * food.nutrition() : 4.0F);
        stack.consume(1, player);
        this.act("eat");
        this.playSound(ModSounds.CHEW.get(), 0.9F, this.getVoicePitch());
        this.gameEvent(net.minecraft.world.level.gameevent.GameEvent.EAT);
        this.entityData.set(DATA_FED, true);
        if (this.isBaby()) this.ageUp(AgeableMob.getSpeedUpSecondsWhenFeeding(-this.getAge()), true);
        if (courting) this.setInLove((ServerPlayer) player);
        else if (glad) level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + this.getBbHeight() + 0.2, this.getZ(), 2, 0.4, 0.2, 0.4, 0);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected Component getTypeName() {
        return this.getSpecies().displayName();
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
        DragonSpecies species = reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION
                ? DragonSpecies.forBiome(level, this.blockPosition(), this.random)
                : DragonSpecies.random(this.random);
        this.setSpecies(species);
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    /** Wild dragons spawn on open ground under the sky. */
    public static boolean checkDragonSpawn(EntityType<DragonEntity> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isSolid() && level.canSeeSky(pos) && random.nextInt(3) == 0;
    }

    public void setDragonSaddled(boolean saddled) {
        this.entityData.set(DATA_SADDLED, saddled);
    }

    public boolean hasDragonSaddle() {
        return this.entityData.get(DATA_SADDLED);
    }

    /** True if airborne. On the rider's own client the local physics decides; everywhere else the server does. */
    public boolean isFlyingNow() {
        if (this.level().isClientSide() && this.isLocallySteered()) return this.flight.flying;
        return this.entityData.get(DATA_FLYING);
    }

    public FlightPose getFlightPose() {
        if (this.level().isClientSide() && this.isLocallySteered()) return this.flight.pose;
        return FlightPose.byId(this.entityData.get(DATA_POSE));
    }

    public boolean isLocallySteered() {
        return this.getControllingPassenger() instanceof Player && this.isLocalInstanceAuthoritative();
    }

    /** Server: set by the rider's client (through a packet) or by the autopilot. */
    public void setServerFlight(boolean flying, FlightPose pose) {
        if (flying && !this.entityData.get(DATA_FLYING) && this.getControllingPassenger() instanceof ServerPlayer rider) {
            Achievements.grant(rider, "first_flight");
            dev.skyborne.progress.Journey.markFlown(rider);
            this.remember("first_flight", this.here());
        }
        this.entityData.set(DATA_FLYING, flying);
        this.entityData.set(DATA_POSE, (byte) pose.ordinal());
    }

    public int getHomeTier() {
        return this.entityData.get(DATA_HOME_TIER);
    }

    public float staminaCapacity() {
        return 1.0F + 0.12F * this.getHomeTier() + (this.isRested() ? 0.25F : 0F);
    }

    public float staminaRegen() {
        return (1.0F + 0.1F * this.getHomeTier() + (this.isFed() ? 0.35F : 0F)) * this.getPersonality().regen;
    }

    public float flapPower() {
        float element = 1.0F;
        if (this.getSpecies() == DragonSpecies.NIGHTGLIDE && this.level().isDarkOutside()) element = 1.15F;   // the night is its own
        if (this.getSpecies() == DragonSpecies.TWINSTORM && this.level().isRaining()) element = this.level().isThundering() ? 1.2F : 1.08F;
        if (this.getSpecies() == DragonSpecies.RIMEBACK && this.level().getBiome(this.blockPosition()).value().coldEnoughToSnow(this.blockPosition(), this.level().getSeaLevel())) element = 1.1F;
        if (this.getSpecies() == DragonSpecies.DUNESKATE && this.level().getBiome(this.blockPosition()).is(net.neoforged.neoforge.common.Tags.Biomes.IS_HOT_OVERWORLD)) element = 1.12F;
        if (this.getSpecies() == DragonSpecies.LUMENMOTH && this.level().isDarkOutside()) element = 1.1F;
        return (1.0F + 0.03F * this.getHomeTier()) * this.getSpecies().speed * this.getPersonality().power * element;
    }

    public float agility() {
        return this.getSpecies().agility * this.getPersonality().agility;
    }

    public float groundSpeed() {
        return (float) this.getAttributeValue(Attributes.MOVEMENT_SPEED);
    }

    public boolean isRested() {
        return this.entityData.get(DATA_RESTED);
    }

    public boolean isFed() {
        return this.entityData.get(DATA_FED);
    }

    // ================================================================ movement

    @Override
    public void travel(Vec3 input) {
        if (this.isCarried()) return;
        if (this.getControllingPassenger() instanceof Player rider && this.level().isClientSide()) {
            if (!this.flightInitialised) {
                this.flight.flying = this.entityData.get(DATA_FLYING); // mounted a dragon that may already be in the air
                if (this.flight.flying) this.flight.caughtMidair(this.getDeltaMovement().horizontalDistance());
                this.flightInitialised = true;
            }
            FlightPhysics.tickRidden(this, rider, input, FlightInput.local);
            return;
        }
        if (!this.level().isClientSide() && this.mode == Mode.CATCH && !this.hasRider()) {
            this.move(net.minecraft.world.entity.MoverType.SELF, this.getDeltaMovement());
            return;
        }
        if (this.pilot != null && this.level() instanceof ServerLevel level && this.entityData.get(DATA_FLYING)) {
            this.pilot.fly(this, level);
            return;
        }
        if (!this.level().isClientSide() && this.entityData.get(DATA_FLYING) && !this.hasRider()) {
            FlightPhysics.tickAutopilot(this);
            return;
        }
        super.travel(input);
    }

    /** Plain walking, used by the physics when the dragon is on the ground. */
    public void walkTravel(Vec3 input) {
        super.travel(input);
    }

    @Override
    protected Vec3 getRiddenInput(Player controller, Vec3 selfInput) {
        float forward = controller.zza;
        return new Vec3(controller.xxa * 0.6F, 0.0, forward > 0 ? forward : forward * 0.35F);
    }

    @Override
    protected float getRiddenSpeed(Player controller) {
        return this.groundSpeed();
    }

    @Override
    public @Nullable LivingEntity getControllingPassenger() {
        // never a goat it happens to be carrying, and never Pip
        return (this.hasDragonSaddle() || this.isTame()) && this.getFirstPassenger() instanceof Player rider ? rider : null;
    }

    /** Somebody is on its back telling it where to go. What it holds in its claws, or a friend sitting behind, doesn't count. */
    public boolean hasRider() {
        return this.getFirstPassenger() instanceof Player;
    }

    /** How many people are sitting on it. */
    public int ridersOn() {
        int n = 0;
        for (Entity p : this.getPassengers()) if (!Claws.holds(p)) n++;
        return n;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
        DragonSpecies sp = this.getSpecies();
        double k = sp.scale * ADULT_SIZE * this.getAgeScale() / 16.0;
        int seat = 0;
        for (Entity p : this.getPassengers()) {
            if (p == passenger) break;
            if (!Claws.holds(p)) seat++;
        }
        return new Vec3(0.0, sp.seatY * k, -(sp.seatZ + seat * 7.5) * k).yRot(-this.getYRot() * Mth.DEG_TO_RAD);
    }

    /** Grown, yours, and sure enough of you to take you up. A saddle is for company, bags and long days: it'll go without one. */
    public boolean carries() {
        return this.isTame() && !this.isBaby() && this.getTrust() >= TRUST_RIDE;
    }

    /** Room for one more, if you hold on. */
    @Override
    protected boolean canAddPassenger(Entity passenger) {
        if (Claws.holds(passenger)) return Claws.heldBy(this) == null && !this.isBaby();
        return this.ridersOn() < (this.hasDragonSaddle() && !this.isBaby() ? 2 : 1);
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
        if (Claws.holds(passenger)) {
            Vec3 at = Claws.hang(this, passenger);
            moveFunction.accept(passenger, at.x, at.y, at.z);
        } else {
            super.positionRider(passenger, moveFunction);
        }
        if (passenger instanceof LivingEntity living) living.yBodyRot = this.yBodyRot;
    }

    /** Let go of in mid-air means exactly that. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return Claws.holds(passenger) ? passenger.position() : super.getDismountLocationForPassenger(passenger);
    }

    @Override
    protected void updateControlFlags() {
        super.updateControlFlags();
        if (this.pilot != null || this.getControllingPassenger() instanceof Player) {
            // vanilla only hands control over to mob riders; a player steering means no wandering, looking or jumping goals
            this.goalSelector.setControlFlag(net.minecraft.world.entity.ai.goal.Goal.Flag.MOVE, false);
            this.goalSelector.setControlFlag(net.minecraft.world.entity.ai.goal.Goal.Flag.LOOK, false);
            this.goalSelector.setControlFlag(net.minecraft.world.entity.ai.goal.Goal.Flag.JUMP, false);
        }
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        this.flightInitialised = false;
        if (passenger instanceof Player p && !this.level().isClientSide() && this.isOwnedBy(p)) {
            this.withYou = this.level().getGameTime();
            this.companion = this.comes = true;
            this.mindTimer = 0; // and the first thing it does when you get off is look round for you
            this.restless = 20 * 60 * 2;
        }
    }

    @Override
    public boolean causeFallDamage(double fallDistance, float damageModifier, DamageSource damageSource) {
        return this.isBaby() && super.causeFallDamage(fallDistance, damageModifier, damageSource); // grown dragons catch themselves
    }

    @Override
    public boolean shouldTryTeleportToOwner() {
        // A grown dragon flies back to you instead of teleporting, unless you are really far away.
        LivingEntity owner = this.getOwner();
        return owner != null && owner.level() == this.level() && this.distanceToSqr(owner) >= (this.isBaby() ? 24 * 24 : 128 * 128);
    }

    // ================================================================ tick

    @Override
    public void tick() {
        super.tick();
        if (this.getRoof() != Shelter.NONE) this.yBodyRot = this.getYRot(); // it can look round at you, but the wing stays where it is
        if (this.isCarried()) this.noPhysics = this.wasCarried = true;
        else if (this.wasCarried) this.noPhysics = this.wasCarried = false;
        if (this.level().isClientSide()) this.clientVisuals();
        else if (this.level() instanceof ServerLevel level) {
            if (this.isAlive() && !this.isRemoved() && this.isClientAuthoritative()) this.think(level);
            this.serverMoments(level);
        }
    }

    /** How far through a wingbeat it is, for the sound of it. */
    private float beat;

    private AnimationController<DragonEntity> moves;
    private float busyHead, busyHeadO;

    /** Client: 1 while its head is down for something and shouldn't follow you about. */
    public float busyHead(float partialTick) {
        return Mth.lerp(partialTick, this.busyHeadO, this.busyHead);
    }

    /** Client: the weight in its body. Null until it has been seen to move, and for the ones in books. */
    public dev.skyborne.flight.@Nullable Limber limber;

    private void clientVisuals() {
        RawAnimation doing = this.moves != null && this.moves.isPlayingTriggeredAnimation() ? this.moves.getCurrentRawAnimation() : null;
        this.busyHeadO = this.busyHead;
        this.busyHead = Mth.approach(this.busyHead, doing != null && HEAD_BUSY.contains(doing) ? 1F : 0F, 0.12F);
        FlightState f = this.flight;
        boolean flying = this.isFlyingNow();
        if (f.wasFlying && !flying && this.onGround()) this.touchDown();
        if (this.isAsleep() && !this.isDown() && (this.tickCount + this.getId()) % 120 == 0) // once for every breath it takes
            this.level().playLocalSound(this.getX(), this.getY(), this.getZ(), ModSounds.SNORE.get(), SoundSource.NEUTRAL, 0.5F, this.getVoicePitch(), false);
        if (!f.wasFlying && flying && this.onGround() && !this.isLocallySteered()) this.act("spring"); // knees first, for those who are watching
        f.wasFlying = flying;
        f.bankO = f.bank;
        f.barrelO = f.barrel;
        f.visualPitchO = f.visualPitch;
        float yawRate = Mth.wrapDegrees(this.getYRot() - this.yRotO);
        float bankTarget = !flying ? 0F : this.isLocallySteered() ? f.lean : Mth.clamp(yawRate * 8F, -72F, 72F);
        // it has weight: a heavy one takes its time going over, and all of them swing a hair past it and settle
        float heft = dev.skyborne.flight.Limber.heft(this.getSpecies());
        f.bankV = (f.bankV + (bankTarget - f.bank) * 0.15F / heft) * 0.65F;
        f.bank += f.bankV;
        f.visualPitch += ((flying ? this.getXRot() : 0F) - f.visualPitch) * 0.35F;
        if (f.barrelTicks > 0) {
            f.barrelTicks--;
            f.barrel += -f.barrelDir * 360F / 14F;
            if (f.barrelTicks == 0) f.barrel = f.barrelO = 0;
        }
        if (this.limber == null) this.limber = new dev.skyborne.flight.Limber(this);
        this.limber.tick(flying);
        if (!this.isLocallySteered()) {
            this.flightInitialised = false;
            f.flying = flying;
            f.launch = 0; // nobody is taking off with it any more
        }
        // wingbeat sound on every client, timed to the downstroke
        FlightPose pose = flying ? this.getFlightPose() : null;
        if (f.launch == 0 && (pose == FlightPose.FLAP || pose == FlightPose.CLIMB || pose == FlightPose.HOVER)) { // the first few are sounded where they're made
            DragonSpecies sp = this.getSpecies();
            this.beat += 1F / (pose == FlightPose.HOVER ? sp.hoverTicks : pose == FlightPose.CLIMB ? sp.flapTicks / 1.25F : sp.flapTicks);
            if (this.beat >= 1F) {
                this.beat -= 1F;
                this.level().playLocalSound(this.getX(), this.getY(), this.getZ(), ModSounds.FLAP.get(), SoundSource.NEUTRAL,
                        0.45F, (this.isBaby() ? 1.5F : 1F) * sp.flapPitch + this.random.nextFloat() * 0.1F, false);
            }
        } else this.beat = 0F;
    }

    /** Something that size coming down: you hear it, and the grass finds out. */
    private void touchDown() {
        this.act("land");
        float big = this.isBaby() ? 0.25F : 1F;
        this.level().playLocalSound(this.getX(), this.getY(), this.getZ(), ModSounds.THUD.get(), SoundSource.NEUTRAL, 0.9F * big, this.isBaby() ? 1.7F : 1.05F / this.getSpecies().scale, false);
        net.minecraft.world.level.block.state.BlockState under = this.level().getBlockState(this.getOnPos());
        if (under.isAir() || this.isBaby()) return;
        var dust = new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, under);
        for (int k = 0; k < 26; k++) {
            double a = k * Math.PI * 2 / 26, c = Math.cos(a), d = Math.sin(a), far = this.getBbWidth() * 0.6;
            this.level().addParticle(dust, this.getX() + c * far, this.getY() + 0.1, this.getZ() + d * far, c * 0.25, 0.12, d * 0.25);
            if (k % 3 == 0) this.level().addParticle(ParticleTypes.DUST_PLUME, this.getX() + c * far, this.getY() + 0.1, this.getZ() + d * far, c * 0.12, 0.02, d * 0.12);
        }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        this.think(level);
    }

    /**
     * Everything it does by itself. While somebody rides it their own computer moves it, and then the game never gets as far as
     * {@link #customServerAiStep}; so {@link #tick} calls this instead. Without that it gets no breath back up there, a skill never finishes,
     * and flying together counts for nothing.
     */
    private void think(ServerLevel level) {
        if (this.down.tick(level)) return;
        this.tickGaze();
        this.breathTick(level);
        this.bondTick(level);
        this.flightMind(level);
        this.watch.tick(level);
        this.stand.tick(level);
    }

    // ================================================================ breath

    public int getShots() {
        return this.entityData.get(DATA_SHOTS);
    }

    private void breathTick(ServerLevel level) {
        if (this.blastCooldown > 0) this.blastCooldown--;
        boolean stormCharged = this.getSpecies() == DragonSpecies.TWINSTORM && level.isThundering();
        if (this.getShots() < this.getMaxShots() && ++this.shotRecharge >= (stormCharged ? 12 : this.isFed() ? 40 : 60)) {
            this.shotRecharge = 0;
            this.entityData.set(DATA_SHOTS, this.getShots() + 1);
        }
        // flock volley: fire where the leader fired, a beat later
        if (this.volleyTarget != null && --this.volleyDelay <= 0) {
            Vec3 from = this.mouthPos();
            this.fireBlast(level, this.volleyTarget.subtract(from).normalize());
            this.volleyTarget = null;
        }
        // in a fight, a grown dragon shoots from range
        LivingEntity target = this.getTarget();
        if (target != null && target.isAlive() && !this.isBaby() && !this.hasRider() && this.getShots() > (this.stand.cross() ? 0 : 2) && this.blastCooldown == 0
                && this.random.nextInt(this.stand.cross() ? 4 : 12) == 0) {
            double d2 = this.distanceToSqr(target);
            if (d2 > 6 * 6 && d2 < 28 * 28 && this.hasLineOfSight(target)) {
                this.fireBlast(level, target.getEyePosition().subtract(this.mouthPos()).normalize());
            }
        }
    }

    Vec3 mouthPos() {
        DragonSpecies sp = this.getSpecies();
        double k = sp.scale * ADULT_SIZE / 16.0;
        boolean flying = this.entityData.get(DATA_FLYING);
        Vec3 fwd = Vec3.directionFromRotation(flying ? this.getXRot() : 0, this.getYRot());
        Vec3 chest = this.position().add(0, this.getBbHeight() * 0.55, 0);
        Vec3 mouth = flying ? chest.add(fwd.scale(sp.mouthZ * k)) : this.position().add(0, sp.mouthY * k, 0).add(fwd.scale(sp.mouthZ * k));
        // a long neck must not put its fire on the far side of a wall
        BlockHitResult hit = this.level().clip(new ClipContext(chest, mouth, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hit.getType() == HitResult.Type.MISS ? mouth : hit.getLocation().subtract(fwd.scale(0.3));
    }

    /** Server: spit one blast in a direction. False if out of shots or still drawing breath. */
    public boolean fireBlast(ServerLevel level, Vec3 dir) {
        if (this.getShots() <= 0 || this.blastCooldown > 0 || this.isBaby()) return false;
        Vec3 from = this.mouthPos();
        DragonSpecies.Breath kind = this.getSpecies().breath;
        if (kind == DragonSpecies.Breath.SPINES) {
            // a fan of five spines
            for (int i = -2; i <= 2; i++) {
                Vec3 spread = dir.yRot(i * 0.07F).add(0, (this.random.nextFloat() - 0.5F) * 0.06F, 0).normalize();
                level.addFreshEntity(new DragonBlastEntity(level, this, from, spread.scale(3.2), kind));
            }
        } else {
            double speed = kind == DragonSpecies.Breath.LAVA ? 2.4 : kind == DragonSpecies.Breath.LIGHTNING ? 4.2 : 3.4;
            level.addFreshEntity(new DragonBlastEntity(level, this, from, dir.scale(speed), kind));
        }
        this.entityData.set(DATA_SHOTS, this.getShots() - 1);
        this.shotRecharge = 0;
        this.blastCooldown = 7;
        this.act("blast");
        this.playSound(ModSounds.breath(kind), 1.3F, 0.94F + this.random.nextFloat() * 0.12F); // each is already the size of what it comes out of
        return true;
    }

    /** Server: the rider pressed attack. Fire along their view, and have the flock follow up. */
    public void riderBreath(ServerLevel level, Player rider) {
        if (this.getTrust() < TRUST_BREATH) {
            rider.sendOverlayMessage(Component.translatable("bond.skyborne.need_breath", this.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return;
        }
        Vec3 look = rider.getLookAngle();
        if (!this.fireBlast(level, look)) return;
        Vec3 eye = rider.getEyePosition();
        BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(96)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, rider));
        Vec3 aim = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(96)) : hit.getLocation();
        int delay = 4;
        for (DragonEntity wing : level.getEntitiesOfClass(DragonEntity.class, this.getBoundingBox().inflate(64),
                w -> w != this && w.isInFormation() && w.isTame() && w.isOwnedBy(rider))) {
            wing.volleyTarget = aim;
            wing.volleyDelay = delay;
            delay += 3;
        }
    }

    // ================================================================ the dragon's mind (server)

    private void flightMind(ServerLevel level) {
        boolean flying = this.entityData.get(DATA_FLYING);
        if (this.restless > 0) this.restless--;
        if (this.grudge > 0 && --this.grudge == 0 && !this.isTame() && this.getTarget() instanceof Player) { // it has said what it had to say
            this.act("roar");
            this.playSound(this.roarSound(), 1.2F, this.getVoicePitch());
            this.setTarget(null);
        }
        if (this.down.falling() && !this.hasRider()) {
            this.mode = Mode.NONE;
            this.flightTarget = null;
            return;
        }
        if (this.pilot != null) return;
        if (this.hasRider()) {
            this.mode = Mode.NONE;
            this.sleepingAtHome = false;
            return;
        }
        if (this.mode == Mode.CATCH) {
            this.tickCatch(level);
            return;
        }
        if (this.mode != Mode.HOME) {
            this.homeward = 0;
            this.wayIn = null;
        }
        if (flying) this.getNavigation().stop();
        if (!flying && (this.shelter.busy() || this.fetch.busy() || this.supper.busy() || this.watch.busy() || this.nod.busy() || this.dread.busy() || this.looksRound.busy() || this.dawnFlight.leaving())) {
            this.flightTarget = null;
            return;
        }
        if (!this.isTame() && !this.isBaby()) {
            if (this.leavingTicks > 0) {
                this.tickLeaving(level);
                return;
            }
            if (this.allyAgainst != null) {
                this.tickAlly(level);
                return;
            }
            if (this.tickHand(level)) {
                this.flightTarget = null;
                return;
            }
            if (this.livesInHollow() && this.curiousOf == null) {
                this.tickHollow(level);
                return;
            }
            if (this.wildFlock != null) {
                this.flightTarget = this.wildFlock.pointFor(this);
                this.takeOffIfGrounded();
                return;
            }
            if (this.curiousOf != null) {
                this.tickCurious(level);
                return;
            }
            if (this.nestPos != null) {
                this.tickGuard(level);
                return;
            }
        }
        if (this.isBaby() || !this.isTame()) {
            this.flightTarget = null;
            return;
        }
        LivingEntity owner = this.getOwner();
        this.mindTimer++;
        if (owner != null && owner.isSpectator()) owner = null; // there's nobody there to see
        if (this.mindTimer % 20 == 1) this.lookRound(level, owner);
        if (this.mindTimer % 20 == 1) this.comingHome.look(level, owner);
        if (this.mindTimer % 10 == 1) this.waits.watch(level, owner);
        if (this.comingHome.tick(level)) { // up, and out to meet you
            this.flightTarget = this.comingHome.to;
            if (this.flightTarget != null) this.headOff(level);
            return;
        }

        // ---- formation: your dragons form up on your wings when you fly
        Entity leader = null;
        if (owner != null && owner.level() == level && (this.comes || this.comingHome.beside()) && !this.isOrderedToSit() && this.distanceToSqr(owner) < 96 * 96) {
            if (owner.getVehicle() instanceof DragonEntity lead && lead != this && lead.isFlyingNow()) leader = lead;
            else if (owner.isFallFlying()) leader = owner;
        }
        if (leader != null) {
            if (this.mode != Mode.FORMATION || this.mindTimer % 20 == 0) this.formationSlot = this.computeSlot(level, owner, leader);
            this.mode = Mode.FORMATION;
            this.formationLeader = leader;
            this.flightTarget = this.formationPoint(leader);
            this.headOff(level);
            return;
        }
        if (this.mode == Mode.FORMATION) {
            this.formationLeader = null; // the leader landed: come down next to the owner
            if (this.comes) this.startCall(owner, 200);
            else this.mode = Mode.HOME; // or that was somebody else's turn
        }

        switch (this.mode) {
            case CALLED -> this.tickCalled(level);
            case HOME -> this.tickHome(level);
            case CAMP -> this.tickCamp(level);
            default -> this.tickRoutine(level, owner, flying);
        }
        if (flying && this.flightTarget == null && this.mindTimer % 5 == 0) this.mindTheDrop(level, owner);
    }

    private void tickRoutine(ServerLevel level, @Nullable LivingEntity owner, boolean flying) {
        this.flightTarget = null; // any leftover flight glides down and lands
        if (this.sleepingAtHome) {
            if (this.wakeSoon > 0 ? --this.wakeSoon == 0 : !isNight(level)) this.wakeUp(level);
            return;
        }
        if (this.waits.tick(level, owner != null && owner.level() == level && !this.isBedtime(level, owner) ? owner : null)) { // you're in somewhere it doesn't fit
            this.flightTarget = this.waits.to;
            if (this.flightTarget != null) this.headOff(level);
            return;
        }
        if (this.isLeashed() || this.isOrderedToSit()) return;
        boolean here = owner != null && owner.level() == level;
        if (this.homeHere(level)) {
            double far = this.distanceToSqr(Vec3.atCenterOf(this.homePos));
            if (this.isBedtime(level, here ? owner : null) && far < 192 * 192 || !this.comes && !flying && this.mindTimer % 40 == 3 && far > 40 * 40) {
                this.mode = Mode.HOME;
                return;
            }
        } else if (!this.comes && !flying && this.camp != null && this.camp.dimension().equals(level.dimension()) && this.mindTimer % 40 == 3) {
            if (this.distanceToSqr(Vec3.atCenterOf(this.camp.pos())) > 26 * 26) {
                this.mode = Mode.CAMP;
                return;
            }
            if (this.isBedtime(level, null) && this.onGround() && this.random.nextInt(6) == 0) { // no bed, but it knows how to sleep
                this.arriveHome(level);
                return;
            }
        }
        if (here && this.comes) {
            double d2 = this.distanceToSqr(owner);
            if (d2 > 28 * 28 && d2 < 160 * 160 && !this.isAbove(owner)) {
                this.startCall(owner, 400);
                return;
            }
        }
        if (!flying && this.homeHere(level) && this.mindTimer % 20 == 0 && !this.isBusy()
                && (!this.isFed() && !isNight(level) || this.getHealth() < this.getMaxHealth() * 0.6F)) {
            this.tryEat(level);
        }
    }

    /** It's dark, nothing's going on, and nobody out there needs it. */
    private boolean isBedtime(ServerLevel level, @Nullable LivingEntity owner) {
        if (!isNight(level) || this.restless > 0 || this.getTarget() != null || this.wakeSoon > 0) return false;
        if (!this.comes || owner == null || owner.isSleeping()) return true;
        return !this.whistled && this.homePos != null && this.homePos.closerToCenterThan(owner.position(), 40); // you're home too
    }

    private void tickCamp(ServerLevel level) {
        if (this.camp == null || this.comes || !this.camp.dimension().equals(level.dimension())) {
            this.mode = Mode.NONE;
            return;
        }
        Vec3 at = Vec3.atBottomCenterOf(this.camp.pos());
        double d2 = this.distanceToSqr(at);
        if (this.entityData.get(DATA_FLYING) || d2 > 20 * 20) {
            this.flightTarget = at;
            this.headOff(level);
        } else {
            this.mode = Mode.NONE;
        }
    }

    /** Nothing to do in the air means coming down. But not into lava, and not off the edge of the world. */
    private void mindTheDrop(ServerLevel level, @Nullable LivingEntity owner) {
        BlockPos.MutableBlockPos at = this.blockPosition().mutable();
        for (int i = 0; i < 80 && at.getY() >= level.getMinY(); i++, at.move(0, -1, 0)) {
            net.minecraft.world.level.block.state.BlockState s = level.getBlockState(at);
            if (s.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) break;
            if (!s.getCollisionShape(level, at).isEmpty() || !s.getFluidState().isEmpty()) return;
        }
        if (this.getSpecies() == DragonSpecies.CINDERHORN && level.getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA)) return;
        Vec3 to = owner != null && owner.level() == level && this.distanceToSqr(owner) < 96 * 96 ? this.openSpot(level, owner.blockPosition()) : null;
        this.flightTarget = to != null ? to : this.lastGround != null && this.distanceToSqr(this.lastGround) < 128 * 128 ? this.lastGround : this.position().add(0, 0.5, 0);
    }

    private void tickCalled(ServerLevel level) {
        Entity caller = this.callerId == null ? null : level.getEntity(this.callerId);
        if (caller == null || --this.modeTimer <= 0) {
            this.mode = Mode.NONE;
            return;
        }
        Vec3 spot = this.spotBeside(level, caller);
        double d2 = this.distanceToSqr(spot);
        boolean flying = this.entityData.get(DATA_FLYING);
        if (flying || d2 > 14 * 14) {
            this.flightTarget = spot;
            this.headOff(level);
        } else if (d2 > 4 * 4 && this.distanceToSqr(caller) > 5 * 5) {
            this.getNavigation().moveTo(spot.x, spot.y, spot.z, 1.25);
        } else {
            this.mode = Mode.NONE;
        }
    }

    private static final int[] SPOT_TURN = {70, -70, 115, -115, 165, -165, 75, -75, 110, -110, 145, -145};
    private static final double[] SPOT_FAR = {5, 5, 9, 9, 9.5, 9.5, 13, 13, 13.5, 13.5, 14, 14};

    /** Two come down at your sides, the rest further out and behind you. Never two in one place, and never where you're looking. */
    private Vec3 spotBeside(ServerLevel level, Entity caller) {
        int i = this.place % SPOT_TURN.length;
        Vec3 out = Vec3.directionFromRotation(0, this.callYaw + SPOT_TURN[i]), spot = caller.position().add(out.scale(SPOT_FAR[i]));
        BlockPos at = BlockPos.containing(spot);
        int ground = level.isLoaded(at) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) : Integer.MIN_VALUE;
        if (Math.abs(ground - caller.getY()) < 5 && !level.getFluidState(at.atY(ground - 1)).is(net.minecraft.tags.FluidTags.LAVA)) return new Vec3(spot.x, ground, spot.z);
        if (this.callSpot == null || this.modeTimer % 60 == 0) { // a drop, or a wall: wherever there's room, then
            Vec3 room = this.roomNear(level, caller.blockPosition());
            this.callSpot = room == null ? caller.position() : room;
        }
        return this.callSpot;
    }

    private @Nullable Vec3 callSpot;

    /** How much further off than one dragon on its own this one keeps when it follows along. */
    double elbowRoom() {
        return this.companion || this.isBaby() ? 0 : Math.min(12, 3 + this.place * 2.5);
    }

    /** Whether it goes where you go: the one you rode last, anyone you've whistled for, and anyone with no home near enough to go back to. */
    boolean comesAlong() {
        return this.comes || this.isBaby();
    }

    /** The one that's with you, out of all of them. It may come as close as it likes. */
    public boolean isCompanion() {
        return this.companion;
    }

    private void lookRound(ServerLevel level, @Nullable LivingEntity owner) {
        if (this.homeHere(level) && level.isLoaded(this.homePos) && level.getBlockEntity(this.homePos) instanceof RoostBlockEntity roost) {
            if (roost.dragonId() == null) roost.setDragon(this.getUUID());
            else if (!roost.dragonId().equals(this.getUUID())) this.clearDragonHome(); // somebody else has moved in
        }
        boolean here = owner != null && owner.level() == level;
        this.companion = false;
        if (here) {
            DragonEntity first = this;
            for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, owner.getBoundingBox().inflate(96), d -> d.isTame() && d.isOwnedBy(owner) && !d.isBaby())) {
                if (LATEST.compare(d, first) < 0) first = d;
            }
            this.companion = first == this && this.withYou > 0; // if that one is sitting somewhere, or you're on it, nobody takes its place
            if (this.companion && owner instanceof ServerPlayer p && Waits.another(this, p)) this.companion = false;
            this.ownerStill = this.ownerWas != null && owner.distanceToSqr(this.ownerWas) < 1 ? this.ownerStill + 20 : 0;
            this.ownerWas = owner.position();
        }
        this.ownerGone = here && this.distanceToSqr(owner) < 160 * 160 ? 0 : this.ownerGone + 1;
        if (this.ownerGone > 45) this.whistled = false;
        this.comes = this.companion || this.whistled;
        if (here) this.place = this.computeSlot(level, owner, null);
        if (this.companion && owner instanceof ServerPlayer p) Companion.note(this, p);
        if (this.onGround() && !this.isInWater()) this.lastGround = this.position();
        if (this.getTarget() != null && this.isWeak()) this.setTarget(null);
        if (this.isTame() && !this.homeHere(level) && !this.comes && (this.camp == null || !this.camp.dimension().equals(level.dimension())) && this.onGround()) this.makeCamp(level);
        boolean night = isNight(level);
        if (this.wasNight && !night && !this.sleepingAtHome) { // a night on its feet
            this.entityData.set(DATA_RESTED, false);
            this.entityData.set(DATA_FED, false);
        }
        this.wasNight = night;
    }

    private void makeCamp(ServerLevel level) {
        this.camp = net.minecraft.core.GlobalPos.of(level.dimension(), this.blockPosition());
        if (this.homePos == null) this.setHomeTo(this.blockPosition(), 14);
    }

    /** By the clock. A thunderstorm isn't bedtime. */
    static boolean isNight(Level level) {
        if (level.dimensionType().hasFixedTime()) return false;
        long t = Math.floorMod(level.getDefaultClockTime(), 24000L);
        return t >= 12800 && t < 23300;
    }

    net.minecraft.core.@Nullable GlobalPos getHome() {
        return this.homePos == null ? null : net.minecraft.core.GlobalPos.of(this.homeDim == null ? Level.OVERWORLD : this.homeDim, this.homePos);
    }

    boolean homeHere(Level level) {
        return this.homePos != null && (this.homeDim == null || this.homeDim.equals(level.dimension()));
    }

    boolean isHeadingHome() {
        return this.mode == Mode.HOME;
    }

    boolean isCatching() {
        return this.mode == Mode.CATCH;
    }

    /** Something else has its attention: a ball, a game, somebody to say hello to. */
    boolean isBusy() {
        if (this.yourName.speaking()) return true;
        if (this.shelter.busy() || this.fetch.busy() || this.supper.busy() || this.playTicks > 0 || this.greetTicks > 0 || this.digTicks > 0) return true;
        return this.nod.busy() || this.dread.busy() || this.watch.busy() || this.stand.wasTold() || this.looksRound.busy() || this.dawnFlight.busy() || this.waits.busy() || this.comingHome.busy();
    }

    /** It has been a while. It'll say so when you get here. */
    void missed() {
        this.ownerAway = true;
    }

    /** You told it to stay. Lying down because it felt like it doesn't count, and nor does being in bed. */
    boolean toldToStay() {
        return (this.isOrderedToSit() || this.stand.wasTold()) && this.napTicks <= 0 && !this.sleepingAtHome && !this.shelter.settled() && !this.waits.settled();
    }

    /** Nothing's stopping it from seeing to whatever just hurt you. */
    boolean freeToFight() {
        return !this.down.spent() && !this.isWeak() && !this.isVehicle() && !this.isLeashed() && !this.isRoped() && !this.isNetted() && this.mode != Mode.CATCH
                && this.keeper == null && this.pilot == null && !this.visitor;
    }

    /** Up, whatever it was lying down for. */
    void onItsFeet() {
        this.shelter.stop();
        this.waits.stop();
        this.sleepingAtHome = false;
        this.napTicks = 0;
        this.setOrderedToSit(false);
        this.setInSittingPose(false);
    }

    /** From the middle of it to the end of its nose, along the ground. */
    double noseReach() {
        DragonSpecies sp = this.getSpecies();
        return sp.mouthZ * sp.scale * ADULT_SIZE / 16.0 * this.getAgeScale();
    }

    /** You've gone down a hole, and it's up here. */
    boolean isAbove(LivingEntity owner) {
        double dx = owner.getX() - this.getX(), dz = owner.getZ() - this.getZ();
        return owner.getY() < this.getY() - 8 && dx * dx + dz * dz < 28 * 28 && !this.level().canSeeSky(owner.blockPosition());
    }

    /** It's had enough of this fight. */
    private boolean isWeak() {
        return this.isTame() && this.getHealth() < this.getMaxHealth() * 0.3F;
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        super.setTarget(target != null && (this.down.spent() || this.isWeak()) ? null : target);
    }

    /** A home is somewhere to come back to, not a lead: it goes where you go, and it fights where you fight. */
    @Override
    public boolean isWithinHome(BlockPos pos) {
        if (this.comesAlong() || this.grudge > 0 || this.getTarget() != null) return true;
        if (this.isTame() && this.getOwner() instanceof Player p && p.level() == this.level() && this.distanceToSqr(p) < 48 * 48
                && (p.tickCount - p.getLastHurtByMobTimestamp() < 100 || p.tickCount - p.getLastHurtMobTimestamp() < 100)) return true;
        return super.isWithinHome(pos);
    }

    @Override
    public boolean isWithinHome(Vec3 pos) {
        return this.isWithinHome(BlockPos.containing(pos));
    }

    /** Put down whatever it was doing. */
    void layAside() {
        if (this.level() instanceof ServerLevel level) this.fetch.stop(level);
        this.supper.stop();
        this.shelter.stop();
        this.waits.stop();
        this.comingHome.stop();
        this.looksRound.stop();
        this.keepsakes.stop();
        if (this.level() instanceof ServerLevel level) this.dawnFlight.stop(level);
        if (this.mode == Mode.CATCH) this.endCatch();
        this.mode = Mode.NONE;
        this.flightTarget = null;
        this.sleepingAtHome = false;
        this.napTicks = this.greetTicks = this.playTicks = 0;
        this.setTarget(null);
        this.getNavigation().stop();
        this.nod.stop();
        this.dread.stop();
        this.watch.stop();
        this.stand.stop();
    }

    /** Nobody came. It gets there in the end. */
    void goHomeAlone() {
        if (this.homePos != null) this.mode = Mode.HOME;
    }

    /** It has had all it can take. It sets its rider down, and then it lies where it is. */
    public boolean isDown() {
        return this.entityData.get(DATA_DOWN);
    }

    void showDown(boolean on) {
        this.entityData.set(DATA_DOWN, on);
    }

    /** Somewhere it can lie: beside you, or on its own bed, or wherever it last stood. */
    boolean toSafety(ServerLevel level) {
        LivingEntity owner = this.getOwner();
        Vec3 to = owner != null && owner.level() == level && owner.isAlive() && owner.getY() > level.getMinY() && !owner.isInLava() ? this.roomNear(level, owner.blockPosition()) : null;
        if (to == null && this.homeHere(level)) to = Vec3.atBottomCenterOf(this.homePos).add(0, 0.4, 0);
        if (to == null) to = this.lastGround;
        if (to == null) return false;
        this.setDeltaMovement(Vec3.ZERO);
        this.resetFallDistance();
        this.snapTo(to.x, to.y + 0.1, to.z, this.getYRot(), 0);
        return true;
    }

    /** It's coming to find you. Up it gets. */
    void beforeJourney() {
        this.layAside();
        this.setOrderedToSit(false);
        this.setInSittingPose(false);
        this.afoot = this.homeward = 0;
        this.lastGround = null;
    }

    void foundYou(ServerPlayer p) {
        this.companion = this.comes = true;
        this.ownerGone = 0;
        this.mindTimer = 1;
        this.restless = 20 * 60;
        if (!this.onGround() && this.level().getBlockState(this.blockPosition().below(2)).isAir()) this.setServerFlight(true, FlightPose.GLIDE);
        this.callTo(p);
    }

    /** Would it come, if it were sent for? */
    boolean wouldCome(ServerLevel level) {
        return this.isAlive() && this.withYou > 0 && !this.isBaby() && !this.isVehicle() && !this.isLeashed() && !this.down.spent() && this.pilot == null && !this.isNetted()
                && (!this.isOrderedToSit() || this.napTicks > 0 || this.sleepingAtHome || this.waits.settled()) && !(this.sleepingAtHome && isNight(level));
    }

    @Override
    protected void onBelowWorld() {
        if (!this.isTame() || !(this.level() instanceof ServerLevel level)) {
            super.onBelowWorld();
            return;
        }
        if (this.isVehicle()) return; // it's doing its best
        if (this.toSafety(level)) this.down.goDown(level);
        else super.onBelowWorld();
    }

    @Override
    public void die(DamageSource source) {
        if (this.level() instanceof ServerLevel level && this.down.takes(level, source)) return;
        if (this.getOwner() instanceof ServerPlayer p) Companion.forget(p, this);
        super.die(source);
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return !this.down.spent() && super.canBeSeenAsEnemy();
    }

    /** So that servers don't throw people out for flying. */
    @Override
    public boolean isFlyingVehicle() {
        return !this.isBaby();
    }

    /** The night went by all at once, because somebody slept through it. They still had theirs. */
    void nightPassed(ServerLevel level) {
        if (!this.isTame() || this.isVehicle() || this.isLeashed() || this.down.spent() || this.shelter.busy() || this.keeper != null || this.pilot != null || this.toldToStay()) return;
        if (!this.homeHere(level) || !this.homePos.closerToCenterThan(this.position(), 192) || !level.isLoaded(this.homePos)
                || !(level.getBlockState(this.homePos).getBlock() instanceof RoostBlock)) return;
        LivingEntity owner = this.getOwner();
        if (this.comes && owner != null && owner.level() == level && !this.homePos.closerToCenterThan(owner.position(), 64)) return; // you were out there together
        this.layAside();
        if (this.entityData.get(DATA_FLYING)) this.setServerFlight(false, FlightPose.GROUNDED);
        this.whistled = false;
        this.settleOn(this.looksRound.tonight(level, Vec3.atBottomCenterOf(this.homePos).add(0, 0.4, 0), true));
        this.keepsakes.home(level);
        this.sleepingAtHome = true;
        this.setOrderedToSit(true);
        this.setInSittingPose(true);
        this.wakeSoon = 30 + this.random.nextInt(70);
    }

    private int wakeSoon;

    /** Server: asleep on its own bed, whatever the time is, and not to be woken for a while. */
    public void sleepIn(int ticks) {
        this.sleepingAtHome = true;
        this.setOrderedToSit(true);
        this.setInSittingPose(true);
        this.wakeSoon = isNight(this.level()) ? 0 : ticks;
    }

    private void settleOn(Vec3 at) {
        this.setDeltaMovement(Vec3.ZERO);
        this.snapTo(at.x, at.y, at.z, this.getYRot(), 0);
    }

    private static final java.util.Comparator<DragonEntity> LATEST =
            java.util.Comparator.<DragonEntity>comparingLong(d -> -d.withYou).thenComparing(Entity::getUUID);

    private void tickHome(ServerLevel level) {
        if (!this.homeHere(level)) {
            this.mode = Mode.NONE;
            return;
        }
        Vec3 top = this.looksRound.tonight(level, Vec3.atBottomCenterOf(this.homePos).add(0, 0.4, 0), isNight(level));
        BlockPos bed = BlockPos.containing(top); // which is its own, most nights
        double d2 = this.distanceToSqr(top);
        if (d2 > 48 * 48 && this.tickCount % 20 == 0 && level.getNearestPlayer(this, 90) == null) { // out of sight. It gets there
            level.getChunk(this.homePos);
            this.setServerFlight(false, FlightPose.GROUNDED);
            this.settleOn(top);
            this.arriveHome(level);
            return;
        }
        if (d2 < 64 * 64 && level.isLoaded(this.homePos) && !(level.getBlockState(this.homePos).getBlock() instanceof RoostBlock)) {
            this.clearDragonHome();
            this.mode = Mode.NONE;
            return;
        }
        boolean flying = this.entityData.get(DATA_FLYING);
        if (d2 < 24 * 24) this.homeward++;
        if (this.homeward >= HOMEWARD) { // there's no way in that it can find. It lives here, though
            this.setServerFlight(false, FlightPose.GROUNDED);
            this.settleOn(top);
            this.arriveHome(level);
            return;
        }
        boolean level2 = Math.abs(this.getY() - top.y) < 2.6;
        if (flying && this.onGround() && d2 < 14 * 14 && level2 && this.tickCount % 10 == 0) { // near enough: the rest is a walk
            this.setServerFlight(false, FlightPose.GROUNDED);
            flying = false;
        }
        if (flying || d2 > 16 * 16 || !level2 && this.afoot >= 0) {
            if (this.wayIn == null || this.mindTimer % 100 == 0) {
                Vec3 open = this.isOpen(level, bed.getX(), bed.getZ(), bed.getY() + 1, false) ? top : this.openSpot(level, bed);
                this.wayIn = open == null ? top : open;
            }
            this.afoot = 0;
            this.flightTarget = this.wayIn;
            this.headOff(level);
        } else if (this.stepUpTo(top, this.getBbWidth() * 0.35 + 0.3)) {
            if (!this.keepsakes.putDown(level)) this.arriveHome(level);
        } else if (++this.afoot % 60 == 0) { // is this getting it anywhere?
            if (this.afootFar - Math.sqrt(d2) < 1) this.homeward += 150;
            this.afootFar = Math.sqrt(d2);
        }
    }

    /** Walks up to something, and the last few steps straight at it: a body this wide never quite gets there by the book. True once it's there. */
    boolean stepUpTo(Vec3 at, double reach) {
        double dx = at.x - this.getX(), dz = at.z - this.getZ(), flat = Math.sqrt(dx * dx + dz * dz);
        boolean beside = Math.abs(this.getY() - at.y) < 1.6;
        if (beside && flat <= reach) {
            this.getNavigation().stop();
            return true;
        }
        if (beside && flat < reach + 4) {
            this.getNavigation().stop();
            this.getMoveControl().setWantedPosition(at.x, at.y, at.z, 1.0);
        } else {
            this.getNavigation().moveTo(at.x, at.y, at.z, 1.1);
        }
        return false;
    }

    private static final int HOMEWARD = 600;

    /** Nothing over it, not even leaves, and room for a pair of wings. */
    boolean isOpen(ServerLevel level, int x, int z, int y, boolean tight) {
        int r = tight ? 1 : Mth.ceil(this.getBbWidth() * 0.5 + 0.2);
        for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) {
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + i, z + j) > y + 1) return false;
        }
        return true;
    }

    /** The nearest place about as high as this one where a dragon can land, or leave from. A nest can have a roof on it. */
    @Nullable Vec3 openSpot(ServerLevel level, BlockPos near) {
        for (int i = 0; i < 4; i++) { // on the ground rather than on the roof of it, if there's a choice
            Vec3 spot = this.openSpot(level, near, i > 1, i % 2 == 0 ? 1 : 4);
            if (spot != null) return spot;
        }
        return null;
    }

    /** Out from under a roof on foot: somewhere in the open it can really walk to. Null if there's no door. */
    @Nullable Vec3 wayOutside(ServerLevel level) {
        BlockPos me = this.blockPosition();
        int half = this.half();
        for (boolean tight : new boolean[] {false, true}) {
            List<BlockPos> open = new ArrayList<>();
            for (int i = -14; i <= 14; i++) for (int j = -14; j <= 14; j++) {
                int x = me.getX() + i, z = me.getZ() + j;
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), up = y - me.getY();
                if (up <= 1 && up >= -3 && level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty() && this.isOpen(level, x, z, y, tight)) open.add(new BlockPos(x, y, z));
            }
            open.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(me)));
            java.util.Set<BlockPos> doors = new java.util.HashSet<>();
            int[] each = new int[8]; // a few on every side: the nearest ones may all be behind the back wall
            for (BlockPos b : open) if (each[(int) Math.floor((Math.atan2(b.getZ() - me.getZ(), b.getX() - me.getX()) / Math.PI + 1) * 4) & 7]++ < 5) doors.add(b.offset(-half, 0, -half));
            Path way = doors.isEmpty() ? null : this.getNavigation().createPath(doors, 1);
            if (way != null && way.canReach()) return Vec3.atBottomCenterOf(way.getTarget().offset(half, 0, half));
        }
        return null;
    }

    /** The game finds its way by the corner of a body, not by the middle. */
    private int half() {
        return (int) (this.getBbWidth() + 1) / 2;
    }

    /** Server, every tick: a step towards a way out it has found. True once there's nothing over it. */
    boolean walkOut(ServerLevel level, Vec3 door, double speed) {
        if (this.onGround() && (this.position().distanceToSqr(door) < 1 || this.tickCount % 5 == 0 && this.isOpen(level, this.getBlockX(), this.getBlockZ(), this.getBlockY(), false))) return true;
        if (this.position().distanceToSqr(door) < 10 * 10 && this.getNavigation() instanceof WideNavigation wide && wide.isFree(door)) {
            wide.stop();
            this.getMoveControl().setWantedPosition(door.x, door.y, door.z, speed);
        } else if (this.onGround() && this.getNavigation().isDone()) {
            this.getNavigation().moveTo(this.getNavigation().createPath(BlockPos.containing(door).offset(-this.half(), 0, -this.half()), 1), speed);
        }
        return false;
    }

    /** Out in the open if it can be, indoors if it can't. */
    @Nullable Vec3 roomNear(ServerLevel level, BlockPos near) {
        Vec3 open = this.openSpot(level, near);
        return open != null ? open : this.roomIndoors(level, near);
    }

    /** Somewhere to stand with a roof on: a cave, a hall, the Nether. The nearest floor its whole body fits over. */
    @Nullable Vec3 roomIndoors(ServerLevel level, BlockPos near) {
        Vec3 best = null;
        double bestD = 10.5 * 10.5, least = this.getBbWidth() * 0.5 + 2.2;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = -10; i <= 10; i++) for (int j = -10; j <= 10; j++) for (int k = -4; k <= 4; k++) {
            double d2 = i * i + j * j + k * k * 4;
            if (d2 >= bestD || i * i + j * j < least * least) continue;
            at.set(near.getX() + i, near.getY() + k, near.getZ() + j);
            if (!level.hasChunk(at.getX() >> 4, at.getZ() >> 4) || !level.getBlockState(at).isAir() || !level.getFluidState(at).isEmpty()) continue;
            at.move(0, -1, 0);
            if (!level.getBlockState(at).isFaceSturdy(level, at, net.minecraft.core.Direction.UP)) continue;
            Vec3 spot = new Vec3(at.getX() + 0.5, at.getY() + 1.01, at.getZ() + 0.5);
            if (!level.noCollision(this, this.getDimensions(this.getPose()).makeBoundingBox(spot))) continue;
            bestD = d2;
            best = spot;
        }
        return best;
    }

    private @Nullable Vec3 openSpot(ServerLevel level, BlockPos near, boolean tight, int up) {
        Vec3 best = null;
        double bestD = 12.5 * 12.5;
        for (int i = -12; i <= 12; i++) for (int j = -12; j <= 12; j++) {
            double d2 = i * i + j * j;
            int x = near.getX() + i, z = near.getZ() + j;
            if (d2 >= bestD || !level.hasChunk(x >> 4, z >> 4)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            if (y - near.getY() > up || near.getY() - y > 4 || !level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty() || !this.isOpen(level, x, z, y, tight)) continue;
            bestD = d2;
            best = new Vec3(x + 0.5, y, z + 0.5);
        }
        return best;
    }

    /** Off the ground and away. From under a roof or a tree it walks out first, as anything with wings would. */
    private void headOff(ServerLevel level) {
        if (this.entityData.get(DATA_FLYING)) {
            this.indoors = 0;
            this.wayOut = null;
            return;
        }
        if (this.onGround() && this.indoors < 160) {
            Vec3 head = this.position().add(0, this.getBbHeight(), 0);
            boolean covered = level.clip(new ClipContext(head, head.add(0, 7, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() != HitResult.Type.MISS;
            if (covered) {
                if (this.indoors++ % 80 == 0) this.wayOut = this.wayOutside(level);
                if (this.wayOut != null && !this.walkOut(level, this.wayOut, 1.25)) {
                    this.setOrderedToSit(false);
                    this.setInSittingPose(false);
                    this.sleepingAtHome = false;
                    return;
                }
                this.indoors = 160; // no way out on foot, then
            }
        }
        this.takeOffIfGrounded();
    }

    /** Where to fly to get there: straight at it, or the next corner on the way round. */
    public Vec3 wayRound(Vec3 target) {
        if (this.mode == Mode.FORMATION || !(this.level() instanceof ServerLevel level)) return target;
        if (this.wayThrough.hopeless()) { // nobody likes to see it, but nobody likes a dragon in a hedge either
            this.wayThrough.reset();
            Vec3 clear = !this.isTame() ? null : this.mode == Mode.HOME && this.homePos != null ? Vec3.atBottomCenterOf(this.homePos).add(0, 0.4, 0)
                    : this.roomNear(level, BlockPos.containing(target));
            if (clear != null) this.snapTo(clear.x, clear.y + 0.1, clear.z, this.getYRot(), 0);
            return target;
        }
        return this.wayThrough.next(level, target);
    }

    public boolean isCalled() {
        return this.mode == Mode.CALLED;
    }

    private void arriveHome(ServerLevel level) {
        this.mode = Mode.NONE;
        if (this.getOwner() instanceof ServerPlayer p) Companion.moved(this, p);
        this.homeward = this.afoot = 0;
        this.getNavigation().stop();
        if (isNight(level)) {
            this.sleepingAtHome = true;
            this.whistled = false;
            this.keepsakes.home(level);
            this.setOrderedToSit(true);
            this.setInSittingPose(true);
            level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.5, this.getZ(), 3, 0.5, 0.3, 0.5, 0);
        }
    }

    private void wakeUp(ServerLevel level) {
        this.sleepingAtHome = false;
        this.wakeSoon = 0;
        this.setOrderedToSit(false);
        this.setInSittingPose(false);
        this.entityData.set(DATA_RESTED, true);
        this.entityData.set(DATA_FED, false);
        this.heal(this.getMaxHealth());
        this.yourName.slept(level);
        this.addTrust(4);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY() + 1.5, this.getZ(), 8, 0.8, 0.5, 0.8, 0);
        int giftTier = this.getPersonality() == Personality.GREEDY ? 2 : 3;
        List<ItemStack> gifts = new java.util.ArrayList<>();
        if (this.getHomeTier() >= giftTier && this.homePos != null) {
            gifts.add(this.findGift());
            if (this.getPersonality() == Personality.GREEDY && this.random.nextBoolean()) gifts.add(this.findGift());
        }
        if (!this.dawnFlight.up(level, gifts)) for (ItemStack gift : gifts) this.putGift(level, gift);
    }

    static final String GIFT = "skyborne_gift";

    /** Aerie and Sky Citadel dragons come back from their dawn flight with something for you. */
    private ItemStack findGift() {
        float roll = this.random.nextFloat();
        ItemStack gift;
        if (this.getHomeTier() >= 4 && roll < 0.08F) gift = new ItemStack(Items.DIAMOND);
        else if (roll < 0.2F) gift = new ItemStack(Items.EMERALD, 1 + this.random.nextInt(2));
        else if (roll < 0.5F) gift = new ItemStack(Items.GOLD_NUGGET, 3 + this.random.nextInt(6));
        else gift = new ItemStack(this.random.nextBoolean() ? Items.SALMON : Items.COD, 2 + this.random.nextInt(3));
        return gift;
    }

    void putGift(ServerLevel level, ItemStack gift) {
        Vec3 at = Vec3.atCenterOf(this.homePos).add(0, 0.6, 0);
        ItemEntity left = new ItemEntity(level, at.x, at.y, at.z, gift);
        left.setUnlimitedLifetime();
        left.addTag(GIFT);
        level.addFreshEntity(left);
        if (this.getOwner() instanceof ServerPlayer owner && owner.distanceToSqr(at) < 256 * 256 && dev.skyborne.progress.Journey.today(owner, "gift")) { // one word about it, however many of them there are
            owner.sendOverlayMessage(this.getDisplayName().copy().withStyle(ChatFormatting.GOLD)
                    .append(Component.translatable("bond.skyborne.gift").withStyle(ChatFormatting.GRAY)));
        }
    }

    private void tryEat(ServerLevel level) {
        if (!this.homePos.closerToCenterThan(this.position(), 40) || !level.isLoaded(this.homePos)) return;
        BlockPos best = this.trough;
        if (best == null || !(level.getBlockState(best).getBlock() instanceof FeedingTroughBlock) || level.getBlockState(best).getValue(FeedingTroughBlock.FOOD) <= 0) {
            this.trough = best = null;
            if (this.mindTimer % 200 != 0) return;
            double bestD = Double.MAX_VALUE;
            for (BlockPos p : BlockPos.betweenClosed(this.homePos.offset(-10, -3, -10), this.homePos.offset(10, 3, 10))) {
                var s = level.getBlockState(p);
                if (!(s.getBlock() instanceof FeedingTroughBlock) || s.getValue(FeedingTroughBlock.FOOD) <= 0 || p.distSqr(this.blockPosition()) >= bestD) continue;
                bestD = p.distSqr(this.blockPosition());
                best = p.immutable();
            }
            this.trough = best;
        }
        if (best == null) return;
        this.getLookControl().setLookAt(Vec3.atCenterOf(best));
        if (!this.stepUpTo(Vec3.atBottomCenterOf(best), this.getBbWidth() * 0.5 + 1.6)) return;
        this.eatFrom(level, best);
    }

    /** One fish, if there is one. */
    boolean eatFrom(ServerLevel level, BlockPos best) {
        boolean any = FeedingTroughBlock.takeFood(level, best);
        if (any) {
            this.heal(8.0F);
            this.entityData.set(DATA_FED, true);
            this.addTrust(1);
            this.act("eat");
            this.playSound(ModSounds.CHEW.get(), 0.9F, this.getVoicePitch());
            level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.6, this.getZ(), 2, 0.4, 0.2, 0.4, 0);
            this.supper.ate(level, best);
        }
        return any;
    }

    private void startCall(@Nullable LivingEntity caller, int ticks) {
        if (caller == null) {
            this.mode = Mode.NONE;
            return;
        }
        this.mode = Mode.CALLED;
        this.callerId = caller.getUUID();
        this.callYaw = caller.getYRot();
        this.modeTimer = ticks;
    }

    void takeOffIfGrounded() {
        if (!this.entityData.get(DATA_FLYING) && (this.onGround() || this.isInWater())) {
            this.setOrderedToSit(false);
            this.setInSittingPose(false);
            this.sleepingAtHome = false;
            this.setDeltaMovement(this.getDeltaMovement().add(0, 0.8, 0));
            this.setServerFlight(true, FlightPose.CLIMB);
            this.playSound(ModSounds.FLAP.get(), 0.9F, 1.1F);
        }
    }

    private int computeSlot(ServerLevel level, LivingEntity owner, @Nullable Entity leader) {
        List<DragonEntity> flock = level.getEntitiesOfClass(DragonEntity.class, owner.getBoundingBox().inflate(96),
                d -> d != leader && d.isTame() && d.isOwnedBy(owner) && !d.isBaby() && (d.comes || d.comingHome.beside()) && !d.isOrderedToSit() && !d.hasRider());
        flock.sort(LATEST);
        return Math.max(0, flock.indexOf(this));
    }

    /** A V behind the leader: first dragon on the right wing, second on the left, then further out and back. */
    private Vec3 formationPoint(Entity leader) {
        int rank = this.formationSlot / 2 + 1;
        int side = this.formationSlot % 2 == 0 ? -1 : 1;
        float yaw = leader.getYRot();
        Vec3 fwd = Vec3.directionFromRotation(0, yaw);
        Vec3 left = new Vec3(Math.cos(Math.toRadians(yaw)), 0, Math.sin(Math.toRadians(yaw)));
        Vec3 lead = leader.position().add(leader.getKnownMovement().scale(6)); // aim where the leader is going
        if (this.comingHome.beside()) return lead.add(fwd.scale(14)).add(left.scale(side * 9)).add(0, 1.5, 0); // where you can see who it is
        return lead.subtract(fwd.scale(5.0 * rank)).add(left.scale(side * 4.5 * rank)).add(0, 1.0 * rank, 0);
    }

    // ---- used by the physics and items

    public @Nullable Vec3 getFlightTarget() {
        return this.flightTarget;
    }

    public boolean isInFormation() {
        return this.mode == Mode.FORMATION;
    }

    /** Flying on this player's wing right now. */
    public boolean isInFormationWith(Player player) {
        return this.mode == Mode.FORMATION && this.isOwnedBy(player) && !this.hasRider() && !this.comingHome.beside();
    }

    public @Nullable Entity getFormationLeader() {
        return this.formationLeader;
    }

    public void onAutopilotLanded() {
        // on its way home it walks the rest; tickHome sees to that
        if (this.mode == Mode.CALLED) this.mode = Mode.NONE;
    }

    public boolean callTo(Player player) {
        if (this.mode == Mode.CATCH) return true; // it's already on its way, and faster than that
        if (this.down.spent()) return false;
        this.supper.stop();
        this.waits.whistled(player);
        this.sleepingAtHome = false;
        this.napTicks = 0;
        this.restless = Math.max(this.restless, 20 * 60);
        this.setOrderedToSit(false);
        this.setInSittingPose(false);
        this.callSpot = null;
        this.startCall(player, 600);
        return true;
    }

    /** Whistled for: it stays with you now, until you send it home or lose sight of it. Each comes down in a place of its own. */
    public boolean comeAlong(Player player, int place) {
        this.whistled = this.comes = true;
        this.ownerGone = 0;
        if (place >= 0) this.place = place;
        this.yourName.answer(player);
        return this.callTo(player);
    }

    /** Off you go. With no roost of its own, it stays about here. */
    public boolean sendHome() {
        if (this.mode == Mode.CATCH || this.down.spent()) return false;
        this.whistled = false;
        this.withYou = 0; // and it stays there, till you go and get it
        this.companion = this.comes = false;
        if (this.getOwner() instanceof ServerPlayer p) Companion.forget(p, this);
        this.restless = 0;
        if (!this.homeHere(this.level())) {
            if (this.level() instanceof ServerLevel level && this.onGround()) this.makeCamp(level);
            else this.camp = null;
            return false;
        }
        this.setOrderedToSit(false);
        this.mode = Mode.HOME;
        return true;
    }

    /** Which of yours it is, latest first. */
    public static List<DragonEntity> latestFirst(List<DragonEntity> dragons) {
        return dragons.stream().sorted(LATEST).toList();
    }

    public @Nullable BlockPos getHomePos() {
        return this.homePos;
    }

    public void setDragonHome(BlockPos pos, int tier) {
        if (this.homePos != null && !this.homePos.equals(pos) && this.homeHere(this.level()) && this.level().isLoaded(this.homePos)
                && this.level().getBlockEntity(this.homePos) instanceof RoostBlockEntity old && this.getUUID().equals(old.dragonId())) old.setDragon(null);
        this.homePos = pos.immutable();
        this.homeDim = this.level().dimension();
        this.camp = null;
        this.trough = null;
        this.entityData.set(DATA_HOME_TIER, tier);
        this.setHomeTo(pos, 24);
        this.remember("home", this.here());
        Achievements.grant(this.getOwner(), "a_place_to_sleep");
        if (tier >= 4) Achievements.grant(this.getOwner(), "sky_citadel");
    }

    public void clearDragonHome() {
        if (this.homeHere(this.level()) && this.level().isLoaded(this.homePos) && this.level().getBlockEntity(this.homePos) instanceof RoostBlockEntity roost && this.getUUID().equals(roost.dragonId())) {
            roost.setDragon(null);
        }
        this.homePos = null;
        this.homeDim = null;
        this.trough = null;
        this.entityData.set(DATA_HOME_TIER, 0);
        this.clearHome();
    }

    // ================================================================ interaction

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player.getItemInHand(hand).is(ModItems.DRAGON_WHISTLE.get())) return InteractionResult.PASS; // you're blowing it, not showing it to somebody
        ItemStack stack = player.getItemInHand(hand);

        if (this.isRoped()) {
            if (this.level() instanceof ServerLevel server && hand == InteractionHand.MAIN_HAND) this.cutRopes(server, player, stack);
            return InteractionResult.SUCCESS;
        }
        if (this.pilot instanceof SpareNest.Here guest) return guest.offered(this, player, stack);
        if (this.visitor) return InteractionResult.PASS;
        if (this.keeper != null && !stack.is(ModItems.DRAGON_CODEX.get())) {
            if (hand != InteractionHand.MAIN_HAND || this.pilot != null) return InteractionResult.PASS;
            if (this.level() instanceof ServerLevel server) this.patted(server, player, stack);
            return InteractionResult.SUCCESS;
        }
        if (!this.isTame()) {
            if (this.isFood(stack)) {
                if (!this.level().isClientSide()) {
                    boolean loved = this.loves(stack);
                    if (loved) this.discoverFavorite(player, stack);
                    stack.consume(1, player);
                    this.tryToTame(player, loved);
                }
                return InteractionResult.SUCCESS;
            }
            return super.mobInteract(player, hand);
        }

        boolean owner = this.isOwnedBy(player);
        if (this.down.spent()) {
            if (this.level() instanceof ServerLevel server) {
                if (this.isFood(stack)) {
                    stack.consume(1, player);
                    this.playSound(ModSounds.CHEW.get(), 0.9F, this.getVoicePitch());
                    this.down.fed(server);
                } else {
                    player.sendOverlayMessage(Component.translatable("down.skyborne.help").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
            }
            return InteractionResult.SUCCESS;
        }
        // its page in your codex
        if (stack.is(ModItems.DRAGON_CODEX.get())) {
            if (player instanceof ServerPlayer reader) this.openStory(reader);
            player.playSound(SoundEvents.BOOK_PAGE_TURN, 1.0F, 1.0F);
            return InteractionResult.SUCCESS;
        }
        if (owner && stack.is(ModItems.FALLEN_STAR.get()) && !this.isStarlit()) {
            if (this.level() instanceof ServerLevel server) this.swallowStar(server, player, stack);
            return InteractionResult.SUCCESS;
        }
        if (owner && this.isFood(stack)) return this.offerFood(player, stack);
        if (owner && !this.isBaby()) {
            if (stack.is(ModItems.DRAGON_SADDLE.get()) && !this.hasDragonSaddle()) {
                if (!this.level().isClientSide()) {
                    stack.consume(1, player);
                    this.entityData.set(DATA_SADDLED, true);
                    this.remember("saddle");
                    this.playSound(SoundEvents.HORSE_SADDLE.value(), 1.0F, 0.8F);
                }
                return InteractionResult.SUCCESS;
            }
            if (stack.is(Items.SADDLE) && !this.hasDragonSaddle()) {
                if (!this.level().isClientSide()) player.sendOverlayMessage(Component.translatable("bond.skyborne.horse_saddle", this.getDisplayName()).withStyle(ChatFormatting.GRAY));
                return InteractionResult.SUCCESS;
            }
            if (stack.is(ModItems.SADDLEBAGS.get()) && !this.hasDragonSaddle()) {
                if (!this.level().isClientSide()) player.sendOverlayMessage(Component.translatable("bond.skyborne.bags").withStyle(ChatFormatting.GRAY));
                return InteractionResult.SUCCESS;
            }
            if (stack.is(ModItems.FLOWER_GARLAND.get()) && !this.hasGarland()) {
                if (!this.level().isClientSide()) {
                    stack.consume(1, player);
                    this.setGarland(true);
                    this.remember("garland");
                    this.addTrust(1);
                }
                return InteractionResult.SUCCESS;
            }
            if (stack.is(Items.SHEARS) && this.hasGarland()) {
                if (this.level() instanceof ServerLevel server) {
                    this.setGarland(false);
                    this.spawnAtLocation(server, new ItemStack(ModItems.FLOWER_GARLAND.get()));
                    this.playSound(SoundEvents.SHEEP_SHEAR, 1.0F, 1.2F);
                }
                return InteractionResult.SUCCESS;
            }
            if (stack.is(ModItems.SADDLEBAGS.get()) && this.hasDragonSaddle() && !this.hasBags()) {
                if (!this.level().isClientSide()) {
                    stack.consume(1, player);
                    this.setBags(true);
                    this.playSound(SoundEvents.DONKEY_CHEST, 1.0F, 0.8F);
                    player.sendOverlayMessage(Component.translatable("bond.skyborne.bags_on").withStyle(ChatFormatting.GRAY));
                }
                return InteractionResult.SUCCESS;
            }
            net.minecraft.world.item.DyeColor dye = stack.get(net.minecraft.core.component.DataComponents.DYE);
            if (dye != null && this.hasDragonSaddle() && this.getCloth() != (dye.getTextureDiffuseColor() & 0xFFFFFF)) {
                if (!this.level().isClientSide()) {
                    this.setCloth(dye.getTextureDiffuseColor());
                    stack.consume(1, player);
                    this.playSound(SoundEvents.DYE_USE, 1.0F, 1.0F);
                }
                return InteractionResult.SUCCESS;
            }
            if (stack.is(Items.SHEARS) && this.hasBags()) {
                if (this.level() instanceof ServerLevel server) {
                    this.dropBags(server);
                    this.playSound(SoundEvents.SHEEP_SHEAR, 1.0F, 1.0F);
                }
                return InteractionResult.SUCCESS;
            }
            if (stack.is(Items.SHEARS) && this.hasDragonSaddle()) {
                if (this.level() instanceof ServerLevel server) {
                    this.entityData.set(DATA_SADDLED, false);
                    this.spawnAtLocation(server, new ItemStack(ModItems.DRAGON_SADDLE.get()));
                    this.playSound(SoundEvents.SHEEP_SHEAR, 1.0F, 1.0F);
                }
                return InteractionResult.SUCCESS;
            }
        }

        if (this.isFood(stack) && this.getHealth() < this.getMaxHealth()) {
            this.feed(player, hand, stack, 2.0F, 4.0F);
            return InteractionResult.SUCCESS;
        }
        if (this.isFood(stack) && this.isBaby()) {
            if (!this.level().isClientSide()) {
                stack.consume(1, player);
                this.ageUp(AgeableMob.getSpeedUpSecondsWhenFeeding(-this.getAge()), true);
                this.playSound(ModSounds.CHEW.get(), 0.9F, this.getVoicePitch());
            }
            return InteractionResult.SUCCESS;
        }

        // somebody you know is already in front: climb on behind them
        if (!owner && this.hasDragonSaddle() && this.hasRider() && this.canAddPassenger(player) && !player.isSecondaryUseActive()) {
            if (!this.level().isClientSide()) player.startRiding(this);
            return InteractionResult.SUCCESS;
        }
        // Right-click to ride, with a saddle or without; sneak + right-click to sit or stand.
        if (owner && !this.isBaby() && !player.isSecondaryUseActive() && !this.isFood(stack)) {
            if (this.getTrust() < TRUST_RIDE) {
                if (!this.level().isClientSide()) {
                    player.sendOverlayMessage(Component.translatable("bond.skyborne.need_ride", this.getDisplayName())
                            .withStyle(ChatFormatting.GRAY));
                    this.level().broadcastEntityEvent(this, (byte) 6);
                }
                return InteractionResult.SUCCESS;
            }
            if (!this.level().isClientSide()) {
                this.setOrderedToSit(false);
                this.setInSittingPose(false);
                this.sleepingAtHome = false;
                this.mode = Mode.NONE;
                boolean running = RunningStart.turn(this, player);
                player.setYRot(this.getYRot());
                player.setXRot(this.getXRot());
                player.startRiding(this);
                if (!this.hasDragonSaddle()) this.remember("bareback");
                if (running) RunningStart.go(this, player);
            }
            return InteractionResult.SUCCESS;
        }

        InteractionResult result = super.mobInteract(player, hand);
        if (!result.consumesAction() && owner) {
            this.setOrderedToSit(!this.isOrderedToSit());
            if (!this.level().isClientSide()) player.sendOverlayMessage(this.bondSummary());
            this.sleepingAtHome = false;
            this.jumping = false;
            this.navigation.stop();
            this.setTarget(null);
            return InteractionResult.SUCCESS.withoutItem();
        }
        return result;
    }

    /** It tips its head back, the star goes down like a hot coal, and then the light comes through its skin. */
    private void swallowStar(ServerLevel level, Player player, ItemStack stack) {
        stack.consume(1, player);
        this.setStarlit(true);
        this.remember("starlit");
        Achievements.grant(player, "starlit");
        Vec3 c = this.position().add(0, this.getBbHeight() * 0.6, 0);
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 70, this.getBbWidth() * 0.5, this.getBbHeight() * 0.4, this.getBbWidth() * 0.5, 0.08);
        level.sendParticles(ParticleTypes.FIREWORK, c.x, c.y, c.z, 30, 0.5, 0.5, 0.5, 0.15);
        this.playSound(ModSounds.CHEW.get(), 0.9F, this.getVoicePitch());
        this.playSound(ModSounds.STAR_CHIME.get(), 1.2F, 0.8F);
        this.addTrust(10);
    }

    /** A name tag is a moment too. Vanilla handles the tag itself; this only writes it down. */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
        // the bags hang over its hips: sneak and reach for that end of it
        if (this.hasBags() && this.isTame() && this.isOwnedBy(player) && player.isSecondaryUseActive() && player.getItemInHand(hand).isEmpty()) {
            Vec3 fwd = Vec3.directionFromRotation(0, this.yBodyRot);
            if (player.position().subtract(this.position()).dot(fwd) < 0) {
                if (!this.level().isClientSide()) this.openBags(player);
                return InteractionResult.SUCCESS;
            }
        }
        Component before = this.getCustomName();
        InteractionResult result = super.interact(player, hand, location);
        Component after = this.getCustomName();
        if (after != null && !after.equals(before)) this.remember("named", after.getString());
        return result;
    }

    private void tryToTame(Player player, boolean loved) {
        boolean curious = player.getUUID().equals(this.curiousOf);
        if ((curious || loved || this.random.nextInt(TAME_CHANCE) == 0) && !net.neoforged.neoforge.event.EventHooks.onAnimalTame(this, player)) {
            boolean known = curious && this.oldFriend;
            this.settleWith(player, known ? 50 : curious ? 40 : TRUST_RIDE); // you've already flown together
            this.remember(known ? this.isBaby() ? "came_back" : "met_snare" : curious ? "met_flying" : "met", this.here());
            if (known && !this.isBaby()) Achievements.grant(player, "it_came_back");
            else if (curious) Achievements.grant(player, "follow_me_home");
            this.setOrderedToSit(true);
            this.level().broadcastEntityEvent(this, (byte) 7); // hearts
        } else {
            this.level().broadcastEntityEvent(this, (byte) 6); // smoke
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
        super.dropCustomDeathLoot(level, source, killedByPlayer);
        if (this.hasBags()) this.dropBags(level);
        if (this.hasDragonSaddle()) this.spawnAtLocation(level, new ItemStack(ModItems.DRAGON_SADDLE.get()));
    }

    // ================================================================ friendly fire

    @Override
    public boolean wantsToAttack(LivingEntity target, LivingEntity owner) {
        if (target instanceof Creeper || target instanceof Ghast || target instanceof ArmorStand) return false;
        if (target instanceof TamableAnimal pet && pet.isTame()) return false;
        if (target instanceof AbstractHorse horse && horse.isTamed()) return false;
        return !(target instanceof Player targetPlayer && owner instanceof Player ownerPlayer && !ownerPlayer.canHarmPlayer(targetPlayer));
    }

    /** Your own hits don't hurt your dragon unless you sneak, so misclicks are harmless. Riders never hurt their mount. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (this.isInvulnerableTo(level, source)) return false;
        if (this.isRoped() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) { // whichever way you swing it, you meant the ropes
            if (source.getEntity() instanceof Player player && source.getDirectEntity() == player) this.cutRopes(level, player, player.getMainHandItem());
            return false;
        }
        if (this.down.spent() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if ((this.visitor || this.keeper != null) && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        // a campfire is a warm place to sit. Lava is another matter, unless you're made of the stuff
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) && (this.getSpecies() == DragonSpecies.CINDERHORN || !source.is(net.minecraft.world.damagesource.DamageTypes.LAVA))) return false;
        Entity attacker = source.getEntity();
        if (attacker != null && this.hasPassenger(attacker)) return false;
        if (attacker instanceof Player player && this.isOwnedBy(player) && !player.isShiftKeyDown()) return false;
        // you were still swinging at the ropes when the last one fell. And one that has come all this way to look at you knows a slip of the hand when it sees one
        if (attacker instanceof Player player && !this.isTame() && (this.leavingTicks > 0 || player.getUUID().equals(this.curiousOf)) && !player.isShiftKeyDown()) return false;
        if (attacker instanceof Player player && this.isOwnedBy(player)) {
            this.addTrust(-8);
            this.remember("struck");
        }
        this.setOrderedToSit(false);
        this.sleepingAtHome = false;
        this.restless = Math.max(this.restless, 200);
        if (this.isBuried()) this.comeUp(level, true);
        boolean hurt = super.hurtServer(level, source, damage);
        if (hurt && this.isAlive() && this.getHealth() < this.getMaxHealth() * 0.2F) this.remember("nearly_lost");
        return hurt;
    }

    /** It remembers what it fought for you. */
    @Override
    public boolean killedEntity(ServerLevel level, LivingEntity entity, DamageSource source) {
        if (entity instanceof net.minecraft.world.entity.monster.Enemy && this.getOwner() != null && this.distanceToSqr(this.getOwner()) < 32 * 32) {
            this.remember("fought", "@" + entity.getType().getDescriptionId());
        }
        return super.killedEntity(level, entity, source);
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.is(ModTags.DRAGON_FOOD);
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        DragonEntity baby = ModEntities.DRAGON.get().create(level, EntitySpawnReason.BREEDING);
        if (baby != null) {
            baby.setSpecies(this.random.nextBoolean() || !(partner instanceof DragonEntity p) ? this.getSpecies() : p.getSpecies());
            baby.inherit(this.lineageWith(partner));
            if (this.isTame() && this.getOwnerReference() != null) {
                baby.setOwnerReference(this.getOwnerReference());
                baby.setTame(true, true);
                baby.setTrust(45);
            }
        }
        return baby;
    }

    private dev.skyborne.block.EggLineage lineageWith(AgeableMob partner) {
        int theirs = partner instanceof DragonEntity p ? p.getGenes() : Coat.wild(this.random);
        return new dev.skyborne.block.EggLineage(Coat.child(this.getGenes(), theirs, this.random),
                this.getDisplayName().getString(), partner.getDisplayName().getString());
    }

    /** Dragons lay an egg instead of giving birth. Keep it warm and it hatches. */
    @Override
    public void spawnChildFromBreeding(ServerLevel level, net.minecraft.world.entity.animal.Animal partner) {
        DragonSpecies species = this.random.nextBoolean() || !(partner instanceof DragonEntity p) ? this.getSpecies() : p.getSpecies();
        ItemStack egg = dev.skyborne.block.DragonEggBlock.eggStack(species);
        egg.set(dev.skyborne.registry.ModDataComponents.EGG_LINEAGE.get(), this.lineageWith(partner));
        this.spawnAtLocation(level, egg);
        this.remember("egg", partner.getDisplayName().getString());
        if (partner instanceof DragonEntity other) other.remember("egg", this.getDisplayName().getString());
        level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.5, this.getZ(), 6, 0.8, 0.4, 0.8, 0);
        this.finalizeSpawnChildFromBreeding(level, partner, null);
    }

    // ================================================================ sounds

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return this.isInSittingPose() || this.isBuried() ? null : this.callSound(); // it's hiding
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.HURT.get();
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return ModSounds.HURT.get();
    }

    /** What it says when it has nothing much to say. Every species has its own voice. */
    public SoundEvent callSound() {
        return this.isBaby() ? ModSounds.PEEP.get() : ModSounds.CALLS.get(this.getSpecies()).get();
    }

    public SoundEvent roarSound() {
        return ModSounds.ROARS.get(this.getSpecies()).get();
    }

    @Override
    protected float getSoundVolume() {
        return 0.7F;
    }

    @Override
    public float getVoicePitch() {
        // big dragons rumble, hatchlings squeak
        return super.getVoicePitch() * (this.isBaby() ? 1.05F : 1.05F / this.getSpecies().scale); // vanilla has already made the small ones squeak
    }

    @Override
    public int getAmbientSoundInterval() {
        return 400;
    }

    // ================================================================ animation (GeckoLib)

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>("movement", 5, this::movementAnimation));
        // one wing, held out for somebody. It takes its time going out, and folds before it lets go
        controllers.add(new AnimationController<DragonEntity>("roof", 14, test -> {
            int roof = this.getRoof();
            if (roof != Shelter.NONE) {
                this.lastRoof = roof;
                this.furledAt = this.tickCount + 24;
                // the model's right is the dragon's left
                return test.setAndContinue(roof == Shelter.LEFT ? ROOF_RIGHT : ROOF_LEFT);
            }
            if (this.lastRoof == Shelter.NONE) return PlayState.STOP;
            if (this.isFlyingNow() || this.tickCount > this.furledAt) {
                this.lastRoof = Shelter.NONE;
                test.controller().reset(); // STOP on its own only starts a loop again, and then the wing stays folded in the air
                return PlayState.STOP;
            }
            return test.setAndContinue(this.lastRoof == Shelter.LEFT ? FURL_RIGHT : FURL_LEFT);
        }));
        // roars, landings and the like are added on top, so it can roar mid-stride or mid-air
        AnimationController<DragonEntity> action = new AnimationController<DragonEntity>("action", 0, test -> PlayState.STOP).additiveAnimations();
        for (String name : ACTIONS) action.triggerableAnim(name, name.equals("nuzzle") ? NUZZLE : RawAnimation.begin().thenPlay("animation.dragon." + name));
        controllers.add(action);
        this.moves = action;
        // up when it's cross, when it's pleased, and when it rains
        controllers.add(new AnimationController<DragonEntity>("hood", 7, test -> {
            if (this.getSpecies() != DragonSpecies.MIREHOOD) return PlayState.STOP;
            boolean up = this.isAggressive() || action.isPlayingTriggeredAnimation() && !this.isAsleep() || !this.isFlyingNow() && this.level().isRainingAt(this.blockPosition().above());
            return test.setAndContinue(up ? HOOD_UP : HOOD_DOWN);
        }));
        controllers.add(new AnimationController<>("eyes", 0, test -> {
            RawAnimation doing = action.isPlayingTriggeredAnimation() ? action.getCurrentRawAnimation() : null;
            if (this.isAsleep() || this.isDeadOrDying() || doing == NUZZLE) return test.setAndContinue(EYES_SHUT); // eyes closed when it leans on you
            RawAnimation eyes = doing == null ? null : EYES_FOR.get(doing);
            if (eyes != null) return test.setAndContinue(eyes);
            return test.setAndContinue(this.isRoped() && this.tickCount % 90 > 60 ? EYES_HALF : BLINK);
        }));
    }

    private PlayState movementAnimation(AnimationTest<DragonEntity> test) {
        if (this.isFlyingNow()) {
            FlightPose pose = this.getFlightPose();
            switch (pose) {
                case GLIDE -> {
                    test.setControllerSpeed(1.0F);
                    return test.setAndContinue(GLIDE);
                }
                case DIVE -> {
                    test.setControllerSpeed(1.0F);
                    return test.setAndContinue(DIVE);
                }
                case HOVER, BRAKE -> {
                    test.setControllerSpeed(pose == FlightPose.BRAKE ? 0.7F : 1.0F);
                    return test.setAndContinue(HOVER);
                }
                default -> {
                    test.setControllerSpeed(pose == FlightPose.CLIMB ? 1.25F : 1.0F);
                    return test.setAndContinue(FLY);
                }
            }
        }
        if (this.isFluttering()) {
            test.setControllerSpeed(2.2F);
            return test.setAndContinue(HOVER);
        }
        if (this.isBuried() && this.getSpecies() == DragonSpecies.DUNESKATE) {
            test.setControllerSpeed(1.0F);
            return test.setAndContinue(BURIED);
        }
        if (this.isAsleep()) {
            test.setControllerSpeed(1.0F);
            return test.setAndContinue(SLEEP);
        }
        if (this.isInSittingPose() || this.isRoped() || this.isCarried()) {
            test.setControllerSpeed(1.0F);
            return test.setAndContinue(SIT);
        }
        if (test.isMoving()) {
            double pace = Math.hypot(this.getX() - this.xo, this.getZ() - this.zo) / (this.getSpecies().scale * this.getAgeScale());
            boolean running = pace > 0.21;
            test.setControllerSpeed(Mth.clamp((float) (pace / (running ? 0.3 : 0.13)), 0.6F, 1.7F));
            return test.setAndContinue(running ? RUN : WALK);
        }
        test.setControllerSpeed(1.0F);
        return test.setAndContinue(IDLE);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }
}
