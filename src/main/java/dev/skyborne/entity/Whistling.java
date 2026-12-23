package dev.skyborne.entity;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Oren doesn't say much. But on a clear night, when he thinks nobody's listening, he whistles three notes, and then he stands
 * there and looks up. He has never said why, and neither does anything else: see {@link dev.skyborne.world.ThreeNotes}.
 */
public final class Whistling {
    /** As a note block counts them. The notes that come out of his mouth are the colours they'd be over one, too. */
    private static final int[] NOTES = {6, 13, 11};
    private static final int APART = 15, LOOKS_UP = 3 * APART + 6, OVER = LOOKS_UP + 130;
    private static final int REST = 20 * 170;

    private final HavenFolkEntity me;
    private int at = -1, rest;

    Whistling(HavenFolkEntity me) {
        this.me = me;
    }

    /** Server, every tick. */
    void tick(ServerLevel level) {
        if (this.at < 0) {
            if (this.rest > 0) this.rest--;
            else if ((this.me.tickCount + this.me.getId()) % 200 == 0 && this.me.getRandom().nextInt(4) == 0 && level.isDarkOutside() && !level.isRaining()
                    && level.canSeeSky(this.me.blockPosition().above()) && level.getNearestPlayer(this.me, 20) != null) this.at = 0;
            return;
        }
        if (this.me.isTalking() || this.me.isPassenger()) { // somebody wants something. He wasn't doing anything
            this.stop();
            return;
        }
        this.me.getNavigation().stop();
        if (this.at % APART == 0 && this.at / APART < NOTES.length) this.note(level, NOTES[this.at / APART]);
        if (this.at >= LOOKS_UP) {
            Vec3 up = this.me.getEyePosition().add(Vec3.directionFromRotation(0, this.me.yBodyRot).scale(20)).add(0, 26, 0);
            this.me.getLookControl().setLookAt(up.x, up.y, up.z, 5F, 60F);
        }
        // and whoever you came with has heard that one before
        if (this.at == LOOKS_UP + 10 && level.getNearestPlayer(this.me, 24) instanceof ServerPlayer p) {
            for (DragonEntity d : level.getEntitiesOfClass(DragonEntity.class, this.me.getBoundingBox().inflate(24), d -> d.isOwnedBy(p) && d.onGround())) {
                d.sitFor(d.getEyePosition().add(Vec3.directionFromRotation(0, d.yBodyRot).scale(20)).add(0, 26, 0), p);
                break;
            }
        }
        if (++this.at > OVER) this.stop();
    }

    private void stop() {
        this.at = -1;
        this.rest = REST + this.me.getRandom().nextInt(REST);
    }

    private void note(ServerLevel level, int n) {
        Vec3 mouth = this.me.getEyePosition().add(Vec3.directionFromRotation(0, this.me.yHeadRot).scale(0.4));
        level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.NOTE_BLOCK_FLUTE, SoundSource.NEUTRAL, 0.9F, (float) Math.pow(2, (n - 12) / 12.0));
        level.sendParticles(ParticleTypes.NOTE, mouth.x, mouth.y + 0.3, mouth.z, 0, n / 24.0, 0, 0, 1);
    }

    /** For testing: whoever is nearest and called Oren, now, whatever the sky is doing. */
    public static boolean tryOut(ServerLevel level, ServerPlayer p) {
        HavenFolkEntity best = null;
        for (HavenFolkEntity f : level.getEntitiesOfClass(HavenFolkEntity.class, p.getBoundingBox().inflate(80), f -> f.who() == HavenFolkEntity.Who.OREN && !f.isPassenger())) {
            if (best == null || f.distanceToSqr(p) < best.distanceToSqr(p)) best = f;
        }
        if (best == null) return false;
        best.whistling().at = 0;
        return true;
    }
}
