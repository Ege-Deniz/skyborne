package dev.skyborne.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.skyborne.world.WeatherTop;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** It doesn't rain or snow above the clouds. If another mod has rewritten this there's nothing to find, and it rains as ever. */
@Mixin(Level.class)
abstract class DryAboveMixin {
    @ModifyReturnValue(method = "precipitationAt", at = @At("RETURN"), require = 0)
    private Biome.Precipitation skyborne$dryAbove(Biome.Precipitation falls, BlockPos pos) {
        return falls != Biome.Precipitation.NONE && WeatherTop.above((Level) (Object) this, pos) ? Biome.Precipitation.NONE : falls;
    }
}
