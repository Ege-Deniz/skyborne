package dev.skyborne.entity;

import dev.skyborne.config.SkyborneConfig;
import dev.skyborne.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A dragon that belongs with somebody doesn't die of a fight. It goes down: it lies there with its eyes shut, and nothing touches
 * it any more. Something to eat helps, and so does sitting with it. If nobody comes, it gets itself up after a while and goes home.
 * If you're on its back when it happens, it sets you down first.
 */
final class Down {
    private static final int ALONE = 20 * 60 * 5, ENOUGH = 20 * 25;
    private final DragonEntity d;
    private int ticks, care;
    private boolean falling;

    Down(DragonEntity d) {
        this.d = d;
    }

    boolean lying() {
        return this.ticks > 0;
    }

    /** It's had all it can take, but it isn't on the ground yet. */
    boolean falling() {
        return this.falling;
    }

    boolean spent() {
        return this.falling || this.ticks > 0;
    }

    /** The blow that would have killed it. True if it goes down instead. */
    boolean takes(ServerLevel level, DamageSource source) {
        if (!this.d.isTame() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || SkyborneConfig.DRAGONS_CAN_DIE.get()) return false;
        this.goDown(level);
        return true;
    }

    void goDown(ServerLevel level) {
        this.d.setHealth(1.0F);
        if (this.spent()) return;
        this.falling = true;
        this.care = 0;
        this.d.showDown(true);
        this.d.layAside();
        this.d.clearFire();
        this.d.removeAllEffects();
        if (this.d.isInLava() && !this.d.isVehicle()) this.d.toSafety(level);
        if (this.d.getOwner() instanceof ServerPlayer owner) {
            owner.sendSystemMessage(Component.translatable(this.d.isVehicle() ? "down.skyborne.riding" : "down.skyborne.falls", this.d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    /** Server, every tick. True while it's lying there, and nothing else about it needs doing. */
    boolean tick(ServerLevel level) {
        if (this.falling && !this.d.isVehicle() && (this.d.onGround() || this.d.isInWater())) {
            this.falling = false;
            this.ticks = 1;
            this.d.setServerFlight(false, dev.skyborne.flight.FlightPose.GROUNDED);
        } else if (this.falling && (this.d.onGround() || this.d.isInWater()) && this.d.isVehicle()) {
            this.d.ejectPassengers();
        }
        if (this.ticks == 0) return false;
        this.d.getNavigation().stop();
        if (!this.d.isInSittingPose()) this.d.setInSittingPose(true);
        this.ticks++;
        if (this.ticks % 60 == 0) level.sendParticles(ParticleTypes.POOF, this.d.getX(), this.d.getY() + this.d.getBbHeight() * 0.7, this.d.getZ(), 1, 0.2, 0.05, 0.2, 0);
        Player by = level.getNearestPlayer(this.d, this.d.getBbWidth() + 3.5);
        if (by != null && !by.isSpectator()) {
            this.care += by.isCrouching() ? 2 : 1;
            if (this.ticks % 50 == 0) level.sendParticles(ParticleTypes.HEART, this.d.getX(), this.d.getY() + this.d.getBbHeight() + 0.2, this.d.getZ(), 1, 0.3, 0.1, 0.3, 0);
        }
        if (this.care >= ENOUGH) this.getUp(level, by);
        else if (this.ticks > ALONE) this.getUp(level, null);
        return this.ticks > 0;
    }

    /** Something to eat, held where it can reach it. */
    void fed(ServerLevel level) {
        this.care += ENOUGH / 3 + 1;
        this.d.heal(3.0F);
    }

    private void getUp(ServerLevel level, @org.jspecify.annotations.Nullable Player by) {
        this.ticks = this.care = 0;
        this.d.showDown(false);
        this.d.setHealth(Math.max(this.d.getHealth(), this.d.getMaxHealth() * 0.4F));
        this.d.setInSittingPose(false);
        this.d.setOrderedToSit(false);
        this.d.act("shake");
        this.d.remember("nearly_lost");
        this.d.playSound(ModSounds.PURR.get(), 1.0F, this.d.getVoicePitch() * 0.9F);
        if (by != null) {
            by.sendOverlayMessage(Component.translatable("down.skyborne.up", this.d.getDisplayName()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            if (this.d.isOwnedBy(by)) this.d.addTrust(3);
        } else {
            this.d.goHomeAlone();
        }
    }

    void save(ValueOutput output) {
        output.putInt("Down", this.falling ? -1 : this.ticks);
    }

    void load(ValueInput input) {
        int n = input.getIntOr("Down", 0);
        this.falling = n < 0;
        this.ticks = Math.max(0, n);
        this.d.showDown(n != 0);
    }
}
