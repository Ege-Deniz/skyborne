package dev.skyborne.client;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.ElderEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** The Elder's body: geckolib/models/entity/dragon_elder.geo.json at four times the size, made by tools/gen_giants.py. */
public class ElderRenderer<R extends EntityRenderState & GeoRenderState> extends GeoEntityRenderer<ElderEntity, R> {
    private static final DataTicket<Float> PITCH = DataTicket.create("skyborne_elder_pitch", Float.class);
    private static final DataTicket<Float> BANK = DataTicket.create("skyborne_elder_bank", Float.class);

    public ElderRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragon_elder")));
        this.withScale(4.0F);
        this.withRenderLayer(AutoGlowingGeoLayer::new);
    }

    @Override
    public boolean shouldRender(ElderEntity elder, net.minecraft.client.renderer.culling.Frustum culler, double x, double y, double z, float partialTicks) {
        return !elder.isLight() && super.shouldRender(elder, culler, x, y, z, partialTicks); // CloudLight draws that
    }

    @Override
    protected AABB getBoundingBoxForCulling(ElderEntity entity, float partialTicks) {
        return super.getBoundingBoxForCulling(entity, partialTicks).inflate(46, 16, 46);
    }

    @Override
    public void extractRenderState(ElderEntity elder, R state, float partialTick) {
        super.extractRenderState(elder, state, partialTick);
        state.addGeckolibData(PITCH, elder.getXRot(partialTick));
        state.addGeckolibData(BANK, Mth.clamp(Mth.wrapDegrees(elder.getYRot() - elder.yRotO) * 60F, -14F, 14F));
    }

    @Override
    protected void applyRotations(RenderPassInfo<R> info, PoseStack poseStack, float nativeScale) {
        super.applyRotations(info, poseStack, nativeScale);
        poseStack.rotate(Axis.XP.rotationDegrees(-info.getOrDefaultGeckolibData(PITCH, 0F)));
        poseStack.rotate(Axis.ZP.rotationDegrees(-info.getOrDefaultGeckolibData(BANK, 0F)));
    }
}
