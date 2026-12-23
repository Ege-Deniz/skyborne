package dev.skyborne.client;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.TyrantEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** The Tyrant's body, made by tools/gen_giants.py. Cracks open in it as the fight goes on, and the plates over them come off. */
public class TyrantRenderer<R extends net.minecraft.client.renderer.entity.state.LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<TyrantEntity, R> {
    public static final float SCALE = 3.4F;
    private static final DataTicket<Float> PITCH = DataTicket.create("skyborne_tyrant_pitch", Float.class);
    private static final DataTicket<Float> BANK = DataTicket.create("skyborne_tyrant_bank", Float.class);
    private static final DataTicket<Float> LEAN_UP = DataTicket.create("skyborne_tyrant_lean_up", Float.class);
    private static final DataTicket<Float> LEAN_OVER = DataTicket.create("skyborne_tyrant_lean_over", Float.class);
    private static final DataTicket<Integer> CRACKS = DataTicket.create("skyborne_tyrant_cracks", Integer.class);
    private static final DataTicket<Integer> CHAINS = DataTicket.create("skyborne_tyrant_chains", Integer.class);
    /** Which plates are gone once it is this badly cracked; they are bones in the model, so they can simply be put away. */
    private static final String[][] LOOSE = {{"plate_a"}, {"plate_b", "plate_c"}, {"plate_d", "plate_e"}};

    public TyrantRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "tyrant")));
        this.withScale(SCALE);
        this.withRenderLayer(AutoGlowingGeoLayer::new);
        this.withRenderLayer(CrackLayer::new);
    }

    /** Light through the cracks: three skins, each with more of it than the last, and a fourth for when it has been let go. */
    private static class CrackLayer<R extends EntityRenderState & GeoRenderState> extends AutoGlowingGeoLayer<TyrantEntity, Void, R> {
        private static final Identifier[] SKINS = new Identifier[4];

        static {
            for (int i = 0; i < 4; i++) SKINS[i] = Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/tyrant_cracks" + (i + 1) + ".png");
        }

        CrackLayer(GeoRenderer<TyrantEntity, Void, R> renderer) {
            super(renderer);
        }

        @Override
        protected Identifier getTextureResource(R state) {
            return SKINS[state.getOrDefaultGeckolibData(CHAINS, 3) <= 0 ? 3 : Mth.clamp(state.getOrDefaultGeckolibData(CRACKS, 1), 1, 3) - 1];
        }

        @Override
        public void submitRenderTask(RenderPassInfo<R> info, SubmitNodeCollector collector) {
            if (info.getOrDefaultGeckolibData(CRACKS, 0) > 0) super.submitRenderTask(info, collector);
        }
    }

    @Override
    protected AABB getBoundingBoxForCulling(TyrantEntity entity, float partialTicks) {
        return super.getBoundingBoxForCulling(entity, partialTicks).inflate(30, 14, 30);
    }

    @Override
    public void extractRenderState(TyrantEntity tyrant, R state, float partialTick) {
        super.extractRenderState(tyrant, state, partialTick);
        state.addGeckolibData(PITCH, tyrant.getXRot(partialTick));
        state.addGeckolibData(BANK, Mth.clamp(Mth.wrapDegrees(tyrant.getYRot() - tyrant.yRotO) * 8F, -26F, 26F));
        state.addGeckolibData(LEAN_UP, tyrant.leanUp(partialTick));
        state.addGeckolibData(LEAN_OVER, tyrant.leanOver(partialTick));
        state.addGeckolibData(CRACKS, tyrant.cracks());
        state.addGeckolibData(CHAINS, tyrant.chains());
        state.hasRedOverlay = false;
    }

    @Override
    public void adjustModelBonesForRender(RenderPassInfo<R> info, BoneSnapshots bones) {
        super.adjustModelBonesForRender(info, bones);
        int cracks = info.getOrDefaultGeckolibData(CRACKS, 0), chains = info.getOrDefaultGeckolibData(CHAINS, 3);
        for (int i = 0; i < Math.min(cracks, LOOSE.length); i++) for (String plate : LOOSE[i]) bones.ifPresent(plate, b -> b.setScale(0, 0, 0));
        for (int i = chains; i < 3; i++) bones.ifPresent("chain" + (i + 1), b -> b.setScale(0, 0, 0));
        if (chains <= 0) bones.ifPresent("collar", b -> b.setScale(0, 0, 0));
    }

    @Override
    protected void applyRotations(RenderPassInfo<R> info, PoseStack poseStack, float nativeScale) {
        super.applyRotations(info, poseStack, nativeScale);
        poseStack.rotate(Axis.XP.rotationDegrees(info.getOrDefaultGeckolibData(LEAN_UP, 0F)));
        poseStack.rotate(Axis.ZP.rotationDegrees(info.getOrDefaultGeckolibData(LEAN_OVER, 0F)));
        poseStack.translate(0, 3, 0);
        poseStack.rotate(Axis.XP.rotationDegrees(-info.getOrDefaultGeckolibData(PITCH, 0F) * 0.7F));
        poseStack.rotate(Axis.ZP.rotationDegrees(-info.getOrDefaultGeckolibData(BANK, 0F)));
        poseStack.translate(0, -3, 0);
    }
}
