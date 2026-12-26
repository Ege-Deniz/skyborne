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
    /** Taking off: which tick of it this is, or 0. And whether it had a run-up. */
    public int launch;
    public boolean running;
    /** Letting itself down onto the ground, wings open. */
    public boolean settling;
    /** How far it wants to lean, in degrees, right wing down. It knows before it has begun to turn. */
    public float lean;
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
    /** It's all going right: flow has been full and hasn't ebbed far since. Sprint spends it. */
    public boolean brim;
    /** The same thing as a feeling, 0 to 1, slow to come and go. The view, the wind and the vapour follow it. */
    public float bliss, blissO;
    /** The last thing worth doing, so that twice running counts for less. */
    public String stunt = "";
    public int stuntTimer;
    /** Ticks of vapour still to come off the wingtips after something worth seeing. */
    public int wake;
    /** Its answer to a stunt: ticks until it calls, how loud, and how long until it has anything more to say. */
    public int voiceIn, voiceRest;
    public float voiceLoud;
    public int snapRest;
    public int skimTicks;
    public int hardTurnTicks;
    public int nearMissCooldown;
    public boolean diving;

    /** The second of nothing at the top of a long climb. */
    public final QuietTop top = new QuietTop();

    /** Ticks since the last pose/flying message to the server. */
    public int syncTimer;
    public boolean sentFlying;
    public FlightPose sentPose = FlightPose.GROUNDED;

    // ---- a dragon nobody is riding: where its nose points, and when that was last true
    public float nose;
    public int noseAt;

    // ---- camera feel, read by the client camera hooks
    public float shake;
    public float fovKick;
    public float camDist = 4.0F, camDistO = 4.0F;

    // ---- visuals, every client
    public boolean wasFlying;
    public float bank, bankO, bankV;
    public float barrel, barrelO;
    public float visualPitch, visualPitchO;

    /** You just landed on a dragon that was already flying: carry its speed over and pull up into a swoop. */
    public void caughtMidair(double horizontal) {
        this.speed = Math.max(this.speed, Math.max(0.9, horizontal));
        this.momentum = Math.max(this.momentum, 0.5);
        this.pitchVel = -3.0F;
        this.launch = 0;
        this.settling = false;
        this.shake = 0.7F;
        this.fovKick = 0.8F;
    }

    public void tickTimers() {
        this.flowO = this.flow;
        if (this.surgeTicks > 0) this.surgeTicks--;
        if (this.stuntTimer > 0) this.stuntTimer--;
        if (this.wake > 0) this.wake--;
        if (this.voiceRest > 0) this.voiceRest--;
        if (this.snapRest > 0) this.snapRest--;
        if (this.flow > 0.995F) this.brim = true;
        else if (this.flow < 0.75F) this.brim = false;
        this.blissO = this.bliss;
        this.bliss += ((this.brim && this.flying ? 1.0F : 0.0F) - this.bliss) * 0.05F;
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
