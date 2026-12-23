package dev.skyborne.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The weather has a top. It rains out of the clouds, so above them it doesn't rain: not on you, not on the isles, and nobody
 * holds a wing over you up there. The rest of it, what you see and hear, is in OverTheWeather.
 */
public final class WeatherTop {
    /** From the underside of a cloud to its top. */
    public static final double THICK = 4;

    private WeatherTop() {}

    /** The underside of the clouds here. Only the Overworld has weather to be above of. */
    public static float deck(Level level, Vec3 at) {
        return level.environmentAttributes().getValue(EnvironmentAttributes.CLOUD_HEIGHT, at);
    }

    public static boolean above(Level level, BlockPos pos) {
        return pos.getY() > 100 && level.dimension() == Level.OVERWORLD && pos.getY() >= deck(level, Vec3.atCenterOf(pos)) + THICK;
    }
}
