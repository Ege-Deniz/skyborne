package dev.skyborne.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import dev.skyborne.block.RoostBlockEntity;
import dev.skyborne.entity.Keepsakes;
import dev.skyborne.entity.Personality;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The things round a dragon's bed, laid out the way that one would. A brave one has them in a row out front. A greedy one has a
 * heap with the shiny ones on top. A shy one has pushed them in behind, where it thinks nobody looks. Where each one goes is
 * worked out every couple of seconds, not every frame: they aren't going anywhere.
 */
public class RoostRenderer implements BlockEntityRenderer<RoostBlockEntity, RoostRenderer.State> {
    private static final float BED = 4 / 16F;
    private static final int AGAIN = 40;

    private final ItemModelResolver items;
    private final Map<RoostBlockEntity, Laid> laid = new WeakHashMap<>();

    private record Thing(ItemStackRenderState item, float x, float y, float z, float turn, float size, boolean flat) {}

    private record Laid(long at, int count, List<Thing> things) {}

    public static class State extends BlockEntityRenderState {
        private List<Thing> things = List.of();
    }

    public RoostRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.itemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public int getViewDistance() {
        return 32;
    }

    @Override
    public AABB getRenderBoundingBox(RoostBlockEntity roost) {
        return new AABB(roost.getBlockPos()).inflate(roost.kept().isEmpty() ? 0 : 1.6, 0.4, roost.kept().isEmpty() ? 0 : 1.6);
    }

    @Override
    public void extractRenderState(RoostBlockEntity roost, State state, float partialTicks, Vec3 camera, ModelFeatureRenderer.@Nullable CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(roost, state, partialTicks, camera, breaking);
        Level level = roost.getLevel();
        if (level == null || roost.kept().isEmpty()) return;
        long now = level.getGameTime();
        Laid l = this.laid.get(roost);
        if (l == null || l.count != roost.kept().size() || now - l.at > AGAIN || now < l.at) {
            l = new Laid(now, roost.kept().size(), this.layOut(roost, level));
            this.laid.put(roost, l);
        }
        state.things = l.things;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        for (Thing t : state.things) {
            pose.pushPose();
            pose.translate(t.x, t.y, t.z);
            pose.rotateDegrees(Axis.YP, t.turn);
            if (t.flat) pose.rotateDegrees(Axis.XP, 90F);
            pose.scale(t.size, t.size, t.size);
            t.item.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }

    // ================================================================ where it goes

    private List<Thing> layOut(RoostBlockEntity roost, Level level) {
        List<Keepsakes.Kept> kept = new ArrayList<>(roost.kept());
        Personality mood = Personality.byId(roost.ways());
        if (mood == Personality.GREEDY) kept.sort(Comparator.comparingInt(k -> shiny(k.item())));
        BlockPos pos = roost.getBlockPos();
        List<Thing> out = new ArrayList<>();
        for (int i = 0; i < kept.size() && i < Keepsakes.MOST; i++) {
            ItemStackRenderState item = new ItemStackRenderState();
            this.items.updateForTopItem(item, kept.get(i).item(), ItemDisplayContext.NONE, level, null, i);
            if (item.isEmpty()) continue;
            boolean flat = !item.usesBlockLight();
            float size = flat ? 0.42F : 0.27F;
            // the same thing always lies the same way, even when something else comes to lie next to it
            RandomSource r = RandomSource.create(pos.asLong() * 31 + kept.get(i).memory().hashCode());
            r.nextFloat();
            double middle = i - (kept.size() - 1) / 2.0, way, far, up = 0;
            float turn = r.nextFloat() * 360F;
            switch (mood) {
                case BRAVE -> { // in a row, where you can't miss them
                    way = middle * 21;
                    far = 1.4;
                    turn = (float) -(roost.front() + way) + (r.nextFloat() - 0.5F) * 12;
                }
                case SHY -> { // in behind, and as far under as they'll go
                    way = 180 + middle * 24;
                    far = 0.62 + r.nextFloat() * 0.06;
                    up = flat ? 0 : -0.04;
                }
                case PLAYFUL -> { // wherever they were when it stopped throwing them about
                    way = i * 137.5 + r.nextFloat() * 14;
                    far = 0.95 + r.nextFloat() * 0.6;
                }
                case LAZY -> { // in the bed. It sleeps on them
                    way = 95 + middle * 38 + r.nextFloat() * 16;
                    far = 0.3 + r.nextFloat() * 0.1;
                }
                default -> { // a heap
                    double x = i < 4 ? 0.17 : i < 6 ? 0.1 : 0, a = Math.toRadians(i * (i < 4 ? 90 : 180) + 30);
                    double side = Math.toRadians(140);
                    double dx = Math.sin(side) * 1.1 + Math.cos(a) * x, dz = Math.cos(side) * 1.1 + Math.sin(a) * x;
                    way = Math.toDegrees(Math.atan2(dx, dz));
                    far = Math.sqrt(dx * dx + dz * dz);
                    up = i < 4 ? 0 : i < 6 ? 0.15 : 0.28;
                }
            }
            double at = Math.toRadians(roost.front() + way), x = 0.5 - Math.sin(at) * far, z = 0.5 + Math.cos(at) * far;
            double floor = floor(level, pos, x, z);
            if (Double.isNaN(floor)) { // there's something in the way there, or nothing at all: on the bed with it
                double in = Math.min(far, 0.3);
                x = 0.5 - Math.sin(at) * in;
                z = 0.5 + Math.cos(at) * in;
                floor = BED;
            }
            double half = flat ? 0.5 / 16 * size + 0.004 * (i + 1) : size * 0.5; // a hair apart, or they flicker where they cross
            out.add(new Thing(item, (float) x, (float) (floor + up + half), (float) z, turn, size, flat));
        }
        return out;
    }

    private static int shiny(ItemStack s) {
        return s.is(Items.GOLD_NUGGET) ? 3 : s.is(Items.GLOWSTONE_DUST) ? 2 : s.is(Items.NAUTILUS_SHELL) ? 1 : 0;
    }

    /** How high the floor is just there, from the foot of the bed. Not a number if nothing can lie there. */
    private static double floor(Level level, BlockPos bed, double x, double z) {
        BlockPos p = BlockPos.containing(bed.getX() + x, bed.getY(), bed.getZ() + z);
        if (p.equals(bed) || level.getBlockState(p).getBlock() instanceof dev.skyborne.block.RoostBlock) return BED;
        VoxelShape here = level.getBlockState(p).getCollisionShape(level, p);
        if (!level.getFluidState(p).isEmpty()) return Double.NaN;
        if (!here.isEmpty()) return here.max(Direction.Axis.Y) <= 0.5 ? here.max(Direction.Axis.Y) : Double.NaN;
        BlockPos under = p.below();
        return level.getBlockState(under).isFaceSturdy(level, under, Direction.UP) ? 0 : Double.NaN;
    }
}
