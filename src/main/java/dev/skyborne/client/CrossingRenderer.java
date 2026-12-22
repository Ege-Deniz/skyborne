package dev.skyborne.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.CrossingEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A couple of hundred dragons for the price of one. Each has a body with a neck and tail that follow through, and wings in two
 * parts that beat in its own time and stop to glide now and then. They fly in small Vs, all of which are part of one enormous
 * one, and make room for whoever flies in among them.
 */
public class CrossingRenderer extends EntityRenderer<CrossingEntity, CrossingRenderer.State> {
    private static final Identifier SKIN = Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/crossing.png");
    public static final int VS = 21, EACH = 11, COUNT = VS * EACH;
    /** They're drawn simply, so nobody gets to look at one from close up. */
    private static final float ROOM = 14F;
    /** Along the body: how far forward, how thick, how high. */
    private static final float[][] SPINE = {{3.15F, 0.10F, 0.30F}, {2.55F, 0.26F, 0.36F}, {1.95F, 0.17F, 0.26F}, {0.85F, 0.46F, 0F}, {-0.7F, 0.36F, -0.02F}, {-2.0F, 0.15F, 0.02F}, {-3.9F, 0.03F, 0.1F}};
    private static final int[] COLORS = {0x3B4260, 0xA44A34, 0x3F7F86, 0xC4D2DC, 0x54506E, 0x5E7A45, 0xC49A63, 0x55603F, 0xD9B9C6, 0x6C4A3A, 0x8E9AA8};

    public static class State extends EntityRenderState {
        int seed;
        float yaw, time, clear;
        Vec3 guest = Vec3.ZERO;
        boolean hasGuest;
    }

    /** Where one flies, how big it is, what colour, how fast it beats its wings, where in the beat it starts, and how long they are. */
    private record Bird(float ahead, float side, float up, float size, int color, float rate, float phase, float wing) {}

    private int laidOut;
    private final Bird[] birds = new Bird[COUNT];

    public CrossingRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    protected AABB getBoundingBoxForCulling(CrossingEntity e, float partialTicks) {
        return e.getBoundingBox().inflate(150, 50, 150);
    }

    @Override
    public void extractRenderState(CrossingEntity e, State state, float partialTicks) {
        super.extractRenderState(e, state, partialTicks);
        state.seed = e.seed();
        state.yaw = e.getYRot(partialTicks) * Mth.DEG_TO_RAD;
        state.time = e.tickCount + partialTicks;
        state.clear = e.clear(partialTicks);
        Entity me = Minecraft.getInstance().getCameraEntity();
        state.hasGuest = me != null;
        if (me != null) state.guest = me.getPosition(partialTicks).add(0, 1, 0).subtract(e.getPosition(partialTicks));
    }

    private void layOut(int seed) {
        if (this.birds[0] != null && this.laidOut == seed) return;
        this.laidOut = seed;
        RandomSource r = RandomSource.create(seed);
        for (int v = 0; v < VS; v++) {
            // the first V is the point of the big one, and has nobody at its tip
            double wide = v == 0 ? 0 : (r.nextDouble() - 0.5) * (40 + v * 4.2), ahead = v == 0 ? 50 : 38 - v * 6.4 - Math.abs(wide) * 0.45, up = v == 0 ? 0 : (r.nextDouble() - 0.5) * 34;
            int kind = r.nextInt(COLORS.length);
            float gap = v == 0 ? 7.5F : 4.6F + r.nextFloat() * 1.6F, scale = v == 0 ? 1.5F : 0.85F + r.nextFloat() * 0.6F;
            for (int m = 0; m < EACH; m++) {
                int rank = v == 0 ? m / 2 + 1 : (m + 1) / 2, side = m % 2 == 0 ? 1 : -1;
                int c = r.nextInt(5) == 0 ? COLORS[r.nextInt(COLORS.length)] : COLORS[kind];
                this.birds[v * EACH + m] = new Bird(
                        (float) (ahead - rank * gap * 0.95 + r.nextGaussian() * 0.8), (float) (wide + side * rank * gap * 0.85 + r.nextGaussian() * 0.8), (float) (up + rank * 0.5 + r.nextGaussian() * 0.7),
                        scale * (0.88F + r.nextFloat() * 0.24F), shade(c, 0.85F + r.nextFloat() * 0.3F), 0.22F + r.nextFloat() * 0.09F, r.nextFloat() * 6.28F, 0.85F + r.nextFloat() * 0.35F);
            }
        }
    }

