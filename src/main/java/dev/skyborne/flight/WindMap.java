package dev.skyborne.flight;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;

/**
 * Wind features near the local player: gale rings and lit updraft vents.
 * Their block entities add themselves here while they tick on the client, and the flight physics looks them up,
 * which is far cheaper than scanning blocks around a dragon moving at 50 blocks a second.
 */
public final class WindMap {
    public static final Set<BlockPos> RINGS = ConcurrentHashMap.newKeySet();
    public static final Set<BlockPos> VENTS = ConcurrentHashMap.newKeySet();

    /** How high a vent's thermal column reaches. */
    public static final int VENT_HEIGHT = 40;
    /** How close to a ring's centre counts as flying through it. */
    public static final double RING_RADIUS = 3.2;

    private WindMap() {}
}
