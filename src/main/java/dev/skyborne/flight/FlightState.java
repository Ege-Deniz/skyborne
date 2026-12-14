package dev.skyborne.flight;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;

/**
 * Per-dragon flight state. The rider's client owns most of it (it runs the physics);
 * the visual fields (bank, pitch smoothing) are kept on every client.
 */
public final class FlightState {
    // ---- simulated by the rider's client
    public boolean flying;
    public FlightPose pose = FlightPose.GROUNDED;
    /** Stamina in "wing-minutes"; capacity grows with a better aerie and a good night's sleep. */
    public float stamina = 1.0F;
    public float flapPhase;
    public int burstCooldown;
    public int barrelTicks;
    public int barrelDir;
    public boolean jumpWas;
    public boolean sprintWas;
    public boolean sonic;
    public int ringChain;
    public int ringChainTimer;
    public float thermal;
    public double speed;
    public final Map<BlockPos, Integer> ringCooldowns = new HashMap<>();
    /** Ticks since the last pose/flying message to the server. */
    public int syncTimer;
    public boolean sentFlying;
    public FlightPose sentPose = FlightPose.GROUNDED;

    // ---- camera feel, read by the client camera hooks
    public float shake;
    public float fovKick;

    // ---- visuals, every client
    public float bank, bankO;
    public float barrel, barrelO;
    public float visualPitch, visualPitchO;

    public void tickTimers() {
        if (this.burstCooldown > 0) this.burstCooldown--;
        if (this.ringChainTimer > 0 && --this.ringChainTimer == 0) this.ringChain = 0;
        this.shake *= 0.86F;
        this.fovKick *= 0.9F;
        if (!this.ringCooldowns.isEmpty()) {
            this.ringCooldowns.replaceAll((pos, t) -> t - 1);
            this.ringCooldowns.values().removeIf(t -> t <= 0);
        }
    }
}
