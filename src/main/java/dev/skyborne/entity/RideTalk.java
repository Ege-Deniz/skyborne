package dev.skyborne.entity;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.progress.Achievements;
import dev.skyborne.progress.Journey;
import dev.skyborne.registry.ModItems;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.world.Isles;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What it's like to have one of them behind you. They notice things: how high you are, how low, the rain, that you've just
 * turned them upside down. Each of the five has one thing they would really like to do up there, and says so. Nobody keeps a
 * list of it; you just find out what makes Tobb laugh.
 */
public final class RideTalk {
    private final HavenFolkEntity me;
    /** Set when the dragon rolls. */
    public boolean rolled;
    private int ticks, quiet, chatter, low, alone;
    private boolean wasUp, hoped;
    private Vec3 from = Vec3.ZERO;
    private double furthest;
    private final Set<String> said = new HashSet<>();

    RideTalk(HavenFolkEntity me) {
        this.me = me;
    }

    void begin(ServerPlayer rider, DragonEntity d) {
        this.ticks = 0;
        this.quiet = 0;
        this.low = 0;
        this.chatter = 500;
        this.wasUp = false;
        this.hoped = false;
        this.rolled = false;
        this.furthest = 0;
        this.from = d.position();
        this.said.clear();
        this.say(rider, "on");
        this.quiet = 40;
    }

    void over(ServerPlayer rider, DragonEntity d) {
        this.quiet = 0;
        this.say(rider, this.wasUp ? "off" : "changed_mind");
    }

    /** Server, every tick while sitting on a dragon. */
    void tick(ServerLevel level, DragonEntity d) {
        if (!(d.getFirstPassenger() instanceof ServerPlayer rider)) {
            // left sitting there: give it a few seconds, then climb down and walk
            if (d.getPilot() == null && !d.isFlyingNow() && ++this.alone > 160) this.me.stopRiding();
            return;
        }
        this.alone = 0;
        this.ticks++;
        if (this.quiet > 0) this.quiet--;
        this.chatter--;
        this.me.getLookControl().setLookAt(rider.getEyePosition().add(rider.getLookAngle().scale(20)));
        boolean up = d.isFlyingNow();
        Vec3 v = rider.getKnownMovement();
        double speed = v.length();
        this.furthest = Math.max(this.furthest, d.position().distanceTo(this.from));
        if (up && !this.wasUp) {
            this.wasUp = true;
            this.first(rider, "up");
            this.ticks = 0;
        }
        if (!up) {
            this.rolled = false;
            if (this.wasUp && this.ticks > 200 && this.furthest > 150 && d.position().distanceTo(this.from) < 40) this.first(rider, "back");
            return;
        }
        if (this.ticks == 170 && !this.granted(rider)) {
            this.quiet = 0;
            this.hoped = true;
            this.say(rider, "hope");
        }

        // ---- the thing they came up here for
        double gap = FlightPhysics.gapBelow(level, d.position(), 12);
        boolean water = gap < 4 && level.getFluidState(net.minecraft.core.BlockPos.containing(d.getX(), d.getY() - gap - 0.4, d.getZ())).is(FluidTags.WATER);
        this.low = water && speed > 0.7 ? this.low + 1 : Math.max(0, this.low - 3);
        boolean clouds = d.getY() > 200 && level.dimension() == Level.OVERWORLD;
        boolean fast = speed > 2.0;
        boolean isle = this.ticks % 20 == 0 && nearIsle(level, d);
        boolean turned = this.rolled;
        this.rolled = false;
        boolean wish = switch (this.me.who()) {
            case MAREN -> clouds;
            case TOBB -> turned;
            case ISLA -> isle;
            case OREN -> this.low > 45;
            case PIP -> fast;
        };
        if (wish && !this.granted(rider)) {
            this.fulfil(level, rider, d);
            return;
        }

        // ---- and everything else, once each, if it's quiet
        if (turned) this.first(rider, "roll");
        else if (v.y < -1.1) this.first(rider, "dive");
        else if (fast) this.first(rider, "fast");
        else if (this.low > 45) this.first(rider, "skim");
        else if (clouds) this.first(rider, "clouds");
        else if (isle) this.first(rider, "isle");
        else if (this.ticks % 20 == 3 && this.atSea(level, d)) this.first(rider, dev.skyborne.world.Seaward.valley(level, d.getX(), d.getZ()) != null ? "valley" : "needles");
        else if (Claws.heldBy(d) instanceof Goat) this.first(rider, "goat");
        else if (this.ticks % 20 == 7 && !level.getEntitiesOfClass(ElderEntity.class, d.getBoundingBox().inflate(140), e -> !e.isLight()).isEmpty()) this.first(rider, "elder");
        else if (this.ticks % 20 == 11 && !level.getEntitiesOfClass(DragonEntity.class, d.getBoundingBox().inflate(48), o -> o.getWildFlock() != null).isEmpty()) this.first(rider, "flock");
        else if (level.isRainingAt(d.blockPosition().above(2))) this.first(rider, "rain");
        else if (level.isDarkOutside() && d.getY() > 90) this.first(rider, "night");
        else if (d.getY() > 130) this.first(rider, "high");
        if (this.chatter <= 0) {
            this.chatter = 700 + this.me.getRandom().nextInt(700);
            this.say(rider, "idle." + this.me.getRandom().nextInt(4));
        }
    }

