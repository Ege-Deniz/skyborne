package dev.skyborne.entity;

import java.util.EnumSet;
import java.util.List;

import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.world.CloudNight;
import dev.skyborne.world.HavenSite;
import dev.skyborne.world.HollowRealm;
import dev.skyborne.world.Isles;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The five people who live in Haven. They have somewhere to be, they go and see the dragons, they wave when you fly over,
 * and what they say to you depends on what you've done. Nobody gives you a quest; they just happen to know things.
 */
public class HavenFolkEntity extends PathfinderMob {
    public enum Who {
        /** Runs the place. Has seen most of this before. */
        MAREN,
        /** Makes the saddles. Talks to leather. */
        TOBB,
        /** Up the tower with a spyglass, and can tell you where things are. */
        ISLA,
        /** Fish. */
        OREN,
        /** Nine years old and knows everybody's dragon better than they do. */
        PIP;

        public final String id = this.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static final Who[] ALL = Who.values();
    private static final EntityDataAccessor<Byte> DATA_WHO = SynchedEntityData.defineId(HavenFolkEntity.class, EntityDataSerializers.BYTE);
    /** Said to you, but looking at the sky. */
    private static final int UP = -2;
    private int said, saidTo, wave;
    private final RideTalk ride = new RideTalk(this);
    private final Whistling whistling = new Whistling(this);
    /** Came with a dragon to somebody else's goat run, and goes home with it. */
    private boolean guest;

