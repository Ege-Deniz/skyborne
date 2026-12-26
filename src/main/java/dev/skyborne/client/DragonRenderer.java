package dev.skyborne.client;

import com.geckolib.constant.DataTickets;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.geckolib.renderer.layer.builtin.BlockAndItemGeoLayer;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.geckolib.util.RenderUtil;
import com.mojang.blaze3d.vertex.PoseStack;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.DragonSpecies;
import dev.skyborne.flight.FlightState;
import dev.skyborne.flight.Limber;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Draws each species with its own body: geckolib/models/entity/dragon_<species>.geo.json, animated by
 * geckolib/animations/entity/dragon_<species>.animation.json and skinned by textures/entity/dragon_<species>.png.
 * The matching _glowmask.png (eyes, lava seams, glowing spots...) is drawn at full brightness, so they shine at night.
 * What a dragon wears is drawn over that as separate skins on the same body: dyed cloth, saddle, bags, or a trapper's ropes.
 * In flight the whole body pitches with the dive and banks into turns (plus barrel rolls), on top of the wing animations, and all of
 * it has weight (see {@link Limber} for the working out, and {@link Bones} for where it goes on the model). On the ground it stands
 * the way the ground lies and looks at you, and in the air beside you it glances across now and then.
 * All of these files come from tools/gen_dragons.py.
 */
public class DragonRenderer<R extends LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<DragonEntity, R> {
    private static final DataTicket<Float> PITCH = DataTicket.create("skyborne_pitch", Float.class);
    private static final DataTicket<Float> ROLL = DataTicket.create("skyborne_roll", Float.class);
    private static final DataTicket<Integer> SPECIES = DataTicket.create("skyborne_species", Integer.class);
    private static final DataTicket<Integer> COAT = DataTicket.create("skyborne_coat", Integer.class);
    private static final DataTicket<Identifier> MARKED = DataTicket.create("skyborne_marked", Identifier.class);
    private static final DataTicket<Boolean> STARLIT = DataTicket.create("skyborne_starlit", Boolean.class);
    private static final DataTicket<Float> GROWTH = DataTicket.create("skyborne_growth", Float.class);
    private static final DataTicket<Integer> CLOTH = DataTicket.create("skyborne_cloth", Integer.class);
    private static final DataTicket<Boolean> SADDLED = DataTicket.create("skyborne_saddled", Boolean.class);
    private static final DataTicket<Boolean> BAGS = DataTicket.create("skyborne_bags", Boolean.class);
    private static final DataTicket<Boolean> GARLAND = DataTicket.create("skyborne_garland", Boolean.class);
    private static final DataTicket<Boolean> BURIED = DataTicket.create("skyborne_buried", Boolean.class);
    private static final DataTicket<Boolean> ROPED = DataTicket.create("skyborne_roped", Boolean.class);
    /** How far the head is turned to look at something, in radians, and how much of the head that leaves for flying with. */
    private static final DataTicket<Float> LOOK_YAW = DataTicket.create("skyborne_look_yaw", Float.class);
    private static final DataTicket<Float> LOOK_PITCH = DataTicket.create("skyborne_look_pitch", Float.class);
    private static final DataTicket<Float> AHEAD = DataTicket.create("skyborne_ahead", Float.class);
    private static final DataTicket<Limber.Shape> SHAPE = DataTicket.create("skyborne_shape", Limber.Shape.class);
    private static final DataTicket<Float> SIZE = DataTicket.create("skyborne_size", Float.class);
    /** Somewhere to write down how the animation moved the body, if there's anybody sitting on it. */
    private static final DataTicket<float[]> HEAVE = DataTicket.create("skyborne_heave", float[].class);
    /** Standing square on level ground, for the ones in books. */
    private static final Limber.Shape STILL = new Limber.Shape();
    private static final DragonSpecies[] ALL = DragonSpecies.values();
    private static final String[] HEADS = {"head", "head2"};
    /** How many bones share the turn of the head; a Twinstorm has a neck for each head, not one long one. */
    private static final int[] NECK_BONES = {2, 1, 3, 3, 1, 1, 1, 3, 1};

    private static final SpeciesModel MODEL = new SpeciesModel();

