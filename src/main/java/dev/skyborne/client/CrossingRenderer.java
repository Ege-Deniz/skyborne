package dev.skyborne.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.CrossingEntity;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Everybody who goes over on the morning of a Crossing, apart from the handful who are really there. They're the nine kinds from
 * the field guide, in their own skins and with their own wingbeats (see {@link FlockModel}), and they travel the way they live:
 * each kind with its own, a wing's length apart, with sky between one family and the next. They make room for whoever flies in
 * among them.
 */
public class CrossingRenderer extends EntityRenderer<CrossingEntity, CrossingRenderer.State> {
    private static final DragonSpecies[] ALL = DragonSpecies.values();
    /** Blocks to a model pixel for a grown dragon, before its kind's own size. */
    private static final float PIXEL = 1.75F / 16F;
    /** Half a wingspan while gliding, in model pixels, and how long one wingbeat takes, in ticks. In DragonSpecies order. */
    private static final float[] REACH = {51, 39, 43, 65, 47, 26, 44, 41, 35}, BEAT = {14.4F, 8.8F, 20, 24, 12, 5.6F, 21, 17, 9.2F};
    /** How many of each fly together. The small ones feel better in a crowd. */
    private static final int[] FAMILY = {7, 5, 6, 4, 6, 10, 6, 5, 9};
    /** Where the families are: ahead of the middle, to the right of it, above it. The first one is the point, and has nobody at its tip. */
    private static final int[][] PLACES = {{46, 0, 0}, {14, -64, 10}, {4, 66, -8}, {-46, -30, 20}, {-52, 34, 3}, {-66, -92, -6}, {-96, 0, -12}, {-84, 88, 16}, {-118, -58, 9}, {-128, 48, -4}, {-158, -8, 14}};
    /** Nobody drawn comes closer to you than this. */
    private static final float ROOM = 10F;

    public static class State extends EntityRenderState {
        int seed;
        float yaw, time, clear;
        Vec3 guest = Vec3.ZERO;
        boolean hasGuest;
    }

    /** Where one flies, how big it is, where in the beat it starts and how fast it goes, when it rests, and how brightly it's lit. */
    private record Bird(int kind, int coat, float ahead, float side, float up, float size, float rate, float phase, float rest, int shade) {}

    private record Skin(Identifier hide, Identifier glow) {}

    private final FlockModel[] models;
    private final Skin[][] skins;
    private int laidOut;
    /** Together by skin, so that each skin is only picked up once. */
    private List<List<Bird>> flock = List.of();