    public HavenFolkEntity(EntityType<? extends HavenFolkEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, 0.28);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_WHO, (byte) 0);
    }

    public Who who() {
        return ALL[Math.floorMod(this.entityData.get(DATA_WHO), ALL.length)];
    }

    public void setWho(Who who) {
        this.entityData.set(DATA_WHO, (byte) who.ordinal());
        this.setPersistenceRequired();
    }

    @Override
    protected Component getTypeName() {
        return Component.translatable("folk.skyborne." + this.who().id);
    }

    @Override
    public boolean shouldShowName() {
        return true;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new StandAndTalk());
        this.goalSelector.addGoal(2, new OpenDoorGoal(this, true));
        this.goalSelector.addGoal(3, new MoveTowardsRestrictionGoal(this, 0.9));
        this.goalSelector.addGoal(4, new SeeDragon());
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.75));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 9));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(this.level() instanceof ServerLevel level)) return;
        if (this.said > 0) this.said--;
        if (this.wave > 0) this.wave--;
        if (this.getVehicle() instanceof DragonEntity d) {
            this.ride.tick(level, d);
            return;
        }
        if (this.tickCount % 100 == 0 && (this.guest || this.isStranded(level))) this.goHome(level);
        if (this.who() == Who.OREN) this.whistling.tick(level);
        // somebody's going over: everybody looks up
        if (this.wave <= 0 && this.tickCount % 20 == 0) {
            for (Player p : level.players()) {
                if (!(p.getVehicle() instanceof DragonEntity d) || !d.isFlyingNow() || this.distanceToSqr(p) > 34 * 34 || !this.hasLineOfSight(p)) continue;
                this.getLookControl().setLookAt(p, 40F, 80F);
                this.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
                this.wave = 200 + this.random.nextInt(200);
                break;
            }
        }
        if (this.wave > 380 && this.tickCount % 9 == 0) this.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
    }

    /** Somebody new, coming in. */
    public void waveAt(Player p, boolean flying) {
        this.getLookControl().setLookAt(p, 40F, 80F);
        this.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        this.wave = flying ? 480 : 420; // and goes on doing it for a while
    }

    // ================================================================ out and about

    public RideTalk ride() {
        return this.ride;
    }

    Whistling whistling() {
        return this.whistling;
    }

    public void setGuest() {
        this.guest = true;
    }

    /** You took them somewhere and left them there. They manage. */
    private boolean isStranded(ServerLevel level) {
        return !this.isPassenger() && this.hasHome() && !this.getHomePosition().closerToCenterThan(this.position(), 52) && level.getNearestPlayer(this, 40) == null;
    }

    /** Server: back to where they live, without anybody seeing how. */
    public void goHome(ServerLevel level) {
        this.stopRiding();
        if (this.guest || !this.hasHome()) {
            if (this.guest) this.discard();
            return;
        }
        BlockPos at = this.getHomePosition();
        if (at.closerToCenterThan(this.position(), 12)) return;
        level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + 0.8, this.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
        this.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        this.resetFallDistance();
    }

    // ================================================================ talking

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (this.who() == Who.PIP && this.level() instanceof ServerLevel level && dev.skyborne.haven.PipDraws.paper(this, level, player)) return InteractionResult.SUCCESS;
        if (this.level() instanceof ServerLevel level && this.said <= 0) {
            this.said = 30;
            this.saidTo = player.getId();
            this.getNavigation().stop();
            this.playSound(ModSounds.MURMUR.get(), 0.9F, this.getVoicePitch());
            Component line = this.words(level, player);
            player.sendSystemMessage(Component.empty().append(this.getTypeName().copy().withStyle(ChatFormatting.GOLD)).append(Component.literal("  ")).append(line.copy().withStyle(ChatFormatting.WHITE)));
        }
        return InteractionResult.SUCCESS;
    }

    public boolean isTalking() {
        return this.said > 0;
    }

    /** Server: say this to them, and stand there for so long, looking at them or at something of your own. */
    public void tell(net.minecraft.server.level.ServerPlayer p, Component line, int stay, boolean look) {
        this.said = stay;
        this.saidTo = look ? p.getId() : -1;
        this.getNavigation().stop();
        this.playSound(ModSounds.MURMUR.get(), 0.9F, this.getVoicePitch());
        Seats.say(p, this.who(), line);
    }

    @Override
    public float getVoicePitch() {
        return switch (this.who()) {
            case MAREN -> 1.0F;
            case TOBB -> 0.75F;
            case ISLA -> 1.15F;
            case OREN -> 0.85F;
            case PIP -> 1.45F;
        } + this.random.nextFloat() * 0.06F;
    }

    private Component words(ServerLevel level, Player p) {
        String me = "folk.skyborne." + this.who().id + ".";
        int stage = Journey.stage(p);
        // you can fly, and there's a seat behind you: sooner or later they ask
        if (stage >= 1 && !Journey.did(p, "ride_" + this.who().id) && this.random.nextInt(3) == 0) return Component.translatable("ride.skyborne." + this.who().id + ".ask");
        switch (this.who()) {
            case TOBB -> {
                if (Journey.once(p, "tobb_saddle")) {
                    this.give(p, new ItemStack(ModItems.DRAGON_SADDLE.get()));
                    return Component.translatable(me + "saddle");
                }
                if (HavenSite.isHere(level, this.blockPosition()) && Journey.once(p, "hill_tobb")) return Component.translatable(me + "hill");
                if (stage >= 2 && Journey.once(p, "tobb_bags")) {
                    this.give(p, new ItemStack(ModItems.SADDLEBAGS.get()));
                    return Component.translatable(me + "bags");
                }
            }
            case OREN -> {
                if (Journey.did(p, "met_oren") && HavenSite.isHere(level, this.blockPosition()) && Journey.once(p, "hill_oren")) return Component.translatable(me + "hill");
                Journey.once(p, "met_oren");
                if (Journey.hasFlown(p) && this.isNightForClouds(level) && Journey.today(p, "oren_clouds") && (Journey.once(p, "oren_clouds_1") || Journey.once(p, "oren_clouds_2"))) {
                    this.said = 70;
                    this.saidTo = UP;
                    return Component.translatable(me + "clouds");
                }
                if (Journey.did(p, "trough_home") && Journey.once(p, "oren_bell")) {
                    this.give(p, Supper.bell());
                    return Component.translatable(me + "bell");
                }
                if (Journey.today(p, "oren_fish")) {
                    this.give(p, new ItemStack(this.random.nextBoolean() ? Items.SALMON : Items.COD, 6 + this.random.nextInt(5)));
                    return Component.translatable(me + "fish." + this.random.nextInt(2));
                }
            }
            case PIP -> {
                if (Journey.once(p, "pip_treat")) {
                    this.give(p, new ItemStack(ModItems.DRAGON_TREAT.get(), 4));
                    return Component.translatable(me + "treat");
                }
                if (HavenSite.isHere(level, this.blockPosition()) && Journey.once(p, "hill_pip")) return Component.translatable(me + "hill");
                DragonEntity near = this.nearestDragon(level, 14);
                if (near != null && near.isOwnedBy(p) && Journey.once(p, "pip_paper")) return Component.translatable("pip.skyborne.wants", near.getDisplayName());
                if (near != null && this.random.nextInt(2) == 0) {
                    return Component.translatable(me + "dragon." + near.getPersonality().name().toLowerCase(java.util.Locale.ROOT), near.getDisplayName());
                }
            }
            case ISLA -> {
                if (HavenSite.isHere(level, this.blockPosition()) && Journey.once(p, "hill_isla")) return Component.translatable(me + "hill");
                Component seen = this.random.nextInt(3) == 0 ? null : this.lookout(level, p, me); // asked last: it goes on your map when she says it
                if (seen != null) return seen;
            }
            case MAREN -> {
                if (Journey.once(p, "maren_codex")) {
                    this.give(p, new ItemStack(ModItems.DRAGON_CODEX.get()));
                    return Component.translatable(me + "codex");
                }
                // what they're all living on, and then what it was like to see it
                if (HavenSite.isHere(level, this.blockPosition())) {
                    if (Journey.once(p, "hill_maren")) return Component.translatable(me + "hill");
                    if (Journey.did(p, "seen_her") && Journey.once(p, "hill_maren_after")) return Component.translatable(me + "hill.after");
                }
                if (stage >= 1 && !level.getEntitiesOfClass(DragonEntity.class, this.getBoundingBox().inflate(60), d -> d.getKeeper() != null).isEmpty()
                        && Journey.once(p, "maren_stable")) return dev.skyborne.world.FourNames.nests(level, p, me + "stable");
                Component news = dev.skyborne.world.FourNames.news(level, p);
                if (news != null) return news;
                if (stage >= 2 && Journey.once(p, "maren_spare")) return Component.translatable(me + "spare");
                if (stage == 4 && HollowRealm.KEY == level.dimension()) return Component.translatable(me + "4.0");
            }
        }
        // they're never going to stop talking about it, but each of them only needs to start once
        if (dev.skyborne.goatrun.GoatRun.caughtHer(p) && Journey.once(p, "marigold_" + this.who().id)) return Component.translatable(me + "marigold");
        return Component.translatable(me + stage + "." + this.random.nextInt(2));
    }

    /** One of those nights, or it will be when it gets dark: see {@link CloudNight}. */
    private boolean isNightForClouds(ServerLevel level) {
        return Math.floorMod(level.getOverworldClockTime(), 24000L) > 9000 && CloudNight.tonight(level, this.position());
    }

    /** Isla sees things from up there: somebody tied down, or land above the clouds. */
    private @Nullable Component lookout(ServerLevel level, Player p, String me) {
        List<DragonEntity> caught = level.getEntitiesOfClass(DragonEntity.class, this.getBoundingBox().inflate(220, 120, 220), DragonEntity::isRoped);
        if (!caught.isEmpty()) {
            Vec3 to = caught.getFirst().position().subtract(this.position());
            return Component.translatable(me + "caught", way(to.x, to.z));
        }
        if (level.dimension() != Level.OVERWORLD) return null;
        if (!Journey.hasFlown(p)) return null;
        // the sea first: from up there she can see a long way out over it
        dev.skyborne.world.Skerries.Place out = dev.skyborne.world.Seaward.around(level, this.getX(), this.getZ(), 1400).stream().filter(s -> !Journey.did(p, dev.skyborne.world.Seaward.mark(s)))
                .min(java.util.Comparator.comparingDouble(s -> this.distanceToSqr(s.x(), this.getY(), s.z()))).orElse(null);
        if (out != null && this.random.nextBoolean()) {
            if (p instanceof net.minecraft.server.level.ServerPlayer sp) dev.skyborne.world.Chart.hear(sp, dev.skyborne.world.Seaward.mark(out));
            return Component.translatable(me + dev.skyborne.world.Landfall.kind(out), way(out.x() - this.getX(), out.z() - this.getZ()), dev.skyborne.world.Landfall.name(dev.skyborne.world.Landfall.kind(out), out.seed()));
        }
        if (this.random.nextInt(4) == 0) return Component.translatable(me + "birds");
        Isles.Cluster c = Isles.nearest(level.getSeed(), this.getX(), this.getZ());
        if (c == null) return null;
        if (p instanceof net.minecraft.server.level.ServerPlayer sp) dev.skyborne.world.Chart.hear(sp, dev.skyborne.world.Somewhere.mark(c));
        return Component.translatable(me + "isle", way(c.main().x() - this.getX(), c.main().z() - this.getZ()));
    }

    /** Eight directions, in words. */
    public static Component way(double x, double z) {
        String[] names = {"south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast"};
        int i = Math.floorMod(Math.round((float) (Math.toDegrees(Math.atan2(-x, z)) / 45.0)), 8);
        return Component.translatable("way.skyborne." + names[i]);
    }

    private void give(Player p, ItemStack stack) {
        this.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        if (!p.getInventory().add(stack) && this.level() instanceof ServerLevel level) this.spawnAtLocation(level, stack);
        this.playSound(net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.5F, 0.9F);
    }

    private @Nullable DragonEntity nearestDragon(ServerLevel level, double r) {
        DragonEntity best = null;
        for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, this.getBoundingBox().inflate(r), d -> d.isTame() && d.onGround() && !d.isVehicle() && d.isAlive())) {
            if (best == null || d.distanceToSqr(this) < best.distanceToSqr(this)) best = d;
        }
        return best;
    }

    // ================================================================ nobody hurts them, not even by accident

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurtServer(level, source, damage);
    }

    @Override
    public boolean canBeSeenAsEnemy() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("Who", this.who().ordinal());
        output.putBoolean("Guest", this.guest);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.entityData.set(DATA_WHO, (byte) input.getIntOr("Who", 0));
        this.guest = input.getBooleanOr("Guest", false);
    }

    private class StandAndTalk extends Goal {
        StandAndTalk() {
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return HavenFolkEntity.this.said > 0;
        }

        @Override
        public void tick() {
            if (HavenFolkEntity.this.level().getEntity(HavenFolkEntity.this.saidTo) instanceof Player p) HavenFolkEntity.this.getLookControl().setLookAt(p, 30F, 30F);
            if (HavenFolkEntity.this.saidTo != UP) return;
            Vec3 up = HavenFolkEntity.this.getEyePosition().add(Vec3.directionFromRotation(0, HavenFolkEntity.this.yBodyRot).scale(20)).add(0, 26, 0);
            HavenFolkEntity.this.getLookControl().setLookAt(up.x, up.y, up.z, 5F, 60F);
        }
    }

    /** Go over to a dragon, put a hand out, be leaned on. */
    private class SeeDragon extends Goal {
        private @Nullable DragonEntity dragon;
        private int left, wait = 200;

        SeeDragon() {
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            HavenFolkEntity me = HavenFolkEntity.this;
            if (this.wait-- > 0 || !(me.level() instanceof ServerLevel level)) return false;
            this.wait = 300 + me.random.nextInt(600);
            this.dragon = me.nearestDragon(level, 20);
            return this.dragon != null && !this.dragon.isAsleep();
        }

        @Override
        public void start() {
            this.left = 300;
        }

        @Override
        public boolean canContinueToUse() {
            return this.dragon != null && this.left > 0 && this.dragon.isAlive() && !this.dragon.isVehicle() && !this.dragon.isFlyingNow();
        }

        @Override
        public void tick() {
            HavenFolkEntity me = HavenFolkEntity.this;
            DragonEntity d = this.dragon;
            if (d == null) return;
            this.left -= 2;
            me.getLookControl().setLookAt(d, 30F, 30F);
            double reach = d.getBbWidth() * 0.5 + 1.8;
            if (me.distanceToSqr(d) > reach * reach) {
                if (me.getNavigation().isDone()) me.getNavigation().moveTo(d, 0.95);
                return;
            }
            me.getNavigation().stop();
            if (this.left > 90) {
                this.left = 90;
                d.act("nuzzle");
                d.getLookControl().setLookAt(me);
                d.playSound(ModSounds.PURR.get(), 0.7F, d.getVoicePitch());
                me.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            }
            if (this.left == 50 && me.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.HEART, d.getX(), d.getY() + d.getBbHeight() + 0.2, d.getZ(), 2, 0.4, 0.2, 0.4, 0);
            }
        }
    }
}