    private boolean atSea(ServerLevel level, DragonEntity d) {
        var place = dev.skyborne.world.Seaward.in(level, d.getX(), d.getZ());
        if (place == null) return false;
        return place.kind() == dev.skyborne.world.Skerries.Kind.KETTLE ? dev.skyborne.world.Skerries.within(place, d.getX(), d.getZ()) : Math.hypot(place.x() - d.getX(), place.z() - d.getZ()) < 110;
    }

    private static boolean nearIsle(ServerLevel level, DragonEntity d) {
        if (level.dimension() != Level.OVERWORLD || d.getY() < 150) return false;
        Isles.Cluster c = Isles.nearest(level.getSeed(), d.getX(), d.getZ());
        return c != null && d.position().subtract(c.main().x(), d.getY(), c.main().z()).length() < c.main().radius() + 24 && Math.abs(d.getY() - c.main().y()) < 50;
    }

    private boolean granted(ServerPlayer rider) {
        return Journey.did(rider, "ride_" + this.me.who().id);
    }

    private void fulfil(ServerLevel level, ServerPlayer rider, DragonEntity d) {
        HavenFolkEntity.Who who = this.me.who();
        Journey.once(rider, "ride_" + who.id);
        this.quiet = 0;
        this.say(rider, "wish");
        this.quiet = 160;
        d.remember("passenger_" + who.id);
        d.addTrust(2);
        Achievements.grant(rider, "everybody_up", who.id);
        ItemStack gift = this.gift(level);
        if (!rider.getInventory().add(gift)) rider.drop(gift, false, net.minecraft.util.Prediction.SERVER_ONLY);
        rider.sendSystemMessage(Component.translatable("ride.skyborne.gift", this.me.getDisplayName(), gift.getHoverName()).withStyle(net.minecraft.ChatFormatting.GRAY, net.minecraft.ChatFormatting.ITALIC));
        this.me.playSound(net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.6F, 0.9F);
    }

    /** Nothing here is treasure. It's just theirs, and then it's yours. */
    private ItemStack gift(ServerLevel level) {
        ItemStack it = switch (this.me.who()) {
            case MAREN -> {
                ItemStack c = new ItemStack(Items.COMPASS);
                if (this.me.hasHome()) c.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(level.dimension(), this.me.getHomePosition())), false));
                yield c;
            }
            case TOBB -> unbreakable(new ItemStack(Items.SHEARS));
            case ISLA -> new ItemStack(Items.SPYGLASS);
            case OREN -> unbreakable(new ItemStack(Items.FISHING_ROD));
            case PIP -> new ItemStack(ModItems.FLOWER_GARLAND.get());
        };
        String key = "ride.skyborne." + this.me.who().id + ".gift";
        it.set(DataComponents.CUSTOM_NAME, Component.translatable(key).withStyle(s -> s.withItalic(false)));
        it.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.translatable(key + ".note").withStyle(net.minecraft.ChatFormatting.GRAY))));
        return it;
    }

    private static ItemStack unbreakable(ItemStack it) {
        it.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
        return it;
    }

    private void first(ServerPlayer rider, String what) {
        if (this.quiet > 0 || !this.said.add(what)) return;
        this.say(rider, what);
    }

    private void say(ServerPlayer rider, String what) {
        this.quiet = 130;
        this.chatter = Math.max(this.chatter, 400);
        this.me.playSound(ModSounds.MURMUR.get(), 0.8F, this.me.getVoicePitch());
        if (what.equals("wish") || what.equals("up") || what.equals("back")) this.me.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        Seats.say(rider, this.me.who(), Component.translatable("ride.skyborne." + this.me.who().id + "." + what));
    }
}