    public DragonRenderer(EntityRendererProvider.Context context) {
        super(context, MODEL);
        this.withRenderLayer(r -> new WornLayer<>(r, "cloth", SADDLED));
        this.withRenderLayer(r -> new WornLayer<>(r, "tack", SADDLED));
        this.withRenderLayer(r -> new WornLayer<>(r, "bags", BAGS));
        this.withRenderLayer(r -> new WornLayer<>(r, "garland", GARLAND));
        this.withRenderLayer(r -> new WornLayer<>(r, "ropes", ROPED));
        this.withRenderLayer(GlowLayer::new);
        this.withRenderLayer(r -> new MouthLayer<>(context, r));
        this.withRenderLayer(StarLayer::new);
        this.shadowRadius = 1.4F;
    }

    /** Something hiding under the sand shouldn't be given away by its own shadow. */
    @Override
    protected float getShadowRadius(R state) {
        return state.getOrDefaultGeckolibData(BURIED, false) ? 0F : super.getShadowRadius(state);
    }

    /** Nine bodies, nine sets of skins, nine animation sets: picked by the species the render state carries. */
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
            Identifier marked = state.getOrDefaultGeckolibData(MARKED, (Identifier) null);
            return marked != null ? marked : this.plain(state);
        }

        /** Its coat, without its markings: the glow that goes with it is filed under this one. */
        Identifier plain(GeoRenderState state) {
            return this.textures[species(state)][Math.floorMod(state.getOrDefaultGeckolibData(COAT, 0), Coat.COUNT)];
        }

        @Override
        public Identifier getAnimationResource(DragonEntity dragon) {
            return this.animations[dragon.getSpecies().ordinal()];
        }
    }

    /** Something it wears, painted on the same body and only drawn while it has it on. The cloth is grey and takes the dye's colour. */
    private static class WornLayer<R extends LivingEntityRenderState & GeoRenderState> extends TextureLayerGeoLayer<DragonEntity, Void, R> {
        private final Identifier[] textures = new Identifier[ALL.length];
        private final DataTicket<Boolean> worn;
        private final boolean dyed;

        WornLayer(GeoRenderer<DragonEntity, Void, R> renderer, String what, DataTicket<Boolean> worn) {
            super(renderer, Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/dragon_nightglide_" + what + ".png"));
            this.worn = worn;
            this.dyed = what.equals("cloth");
            for (DragonSpecies sp : ALL) {
                this.textures[sp.ordinal()] = Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/dragon_" + sp.id + "_" + what + ".png");
            }
        }

        @Override
        protected Identifier getTextureResource(R state) {
            return this.textures[Math.floorMod(state.getOrDefaultGeckolibData(SPECIES, 0), ALL.length)];
        }

        @Override
        public void submitRenderTask(RenderPassInfo<R> info, SubmitNodeCollector collector) {
            if (!info.getOrDefaultGeckolibData(this.worn, false)) return;
            if (!this.dyed) {
                super.submitRenderTask(info, collector);
                return;
            }
            int before = info.renderColor();
            info.renderState().addGeckolibData(DataTickets.RENDER_COLOR, before & 0xFF000000 | info.getOrDefaultGeckolibData(CLOTH, DragonEntity.PLAIN_CLOTH));
            super.submitRenderTask(info, collector);
            info.renderState().addGeckolibData(DataTickets.RENDER_COLOR, before);
        }
    }

    /** Whatever it has in its mouth, held at the front of the jaw. It's a ball. */
    private static class MouthLayer<R extends LivingEntityRenderState & GeoRenderState> extends BlockAndItemGeoLayer<DragonEntity, Void, R> {
        /** How far in front of the jaw's hinge, and above it, each of them holds things, in model pixels. */
        private static final float[] REACH = {7.6F, 9.2F, 9.2F, 8F, 7.6F, 4.4F, 5.6F, 9.2F, 4.2F}, LIFT = {1.2F, 1.8F, 1.2F, 0.6F, 1.4F, 1.4F, 1.2F, 0.6F, 1.2F};

        MouthLayer(EntityRendererProvider.Context context, GeoRenderer<DragonEntity, Void, R> renderer) {
            super(context, renderer);
        }

        @Override
        protected List<RenderData> getRelevantBones(DragonEntity dragon, Void unused, R state, float partialTick) {
            ItemStack held = dragon.getItemBySlot(EquipmentSlot.MAINHAND);
            if (held.isEmpty()) return List.of();
            return List.of(RenderData.item("jaw", ItemDisplayContext.NONE, RenderUtil.createRenderStateForItem(held, this.itemModelResolver, ItemDisplayContext.NONE, dragon)));
        }

        @Override
        public void addRenderData(DragonEntity dragon, Void unused, R state, float partialTick) {
            state.addGeckolibData(CONTENTS, this.getRelevantBones(dragon, unused, state, partialTick));
        }

        @Override
        protected void submitItemStackRender(PoseStack poseStack, GeoBone bone, ItemStackRenderState item, ItemDisplayContext display, R state, SubmitNodeCollector collector, int light) {
            int sp = Math.floorMod(state.getOrDefaultGeckolibData(SPECIES, 0), ALL.length);
            // the ball stays the size it is, whoever is carrying it: a mouthful for a big one, and most of a hatchling
            float size = 0.72F / Math.max(0.2F, state.scale * state.ageScale);
            poseStack.pushPose();
            poseStack.translate(0, LIFT[sp] / 16F, -REACH[sp] / 16F);
            poseStack.scale(size, size, size);
            super.submitItemStackRender(poseStack, bone, item, display, state, collector, light);
            poseStack.popPose();
        }
    }

    /** Eyes, seams and spots. They're the same whatever it has painted over the rest of it. */
    private static class GlowLayer<R extends LivingEntityRenderState & GeoRenderState> extends AutoGlowingGeoLayer<DragonEntity, Void, R> {
        private final Identifier[][] glow = new Identifier[ALL.length][Coat.COUNT];

        GlowLayer(GeoRenderer<DragonEntity, Void, R> renderer) {
            super(renderer);
            for (DragonSpecies sp : ALL) for (int c = 0; c < Coat.COUNT; c++) this.glow[sp.ordinal()][c] = MODEL.textures[sp.ordinal()][c].withPath(p -> p.replace(".png", "_glowmask.png"));
        }

        @Override
        protected Identifier getTextureResource(R state) {
            return this.glow[SpeciesModel.species(state)][Math.floorMod(state.getOrDefaultGeckolibData(COAT, 0), Coat.COUNT)];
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

    /** Everything a fixed animation can't do: looking at you, having weight, standing on a slope, and growing into its own head. */
    @Override
    public void adjustModelBonesForRender(RenderPassInfo<R> info, BoneSnapshots bones) {
        super.adjustModelBonesForRender(info, bones);
        float yaw = info.getOrDefaultGeckolibData(LOOK_YAW, 0F), pitch = info.getOrDefaultGeckolibData(LOOK_PITCH, 0F);
        int species = Math.floorMod(info.getOrDefaultGeckolibData(SPECIES, 0), ALL.length);
        Limber.Shape shape = info.getOrDefaultGeckolibData(SHAPE, STILL);
        float ahead = info.getOrDefaultGeckolibData(AHEAD, 1F);
        float x = pitch + shape.headX * ahead, y = yaw + shape.headY * ahead, z = shape.headZ * ahead;
        if (x != 0 || y != 0 || z != 0) Bones.neck(bones, NECK_BONES[species], ALL[species] == DragonSpecies.TWINSTORM, x, y, z);
        if (shape != STILL) {
            float[] heave = info.getOrDefaultGeckolibData(HEAVE, null);
            if (heave != null) Bones.heave(bones, heave);
            Bones.tail(bones, shape);
            Bones.wings(bones, ALL[species], shape);
            Bones.ears(bones, shape);
            Bones.legs(bones, ALL[species], shape, info.getOrDefaultGeckolibData(SIZE, 1F));
        }
        QuietWings.tuck(bones, ALL[species], info.getOrDefaultGeckolibData(QuietWings.TUCK, 0F));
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
        state.addGeckolibData(MARKED, Hide.of(dragon.getSpecies(), dragon.getGenes()));
        state.addGeckolibData(STARLIT, dragon.isStarlit());
        state.addGeckolibData(GROWTH, dragon.getGrowth());
        state.addGeckolibData(CLOTH, dragon.getCloth());
        state.addGeckolibData(SADDLED, dragon.hasDragonSaddle());
        state.addGeckolibData(BAGS, dragon.hasBags());
        state.addGeckolibData(GARLAND, dragon.hasGarland());
        state.addGeckolibData(ROPED, dragon.isRoped());
        state.addGeckolibData(BURIED, dragon.isBuried());
        state.addGeckolibData(QuietWings.TUCK, f.top.fold(dragon, partialTick));
        boolean flying = dragon.isFlyingNow();
        boolean looking = !flying && !dragon.isAsleep() && !dragon.isDeadOrDying();
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(partialTick, dragon.yHeadRotO, dragon.yHeadRot) - Mth.rotLerp(partialTick, dragon.yBodyRotO, dragon.yBodyRot));
        float lookYaw = looking && !dragon.isVehicle() ? Mth.clamp(headYaw, -75F, 75F) : 0F, lookPitch = looking && !dragon.isVehicle() ? Mth.clamp(dragon.getXRot(partialTick), -35F, 35F) : 0F;
        float glance = flying ? glance(dragon, partialTick) : 0F;
        if (glance > 0 && dragon.getOwner() instanceof LivingEntity owner) {
            Vec3 to = owner.getEyePosition(partialTick).subtract(dragon.getPosition(partialTick).add(0, dragon.getBbHeight() * 0.8, 0));
            float bearing = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90F, down = (float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
            lookYaw = glance * Mth.clamp(Mth.wrapDegrees(bearing - Mth.rotLerp(partialTick, dragon.yBodyRotO, dragon.yBodyRot)), -40F, 40F);
            lookPitch = glance * Mth.clamp(down - Mth.lerp(partialTick, f.visualPitchO, f.visualPitch) * 0.8F, -20F, 20F);
        }
        float free = flying ? 1F : 1F - dragon.busyHead(partialTick);
        lookYaw *= free;
        lookPitch *= free;
        state.addGeckolibData(LOOK_YAW, -lookYaw * Mth.DEG_TO_RAD);
        state.addGeckolibData(LOOK_PITCH, -lookPitch * Mth.DEG_TO_RAD);
        boolean across = flying && dev.skyborne.entity.UnderTheWater.looksAcross(dragon);
        if (across) state.addGeckolibData(LOOK_YAW, -Mth.clamp(headYaw, -60F, 60F) * Mth.DEG_TO_RAD);
        state.addGeckolibData(AHEAD, across ? 0F : 1F - glance);
        Limber limber = dragon.limber;
        state.addGeckolibData(SHAPE, limber == null ? STILL : limber.shape(partialTick));
        state.addGeckolibData(SIZE, Limber.size(dragon));
        state.addGeckolibData(HEAVE, limber != null && dragon.isVehicle() ? limber.heave : null);
        state.addGeckolibData(PITCH, Mth.lerp(partialTick, f.visualPitchO, f.visualPitch));
        state.addGeckolibData(ROLL, Mth.lerp(partialTick, f.bankO, f.bank) + Mth.lerp(partialTick, f.barrelO, f.barrel));
    }

    /**
     * Flying along beside you, it looks across now and then to see how you're getting on: two or three seconds, and back to where
     * it's going. A playful one can't leave it alone, a shy one hardly dares. 0 is eyes front, 1 is looking at you.
     */
    private static float glance(DragonEntity dragon, float partialTick) {
        if (dragon.isVehicle() || dragon.isDeadOrDying() || !(dragon.getOwner() instanceof LivingEntity owner) || owner.distanceToSqr(dragon) > 28 * 28) return 0F;
        int every = switch (dragon.getPersonality()) {
            case PLAYFUL -> 150;
            case BRAVE, GREEDY -> 260;
            case LAZY -> 340;
            case SHY -> 420;
        };
        float t = (dragon.tickCount + Math.floorMod(dragon.getId() * 83, every)) % every + partialTick;
        return t > 55 ? 0F : Mth.smoothstep(Mth.clamp(t / 12F, 0F, 1F)) * (1F - Mth.smoothstep(Mth.clamp((t - 43F) / 12F, 0F, 1F)));
    }

    @Override
    protected void applyRotations(RenderPassInfo<R> info, PoseStack poseStack, float nativeScale) {
        super.applyRotations(info, poseStack, nativeScale);
        float pitch = info.getOrDefaultGeckolibData(PITCH, 0F);
        float roll = info.getOrDefaultGeckolibData(ROLL, 0F);
        int species = Math.floorMod(info.getOrDefaultGeckolibData(SPECIES, 0), ALL.length);
        poseStack.mulPose(Limber.tilt(ALL[species], info.getOrDefaultGeckolibData(SHAPE, STILL), pitch, roll, info.getOrDefaultGeckolibData(SIZE, 1F)));
    }
}
