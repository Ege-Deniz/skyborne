package dev.skyborne.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.skyborne.world.WeatherTop;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The screen asks for itself where it rains: for the streaks, the drops on the ground and the sound of them. */
@Mixin(ClientLevel.class)
abstract class DryAboveClientMixin {
    @ModifyReturnValue(method = "getPrecipitationAt", at = @At("RETURN"), require = 0)
    private Biome.Precipitation skyborne$dryAbove(Biome.Precipitation falls, BlockPos pos) {
        return falls != Biome.Precipitation.NONE && WeatherTop.above((Level) (Object) this, pos) ? Biome.Precipitation.NONE : falls;
    }
}
