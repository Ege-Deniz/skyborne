package dev.skyborne.mixin;

import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.skyborne.client.Chase;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** There's an event to turn the camera and one to back it off, and none to move it any other way. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow
    private @Nullable Entity entity;
    @Shadow
    private Vec3 position;
    @Shadow
    @Final
    private Quaternionf rotation;
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 position);

    /** If the game has moved things about, the camera goes back to being the game's own: hence require = 0. */
    @Inject(method = "alignWithEntity", at = @At("TAIL"), require = 0)
    private void skyborne$swing(float partialTick, CallbackInfo ci) {
        if (this.entity == null) return;
        Vec3 to = Chase.place(this.entity, this.position, this.rotation, this.detached, Minecraft.getInstance().options.getCameraType().isMirrored(), partialTick);
        if (to != null) this.setPosition(to);
    }
}
