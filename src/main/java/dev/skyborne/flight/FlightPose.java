package dev.skyborne.flight;

/** What the wings are doing. Synced so every player sees the same animation. */
public enum FlightPose {
    GROUNDED, FLAP, GLIDE, DIVE, HOVER, BRAKE, CLIMB;

    private static final FlightPose[] VALUES = values();

    public static FlightPose byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : GROUNDED;
    }
}
