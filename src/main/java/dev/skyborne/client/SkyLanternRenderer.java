package dev.skyborne.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.SkyLanternEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A paper box that is wider at the top than at the bottom, lit from inside, with a little of its light on the air around it. */
public class SkyLanternRenderer extends EntityRenderer<SkyLanternEntity, SkyLanternRenderer.State> {
    private static final Identifier PAPER = Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/sky_lantern.png");
    private static final Identifier GLOW = Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/sky_lantern_glow.png");
    /** Height, and half the width at that height. */
    private static final float[][] RINGS = {{0F, 0.27F}, {0.78F, 0.41F}, {1.0F, 0.30F}};

    public static class State extends EntityRenderState {
        int color;
        float tilt, turn, light, sway;
        double towards;
    }

    public SkyLanternRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(SkyLanternEntity e, State state, float partialTicks) {
        super.extractRenderState(e, state, partialTicks);
        float age = e.age(partialTicks), t = e.tickCount + partialTicks;
        state.color = e.getColor();
        state.tilt = Mth.lerp(partialTicks, e.tiltO, e.tilt);
        Vec3 v = e.getDeltaMovement();
        state.towards = Math.atan2(v.x, v.z);
        state.turn = e.getId() * 47F + t * 0.35F;
        state.sway = Mth.sin(t * 0.05F + e.getId()) * 3F;
        // catches, burns, and goes down to an ember at the end
        float flicker = 0.93F + 0.05F * Mth.sin(t * 0.61F + e.getId()) + 0.03F * Mth.sin(t * 1.7F);
        state.light = Math.min(1, t / 24F) * Mth.clamp((1 - age) * 7F, 0F, 1F) * flicker;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, poseStack, collector, camera);
        if (state.light <= 0.01F) return;
        int r = state.color >> 16 & 255, g = state.color >> 8 & 255, b = state.color & 255;
        float l = 0.3F + 0.7F * state.light;
        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotation((float) state.towards));
        poseStack.rotate(Axis.XP.rotationDegrees(state.tilt * 38F + state.sway));
        poseStack.rotate(Axis.YP.rotationDegrees(state.turn));
        int cr = (int) (r * l), cg = (int) (g * l), cb = (int) (b * l);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(PAPER), (pose, buffer) -> {
            for (int side = 0; side < 4; side++) {
                float sx = side == 0 ? 1 : side == 2 ? -1 : 0, sz = side == 1 ? 1 : side == 3 ? -1 : 0;
                float ax = -sz, az = sx; // along the face
                for (int i = 0; i + 1 < RINGS.length; i++) {
                    float y0 = RINGS[i][0], w0 = RINGS[i][1], y1 = RINGS[i + 1][0], w1 = RINGS[i + 1][1];
                    float v0 = 1 - y0, v1 = 1 - y1;
                    vertex(buffer, pose, sx * w0 - ax * w0, y0, sz * w0 - az * w0, 0, v0, sx, sz, cr, cg, cb);
                    vertex(buffer, pose, sx * w0 + ax * w0, y0, sz * w0 + az * w0, 0.5F, v0, sx, sz, cr, cg, cb);
                    vertex(buffer, pose, sx * w1 + ax * w1, y1, sz * w1 + az * w1, 0.5F, v1, sx, sz, cr, cg, cb);
                    vertex(buffer, pose, sx * w1 - ax * w1, y1, sz * w1 - az * w1, 0, v1, sx, sz, cr, cg, cb);
                }
            }
            float w = RINGS[2][1];
            vertex(buffer, pose, -w, 1, -w, 0.5F, 0, 0, 0, cr, cg, cb);
            vertex(buffer, pose, -w, 1, w, 0.5F, 0.5F, 0, 0, cr, cg, cb);
            vertex(buffer, pose, w, 1, w, 1, 0.5F, 0, 0, cr, cg, cb);
            vertex(buffer, pose, w, 1, -w, 1, 0, 0, 0, cr, cg, cb);
        });
        poseStack.popPose();

        // the light it throws on the air
        poseStack.pushPose();
        poseStack.translate(0, 0.42, 0);
        poseStack.rotate(camera.orientation);
        float size = 1.5F + 0.2F * state.light, dim = 0.42F * state.light;
        int faint = (int) (255 * dim);
        collector.submitCustomGeometry(poseStack, RenderTypes.eyes(GLOW), (pose, buffer) -> {
            vertex(buffer, pose, -size, -size, 0, 0, 1, 0, 1, r, g, b, faint);
            vertex(buffer, pose, size, -size, 0, 1, 1, 0, 1, r, g, b, faint);
            vertex(buffer, pose, size, size, 0, 1, 0, 0, 1, r, g, b, faint);
            vertex(buffer, pose, -size, size, 0, 0, 0, 0, 1, r, g, b, faint);
        });
        poseStack.popPose();
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, float nx, float nz, int r, int g, int b) {
        vertex(out, pose, x, y, z, u, v, nx, nz, r, g, b, 255);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v, float nx, float nz, int r, int g, int b, int a) {
        out.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, nx, nx == 0 && nz == 0 ? 1 : 0, nz);
    }
}
