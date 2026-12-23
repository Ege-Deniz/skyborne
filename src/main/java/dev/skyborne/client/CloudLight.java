package dev.skyborne.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.ElderEntity;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.flight.FlightState;
import dev.skyborne.network.SkyPayload;
import dev.skyborne.world.CloudNight;
import dev.skyborne.world.WeatherTop;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * On a clear night with hardly any moon a wingtip that touches a cloud leaves a line of pale light in it. The line stays where it
 * is, goes along with the clouds, and takes half a minute to go out. You can write with it, if you're quick. Where there's no
 * cloud there's no line. And if you're anywhere near, they glimmer a little by themselves, so that you'd want to know why.
 *
 * It's ribbons, not particles: a point every couple of blocks, and none that are too far off to see.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class CloudLight {
    private static final ContextKey<List<Shape>> KEY = new ContextKey<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "cloud_light"));
    private static final int LIFE = 20 * 32, FADING = 20 * 20, MOST = 1400;
    private static final double STEP = 2.4, SEEN = 112, NEAR = 70, DRIFT = 0.03; // as fast as the clouds go
    private static final int CELL = 12, SQUARE = 4; // clouds are cut out in squares of twelve, and light is laid on them in fours

    private static final List<Strand> STRANDS = new ArrayList<>();
    /** The lines being drawn at the moment, by who is drawing them and with what. */
    private static final Map<Long, Strand> PENS = new HashMap<>();
    private static final List<ElderEntity> ELDERS = new ArrayList<>();
    private static final List<Glimmer> GLIMMERS = new ArrayList<>();
    private static final Set<UUID> TOLD = new HashSet<>();
    private static @Nullable ClientLevel in;
    private static boolean night;
    private static int now, shown;
    private static float under, top;
    private static double drawn;
    /** The picture the game cuts its clouds out of. Without it there's cloud everywhere, for all anybody knows. */
    private static boolean @Nullable [] picture;
    private static int cellsX, cellsZ;

    private CloudLight() {}

    /** One line. Points are where they were when they were made; what the clouds have moved since is added when it's drawn. */
    private static final class Strand {
        final List<Vec3> at = new ArrayList<>();
        final List<Integer> born = new ArrayList<>();
        final float y, half, glow, strong;
        int touched;

        Strand(float y, float half, float glow, float strong) {
            this.y = y;
            this.half = half;
            this.glow = glow;
            this.strong = strong;
        }
    }

    /** A bit of a cloud that has thought of something. Where it is, is on the cloud: it goes where that goes. */
    private record Glimmer(double x, double z, int born, int life, float size) {}

    /** Something to draw this frame, in quads: four corners after each other, each with its own strength. */
    private record Shape(float[] xyz, float[] strong, int rgb) {}

    /** For testing: never mind the moon. */
    static void show() {
        shown = 20 * 60 * 5;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != in) {
            in = mc.level;
            STRANDS.clear();
            PENS.clear();
            ELDERS.clear();
            GLIMMERS.clear();
            night = false;
            drawn = shown = 0;
            if (in == null) TOLD.clear();
        }
        if (in == null || mc.player == null || mc.isPaused()) return;
        now++;
        if (shown > 0) shown--;
        CloudStatus clouds = mc.options.getCloudStatus();
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        boolean was = night;
        if (now % 20 == 0) night = clouds != CloudStatus.OFF && (shown > 0 && in.dimension() == net.minecraft.world.level.Level.OVERWORLD || CloudNight.is(in, eye));
        if (night && !was) picture(mc);
        ELDERS.clear();
        GLIMMERS.removeIf(g -> now - g.born > g.life);
        if (!night && STRANDS.isEmpty()) return;
        under = WeatherTop.deck(in, eye);
        top = clouds == CloudStatus.FAST ? under : under + (float) WeatherTop.THICK;
        if (night && GLIMMERS.size() < 9 && Math.abs(eye.y - top) < NEAR && in.getRandom().nextInt(4) == 0) {
            double a = in.getRandom().nextDouble() * Math.PI * 2, far = 16 + in.getRandom().nextDouble() * 80, x = eye.x + Math.cos(a) * far, z = eye.z + Math.sin(a) * far;
            if (cloudy(x, z)) GLIMMERS.add(new Glimmer(x + drift(0), z, now, 80 + in.getRandom().nextInt(70), 5 + in.getRandom().nextFloat() * 5));
        }
        if (night && Math.abs(eye.y - top) < 90) for (Entity e : in.entitiesForRendering()) {
            if (e instanceof DragonEntity d && d.isFlyingNow() && d.distanceToSqr(eye) < 96 * 96) wings(d);
            else if (e instanceof ElderEntity elder && elder.isLight()) {
                ELDERS.add(elder);
                Vec3 dir = Vec3.directionFromRotation(0, elder.getYRot()), side = new Vec3(-dir.z, 0, dir.x), at = elder.position().subtract(dir.scale(6));
                double beat = 17 + 1.5 * Math.sin(now * 0.05);
                pen(elder, 2, at.subtract(side.scale(beat)), top, 0.35F, 2.6F, 0.8F);
                pen(elder, 3, at.add(side.scale(beat)), top, 0.35F, 2.6F, 0.8F);
                pen(elder, 4, at.subtract(dir.scale(20)), top, 0.6F, 5F, 0.7F);
            }
        }
        PENS.values().removeIf(s -> now - s.touched > 3);
        if (now % 10 == 0) tidy();
    }

    /** Where its wingtips are: half its wingspan out to the side, less with the wings drawn in, and round with it when it rolls. */
    private static void wings(DragonEntity d) {
        if (d.getDeltaMovement().lengthSqr() < 0.04 && d.position().subtract(d.xo, d.yo, d.zo).lengthSqr() < 0.04) return;
        FlightState f = d.flight;
        boolean dive = d.getFlightPose() == FlightPose.DIVE;
        double span = d.getSpecies().halfSpan * d.getScale() * d.getAgeScale(), across = span * (dive ? 0.56 : 1), back = span * (dive ? 0.8 : 0.1);
        double yaw = Math.toRadians(d.getYRot()), roll = Math.toRadians(f.bank + f.barrel);
        Vec3 side = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)), fwd = Vec3.directionFromRotation(d.getXRot(), d.getYRot()), up = side.cross(fwd);
        Vec3 arm = side.scale(Math.cos(roll) * across).subtract(up.scale(Math.sin(roll) * across));
        Vec3 mid = d.position().add(0, d.getBbHeight() * 0.62, 0).subtract(fwd.scale(back));
        boolean one = touch(d, 0, mid.subtract(arm)), two = touch(d, 1, mid.add(arm));
        if (!(one || two) || !d.isLocallySteered()) return;
        drawn += d.position().subtract(d.xo, d.yo, d.zo).length();
        if (drawn > 70 && TOLD.add(d.getUUID())) ClientPacketDistributor.sendToServer(new SkyPayload(SkyPayload.CLOUD_LIGHT));
    }

    /** From just under a cloud to just over it, eight blocks in all. The line is on whichever side of it the wing is. */
    private static boolean touch(DragonEntity d, int tip, Vec3 at) {
        double mid = (under + top) / 2;
        if (Math.abs(at.y - mid) > 4 || !cloudy(at.x, at.z)) return false;
        Strand s = PENS.get(id(d, tip));
        float side = s != null && Math.abs(at.y - mid) < 1 ? s.y : at.y < mid ? under : top;
        pen(d, tip, at, side, 0.09F + 0.02F * d.getScale(), 1.1F, 1F);
        return true;
    }

    private static long id(Entity who, int which) {
        return (long) who.getId() << 3 | which;
    }

    /** What the clouds have moved, at this time, in the direction they go. */
    private static double drift(float pt) {
        return in == null ? 0 : (in.getGameTime() % (Math.max(1, cellsX) * 400L) + pt) * DRIFT;
    }

    private static void picture(Minecraft mc) {
        picture = null;
        try (InputStream file = mc.getResourceManager().open(Identifier.withDefaultNamespace("textures/environment/clouds.png")); NativeImage image = NativeImage.read(file)) {
            cellsX = image.getWidth();
            cellsZ = image.getHeight();
            boolean[] all = new boolean[cellsX * cellsZ];
            for (int i = 0; i < all.length; i++) all[i] = ARGB.alpha(image.getPixel(i % cellsX, i / cellsX)) >= 10;
            picture = all;
        } catch (IOException e) {
            Skyborne.LOGGER.warn("No picture of the clouds to go by", e);
        }
    }

    /** Whether there's a cloud at this spot just now. The same sum the game does when it draws them. */
    private static boolean cloudy(double x, double z) {
        return cell(Mth.floor((x + drift(0)) / CELL), Mth.floor((z + 3.96) / CELL));
    }

    private static boolean cell(int x, int z) {
        return picture == null || picture[Math.floorMod(x, cellsX) + Math.floorMod(z, cellsZ) * cellsX];
    }

    private static void pen(Entity who, int which, Vec3 at, float y, float half, float glow, float strong) {
        if (!cloudy(at.x, at.z)) return;
        long id = id(who, which);
        Strand s = PENS.get(id);
        if (s != null && Math.abs(s.y - y) > 1) s = null; // through to the other side
        if (s != null) {
            s.touched = now;
            double far = s.at.getLast().distanceTo(at);
            if (far < STEP * (half > 0.3F ? 2 : 1)) return;
            if (far > 14) s = null; // it didn't fly there
        }
        if (s == null) {
            s = new Strand(y, half, glow, strong);
            s.touched = now;
            STRANDS.add(s);
            PENS.put(id, s);
        }
        s.at.add(new Vec3(at.x, y, at.z));
        s.born.add(now);
    }

    private static void tidy() {
        int all = 0;
        for (Strand s : STRANDS) all += s.at.size();
        for (Iterator<Strand> it = STRANDS.iterator(); it.hasNext(); ) {
            Strand s = it.next();
            int old = 0;
            while (old < s.at.size() && (now - s.born.get(old) > LIFE || all > MOST)) {
                old++;
                all--;
            }
            if (old > 0) {
                s.at.subList(0, old).clear();
                s.born.subList(0, old).clear();
            }
            if (s.at.isEmpty()) {
                it.remove();
                PENS.values().remove(s);
            }
        }
    }

    // ================================================================ what you see

    @SubscribeEvent
    static void onExtract(ExtractLevelRenderStateEvent event) {
        if (event.getLevel() != in || STRANDS.isEmpty() && ELDERS.isEmpty() && GLIMMERS.isEmpty() || Minecraft.getInstance().options.getCloudStatus() == CloudStatus.OFF) return;
        Vec3 eye = event.getCamera().position();
        float pt = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        List<Shape> all = new ArrayList<>();
        for (Strand s : STRANDS) if (s.at.size() > 1) {
            line(all, s, eye, pt, true);
            line(all, s, eye, pt, false);
        }
        for (ElderEntity e : ELDERS) {
            float born = Mth.clamp((e.tickCount + pt) / 40F, 0F, 1F);
            Vec3 dir = Vec3.directionFromRotation(0, e.getYRot(pt)), at = e.getPosition(pt), mid = at.add(dir.scale(5));
            pool(all, eye, pt, at.x + drift(pt), at.z, dir, 34, 7, 0.34F * born, 0.6F);
            pool(all, eye, pt, mid.x + drift(pt), mid.z, dir, 8, 21, 0.26F * born, 0.6F);
        }
        for (Glimmer g : GLIMMERS) {
            float up = Mth.sin(Mth.clamp((now + pt - g.born) / g.life, 0F, 1F) * Mth.PI), near = Mth.clamp((float) (NEAR - Math.abs(eye.y - top)) / 25F, 0F, 1F);
            pool(all, eye, pt, g.x, g.z, new Vec3(1, 0, 0), g.size, g.size, 0.2F * up * up * near, 0F);
        }
        if (!all.isEmpty()) event.getRenderState().setRenderData(KEY, all);
    }

    /** Twice over: a wide faint one lying on the cloud, and a thin bright one that turns to face you. */
    private static void line(List<Shape> all, Strand s, Vec3 eye, float pt, boolean wide) {
        int n = s.at.size(), quads = 0;
        float[] xyz = new float[(n - 1) * 12], strong = new float[(n - 1) * 4];
        Vec3 a0 = null, b0 = null;
        float was = 0;
        double off = (wide ? 0.12 : 0.3) * (s.y < top - 1 || under == top && eye.y < top ? -1 : 1); // on the outside of the cloud
        for (int i = 0; i < n; i++) {
            float age = now + pt - s.born.get(i);
            Vec3 here = s.at.get(i).add(-age * DRIFT, off, 0).subtract(eye);
            double far = here.length();
            float how = s.strong * Mth.clamp(age / 8F, 0F, 1F) * Mth.clamp((LIFE - age) / FADING, 0F, 1F) * Mth.clamp((float) (SEEN - far) / 30F, 0F, 1F);
            if (i == 0 || i == n - 1) how = 0; // ends that aren't cut off
            how *= 0.86F + 0.14F * Mth.sin(i * 0.9F + (now + pt) * 0.06F);
            Vec3 along = s.at.get(Math.min(i + 1, n - 1)).subtract(s.at.get(Math.max(i - 1, 0)));
            Vec3 side = (wide ? new Vec3(-along.z, 0, along.x) : along.cross(here)).normalize().scale(wide ? s.glow * (0.7 + age / LIFE) : s.half);
            Vec3 a = here.add(side), b = here.subtract(side);
            if (a0 != null && (how > 0.01F || was > 0.01F)) {
                corner(xyz, strong, quads * 4, a0, was);
                corner(xyz, strong, quads * 4 + 1, b0, was);
                corner(xyz, strong, quads * 4 + 2, b, how);
                corner(xyz, strong, quads * 4 + 3, a, how);
                quads++;
            }
            a0 = a;
            b0 = b;
            was = how;
        }
        if (quads == 0) return;
        for (int i = 0; i < quads * 4; i++) strong[i] *= wide ? 0.2F : 0.85F;
        all.add(new Shape(java.util.Arrays.copyOf(xyz, quads * 12), java.util.Arrays.copyOf(strong, quads * 4), wide ? 0x54B4DC : 0xC4F0FF));
    }

    /** A soft oval of light lying on the clouds, on the side you see them from. Between them there's less for it to lie on. */
    private static void pool(List<Shape> all, Vec3 eye, float pt, double cx, double cz, Vec3 dir, double along, double across, float how, float bare) {
        double r = Math.max(along, across), drift = drift(pt);
        int x0 = Mth.floor((cx - r) / SQUARE), x1 = Mth.floor((cx + r) / SQUARE), z0 = Mth.floor((cz + 3.96 - r) / SQUARE), z1 = Mth.floor((cz + 3.96 + r) / SQUARE), q = 0;
        float[] xyz = new float[(x1 - x0 + 1) * (z1 - z0 + 1) * 12], strong = new float[(x1 - x0 + 1) * (z1 - z0 + 1) * 4];
        double y = (eye.y < (under + top) / 2 ? under - 0.2 : top + 0.2) - eye.y;
        for (int i = x0; i <= x1; i++) for (int k = z0; k <= z1; k++) {
            float most = how * (cell(Math.floorDiv(i, CELL / SQUARE), Math.floorDiv(k, CELL / SQUARE)) ? 1F : bare), any = 0;
            for (int c = 0; c < 4; c++) {
                double x = (i + (c == 1 || c == 2 ? 1 : 0)) * SQUARE, z = (k + (c > 1 ? 1 : 0)) * SQUARE - 3.96, dx = x - cx, dz = z - cz;
                double a = (dx * dir.x + dz * dir.z) / along, b = (dz * dir.x - dx * dir.z) / across, mid = Math.max(0, 1 - a * a - b * b);
                corner(xyz, strong, q * 4 + c, new Vec3(x - drift - eye.x, y, z - eye.z), (float) (most * mid * mid));
                any = Math.max(any, strong[q * 4 + c]);
            }
            if (any > 0.004F) q++;
        }
        if (q > 0) all.add(new Shape(java.util.Arrays.copyOf(xyz, q * 12), java.util.Arrays.copyOf(strong, q * 4), 0x6CC4E8));
    }

    private static void corner(float[] xyz, float[] strong, int i, Vec3 at, float how) {
        xyz[i * 3] = (float) at.x;
        xyz[i * 3 + 1] = (float) at.y;
        xyz[i * 3 + 2] = (float) at.z;
        strong[i] = how;
    }

    static boolean shines(LevelRenderState state) {
        return state.getRenderData(KEY) != null;
    }

    static void shine(LevelRenderState state, PoseStack.Pose pose, VertexConsumer buffer) {
        List<Shape> all = state.getRenderData(KEY);
        if (all == null) return;
        for (Shape s : all) {
            for (int i = 0; i < s.strong.length; i++) {
                buffer.addVertex(pose, s.xyz[i * 3], s.xyz[i * 3 + 1], s.xyz[i * 3 + 2])
                        .setColor(s.rgb >> 16 & 255, s.rgb >> 8 & 255, s.rgb & 255, Mth.clamp(Math.round(s.strong[i] * 255), 0, 255));
            }
        }
    }
}
