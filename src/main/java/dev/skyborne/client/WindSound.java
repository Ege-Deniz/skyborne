package dev.skyborne.client;

import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightState;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * The rush of air while you fly: next to nothing at a glide, a roar at the bottom of a dive, and it dies away when you land.
 * When everything is going right it lifts a little, like a note being held.
 */
public class WindSound extends AbstractTickableSoundInstance {
    private final DragonEntity dragon;

    public WindSound(DragonEntity dragon) {
        super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, RandomSource.create());
        this.dragon = dragon;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0F;
        this.relative = true;
    }

    /** It comes up out of nothing, and the game doesn't start sounds that are silent unless they say that's all right. */
    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (this.dragon.isRemoved() || !this.dragon.isLocallySteered()) {
            this.stop();
            return;
        }
        FlightState f = this.dragon.flight;
        boolean flying = this.dragon.isFlyingNow();
        double s = f.speed;
        float rush = flying && !this.dragon.isInWater() ? (float) Math.pow(Mth.clamp((s - 0.4) / 2.4, 0.0, 1.0), 1.3) : 0.0F;
        if (this.dragon.getXRot() > 35) rush *= 1.2F;
        this.volume += (Math.min(1.0F, rush * 0.9F) - this.volume) * (flying ? 0.12F : 0.2F);
        if (f.top.hanging()) this.volume *= 0.78F; // not a breath of it
        this.pitch = 0.7F + (float) Math.min(0.75, s * 0.24) + f.bliss * 0.08F;
        if (!flying && this.volume < 0.01F) this.stop();
    }
}
