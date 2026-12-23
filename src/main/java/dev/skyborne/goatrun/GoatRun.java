package dev.skyborne.goatrun;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import dev.skyborne.Skyborne;
import dev.skyborne.block.GoatBasketBlock;
import dev.skyborne.entity.Claws;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.HavenFolkEntity.Who;
import dev.skyborne.entity.Seats;
import dev.skyborne.network.RunPayload;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * The goat run. Ring a bell near the baskets twice, and somebody lets the goats out. Get them into your basket, from the air,
 * before Isla, Tobb and Pip get them into theirs. When there are none left on the hill, Old Marigold comes down it, and
 * whoever gets her into a basket has won, whatever happened before that. Nobody ever has, until you do; and then they all
 * remember it, and so does she.
 *
 * There's no score on the screen. The goats are in the baskets, looking out. You can count them if you like.
 */
@EventBusSubscriber(modid = Skyborne.MODID)
public final class GoatRun {
    private static final String TAG = "skyborne_run";
    private static final int GOATS = 12, RING_AGAIN = 200, LONGEST = 20 * 60 * 8, WRIGGLE = 170, WRIGGLE_KNOWN = 135;
    static final int[] COLORS = {0xF2C230, 0x3C6FD0, 0xE8862E, 0xE77FB0};
    private static final List<GoatRun> ACTIVE = new ArrayList<>();
    private static final Map<UUID, Long> RUNG = new HashMap<>();

    final ServerLevel level;
    /** Basket by team; see {@link GoatBasketBlock#TEAM}. */
    final Map<Integer, BlockPos> baskets;
    final List<Goat> goats = new ArrayList<>();
    final List<Rival> rivals = new ArrayList<>();
    private final Map<Goat, Integer> penned = new HashMap<>(), thrownBy = new HashMap<>();
    private final Set<UUID> crew = new HashSet<>();
    /** Whoever here has had her in a basket before, and whoever of them she has already seen today. */
    private final Set<UUID> known = new HashSet<>(), spotted = new HashSet<>();
    @Nullable Goat marigold;
    int age, over;
    private int heldFor, lonely, winner = -1, glaring;
    private @Nullable UUID glaredAt;

    private GoatRun(ServerLevel level, Map<Integer, BlockPos> baskets) {
        this.level = level;
        this.baskets = baskets;
    }

    // ================================================================ asked from outside

    public static boolean isRunning(Level level, BlockPos near) {
        for (GoatRun r : ACTIVE) if (r.level == level && r.over == 0 && r.gold().closerThan(near, 200)) return true;
        return false;
    }

    public static boolean isRunGoat(Entity e) {
        return e instanceof Goat && e.entityTags().contains(TAG);
    }

    /** Whether this person has ever got Old Marigold in. */
    public static boolean caughtHer(Player p) {
        if (Journey.did(p, "marigold")) return true;
        if (!(p instanceof ServerPlayer sp)) return false;
        AdvancementHolder done = sp.level().getServer().getAdvancements().get(Identifier.fromNamespaceAndPath(Skyborne.MODID, "old_marigold"));
        if (done == null || !sp.getAdvancements().getOrStartProgress(done).isDone()) return false;
        Journey.once(p, "marigold"); // that was before anybody thought of writing it down
        return true;
    }

    /** Somebody has just had a goat taken out of their claws. */
    public static void snatched(ServerLevel level, ServerPlayer by, DragonEntity from, Entity goat) {
        if (from.getPilot() instanceof Rival rival) {
            Achievements.grant(by, "snatched");
            rival.robbed();
        } else if (from.getFirstPassenger() instanceof ServerPlayer other) {
            other.sendOverlayMessage(Component.translatable("run.skyborne.taken", by.getDisplayName()));
        }
    }

    // ================================================================ starting

