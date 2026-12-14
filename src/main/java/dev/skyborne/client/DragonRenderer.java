package dev.skyborne.client;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightState;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Draws the dragon from assets/skyborne/geckolib/models/entity/dragon.geo.json, animated by
 * geckolib/animations/entity/dragon.animation.json. In flight the whole body pitches with the dive
 * and banks into turns (plus barrel rolls), on top of the wing animations.
 */
public class DragonRenderer<R extends LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<DragonEntity, R> {
    private static final DataTicket<Float> PITCH = DataTicket.create("skyborne_pitch", Float.class);
    private static final DataTicket<Float> ROLL = DataTicket.create("skyborne_roll", Float.class);

    public DragonRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<DragonEntity>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragon")));
        this.shadowRadius = 0.9F;
    }

    @Override
    public void extractRenderState(DragonEntity dragon, R state, float partialTick) {
        super.extractRenderState(dragon, state, partialTick);
        FlightState f = dragon.flight;
        state.addGeckolibData(PITCH, Mth.lerp(partialTick, f.visualPitchO, f.visualPitch));
        state.addGeckolibData(ROLL, Mth.lerp(partialTick, f.bankO, f.bank) + Mth.lerp(partialTick, f.barrelO, f.barrel));
    }

    @Override
    protected void applyRotations(RenderPassInfo<R> info, PoseStack poseStack, float nativeScale) {
        super.applyRotations(info, poseStack, nativeScale);
        float pitch = info.getOrDefaultGeckolibData(PITCH, 0F);
        float roll = info.getOrDefaultGeckolibData(ROLL, 0F);
        if (Math.abs(pitch) < 0.01F && Math.abs(roll) < 0.01F) return;
        // pivot around the middle of the body; the model faces -Z, so nose-down is a negative X turn
        // and right-wing-down (a right bank) is a negative Z turn
        poseStack.translate(0, 0.8, 0);
        poseStack.rotate(Axis.XP.rotationDegrees(-pitch * 0.8F));
        poseStack.rotate(Axis.ZP.rotationDegrees(-roll));
        poseStack.translate(0, -0.8, 0);
    }
}