    public CrossingRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.models = models(context.getResourceManager());
        this.skins = new Skin[ALL.length][Coat.COUNT];
        for (DragonSpecies kind : ALL) {
            for (int c = 0; c < Coat.COUNT; c++) {
                String path = "textures/entity/dragon_" + kind.id + Coat.textureSuffix(kind, c);
                this.skins[kind.ordinal()][c] = new Skin(Identifier.fromNamespaceAndPath(Skyborne.MODID, path + ".png"), Identifier.fromNamespaceAndPath(Skyborne.MODID, path + "_glowmask.png"));
            }
        }
    }

    private static FlockModel[] models(ResourceManager resources) {
        FlockModel[] all = new FlockModel[ALL.length];
        for (DragonSpecies kind : ALL) {
            try (InputStream in = resources.open(Identifier.fromNamespaceAndPath(Skyborne.MODID, "flock/" + kind.id + ".bin"))) {
                all[kind.ordinal()] = FlockModel.read(in);
            } catch (IOException e) { // that kind stays home
                Skyborne.LOGGER.warn("Can't read the {}s of the Great Crossing", kind.id, e);
            }
        }
        return all;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    protected AABB getBoundingBoxForCulling(CrossingEntity e, float partialTicks) {
        return e.getBoundingBox().inflate(240, 60, 240);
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

    // ================================================================ who flies where

    private void layOut(int seed) {
        if (!this.flock.isEmpty() && this.laidOut == seed) return;
        this.laidOut = seed;
        Map<Integer, List<Bird>> bySkin = new TreeMap<>();
        for (Bird b : everybody(seed)) bySkin.computeIfAbsent(b.kind * Coat.COUNT + b.coat, k -> new ArrayList<>()).add(b);
        this.flock = List.copyOf(bySkin.values());
    }

    private static List<Bird> everybody(int seed) {
        RandomSource r = RandomSource.create(seed);
        // every kind is there. After that it's whoever turns up, but never next to their own
        int[] kinds = new int[PLACES.length];
        for (int i = 0; i < kinds.length; i++) kinds[i] = i % ALL.length;
        for (int i = ALL.length - 1; i > 0; i--) {
            int j = r.nextInt(i + 1), k = kinds[i];
            kinds[i] = kinds[j];
            kinds[j] = k;
        }
        for (int i = ALL.length; i < kinds.length; i++) kinds[i] = kinds[r.nextInt(4)];
        List<Bird> all = new ArrayList<>();
        for (int f = 0; f < PLACES.length; f++) {
            int kind = kinds[f], coat = Coat.visible(Coat.wild(r)), arm = r.nextBoolean() ? 1 : -1;
            float reach = REACH[kind] * PIXEL * ALL[kind].scale, start = r.nextFloat(), rest = r.nextFloat() * Mth.TWO_PI;
            boolean point = f == 0, line = !point && r.nextInt(3) == 0;
            float ahead = PLACES[f][0] + (point ? 0 : r.nextFloat() * 12 - 6), side = PLACES[f][1] + (point ? 0 : r.nextFloat() * 14 - 7), up = PLACES[f][2] + (point ? 0 : r.nextFloat() * 8 - 4);
            for (int m = 0; m < FAMILY[kind]; m++) {
                int rank = point ? m / 2 + 1 : line ? m : (m + 1) / 2, to = line ? arm : m % 2 == 0 ? arm : -arm;
                float wide = line ? rank - FAMILY[kind] * 0.5F : rank * to;
                all.add(new Bird(kind, r.nextInt(4) == 0 ? Coat.visible(Coat.wild(r)) : coat,
                        ahead - rank * reach * 1.5F + (float) r.nextGaussian(), side + wide * reach * 1.7F * (line ? arm : 1) + (float) r.nextGaussian(), up + rank * 0.9F + (float) r.nextGaussian(),
                        0.92F + r.nextFloat() * 0.16F, (0.97F + r.nextFloat() * 0.06F) / BEAT[kind],
                        // the beat runs down the line, each a little after the one in front
                        start - rank * 0.13F + r.nextFloat() * 0.06F, rest - rank * 0.35F, 226 + r.nextInt(30)));
            }
        }
        return apart(all);
    }

    /** Nobody flies through anybody. */
    private static List<Bird> apart(List<Bird> all) {
        int n = all.size();
        float[] a = new float[n], s = new float[n], u = new float[n], reach = new float[n];
        for (int i = 0; i < n; i++) {
            Bird b = all.get(i);
            a[i] = b.ahead;
            s[i] = b.side;
            u[i] = b.up;
            reach[i] = REACH[b.kind] * PIXEL * ALL[b.kind].scale * b.size;
        }
        double[][] taken = CrossingEntity.Places.taken();
        boolean close = true;
        for (int turn = 0; turn < 40 && close; turn++) {
            close = false;
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < i; j++) {
                    float da = a[i] - a[j], ds = s[i] - s[j], du = u[i] - u[j], d = Mth.sqrt(da * da + ds * ds + du * du), want = reach[i] + reach[j] + 3;
                    if (d >= want) continue;
                    close = true;
                    float k = (want - d) * 0.5F / Math.max(d, 0.1F);
                    a[i] += da * k;
                    a[j] -= da * k;
                    s[i] += ds * k;
                    s[j] -= ds * k;
                    u[i] += du * k * 0.5F;
                    u[j] -= du * k * 0.5F;
                }
                for (double[] real : taken) { // these are the ones who are really there
                    float da = a[i] - (float) real[0], ds = s[i] - (float) real[1], du = u[i] - (float) real[2], d = Mth.sqrt(da * da + ds * ds + du * du), want = reach[i] + (float) real[3];
                    if (d >= want) continue;
                    close = true;
                    float k = (want - d) / Math.max(d, 0.1F);
                    a[i] += da * k;
                    s[i] += ds * k;
                    u[i] += du * k * 0.5F;
                }
            }
        }
        List<Bird> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Bird b = all.get(i);
            out.add(new Bird(b.kind, b.coat, a[i], s[i], u[i], b.size, b.rate, b.phase, b.rest, b.shade));
        }
        return out;
    }

    // ================================================================ drawing them

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        super.submit(state, poseStack, collector, camera);
        this.layOut(state.seed);
        for (List<Bird> same : this.flock) {
            Bird any = same.getFirst();
            FlockModel model = this.models[any.kind];
            if (model == null) continue;
            Skin skin = this.skins[any.kind][any.coat];
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin.hide), (pose, buffer) -> {
                Brush b = new Brush(pose, buffer, state.lightCoords, false);
                for (Bird bird : same) one(b, state, bird, model);
            });
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(skin.glow), (pose, buffer) -> {
                Brush b = new Brush(pose, buffer, state.lightCoords, true);
                for (Bird bird : same) one(b, state, bird, model);
            });
        }
    }

    private static void one(Brush b, State state, Bird s, FlockModel model) {
        float t = state.time, fx = -Mth.sin(state.yaw), fz = Mth.cos(state.yaw);
        float w = t * 0.011F + s.phase * Mth.TWO_PI;
        float ahead = s.ahead + Mth.sin(w) * 1.6F, side = s.side + Mth.sin(w * 1.3F + 1) * 1.2F, up = s.up + Mth.sin(w * 1.7F + 2) * 1.2F;
        float x = fx * ahead - fz * side, y = up, z = fz * ahead + fx * side, far = 80;
        if (state.hasGuest) { // room, please
            float dx = x - (float) state.guest.x, dy = y - (float) state.guest.y, dz = z - (float) state.guest.z;
            far = Mth.sqrt(dx * dx + dy * dy + dz * dz);
            if (far < ROOM * 2) {
                float k = (ROOM + far * 0.5F) / Math.max(far, 0.05F);
                x = (float) state.guest.x + dx * k;
                y = (float) state.guest.y + dy * k;
                z = (float) state.guest.z + dz * k;
            }
        }
        // out of the haze the front ones first, and back into it the same way
        float size = s.size * Mth.clamp(state.clear * 2F - (50 - s.ahead) / 270F, 0, 1);
        if (size < 0.03F) return;
        float turn = Mth.cos(w * 1.3F + 1) * 0.08F, bank = -Mth.cos(w * 1.3F + 1) * 0.2F, climb = Mth.cos(w * 1.7F + 2) * 0.07F;
        b.place(x, y, z, state.yaw + turn, climb, bank, size * PIXEL * ALL[s.kind].scale);
        // beats for a while, then rests on the air for a while
        float glide = Mth.clamp(Mth.sin(t * 0.02F + s.rest) * 2.2F - 0.9F, 0, 1);
        b.draw(model, Mth.frac(t * s.rate + s.phase), glide * glide * (3 - 2 * glide), sides(model, far), s.shade);
    }

    /** From close by, all of it. The smaller it looks, the less there is to see. */
    private static int sides(FlockModel model, float far) {
        return Mth.clamp((int) (model.sides * 64F / Math.max(far, 1)), 140, model.sides);
    }

    /** Puts corners where they go: turned, tilted, scaled and moved, for one dragon at a time. */
    private static final class Brush {
        private final PoseStack.Pose pose;
        private final VertexConsumer out;
        private final int light;
        private final boolean glow;
        private final float[] p = new float[9];
        private float ox, oy, oz, rx, ry, rz, ux, uy, uz, fx, fy, fz;

        Brush(PoseStack.Pose pose, VertexConsumer out, int light, boolean glow) {
            this.pose = pose;
            this.out = out;
            this.light = light;
            this.glow = glow;
        }

        void place(float x, float y, float z, float yaw, float climb, float bank, float size) {
            this.ox = x;
            this.oy = y;
            this.oz = z;
            float cy = Mth.cos(yaw), sy = Mth.sin(yaw), cp = Mth.cos(climb), sp = Mth.sin(climb), cb = Mth.cos(bank) * size, sb = Mth.sin(bank) * size;
            this.fx = -sy * cp * size;
            this.fy = sp * size;
            this.fz = cy * cp * size;
            float lx = -cy, lz = -sy, vx = sy * sp, vy = cp, vz = -cy * sp; // level right, level up
            this.rx = lx * cb + vx * sb;
            this.ry = vy * sb;
            this.rz = lz * cb + vz * sb;
            this.ux = vx * cb - lx * sb;
            this.uy = vy * cb;
            this.uz = vz * cb - lz * sb;
        }

        void draw(FlockModel m, float beat, float glide, int sides, int shade) {
            int color = this.glow ? -1 : 0xFF000000 | shade << 16 | shade << 8 | shade;
            float[] p = this.p;
            for (int i = 0; i < sides; i++) {
                if (this.glow && (m.flags[i] & FlockModel.GLOWS) == 0) continue;
                m.pose(i, beat, glide, p);
                float x = this.ox + this.rx * p[0] + this.ux * p[1] + this.fx * p[2], y = this.oy + this.ry * p[0] + this.uy * p[1] + this.fy * p[2], z = this.oz + this.rz * p[0] + this.uz * p[1] + this.fz * p[2];
                float ax = this.rx * p[3] + this.ux * p[4] + this.fx * p[5], ay = this.ry * p[3] + this.uy * p[4] + this.fy * p[5], az = this.rz * p[3] + this.uz * p[4] + this.fz * p[5];
                float bx = this.rx * p[6] + this.ux * p[7] + this.fx * p[8], by = this.ry * p[6] + this.uy * p[7] + this.fy * p[8], bz = this.rz * p[6] + this.uz * p[7] + this.fz * p[8];
                float nx = az * by - ay * bz, ny = ax * bz - az * bx, nz = ay * bx - ax * by, n = Mth.sqrt(nx * nx + ny * ny + nz * nz);
                if (n < 1.0E-6F) continue;
                nx /= n;
                ny /= n;
                nz /= n;
                float u0 = m.uv[i * 4], v0 = m.uv[i * 4 + 1], u1 = m.uv[i * 4 + 2], v1 = m.uv[i * 4 + 3];
                // this way round: the light falls on whichever side the corners say is the outside
                this.corner(x, y, z, u0, v0, color, nx, ny, nz);
                this.corner(x + bx, y + by, z + bz, u0, v1, color, nx, ny, nz);
                this.corner(x + ax + bx, y + ay + by, z + az + bz, u1, v1, color, nx, ny, nz);
                this.corner(x + ax, y + ay, z + az, u1, v0, color, nx, ny, nz);
            }
        }

        private void corner(float x, float y, float z, float u, float v, int color, float nx, float ny, float nz) {
            this.out.addVertex(this.pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(this.light).setNormal(this.pose, nx, ny, nz);
        }
    }
}
