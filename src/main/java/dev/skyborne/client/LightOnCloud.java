package dev.skyborne.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import dev.skyborne.Skyborne;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.PrepareRenderBuffersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jspecify.annotations.Nullable;

import java.util.function.BiConsumer;

/**
 * Light that lies on top of the clouds. The game draws its clouds after nearly everything else, so light drawn at the usual time
 * ends up underneath them; this waits until they're there. It never hides anything, it only adds to what's behind it.
 *
 * Thin mist has the same trouble with water: drawn at the usual time, the sea would be on top of it. So that waits for the water.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class LightOnCloud {
    private static final class Pipeline {
        static final RenderPipeline LIGHT = RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(Skyborne.MODID, "pipeline/light_on_cloud"))
                .withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)).withCull(false).build();
        /** And with the better transparency. The game's own lightning can only be seen from one side; this has to be from any. */
        static final OitPipelineSet SORTED = OitPipelineSet.builder(Identifier.fromNamespaceAndPath(Skyborne.MODID, "light_on_cloud"),
                RenderPipeline.builder(RenderPipelines.LIGHTNING_SNIPPET).withShaderDefine("OIT_ADDITIVE").withCull(false)).build();
        static final RenderType TYPE = RenderType.create("skyborne_light_on_cloud", RenderSetup.builder(LIGHT).setOitPipelines(SORTED).createRenderSetup());
    }

    private static final Lot LIGHT = new Lot("Skyborne light on cloud"), MIST = new Lot("Skyborne thin mist"), AIR = new Lot("Skyborne air over the mist");

    private LightOnCloud() {}

    /** The air going past your wings has to lie on top of thin mist, so then it's drawn here, after it. */
    static boolean takesTheAir(LevelRenderState state) {
        return OverTheWeather.thin(state) && !Minecraft.getInstance().gameRenderer.useImprovedTransparency();
    }

    private static boolean any(LevelRenderState state) {
        return OverTheWeather.glows(state) || CloudLight.shines(state);
    }

    private static void all(LevelRenderState state, PoseStack.Pose pose, VertexConsumer buffer) {
        OverTheWeather.glow(state, pose, buffer);
        CloudLight.shine(state, pose, buffer);
    }

    /** With the game's better transparency everything see-through is sorted anyway, and the ordinary way is the right one. */
    @SubscribeEvent
    static void onSubmit(SubmitCustomGeometryEvent event) {
        LevelRenderState state = event.getLevelRenderState();
        if (Minecraft.getInstance().gameRenderer.useImprovedTransparency() && any(state)) {
            event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), Pipeline.TYPE, (pose, buffer) -> all(state, pose, buffer));
        }
    }

    @SubscribeEvent
    static void onPrepare(PrepareRenderBuffersEvent event) {
        LevelRenderState state = event.getLevelRenderState();
        boolean plain = !Minecraft.getInstance().gameRenderer.useImprovedTransparency();
        LIGHT.fill(plain && any(state) ? (pose, buffer) -> all(state, pose, buffer) : null);
        MIST.fill(plain && OverTheWeather.thin(state) ? (pose, buffer) -> OverTheWeather.mist(state, pose, buffer) : null);
        AIR.fill(takesTheAir(state) ? (pose, buffer) -> FlightClient.air(state, pose, buffer) : null);
    }

    @SubscribeEvent
    static void onWater(RenderLevelStageEvent.AfterTranslucentBlocks event) {
        MIST.draw(event.getRenderPass(), OverTheWeather.mistPipeline());
        AIR.draw(event.getRenderPass(), RenderPipelines.DEBUG_QUADS);
    }

    @SubscribeEvent
    static void onDraw(RenderLevelStageEvent.AfterWeather event) {
        LIGHT.draw(event.getRenderPass(), Pipeline.LIGHT);
    }

    /** Some shapes for this frame. They have to be put together and sent over before the drawing starts. */
    private static final class Lot {
        private final String name;
        private @Nullable GpuBuffer vertices;
        private int count;

        Lot(String name) {
            this.name = name;
        }

        void fill(@Nullable BiConsumer<PoseStack.Pose, VertexConsumer> shapes) {
            this.count = 0;
            if (shapes == null) return;
            try (ByteBufferBuilder bytes = new ByteBufferBuilder(1 << 16)) {
                BufferBuilder buffer = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_COLOR);
                shapes.accept(new PoseStack().last(), buffer);
                try (MeshData mesh = buffer.build()) {
                    if (mesh == null) return;
                    int size = mesh.vertexBuffer().remaining();
                    if (this.vertices == null || this.vertices.size() < size) {
                        if (this.vertices != null) this.vertices.close();
                        this.vertices = RenderSystem.getDevice().createBuffer(() -> this.name, GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, Math.max(size, 1 << 16));
                    }
                    RenderSystem.getDevice().createCommandEncoder().writeToBuffer(this.vertices.slice(), mesh.vertexBuffer());
                    this.count = mesh.drawState().indexCount();
                }
            }
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(this.count);
        }

        void draw(RenderPass pass, RenderPipeline pipeline) {
            if (this.count == 0 || this.vertices == null) return;
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            GpuBuffer index = indices.getBuffer();
            pass.pushDebugGroup(() -> this.name);
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy()));
            pass.setIndexBuffer(index, indices.type());
            pass.setVertexBuffer(0, this.vertices.slice());
            pass.drawIndexed(this.count, 1, 0, 0, 0);
            pass.popDebugGroup();
        }
    }

    @EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        static void register(RegisterRenderPipelinesEvent event) {
            event.registerPipeline(Pipeline.LIGHT);
            event.registerOitPipelineSet(Pipeline.SORTED);
        }
    }
}
