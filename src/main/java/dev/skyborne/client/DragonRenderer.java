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
import dev.skyborne.entity.DragonSpecies;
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
    private static final DataTicket<Integer> SPECIES = DataTicket.create("skyborne_species", Integer.class);
    private static final Identifier[] TEXTURES = new Identifier[DragonSpecies.values().length];
    static {
        for (DragonSpecies sp : DragonSpecies.values()) {
            TEXTURES[sp.ordinal()] = Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/dragon_" + sp.id + ".png");
        }
    }

    public DragonRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<DragonEntity>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragon")) {
            // one model, six skins: pick the species' texture
            @Override
            public Identifier getTextureResource(GeoRenderState state) {
                return TEXTURES[Math.floorMod(state.getOrDefaultGeckolibData(SPECIES, 0), TEXTURES.length)];
            }
        });
        this.shadowRadius = 0.9F;
    }

    @Override
    public void extractRenderState(DragonEntity dragon, R state, float partialTick) {
        super.extractRenderState(dragon, state, partialTick);
        FlightState f = dragon.flight;
        state.addGeckolibData(SPECIES, dragon.getSpecies().ordinal());
        state.addGeckolibData(PITCH, Mth.lerp(partialTick, f.visualPitchO, f.visualPitch));
        state.addGeckolibData(ROLL, Mth.lerp(partialTick, f.bankO, f.bank) + Mth.lerp(partialTick, f.barrelO, f.barrel));
    }

    @Override
    public void scaleModelForRender(RenderPassInfo<R> info, float widthScale, float heightScale) {
        float s = DragonSpecies.byId(info.getOrDefaultGeckolibData(SPECIES, 0)).scale;
        super.scaleModelForRender(info, widthScale * s, heightScale * s);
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