    private static int shade(int c, float k) {
        int r = Math.min(255, (int) ((c >> 16 & 255) * k)), g = Math.min(255, (int) ((c >> 8 & 255) * k)), b = Math.min(255, (int) ((c & 255) * k));
        return r << 16 | g << 8 | b;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, poseStack, collector, camera);
        this.layOut(state.seed);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(SKIN), (pose, buffer) -> {
            Brush b = new Brush(pose, buffer, state.lightCoords);
            for (Bird bird : this.birds) one(b, state, bird);
        });
    }

    private static void one(Brush b, State state, Bird s) {
        float t = state.time, fx = -Mth.sin(state.yaw), fz = Mth.cos(state.yaw);
        float w = t * 0.011F + s.phase;
        float ahead = s.ahead + Mth.sin(w) * 2.2F, side = s.side + Mth.sin(w * 1.3F + 1) * 1.8F, up = s.up + Mth.sin(w * 1.7F + 2) * 1.3F;
        float x = fx * ahead - fz * side, y = up, z = fz * ahead + fx * side;
        if (state.hasGuest) { // room, please
            float dx = x - (float) state.guest.x, dy = y - (float) state.guest.y, dz = z - (float) state.guest.z, d = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < ROOM * 2) {
                float k = (ROOM + d * 0.5F) / Math.max(d, 0.05F);
                x = (float) state.guest.x + dx * k;
                y = (float) state.guest.y + dy * k;
                z = (float) state.guest.z + dz * k;
            }
        }
        // out of the haze the front ones first, and back into it the same way
        float size = s.size * Mth.clamp(state.clear * 2F - (50 - s.ahead) / 190F, 0, 1);
        if (size < 0.03F) return;
        float turn = Mth.cos(w * 1.3F + 1) * 0.10F, bank = -Mth.cos(w * 1.3F + 1) * 0.22F, climb = Mth.cos(w * 1.7F + 2) * 0.08F;
        b.place(x, y, z, state.yaw - turn, climb, bank, size);
        int c = s.color;
        // beats for a while, then rests on the air for a while
        float effort = Mth.clamp(Mth.sin(t * 0.017F + s.phase * 3) * 1.6F + 0.75F, 0.08F, 1F), beat = t * s.rate + s.phase;
        float bob = -Mth.sin(beat) * 0.16F * effort;
        for (int i = 0; i + 1 < SPINE.length; i++) {
            float[] p = SPINE[i], q = SPINE[i + 1];
            b.bone(p[0], p[2] + bob + sway(p[0], beat, effort), p[1], q[0], q[2] + bob + sway(q[0], beat, effort), q[1], c);
        }
        float in = Mth.sin(beat) * 0.62F * effort + 0.14F, out = in + Mth.sin(beat - 1.05F) * 0.7F * effort - 0.10F, len = s.wing;
        for (int k = -1; k <= 1; k += 2) b.wing(k, bob + 0.12F, in, out, 2.1F * len, 2.7F * len, c);
        float tail = sway(-3.9F, beat, effort) + bob;
        b.quad(-0.42F, tail + 0.12F, -4.3F, 0.42F, tail + 0.12F, -4.3F, 0, tail + 0.1F, -3.1F, 0, tail + 0.1F, -3.1F, 0.55F, 0.05F, 0.95F, 0.45F, c, 0, 1, 0);
    }

    private static float sway(float z, float beat, float effort) {
        return z < -0.7F ? Mth.sin(beat - 0.9F + z * 0.45F) * 0.13F * -(z + 0.7F) * (0.35F + effort * 0.65F) : z > 0.85F ? Mth.sin(beat + 0.6F) * 0.06F * z * effort : 0;
    }

    /** Puts corners where they go: turned, tilted, scaled and moved, for one dragon at a time. */
    private static final class Brush {
        private final PoseStack.Pose pose;
        private final VertexConsumer out;
        private final int light;
        private float ox, oy, oz, rx, ry, rz, ux, uy, uz, fx, fy, fz, size;

        Brush(PoseStack.Pose pose, VertexConsumer out, int light) {
            this.pose = pose;
            this.out = out;
            this.light = light;
        }

        void place(float x, float y, float z, float yaw, float climb, float bank, float size) {
            this.ox = x;
            this.oy = y;
            this.oz = z;
            this.size = size;
            float cy = Mth.cos(yaw), sy = Mth.sin(yaw), cp = Mth.cos(climb), sp = Mth.sin(climb), cb = Mth.cos(bank), sb = Mth.sin(bank);
            this.fx = -sy * cp;
            this.fy = sp;
            this.fz = cy * cp;
            float lx = -cy, lz = -sy, vx = sy * sp, vy = cp, vz = -cy * sp; // level right, level up
            this.rx = lx * cb + vx * sb;
            this.ry = vy * sb;
            this.rz = lz * cb + vz * sb;
            this.ux = vx * cb - lx * sb;
            this.uy = vy * cb;
            this.uz = vz * cb - lz * sb;
        }

        private void corner(float x, float y, float z, float u, float v, int c, float nx, float ny, float nz) {
            x *= this.size;
            y *= this.size;
            z *= this.size;
            this.out.addVertex(this.pose, this.ox + this.rx * x + this.ux * y + this.fx * z, this.oy + this.ry * x + this.uy * y + this.fy * z, this.oz + this.rz * x + this.uz * y + this.fz * z)
                    .setColor(0xFF000000 | c).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(this.light)
                    .setNormal(this.pose, this.rx * nx + this.ux * ny + this.fx * nz, this.ry * nx + this.uy * ny + this.fy * nz, this.rz * nx + this.uz * ny + this.fz * nz);
        }

        void quad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
                float u0, float v0, float u1, float v1, int c, float nx, float ny, float nz) {
            this.corner(x0, y0, z0, u0, v0, c, nx, ny, nz);
            this.corner(x1, y1, z1, u1, v0, c, nx, ny, nz);
            this.corner(x2, y2, z2, u1, v1, c, nx, ny, nz);
            this.corner(x3, y3, z3, u0, v1, c, nx, ny, nz);
        }

        /** Four long sides between two diamonds. The belly is paler. */
        void bone(float z0, float y0, float r0, float z1, float y1, float r1, int c) {
            float[] a = {r0, 0, -r0, 0}, h = {0, r0, 0, -r0}, a1 = {r1, 0, -r1, 0}, h1 = {0, r1, 0, -r1};
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                float nx = i == 0 || i == 3 ? 0.7F : -0.7F, ny = i < 2 ? 0.7F : -0.7F;
                this.quad(a[i], y0 + h[i], z0, a[j], y0 + h[j], z0, a1[j], y1 + h1[j], z1, a1[i], y1 + h1[i], z1, 0.03F, i < 2 ? 0.05F : 0.55F, 0.45F, i < 2 ? 0.45F : 0.95F, c, nx, ny, 0);
            }
        }

        /** {@code k} is which side. Two panels, each at its own angle, and the scallops along the back edge are in the picture. */
        void wing(int k, float y, float in, float out, float l1, float l2, int c) {
            float x0 = 0.3F * k, x1 = x0 + Mth.cos(in) * l1 * k, y1 = y + Mth.sin(in) * l1, x2 = x1 + Mth.cos(out) * l2 * k, y2 = y1 + Mth.sin(out) * l2;
            float n1x = -Mth.sin(in) * k, n1y = Mth.cos(in), n2x = -Mth.sin(out) * k, n2y = Mth.cos(out);
            this.quad(x0, y, 0.95F, x1, y1, 1.35F, x1, y1, -1.0F, x0, y, -0.95F, 0.505F, 0.02F, 0.74F, 0.98F, c, n1x, n1y, 0);
            this.quad(x1, y1, 1.35F, x2, y2, -0.35F, x2, y2, -1.25F, x1, y1, -1.0F, 0.74F, 0.02F, 0.995F, 0.98F, c, n2x, n2y, 0);
        }
    }
}
