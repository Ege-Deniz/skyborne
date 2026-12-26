package dev.skyborne.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Claws;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightState;
import dev.skyborne.flight.Limber;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.renderstate.RegisterRenderStateModifiersEvent;

/**
 * Whoever is on its back goes where its back goes: over with it in a turn, all the way round in a roll, up and down with the wingbeat,
 * and low over its neck when it's flat out. The same for what it's carrying, which swings as well.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class Astride {
    private static final ContextKey<Matrix4f> KEY = new ContextKey<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "astride"));

    private Astride() {}

    @SubscribeEvent
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void onModifiers(RegisterRenderStateModifiersEvent event) {
        event.<Entity, EntityRenderState>registerEntityModifier((Class) LivingEntityRenderer.class,
                (entity, state) -> state.setRenderData(KEY, entity.getVehicle() instanceof DragonEntity d ? moved(d, entity, state.partialTick, true) : null));
    }

    /** Last of all, so that nobody calls the drawing off after this and leaves it tipped. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDraw(RenderLivingEvent.Pre<?, ?, ?> event) {
        Matrix4f moved = event.getRenderState().getRenderData(KEY);
        event.getPoseStack().pushPose();
        if (moved != null) event.getPoseStack().mulPose(moved);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onDrawn(RenderLivingEvent.Post<?, ?, ?> event) {
        event.getPoseStack().popPose();
    }

    /**
     * From where the game puts them to where the saddle really is, about their own feet. Null if that's the same thing.
     */
    private static @Nullable Matrix4f moved(DragonEntity d, Entity rider, float pt, boolean drawn) {
        Limber limber = d.limber;
        if (limber == null) return null;
        FlightState f = d.flight;
        Limber.Shape shape = limber.shape(pt);
        float size = Limber.size(d), pitch = Mth.lerp(pt, f.visualPitchO, f.visualPitch), roll = Mth.lerp(pt, f.bankO, f.bank) + (drawn ? Mth.lerp(pt, f.barrelO, f.barrel) : 0F);
        float[] h = limber.heave;
        Matrix4f body = Limber.tilt(d.getSpecies(), shape, pitch, roll, size)
                .translate(h[3] / 16F, (h[4] + h[6]) / 16F, (h[5] + h[7]) / 16F).rotateZYX(h[2], h[1], h[0]).translate(0, -h[6] / 16F, -h[7] / 16F);
        Vec3 at = d.getPosition(pt).subtract(rider.getPosition(pt));
        float facing = (180F - Mth.rotLerp(pt, d.yBodyRotO, d.yBodyRot)) * Mth.DEG_TO_RAD;
        Matrix4f there = new Matrix4f().translate((float) at.x, (float) at.y, (float) at.z).rotateY(facing).scale(size);
        Matrix4f all = new Matrix4f(there).mul(body).mul(new Matrix4f(there).invert());
        if (!drawn) return all;
        boolean held = Claws.holds(rider);
        // held by the scruff, it swings from the top; sitting, it leans from the hips
        float hinge = held ? rider.getBbHeight() : 0.55F;
        float over = held ? -shape.legBack * 1.4F : -(shape.wind * 13F + Mth.clamp(pitch, 0F, 60F) * 0.16F) * Mth.DEG_TO_RAD, side = held ? shape.legSide * 1.4F : 0F;
        return all.translate(0, hinge, 0).rotateY(facing).rotateX(over).rotateZ(side).rotateY(-facing).translate(0, -hinge, 0);
    }

    /** Where their eyes are, sitting there. They stay put for a barrel roll: once round is plenty to watch from outside. */
    static Vec3 eyes(DragonEntity d, Entity rider, Vec3 eyes, float pt) {
        Matrix4f moved = moved(d, rider, pt, false);
        if (moved == null) return eyes;
        Vec3 feet = rider.getPosition(pt), up = eyes.subtract(feet);
        Vector3f to = moved.transformPosition(new Vector3f((float) up.x, (float) up.y, (float) up.z));
        return feet.add(to.x, to.y, to.z);
    }
}
