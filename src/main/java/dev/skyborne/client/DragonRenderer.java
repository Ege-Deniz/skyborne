package dev.skyborne.client;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * Draws the dragon from assets/skyborne/geckolib/models/entity/dragon.geo.json,
 * animated by geckolib/animations/entity/dragon.animation.json, textured with textures/entity/dragon.png.
 * The head bone follows where the dragon looks.
 */
public class DragonRenderer<R extends LivingEntityRenderState & GeoRenderState> extends GeoEntityRenderer<DragonEntity, R> {
    public DragonRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<DragonEntity>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragon")));
        this.shadowRadius = 0.9F;
    }
}
