package dev.skyborne.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.RisingAir;
import dev.skyborne.network.AchievePayload;
import dev.skyborne.network.SeawardPayload;
import dev.skyborne.registry.ModSounds;
import dev.skyborne.world.Isles;
import dev.skyborne.world.Skerries;
import dev.skyborne.world.TrappingsFeature;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Birds, going round and round with their wings held still. Where they do that, the air is going up, and it'll take a dragon up
 * as well. Gulls over the rocks at sea, and something darker over the fields when the sun's out. They get out of your way.
 *
 * Nobody sends them: every computer works out the same ones for itself, from the day and the place.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class Birds {
    private static final ContextKey<Seen> SEEN = new ContextKey<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "birds"));
    private static final RenderType FEATHERS = RenderTypes.entityCutout(Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/birds.png"));
    /** Country is divided up into squares this big, and about half of them have warm air over them on any day. */
    private static final int CELL = 208, FAR = 300;

    /** One flock. {@code low} is how far down they come, {@code tight} how close in they turn. */
    private record Flock(RisingAir.Column air, boolean gulls, double low, double tight, int count, long seed) {}

    private record Seen(List<Flock> flocks, double time, float there, @Nullable Vec3 you, int light) {}

    private static List<Skerries.Place> places = List.of();
    private static List<Flock> flocks = List.of();
    private static @Nullable ClientLevel in;
    /** How much of them there is: they come in the morning and are gone by dusk, or when it rains. */
    private static float there, thereO;
    private static double climbed;
    private static int since;

    private Birds() {}

    static void onSeaward(SeawardPayload msg) {
        places = msg.near().stream().map(SeawardPayload.One::place).toList();
        List<RisingAir.Eye> eyes = new ArrayList<>();
        for (Skerries.Place p : places) for (Skerries.Stack s : p.stacks()) {
            if (!s.eye()) continue;
            double t = 27.0 / (s.top() - p.sea()); // it leans, and the hole leans with it. Dragons are measured from the feet up
            eyes.add(new RisingAir.Eye(s.x() + s.leanX() * t, p.sea() + 26.5, s.z() + s.leanZ() * t, s.turn(), 9.2, 13));
        }
        RisingAir.eyes = eyes;
    }

    // ================================================================ where

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != in) {
            in = mc.level;
            flocks = List.of();
            RisingAir.near = List.of();
            there = thereO = 0;
            if (in == null || in.dimension() != Level.OVERWORLD) onSeaward(new SeawardPayload(List.of()));
        }
        if (in == null || mc.player == null || mc.isPaused()) return;
        boolean out = in.dimension() == Level.OVERWORLD && !in.isRaining() && sunny();
        thereO = there;
        there = Mth.approach(there, out ? 1 : 0, 0.008F);
        if (in.getGameTime() % 20 == 0) look(mc.player.position(), out);
        RandomSource r = in.getRandom();
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        for (Flock f : flocks) {
            if (there < 0.5F || r.nextInt(f.gulls ? 170 : 420) != 0) continue;
            double y = Mth.clamp(eye.y, f.low, f.air.top()), far = Math.sqrt(eye.distanceToSqr(f.air.x(), y, f.air.z()));
            if (far < 130) in.playLocalSound(f.air.x(), y, f.air.z(), f.gulls ? ModSounds.GULL.get() : ModSounds.KITE.get(), SoundSource.AMBIENT, f.gulls ? 5F : 6F, 0.9F + r.nextFloat() * 0.25F, false);
        }
        for (Skerries.Place p : places) sea(p, eye, r);
        lifted(mc);
    }

    private static boolean sunny() {
        long t = Math.floorMod(in.getOverworldClockTime(), 24000L);
        return t > 800 && t < 11800;
    }

    private static void look(Vec3 me, boolean out) {
        List<Flock> all = new ArrayList<>();
        for (Skerries.Place p : places) {
            if (p.kind() == Skerries.Kind.KETTLE) {
                all.add(new Flock(new RisingAir.Column(Skerries.poolX(p), Skerries.poolZ(p), p.sea() + 3, p.sea() + 140, 26, 1F), true, p.sea() + 48, 12, 9, p.seed()));
            } else {
                Skerries.Stack s = p.tallest();
                all.add(new Flock(new RisingAir.Column(s.x() + s.leanX(), s.z() + s.leanZ(), p.sea() + 4, s.top() + 48, s.round() + 17, 0.9F), true, s.top() - 26, s.round() + 7, 11, p.seed()));
            }
        }
        if (in.dimension() == Level.OVERWORLD && (out || there > 0)) {
            long day = Math.floorDiv(in.getOverworldClockTime(), 24000L);
            int cx = Math.floorDiv((int) me.x, CELL), cz = Math.floorDiv((int) me.z, CELL);
            for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
                Isles.Rng r = new Isles.Rng(Isles.mix(day * 31 + 7, cx + i, cz + j));
                if (r.next() > 0.5) continue;
                int x = (int) ((cx + i + 0.15 + r.next() * 0.7) * CELL), z = (int) ((cz + j + 0.15 + r.next() * 0.7) * CELL);
                if (Math.hypot(x - me.x, z - me.z) > FAR || !in.hasChunk(x >> 4, z >> 4)) continue;
                int top = TrappingsFeature.landUnder(in, x, z, in.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
                BlockState ground = in.getBlockState(new BlockPos(x, top - 1, z));
                if (top > 170 || ground.isAir() || !ground.getFluidState().isEmpty()) continue; // it's the land that gets warm
                all.add(new Flock(new RisingAir.Column(x + 0.5, z + 0.5, top + 5, top + 115, 24, 0.85F), false, top + 42, 7, 3 + r.below(4), r.bits()));
            }
        }
        flocks = all;
        // the wind always goes up a cliff; it takes a sunny day to go up off a field
        RisingAir.near = all.stream().filter(f -> f.gulls || there > 0.3F).map(Flock::air).toList();
    }

    /** White water round the feet of the rocks, and steam off the spring. */
    private static void sea(Skerries.Place p, Vec3 eye, RandomSource r) {
        if (Math.hypot(p.x() - eye.x, p.z() - eye.z) > 230 || Math.abs(eye.y - p.sea()) > 90) return;
        for (int i = 0; i < 5; i++) {
            Skerries.Stack s = p.stacks().get(r.nextInt(p.stacks().size()));
            double a = r.nextDouble() * Math.PI * 2, d = s.round() * (0.75 + r.nextDouble() * 0.4) + 0.6, x = s.x() + Math.cos(a) * d, z = s.z() + Math.sin(a) * d;
            if (eye.distanceToSqr(x, eye.y, z) > 90 * 90 || !in.getBlockState(BlockPos.containing(x, p.sea() + 1, z)).isAir()) continue;
            for (int k = 0; k < 4; k++) in.addParticle(ParticleTypes.SPLASH, x + r.nextDouble() - 0.5, p.sea() + 1.05, z + r.nextDouble() - 0.5, Math.cos(a) * 0.1, 0.2, Math.sin(a) * 0.1);
        }
        if (p.kind() != Skerries.Kind.KETTLE || r.nextInt(3) != 0) return;
        double a = r.nextDouble() * Math.PI * 2, d = 4 + r.nextDouble() * 10, x = Skerries.poolX(p) + Math.cos(a) * d, z = Skerries.poolZ(p) + Math.sin(a) * d;
        if (eye.distanceToSqr(x, p.sea(), z) < 110 * 110) in.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, p.sea() + 1.2, z, (r.nextDouble() - 0.5) * 0.01, 0.03 + r.nextDouble() * 0.02, (r.nextDouble() - 0.5) * 0.01);
    }

    /** A long way up, and it was the air that did it. */
    private static void lifted(Minecraft mc) {
        if (mc.player.getVehicle() instanceof DragonEntity d && d.getControllingPassenger() == mc.player && d.isFlyingNow() && RisingAir.at(d.getX(), d.getY(), d.getZ()) > 0.05F) {
            since = 0;
            climbed += Math.max(0, d.getY() - d.yo);
            if (climbed > 45) {
                climbed = -1.0E6;
                ClientPacketDistributor.sendToServer(new AchievePayload("rising_air"));
            }
        } else if (++since > 60) {
            climbed = 0;
        }
    }

    // ================================================================ drawing them

    @SubscribeEvent
    static void onExtract(ExtractLevelRenderStateEvent event) {
        float pt = event.getDeltaTracker().getGameTimeDeltaPartialTick(false), some = Mth.lerp(pt, thereO, there);
        if (in == null || flocks.isEmpty() || some <= 0) return;
        Vec3 you = Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.getPosition(pt);
        event.getRenderState().setRenderData(SEEN, new Seen(flocks, in.getGameTime() % 2000000L + pt, some, you, 15 << 20));
    }

    @SubscribeEvent
    static void onSubmit(SubmitCustomGeometryEvent event) {
        Seen s = event.getLevelRenderState().getRenderData(SEEN);
        if (s == null) return;
        Vec3 eye = event.getLevelRenderState().cameraRenderState.pos;
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), FEATHERS, (pose, buffer) -> {
            Brush b = new Brush(pose, buffer, s.light);
            double[] p = new double[3], q = new double[3];
            for (Flock f : s.flocks) for (int i = 0; i < f.count; i++) one(b, f, i, s, eye, p, q);
        });
    }

    /** Up in the middle, slowly, and down again round the outside, for ever. */
    private static void where(Flock f, int i, double t, double[] out) {
        double h1 = Isles.hash(i, 1, f.seed), h2 = Isles.hash(i, 2, f.seed), h3 = Isles.hash(i, 3, f.seed);
        double round = (0.013 + h1 * 0.005) * (f.gulls ? 1.15 : 0.85), k = Mth.frac(t / (1900 + h2 * 900) + h3), up = k < 0.7 ? k / 0.7 : 1 - (k - 0.7) / 0.3, down = k < 0.7 ? 0 : Math.sin((k - 0.7) / 0.3 * Math.PI);
        double a = t * round + h2 * Math.PI * 2, r = f.tight + h1 * 5 + down * 15 + Math.sin(t * 0.011 + h3 * 9) * 1.5;
        out[0] = f.air.x() + Math.cos(a) * r;
        out[1] = f.low + (f.air.top() - 6 - f.low) * (up * up * (3 - 2 * up)) + Math.sin(t * 0.03 + h1 * 9) * 0.6;
        out[2] = f.air.z() + Math.sin(a) * r;
    }

    private static void one(Brush b, Flock f, int i, Seen s, Vec3 eye, double[] p, double[] q) {
        where(f, i, s.time, p);
        where(f, i, s.time + 2, q);
        double fx = q[0] - p[0], fy = q[1] - p[1], fz = q[2] - p[2], n = Math.sqrt(fx * fx + fz * fz), hurry = 0;
        if (s.you != null) { // they'd rather not
            double dx = p[0] - s.you.x, dy = p[1] - s.you.y, dz = p[2] - s.you.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 16 && d > 0.01) {
                hurry = 1 - d / 16;
                double push = 14 * hurry * hurry / d;
                p[0] += dx * push;
                p[1] += dy * push + 3 * hurry * hurry;
                p[2] += dz * push;
            }
        }
        double x = p[0] - eye.x, y = p[1] - eye.y, z = p[2] - eye.z, far = Math.sqrt(x * x + y * y + z * z);
        if (far > 420) return;
        float h = (float) Isles.hash(i, 4, f.seed), size = (f.gulls ? 0.85F : 1.15F) * (0.9F + h * 0.25F) * s.there * (1 + (float) far / 210F);
        double t = s.time + h * 700;
        // held out still nearly all the time, with a beat or two when it feels like it
        float beating = Mth.clamp((float) Math.sin(t * 0.027) * 7F - 5.6F, 0, 1);
        beating = Math.max(beating, (float) Math.min(1, hurry * 2.5));
        float wing = Mth.lerp(beating, 0.13F + 0.05F * (float) Math.sin(t * 0.09), (float) Math.sin(t * (0.55 + hurry * 0.4)) * 0.75F);
        b.place((float) x, (float) y, (float) z, (float) Math.atan2(-fx, fz), (float) Math.atan2(fy, Math.max(n, 0.01)) * 0.6F, -0.42F + (float) Math.sin(t * 0.04) * 0.08F, size);
        b.bird(wing, f.gulls ? 0 : 8);
    }

    /** Six flat pieces, each in one or two colours: a square of {@code birds.png} for every part. */
    private static final class Brush {
        private final PoseStack.Pose pose;
        private final VertexConsumer out;
        private final int light;
        private float ox, oy, oz, rx, ry, rz, ux, uy, uz, fx, fy, fz;

        Brush(PoseStack.Pose pose, VertexConsumer out, int light) {
            this.pose = pose;
            this.out = out;
            this.light = light;
        }

        void place(float x, float y, float z, float yaw, float climb, float bank, float size) {
            this.ox = x;
            this.oy = y;
            this.oz = z;
            float cy = Mth.cos(yaw), sy = Mth.sin(yaw), cp = Mth.cos(climb), sp = Mth.sin(climb), cb = Mth.cos(bank) * size, sb = Mth.sin(bank) * size;
            this.fx = -sy * cp * size;
            this.fy = sp * size;
            this.fz = cy * cp * size;
            float lx = -cy, lz = -sy, vx = sy * sp, vy = cp, vz = -cy * sp;
            this.rx = lx * cb + vx * sb;
            this.ry = vy * sb;
            this.rz = lz * cb + vz * sb;
            this.ux = vx * cb - lx * sb;
            this.uy = vy * cb;
            this.uz = vz * cb - lz * sb;
        }

        void bird(float wing, int row) {
            // body: a long thin box without ends, and a beak
            float w = 0.11F, h = 0.1F;
            this.quad(row, 0, -w, h, -0.42F, w, h, -0.42F, w * 0.8F, h, 0.42F, -w * 0.8F, h, 0.42F);
            this.quad(row, 1, -w, -h, 0.42F, w, -h, 0.42F, w * 0.5F, -h * 0.4F, -0.42F, -w * 0.5F, -h * 0.4F, -0.42F);
            this.quad(row, 1, -w, h, -0.42F, -w * 0.8F, h, 0.42F, -w, -h, 0.42F, -w * 0.5F, -h * 0.4F, -0.42F);
            this.quad(row, 1, w, h, -0.42F, w * 0.8F, h, 0.42F, w, -h, 0.42F, w * 0.5F, -h * 0.4F, -0.42F);
            this.quad(row, 5, -0.035F, 0.02F, 0.42F, 0.035F, 0.02F, 0.42F, 0.01F, -0.02F, 0.58F, -0.01F, -0.02F, 0.58F);
            // tail
            this.quad(row, 2, -0.07F, h * 0.6F, -0.4F, 0.07F, h * 0.6F, -0.4F, 0.17F, h * 0.5F, -0.72F, -0.17F, h * 0.5F, -0.72F);
            // wings: up from the shoulder, and then not quite so far
            float a = wing + 0.12F, c = wing * 1.35F - 0.16F, y0 = 0.05F, x1 = 0.09F + Mth.cos(a) * 0.62F, y1 = y0 + Mth.sin(a) * 0.62F, x2 = x1 + Mth.cos(c) * 0.72F, y2 = y1 + Mth.sin(c) * 0.72F;
            float x3 = x1 + Mth.cos(c) * 0.42F, y3 = y1 + Mth.sin(c) * 0.42F;
            for (int side = -1; side <= 1; side += 2) {
                this.quad(row, 3, 0.09F * side, y0, 0.24F, x1 * side, y1, 0.32F, x1 * side, y1, -0.06F, 0.09F * side, y0, -0.16F);
                this.quad(row, 3, x1 * side, y1, 0.32F, x3 * side, y3, 0.16F, x3 * side, y3, -0.13F, x1 * side, y1, -0.06F);
                this.quad(row, 4, x3 * side, y3, 0.16F, x2 * side, y2, -0.1F, x2 * side, y2, -0.17F, x3 * side, y3, -0.13F);
            }
        }

        private void quad(int row, int colour, float... c) {
            float ax = c[3] - c[0], ay = c[4] - c[1], az = c[5] - c[2], bx = c[9] - c[0], by = c[10] - c[1], bz = c[11] - c[2];
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            if (ny < 0) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
            float wx = this.rx * nx + this.ux * ny + this.fx * nz, wy = this.ry * nx + this.uy * ny + this.fy * nz, wz = this.rz * nx + this.uz * ny + this.fz * nz, n = Mth.sqrt(wx * wx + wy * wy + wz * wz);
            if (n < 1.0E-7F) return;
            for (int i = 0; i < 4; i++) {
                float px = c[i * 3], py = c[i * 3 + 1], pz = c[i * 3 + 2];
                this.out.addVertex(this.pose, this.ox + this.rx * px + this.ux * py + this.fx * pz, this.oy + this.ry * px + this.uy * py + this.fy * pz, this.oz + this.rz * px + this.uz * py + this.fz * pz)
                        .setColor(-1).setUv((colour * 2 + 1) / 16F, (row + 1) / 16F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(this.light).setNormal(this.pose, wx / n, wy / n, wz / n);
            }
        }
    }
}
