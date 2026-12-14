package dev.skyborne.flight;

/**
 * What the rider is asking the dragon to do this tick.
 *
 * @param forward  W = 1, S = -1 (S flares the wings as an air brake)
 * @param strafe   A = 1, D = -1 (banks the dragon into a turn)
 * @param jump     Space: climb with strong wingbeats, or take off from the ground
 * @param sprint   Sprint key: tuck into a power dive when nose-down, or a burst wingbeat when level
 * @param descend  Sneak: point the nose down and drop; on the ground it dismounts as usual
 */
public record FlightInput(float forward, float strafe, boolean jump, boolean sprint, boolean descend) {
    public static final FlightInput NONE = new FlightInput(0, 0, false, false, false);

    /**
     * Written by the client every tick for the dragon the local player is steering.
     * Flight is simulated on the rider's own client (like vanilla horses and boats), so only the client reads this.
     */
    public static volatile FlightInput local = NONE;

    /** A double-tapped A or D asks for a barrel roll: -1 right, 1 left, 0 none. Consumed by the physics. */
    public static volatile int pendingBarrelRoll = 0;
}
