package dev.skyborne.client;

import dev.skyborne.entity.DragonEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/** The rush of air while you fly, louder and higher the faster you go. */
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

    @Override
    public void tick() {
        if (this.dragon.isRemoved() || !this.dragon.isFlyingNow() || !this.dragon.isLocallySteered()) {
            this.stop();
            return;
        }
        double s = this.dragon.flight.speed;
        float target = (float) Math.min(1.0, Math.max(0, (s - 0.4) / 1.6));
        this.volume += (target - this.volume) * 0.15F;
        this.pitch = 0.7F + (float) Math.min(0.8, s * 0.3);
    }
}
