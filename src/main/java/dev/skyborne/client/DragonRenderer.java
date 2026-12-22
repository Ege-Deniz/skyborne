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
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.flight.FlightState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Draws each species with its own body: geckolib/models/entity/dragon_<species>.geo.json, animated by
 * geckolib/animations/entity/dragon_<species>.animation.json and skinned by textures/entity/dragon_<species>.png.
 * The matching _glowmask.png (eyes, lava seams, glowing spots...) is drawn at full brightness, so they shine at night.
 * In flight the whole body pitches with the dive and banks into turns (plus barrel rolls), on top of the wing animations.
 * All of these files come from tools/gen_dragons.py.
 */
public class DragonRenderer<R extends LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<DragonEntity, R> {
    private static final DataTicket<Float> PITCH = DataTicket.create("skyborne_pitch", Float.class);
    private static final DataTicket<Float> ROLL = DataTicket.create("skyborne_roll", Float.class);
    private static final DataTicket<Integer> SPECIES = DataTicket.create("skyborne_species", Integer.class);
    private static final DataTicket<Integer> COAT = DataTicket.create("skyborne_coat", Integer.class);
    private static final DataTicket<Boolean> STARLIT = DataTicket.create("skyborne_starlit", Boolean.class);
    private static final DataTicket<Float> GROWTH = DataTicket.create("skyborne_growth", Float.class);
    private static final DragonSpecies[] ALL = DragonSpecies.values();
    private static final String[] HEADS = {"head", "head2"};

    public DragonRenderer(EntityRendererProvider.Context context) {
        super(context, new SpeciesModel());
        this.withRenderLayer(AutoGlowingGeoLayer::new);
        this.withRenderLayer(StarLayer::new);
        this.shadowRadius = 1.4F;
    }

    /** Six bodies, six skins, six animation sets: picked by the species the render state carries. */
    private static class SpeciesModel extends DefaultedEntityGeoModel<DragonEntity> {
        private final Identifier[] models = new Identifier[ALL.length];
        private final Identifier[][] textures = new Identifier[ALL.length][Coat.COUNT];
        private final Identifier[] animations = new Identifier[ALL.length];

        SpeciesModel() {
            super(Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragon_nightglide"));
            for (DragonSpecies sp : ALL) {
                Identifier id = Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragon_" + sp.id);
                this.models[sp.ordinal()] = this.buildFormattedModelPath(id);
                for (int c = 0; c < Coat.COUNT; c++) {
                    this.textures[sp.ordinal()][c] = this.buildFormattedTexturePath(id.withSuffix(Coat.textureSuffix(sp, c)));
                }
                this.animations[sp.ordinal()] = this.buildFormattedAnimationPath(id);
            }
        }

        private static int species(GeoRenderState state) {
            return Math.floorMod(state.getOrDefaultGeckolibData(SPECIES, 0), ALL.length);
        }

        @Override
        public Identifier getModelResource(GeoRenderState state) {
            return this.models[species(state)];
        }

        @Override
        public Identifier getTextureResource(GeoRenderState state) {
            return this.textures[species(state)][Math.floorMod(state.getOrDefaultGeckolibData(COAT, 0), Coat.COUNT)];
        }

        @Override
        public Identifier getAnimationResource(DragonEntity dragon) {
            return this.animations[dragon.getSpecies().ordinal()];
        }
    }

    /** Constellations that shine through the skin of a dragon that has eaten a fallen star. */
    private static class StarLayer<R extends LivingEntityRenderState & GeoRenderState> extends AutoGlowingGeoLayer<DragonEntity, Void, R> {
        private static final Identifier[] STARS = new Identifier[ALL.length];

        static {
            for (DragonSpecies sp : ALL) {
                STARS[sp.ordinal()] = Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/dragon_" + sp.id + "_stars.png");
            }
        }

        StarLayer(GeoRenderer<DragonEntity, Void, R> renderer) {
            super(renderer);
        }

        @Override
        protected Identifier getTextureResource(R state) {
            return STARS[Math.floorMod(state.getOrDefaultGeckolibData(SPECIES, 0), ALL.length)];
        }

        @Override
        public void submitRenderTask(RenderPassInfo<R> info, SubmitNodeCollector collector) {
            if (info.getOrDefaultGeckolibData(STARLIT, false)) super.submitRenderTask(info, collector);
        }
    }

    /** Hatchlings are drawn small (GeckoLib leaves that to us) and grow a little every few seconds. */
    @Override
    public void scaleModelForRender(RenderPassInfo<R> info, float width, float height) {
        float age = info.renderState().ageScale;
        super.scaleModelForRender(info, width * age, height * age);
    }

    /** A young dragon is mostly head. It grows into it. */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<R> info, BoneSnapshots bones) {
        super.adjustModelBonesForRender(info, bones);
        float growth = info.getOrDefaultGeckolibData(GROWTH, 1F);
        if (growth >= 1F) return;
        float head = 1.5F - 0.45F * growth;
        for (String bone : HEADS) bones.ifPresent(bone, b -> b.setScale(head, head, head));
    }

    @Override
    public void extractRenderState(DragonEntity dragon, R state, float partialTick) {
        super.extractRenderState(dragon, state, partialTick);
        FlightState f = dragon.flight;
        state.addGeckolibData(SPECIES, dragon.getSpecies().ordinal());
        state.addGeckolibData(COAT, dragon.getCoat());
        state.addGeckolibData(STARLIT, dragon.isStarlit());
        state.addGeckolibData(GROWTH, dragon.getGrowth());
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
