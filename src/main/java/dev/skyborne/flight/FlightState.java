package dev.skyborne.flight;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;

/**
 * Per-dragon flight state. The rider's client owns most of it (it runs the flight model);
 * the visual fields (bank, pitch smoothing) are kept on every client.
 */
public final class FlightState {
    // ---- simulated by the rider's client
    public boolean flying;
    public FlightPose pose = FlightPose.GROUNDED;
    /** Boost fuel. Cruising is free; holding sprint burns it. A better aerie and a good night's sleep give more. */
    public float stamina = 1.0F;
    /** Steering springs: how fast the nose is currently swinging, in degrees per tick. */
    public float yawVel, pitchVel;
    /** Airspeed the dragon is settling toward its target at (blocks per tick). */
    public double speed;
    /** Speed banked from diving; climbing spends it. Lets a dive carry you through a long swoop. */
    public double momentum;
    public boolean boosting;
    public int surgeTicks;
    /** How long it has been going up something it flew into. */
    public int wallTicks;
    /** And which way it goes along it when there's no going up: 1 left, -1 right, 0 straight up. */
    public int wallSide;
    /** Species skills on the rider's side: Winter's Wake (free stamina), Storm Blink (the dash), Magma Quake (the drop). */
    public int frostTicks, blinkTicks, slamTicks, liftTicks;
    /** Being in the world: underwater (Tidewyrm), above the cloud deck, flying with a wild flock. */
    public boolean underwaterWas, aboveCloudsWas;
    public int flockTicks;
    public int barrelTicks;
    public int barrelDir;
    public boolean jumpWas;
    public boolean sprintWas;
    public boolean sonic;
    public int ringChain;
    public int ringChainTimer;
    public float thermal;
    public final Map<BlockPos, Integer> ringCooldowns = new HashMap<>();

    // ---- flow: earned by flying well, makes the dragon faster, and when full unlocks a Surge
    public float flow, flowO;
    public String stunt = "";
    public int stuntTimer;
    public int combo;
    public int comboTimer;
    public int skimTicks;
    public int hardTurnTicks;
    public int nearMissCooldown;
    public boolean diving;

    /** Ticks since the last pose/flying message to the server. */
    public int syncTimer;
    public boolean sentFlying;
    public FlightPose sentPose = FlightPose.GROUNDED;

    // ---- camera feel, read by the client camera hooks
    public float shake;
    public float fovKick;
    public float camDist = 4.0F, camDistO = 4.0F;

    // ---- visuals, every client
    public boolean wasFlying;
    public float bank, bankO;
    public float barrel, barrelO;
    public float visualPitch, visualPitchO;

    /** You just landed on a dragon that was already flying: carry its speed over and pull up into a swoop. */
    public void caughtMidair(double horizontal) {
        this.speed = Math.max(this.speed, Math.max(0.9, horizontal));
        this.momentum = Math.max(this.momentum, 0.5);
        this.pitchVel = -3.0F;
        this.shake = 0.7F;
        this.fovKick = 0.8F;
    }

    public void tickTimers() {
        this.flowO = this.flow;
        if (this.surgeTicks > 0) this.surgeTicks--;
        if (this.stuntTimer > 0) this.stuntTimer--;
        if (this.comboTimer > 0 && --this.comboTimer == 0) this.combo = 0;
        if (this.nearMissCooldown > 0) this.nearMissCooldown--;
        if (this.ringChainTimer > 0 && --this.ringChainTimer == 0) this.ringChain = 0;
        this.shake *= 0.86F;
        this.fovKick *= 0.9F;
        if (!this.ringCooldowns.isEmpty()) {
            this.ringCooldowns.replaceAll((pos, t) -> t - 1);
            this.ringCooldowns.values().removeIf(t -> t <= 0);
        }
    }
}
