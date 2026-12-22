package dev.skyborne.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.skyborne.entity.BallEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/** The ball, turning over in the direction it's going. (The game's own thrown things always face you.) */
public class BallRenderer extends EntityRenderer<BallEntity, BallRenderer.State> {
    private static final float SIZE = 0.68F;
    private final ItemModelResolver items;

    public static class State extends ThrownItemRenderState {
        float heading, rolled;
    }

    public BallRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.items = context.getItemModelResolver();
        this.shadowRadius = 0.2F;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(BallEntity ball, State state, float partialTicks) {
        super.extractRenderState(ball, state, partialTicks);
        this.items.updateForNonLiving(state.item, ball.getItem(), ItemDisplayContext.NONE, ball);
        Vec3 v = ball.getDeltaMovement();
        if (v.horizontalDistanceSqr() > 1.0E-4) ball.heading = (float) Math.atan2(v.x, v.z);
        state.heading = ball.heading;
        state.rolled = (ball.tickCount + partialTicks) * 0.42F;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0, 0.2F, 0);
        poseStack.rotate(Axis.YP.rotation(state.heading));
        poseStack.rotate(Axis.XP.rotation(state.rolled));
        poseStack.scale(SIZE, SIZE, SIZE);
        state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }
}
