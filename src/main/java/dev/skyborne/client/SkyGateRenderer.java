package dev.skyborne.client;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.SkyGateEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

/** A ring of shards with light turning in the middle of it, always at full brightness. Drawn five blocks across, then scaled up. */
public class SkyGateRenderer<R extends EntityRenderState & GeoRenderState> extends GeoEntityRenderer<SkyGateEntity, R> {
    private static final DataTicket<Float> RADIUS = DataTicket.create("skyborne_gate_radius", Float.class);
    /** The radius of the ring in the model file, in blocks. */
    private static final float DRAWN = 3F;

    public SkyGateRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "sky_gate")));
    }

    @Override
    public RenderType getRenderType(R state, Identifier texture) {
        return RenderTypes.entityTranslucentEmissive(texture);
    }

    @Override
    protected AABB getBoundingBoxForCulling(SkyGateEntity gate, float partialTicks) {
        return super.getBoundingBoxForCulling(gate, partialTicks).inflate(gate.getRadius() * 1.4);
    }

    @Override
    public void extractRenderState(SkyGateEntity gate, R state, float partialTick) {
        super.extractRenderState(gate, state, partialTick);
        state.addGeckolibData(RADIUS, gate.getRadius());
    }

    @Override
    public void scaleModelForRender(RenderPassInfo<R> info, float width, float height) {
        float s = info.getOrDefaultGeckolibData(RADIUS, 7F) / DRAWN;
        super.scaleModelForRender(info, width * s, height * s);
    }
}