    @SubscribeEvent
    static void onBell(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer p)) return;
        BlockPos pos = event.getPos();
        if (!(level.getBlockState(pos).getBlock() instanceof BellBlock) || p.isSecondaryUseActive() || isRunning(level, pos)) return;
        Map<Integer, BlockPos> baskets = findBaskets(level, pos);
        if (!baskets.containsKey(GoatBasketBlock.GOLD)) { // just a bell, then. Or supper
            dev.skyborne.entity.Supper.rung(level, pos, p);
            return;
        }
        Long last = RUNG.get(p.getUUID());
        if (last == null || level.getGameTime() - last > RING_AGAIN || level.getGameTime() < last) {
            RUNG.put(p.getUUID(), level.getGameTime());
            p.sendSystemMessage(Component.translatable("run.skyborne.again").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        RUNG.remove(p.getUUID());
        boolean mount = !level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(80), d -> d.isOwnedBy(p) && d.hasDragonSaddle() && !d.isBaby()).isEmpty();
        if (!mount) {
            p.sendSystemMessage(Component.translatable("run.skyborne.no_dragon").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            return;
        }
        start(level, p, baskets);
    }

    /** For the command: whatever baskets are near, no bell needed. */
    public static boolean start(ServerLevel level, ServerPlayer p) {
        Map<Integer, BlockPos> baskets = findBaskets(level, p.blockPosition());
        if (!baskets.containsKey(GoatBasketBlock.GOLD) || isRunning(level, p.blockPosition())) return false;
        start(level, p, baskets);
        return true;
    }

    /** A bell here is for goats, and for nothing else. */
    public static boolean isCourse(ServerLevel level, BlockPos at) {
        return findBaskets(level, at).containsKey(GoatBasketBlock.GOLD);
    }

    private static Map<Integer, BlockPos> findBaskets(ServerLevel level, BlockPos around) {
        Map<Integer, BlockPos> found = new HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(around.offset(-28, -5, -28), around.offset(28, 16, 28))) {
            var s = level.getBlockState(at);
            if (s.getBlock() instanceof GoatBasketBlock) found.putIfAbsent(s.getValue(GoatBasketBlock.TEAM), at.immutable());
        }
        return found;
    }

    private static void start(ServerLevel level, ServerPlayer p, Map<Integer, BlockPos> baskets) {
        GoatRun run = new GoatRun(level, baskets);
        ACTIVE.add(run);
        level.playSound(null, run.gold(), ModSounds.HORN.get(), SoundSource.NEUTRAL, 4.0F, 1.25F);
        for (int i = 0; i < GOATS; i++) run.letOut(false);
        for (int team = 1; team <= 3; team++) if (baskets.containsKey(team)) run.rivals.add(new Rival(run, team));
        run.tell(Who.MAREN, "maren.start");
    }

    private @Nullable Goat letOut(boolean old) {
        RandomSource r = this.level.getRandom();
        BlockPos c = this.gold();
        for (int tries = 0; tries < 24; tries++) {
            double a = r.nextDouble() * Math.PI * 2, far = (old ? 62 : 42) + r.nextDouble() * (old ? 26 : 48) - tries;
            int x = Mth.floor(c.getX() + Math.cos(a) * far), z = Mth.floor(c.getZ() + Math.sin(a) * far);
            if (!this.level.isLoaded(new BlockPos(x, c.getY(), z))) continue;
            BlockPos at = new BlockPos(x, this.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (!this.level.getFluidState(at.below()).isEmpty() || Math.abs(at.getY() - c.getY()) > 45) continue;
            Goat g = EntityTypes.GOAT.create(this.level, EntitySpawnReason.EVENT);
            if (g == null) return null;
            g.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360F, 0F);
            g.finalizeSpawn(this.level, this.level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
            g.setAge(0);
            g.addTag(TAG);
            g.setPermanentlyInvulnerable(true);
            g.setPersistenceRequired();
            g.addEffect(new MobEffectInstance(MobEffects.GLOWING, old ? 20 * 20 : 20 * 7, 0, false, false));
            if (old) {
                g.setScreamingGoat(true);
                g.setCustomName(Component.translatable("run.skyborne.marigold.name"));
                set(g, Attributes.SCALE, 1.6);
                set(g, Attributes.MOVEMENT_SPEED, 0.32);
            }
            this.level.addFreshEntity(g);
            this.goats.add(g);
            return g;
        }
        return null;
    }

    private static void set(Goat g, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, double value) {
        var a = g.getAttribute(what);
        if (a != null) a.setBaseValue(value);
    }

    // ================================================================ running

    @SubscribeEvent
    static void onLevelTick(LevelTickEvent.Post event) {
        if (ACTIVE.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) return;
        for (GoatRun r : List.copyOf(ACTIVE)) if (r.level == level && !r.tick()) ACTIVE.remove(r);
    }

    @SubscribeEvent
    static void onUnload(LevelEvent.Unload event) {
        ACTIVE.removeIf(r -> r.level == event.getLevel());
    }

    /** A goat from a run that never finished, because somebody closed the game. It has gone home by itself. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() && event.getLevel() instanceof ServerLevel level && isRunGoat(event.getEntity())) {
            Entity e = event.getEntity();
            level.getServer().execute(() -> {
                for (GoatRun r : ACTIVE) if (r.goats.contains(e)) return;
                e.stopRiding();
                e.discard();
            });
        }
    }

    BlockPos gold() {
        return this.baskets.get(GoatBasketBlock.GOLD);
    }

    /** False once there is nothing left to look after. */
    private boolean tick() {
        this.age++;
        this.goats.removeIf(g -> g.isRemoved() || !g.isAlive());
        if (this.glaring > 0 && this.marigold != null) this.stare(this.marigold);
        if (this.over > 0) return this.windDown();
        List<ServerPlayer> crowd = this.crowd();
        this.lonely = crowd.isEmpty() ? this.lonely + 1 : 0;
        if (this.lonely > 500 || this.age > LONGEST || this.age % 40 == 0 && !this.basketsStand()) {
            this.finish(this.fullest());
            return true;
        }
        if (this.age % 100 == 1) for (ServerPlayer p : crowd) PacketDistributor.sendToPlayer(p, new RunPayload(160));
        if (this.age == 70) for (ServerPlayer p : crowd) this.tell(p, Who.OREN, caughtHer(p) ? "oren.start.again" : "oren.start");

        for (Goat g : List.copyOf(this.goats)) this.watch(g);
        if (this.marigold == null) {
            int left = 0;
            for (Goat g : this.goats) if (!this.penned.containsKey(g)) left++;
            if (left <= 1 || this.age > 20 * 60 * 4) this.bringMarigold();
        } else {
            this.wriggle(this.marigold);
            if (this.age % 10 == 0 && !this.penned.containsKey(this.marigold)) this.glare(this.marigold);
        }
        return true;
    }

    private void watch(Goat g) {
        Integer in = this.penned.get(g);
        if (in != null) return;
        if (g.getVehicle() instanceof DragonEntity d) {
            this.thrownBy.put(g, d.getPilot() instanceof Rival r ? r.team : GoatBasketBlock.GOLD);
            if (d.getFirstPassenger() instanceof ServerPlayer p) this.crew.add(p.getUUID());
            return;
        }
        if (g.isPassenger()) return;
        // a bell round every neck, so that you can hear where they've got to
        if (this.age % 45 == g.getId() % 45) {
            this.level.playSound(null, g.blockPosition(), SoundEvents.NOTE_BLOCK_COW_BELL.value(), SoundSource.NEUTRAL, 1.6F, 0.9F + (g.getId() % 5) * 0.12F);
        }
        Integer team = this.thrownBy.get(g);
        if (g.onGround() && team != null) this.thrownBy.remove(g);
        BlockPos mine = team == null ? null : this.baskets.get(team);
        if (mine != null && !g.onGround()) this.coax(g, mine);
        for (var b : this.baskets.entrySet()) {
            if (GoatBasketBlock.holds(b.getValue(), g.position()) && g.getDeltaMovement().y <= 0.01) {
                this.pen(g, b.getKey());
                return;
            }
        }
    }

    /** A good throw nearly makes it. This is the nearly. */
    private void coax(Goat g, BlockPos basket) {
        Vec3 to = Vec3.atBottomCenterOf(basket).add(0, 0.9, 0).subtract(g.position());
        double hd = to.horizontalDistance(), drop = -to.y;
        if (drop < 0.2 || drop > 48 || hd > 7 + drop * 0.35) return;
        Vec3 v = g.getDeltaMovement();
        double fall = Math.max(0, -v.y);
        double time = Math.max(1, (-fall + Math.sqrt(fall * fall + 0.16 * drop)) / 0.08);
        double x = Mth.clamp(to.x / time, -1.1, 1.1), z = Mth.clamp(to.z / time, -1.1, 1.1);
        g.setDeltaMovement(v.x + (x - v.x) * 0.35, v.y, v.z + (z - v.z) * 0.35);
        g.needsSync = true;
    }

    private void pen(Goat g, int team) {
        int n = 0;
        for (int t : this.penned.values()) if (t == team) n++;
        this.penned.put(g, team);
        BlockPos b = this.baskets.get(team);
        Vec3 at = GoatBasketBlock.slot(b, g == this.marigold ? 0 : n);
        if (g == this.marigold) at = Vec3.atBottomCenterOf(b).add(0, 0.6, 0);
        float yaw = (float) Math.toDegrees(Math.atan2(-(at.x - b.getX() - 0.5), at.z - b.getZ() - 0.5));
        g.setNoAi(true);
        g.setDeltaMovement(Vec3.ZERO);
        g.snapTo(at.x, at.y, at.z, yaw, 0F);
        g.yBodyRot = g.yHeadRot = yaw;
        g.playAmbientSound();
        this.level.playSound(null, b, SoundEvents.WOOL_FALL, SoundSource.NEUTRAL, 2.0F, 0.6F);
        this.level.playSound(null, b, SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 2.5F, team == GoatBasketBlock.GOLD ? 1.5F : 0.9F);
        this.level.sendParticles(ParticleTypes.WAX_ON, b.getX() + 0.5, b.getY() + 1.4, b.getZ() + 0.5, 24, 0.9, 0.4, 0.9, 0.5);
        if (g == this.marigold) {
            this.finish(team);
        } else if (team == GoatBasketBlock.GOLD) {
            Who who = this.level.getRandom().nextBoolean() ? Who.MAREN : Who.OREN;
            if (n % 2 == 0) this.tell(who, who.id + ".gold." + this.level.getRandom().nextInt(3));
        } else {
            this.tell(Rival.WHO[team], Rival.WHO[team].id + ".in." + this.level.getRandom().nextInt(3));
        }
    }

    private void bringMarigold() {
        this.marigold = this.letOut(true);
        if (this.marigold == null) { // nowhere for her to come from
            this.finish(this.fullest());
            return;
        }
        this.level.playSound(null, this.gold(), SoundEvents.GOAT_SCREAMING_PREPARE_RAM, SoundSource.NEUTRAL, 6.0F, 0.6F);
        this.tell(Who.MAREN, "marigold.0");
        Vec3 to = this.marigold.position().subtract(Vec3.atCenterOf(this.gold()));
        Component way = dev.skyborne.entity.HavenFolkEntity.way(to.x, to.z);
        List<ServerPlayer> crowd = this.crowd();
        ServerPlayer champion = null;
        for (ServerPlayer p : crowd) {
            if (!caughtHer(p)) continue;
            this.known.add(p.getUUID());
            if (champion == null) champion = p;
        }
        for (ServerPlayer p : crowd) {
            String by = Journey.noted(p, "marigold_by"); // one of the other three, if it was one of them
            if (this.known.contains(p.getUUID())) this.tell(p, Who.ISLA, "marigold.1.you", way);
            else if (champion != null) this.tell(p, Who.ISLA, "marigold.1.friend", way, champion.getDisplayName());
            else if (by.equals(Who.ISLA.id)) this.tell(p, Who.ISLA, "marigold.1.isla", way);
            else if (!by.isEmpty()) this.tell(p, Who.ISLA, "marigold.1.other", way, Component.translatable("folk.skyborne." + by));
            else this.tell(p, Who.ISLA, "marigold.1", way);
        }
    }

    /** She doesn't forget a face. If yours is the one that got her in last time, she knows it. */
    private void glare(Goat g) {
        if (g.isPassenger() || this.known.isEmpty() || this.glaring > 0) return;
        for (ServerPlayer p : this.level.players()) {
            if (!this.known.contains(p.getUUID()) || p.distanceToSqr(g) > 24 * 24) continue;
            if (!this.spotted.add(p.getUUID())) continue;
            g.getNavigation().stop();
            this.level.broadcastEntityEvent(g, EntityEvent.START_RAM); // head down
            this.glaring = 50;
            this.glaredAt = p.getUUID();
            this.level.playSound(null, g.blockPosition(), SoundEvents.GOAT_SCREAMING_PREPARE_RAM, SoundSource.NEUTRAL, 3.0F, 0.75F);
            p.sendOverlayMessage(Component.translatable("run.skyborne.remembers").withStyle(ChatFormatting.GOLD));
            return;
        }
    }

    /** Stock still, head down, and not taking her eyes off you. */
    private void stare(Goat g) {
        if (--this.glaring == 0 || g.isPassenger() || this.over > 0) {
            this.glaring = 0;
            this.level.broadcastEntityEvent(g, EntityEvent.END_RAM); // and head up again
            return;
        }
        g.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
        g.getNavigation().stop();
        if (this.glaredAt != null && this.level.getPlayerByUUID(this.glaredAt) instanceof ServerPlayer p) g.getLookControl().setLookAt(p, 40F, 40F);
    }

    /** Holding on to her is the hard part, and harder if she knows you. A roll makes her forget what she was doing. */
    private void wriggle(Goat g) {
        if (!(g.getVehicle() instanceof DragonEntity d)) {
            this.heldFor = 0;
            return;
        }
        if (d.isSlippery()) {
            if (this.heldFor > 60) d.playSound(SoundEvents.GOAT_SCREAMING_HURT, 1.5F, 0.7F);
            this.heldFor = Math.min(this.heldFor, 10);
            return;
        }
        this.heldFor++;
        boolean rival = d.getPilot() instanceof Rival;
        int longest = rival ? 110 : d.getFirstPassenger() != null && this.known.contains(d.getFirstPassenger().getUUID()) ? WRIGGLE_KNOWN : WRIGGLE;
        if (this.heldFor % 24 == 0) {
            d.playSound(SoundEvents.GOAT_SCREAMING_AMBIENT, 1.6F, 0.7F);
            d.act("shake");
        }
        if (this.heldFor == longest - 75 && d.getFirstPassenger() instanceof ServerPlayer p) {
            p.sendOverlayMessage(Component.translatable("run.skyborne.loose").withStyle(ChatFormatting.GOLD));
        }
        if (rival && this.heldFor == 70 && ((Rival) d.getPilot()).who() == Who.ISLA && this.level.getRandom().nextBoolean()) d.roll(this.level, 1);
        if (this.heldFor < longest) return;
        this.heldFor = 0;
        Claws.release(d, this.level, g, true);
        g.setDeltaMovement(g.getDeltaMovement().add(0, 0.6, 0));
        this.thrownBy.remove(g); // that wasn't a throw
        this.level.playSound(null, g.blockPosition(), SoundEvents.GOAT_SCREAMING_LONG_JUMP, SoundSource.NEUTRAL, 3.0F, 0.7F);
        if (d.getPilot() instanceof Rival r) r.lostHer();
        else if (d.getFirstPassenger() instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable("run.skyborne.got_away").withStyle(ChatFormatting.GRAY));
    }

    // ================================================================ ending

    private boolean basketsStand() {
        this.baskets.entrySet().removeIf(b -> b.getKey() != GoatBasketBlock.GOLD && !(this.level.getBlockState(b.getValue()).getBlock() instanceof GoatBasketBlock));
        return this.level.getBlockState(this.gold()).getBlock() instanceof GoatBasketBlock;
    }

    private int fullest() {
        int[] n = new int[4];
        for (int t : this.penned.values()) n[t]++;
        int best = -1, most = 0;
        for (int t = 0; t < 4; t++) {
            if (n[t] > most) {
                most = n[t];
                best = t;
            }
        }
        return best;
    }

    private void finish(int team) {
        this.over = 1;
        this.winner = team;
        for (ServerPlayer p : this.crowd()) PacketDistributor.sendToPlayer(p, new RunPayload(0));
        boolean her = this.marigold != null && this.penned.containsKey(this.marigold);
        if (team < 0) return;
        BlockPos b = this.baskets.getOrDefault(team, this.gold());
        this.level.playSound(null, b, ModSounds.HORN.get(), SoundSource.NEUTRAL, 4.0F, 1.5F);
        if (team != GoatBasketBlock.GOLD) {
            this.tell(Rival.WHO[team], Rival.WHO[team].id + (her ? ".won_her" : ".won"));
            if (her) for (ServerPlayer p : this.crowd()) Journey.note(p, "marigold_by", Rival.WHO[team].id);
            return;
        }
        for (ServerPlayer p : this.crowd()) {
            boolean seen = !this.known.isEmpty() || !Journey.noted(p, "marigold_by").isEmpty();
            this.tell(p, Who.MAREN, !her ? "maren.won" : seen ? "maren.won_her.again" : "maren.won_her");
        }
        for (UUID id : this.crew) {
            if (!(this.level.getPlayerByUUID(id) instanceof ServerPlayer p)) continue;
            Achievements.grant(p, "goat_run");
            if (her) {
                Achievements.grant(p, "old_marigold");
                Journey.once(p, "marigold");
            }
            this.crown(p);
        }
    }

    /** Flowers for the winner, which means the dragon. */
    private void crown(ServerPlayer p) {
        DragonEntity d = p.getVehicle() instanceof DragonEntity ridden && ridden.isOwnedBy(p) ? ridden : null;
        if (d == null) {
            for (DragonEntity o : this.level.getEntitiesOfClass(DragonEntity.class, p.getBoundingBox().inflate(60), o -> o.isOwnedBy(p) && !o.isBaby())) {
                if (d == null || o.distanceToSqr(p) < d.distanceToSqr(p)) d = o;
            }
        }
        if (d != null) {
            d.remember("goat_run");
            d.addTrust(3);
        }
        if (d != null && !d.hasGarland()) d.setGarland(true);
        else if (Journey.today(p, "garland")) give(p, new ItemStack(ModItems.FLOWER_GARLAND.get()));
        if (Journey.today(p, "goat_prize")) give(p, new ItemStack(ModItems.DRAGON_TREAT.get(), 6));
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        if (!p.getInventory().add(stack)) p.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
    }

    /** Fireworks, everybody down, and the goats wander off. */
    private boolean windDown() {
        this.over++;
        if (this.winner >= 0 && this.over % 14 == 0 && this.over < 90) this.rocket(this.baskets.getOrDefault(this.winner, this.gold()));
        if (this.over == 200) {
            for (Map.Entry<Goat, Integer> e : this.penned.entrySet()) {
                Goat g = e.getKey();
                if (g.isRemoved()) continue;
                BlockPos b = this.baskets.getOrDefault(e.getValue(), this.gold());
                double a = this.level.getRandom().nextDouble() * Math.PI * 2;
                double x = b.getX() + 0.5 + Math.cos(a) * 4, z = b.getZ() + 0.5 + Math.sin(a) * 4;
                g.setNoAi(false);
                g.snapTo(x, this.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z)), z, g.getYRot(), 0F);
            }
        }
        if (this.over > 260 && this.over % 20 == 0) {
            for (Goat g : List.copyOf(this.goats)) {
                if (g.isPassenger() || this.over < 20 * 75 && this.level.getNearestPlayer(g, 44) != null) continue;
                this.level.sendParticles(ParticleTypes.POOF, g.getX(), g.getY() + 0.6, g.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
                g.discard();
            }
        }
        if (this.over >= 20 * 150) {
            for (Goat g : this.goats) { // somebody has been carrying one about all this time
                g.stopRiding();
                g.discard();
            }
            return false;
        }
        return !this.goats.isEmpty();
    }

    private void rocket(BlockPos from) {
        RandomSource r = this.level.getRandom();
        ItemStack it = new ItemStack(Items.FIREWORK_ROCKET);
        FireworkExplosion.Shape[] shapes = {FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.BURST};
        it.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(new FireworkExplosion(shapes[r.nextInt(shapes.length)], IntList.of(COLORS[this.winner], 0xFFF6DA), IntList.of(0xFFFFFF), true, r.nextBoolean()))));
        this.level.addFreshEntity(new FireworkRocketEntity(this.level, from.getX() + 0.5 + (r.nextDouble() - 0.5) * 6, from.getY() + 2, from.getZ() + 0.5 + (r.nextDouble() - 0.5) * 6, it));
    }

    // ================================================================ telling people

    List<ServerPlayer> crowd() {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : this.level.players()) if (p.distanceToSqr(Vec3.atCenterOf(this.gold())) < 190 * 190) out.add(p);
        return out;
    }

    void tell(Who who, String line, Object... args) {
        for (ServerPlayer p : this.crowd()) this.tell(p, who, line, args);
    }

    private void tell(ServerPlayer p, Who who, String line, Object... args) {
        Seats.say(p, who, Component.translatable("run.skyborne." + line, args));
    }

    boolean isPenned(Goat g) {
        return this.penned.containsKey(g);
    }
}
