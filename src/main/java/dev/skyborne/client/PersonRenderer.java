package dev.skyborne.client;

import java.util.function.Function;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.skyborne.Skyborne;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;

/** Trappers and the people of Haven: a player's shape, with a skin painted by tools/gen_people.py. */
public class PersonRenderer<T extends Mob> extends HumanoidMobRenderer<T, PersonRenderer.State, HumanoidModel<PersonRenderer.State>> {
    public static class State extends HumanoidRenderState {
        Identifier skin = skin("folk_maren");
        float size = 1;
    }

    private final Function<T, String> look;

    public PersonRenderer(EntityRendererProvider.Context context, Function<T, String> look) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
        this.look = look;
    }

    static Identifier skin(String name) {
        return Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/person/" + name + ".png");
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(T person, State state, float partialTicks) {
        super.extractRenderState(person, state, partialTicks);
        String name = this.look.apply(person);
        state.skin = skin(name);
        state.size = name.equals("folk_pip") ? 0.68F : name.equals("trapper_captain") ? 1.06F : 0.94F;
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return state.skin;
    }

    @Override
    protected void scale(State state, PoseStack poseStack) {
        poseStack.scale(state.size, state.size, state.size);
    }
}
