package dev.skyborne.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import dev.skyborne.Skyborne;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.network.SkyPayload;
import dev.skyborne.world.WeatherTop;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.WeatherEffectRenderer.ColumnInstance;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.LightmapRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Up through a storm and out of the top of it. For a moment there's nothing but grey, and then it's dry and quiet and there are
 * stars, the clouds have run together into a floor, and the lightning is somewhere under it. If it's only rain, the floor is thin
 * enough to find your way home through.
 *
 * Nothing here pretends the rain has stopped. The game goes on knowing exactly how hard it's raining; it's only that everything
 * you can see is taken, from the clouds up, from the sky as it would be without it.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class OverTheWeather {
    private static final ContextKey<Sea> SEA = new ContextKey<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "sea_of_cloud"));
    private static final int CELL = 32, CELLS = 9; // the floor near you, in squares; beyond them it's all one colour
    private static final float REACH = CELL * CELLS;

    /** The sky as it would be with no weather in it, for this level. */
    private static @Nullable EnvironmentAttributeSystem clear;
    private static @Nullable ClientLevel in;
    private static final Vector3f sky = new Vector3f(), fog = new Vector3f(), light = new Vector3f();
    private static final Vector4f sunset = new Vector4f(), cloud = new Vector4f();
    private static float stars, daylight;
    private static boolean known;

    private static float deck, climbing, lit, litO;
    private static double eyeWas;
    private static boolean below;
    private static int rumbleIn;
    private static final List<Flash> FLASHES = new ArrayList<>();
    private static final Set<UUID> TOLD = new HashSet<>();

    private OverTheWeather() {}

    /** Lightning seen from the other side: a patch of light under the clouds that stutters and goes out. */
    private static final class Flash {
        final double x, z;
        final float strong;
        int age;

        Flash(double x, double z, float strong) {
            this.x = x;
            this.z = z;
            this.strong = strong;
        }

        float at(float pt) {
            float t = this.age + pt;
            return this.strong * Math.max(pulse(t, 0), Math.max(0.55F * pulse(t, 4), 0.8F * pulse(t, 7)));
        }

        private static float pulse(float t, float from) {
            return t < from ? 0 : (float) Math.exp(-(t - from) * 0.42F);
        }
    }

    private record Glow(double x, double z, float strong) {}

    /** What there is to draw this frame. Colours are 0xRRGGBB. */
    private record Sea(double y, double top, float solid, float edge, int near, int far, double drift, List<Glow> glows) {}

    // ================================================================ how far out of it you are

    /** 0 in the rain, 1 once you're well clear of it. */
    private static float out(double y) {
        float t = Mth.clamp((float) (y - deck - 2) / 9F, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    /** How much of it is all round you just now. Only on the way through: somebody who lives up there can still see their house. */
    private static float inside(double y) {
        float t = 1F - Math.abs((float) (y - deck - 1.5)) / 8F;
        return t <= 0 ? 0F : t * t * (3 - 2 * t) * climbing;
    }

    private static boolean here(Camera camera) {
        return known && in != null && in.getRainLevel(1F) > 0 && camera.getFluidInCamera() == FogType.NONE;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != in) {
            in = mc.level;
            clear = null;
            known = false;
            FLASHES.clear();
            climbing = lit = litO = 0;
            if (in == null) TOLD.clear();
        }
        if (in == null || mc.player == null || mc.isPaused()) return;
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        double up = Math.abs(eye.y - eyeWas);
        eyeWas = eye.y;
        litO = lit;
        lit = 0;
        for (Iterator<Flash> it = FLASHES.iterator(); it.hasNext(); ) {
            Flash f = it.next();
            if (++f.age > 18) it.remove();
            else lit = Math.max(lit, f.at(0));
        }
        if (in.dimension() != Level.OVERWORLD || !in.canHaveWeather() || in.getRainLevel(1F) <= 0) {
            known = false;
            return;
        }
        deck = WeatherTop.deck(in, eye);
        if (eye.y < deck - 24) {
            known = false;
            below = true;
            climbing = 0;
            return;
        }
        climbing += (up > 6 ? 0 : (float) Mth.clamp((up - 0.08) / 0.35, 0, 1) - climbing) * 0.2F;
        sample(in, eye);
        if (eye.y < deck) below = true;
        if (below && eye.y > deck + 14) {
            below = false;
            // the two of you went through it together: that's worth writing down, once
            if (in.getRainLevel(1F) > 0.6F && mc.player.getVehicle() instanceof DragonEntity d && d.isLocallySteered() && d.flight.flying && TOLD.add(d.getUUID())) {
                ClientPacketDistributor.sendToServer(new SkyPayload(SkyPayload.OVER_WEATHER));
            }
        }
        farOff(mc, eye);
    }

    /** What the sky would look like. Once a tick is plenty, and eased, because it's another colour over every biome. */
    private static void sample(ClientLevel level, Vec3 at) {
        if (clear == null) {
            EnvironmentAttributeSystem.Builder b = EnvironmentAttributeSystem.builder().addStaticLayers(level);
            level.dimensionType().timelines().forEach(t -> b.addTimelineLayer(t, level.clockManager()));
            clear = b.build();
        }
        clear.invalidateTickCache();
        float k = known ? 0.12F : 1F;
        sky.lerp(clear.getValue(EnvironmentAttributes.SKY_COLOR, at), k);
        fog.lerp(clear.getValue(EnvironmentAttributes.FOG_COLOR, at), k);
        light.lerp(clear.getValue(EnvironmentAttributes.SKY_LIGHT_COLOR, at), k);
        sunset.lerp(clear.getValue(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, at), k);
        cloud.lerp(clear.getValue(EnvironmentAttributes.CLOUD_COLOR, at), k);
        stars = Mth.lerp(k, stars, clear.getValue(EnvironmentAttributes.STAR_BRIGHTNESS, at));
        daylight = Mth.lerp(k, daylight, clear.getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, at));
        known = true;
    }

    // ================================================================ what you see

    @SubscribeEvent(priority = EventPriority.LOW)
    static void onExtract(ExtractLevelRenderStateEvent event) {
        LevelRenderState state = event.getRenderState();
        Minecraft mc = Minecraft.getInstance();
        if (!known || event.getLevel() != in || in.getRainLevel(1F) <= 0) return;
        double y = event.getCamera().position().y;
        int top = Mth.ceil(deck);
        cut(state.weatherRenderState.rainColumns, top);
        cut(state.weatherRenderState.snowColumns, top);
        state.weatherRenderState.intensity *= Mth.clamp((float) (deck + WeatherTop.THICK - y) / 5F, 0F, 1F); // thins out on the way up
        float t = out(y);
        if (t <= 0) return;
        float pt = event.getDeltaTracker().getGameTimeDeltaPartialTick(false), flash = Mth.lerp(pt, litO, lit);

        SkyRenderState s = state.skyRenderState;
        if (s.skyColor != null) s.skyColor = new Vector3f(s.skyColor).lerp(sky, t);
        if (s.sunriseAndSunsetColor != null) s.sunriseAndSunsetColor = new Vector4f(s.sunriseAndSunsetColor).lerp(sunset, t);
        float seen = t * (1 - inside(y));
        s.starBrightness = Mth.lerp(seen, s.starBrightness, stars);
        s.rainBrightness = Mth.lerp(seen, s.rainBrightness, 1F); // the sun, the moon and the rest of it
        LightmapRenderState lamp = mc.gameRenderer.gameRenderState().lightmapRenderState;
        if (lamp.needsUpdate) { // otherwise it's last tick's, and has been through here already
            lamp.skyFactor = Mth.lerp(t, lamp.skyFactor, daylight);
            lamp.skyLightColor = new Vector3f(lamp.skyLightColor).lerp(light, t);
        }

        Vector4f c = ARGB.vector4fFromARGB32(state.cloudColor) instanceof Vector4f v ? v : new Vector4f(ARGB.vector4fFromARGB32(state.cloudColor));
        float alpha = c.w;
        c.lerp(cloud, t * 0.6F).lerp(new Vector4f(0.86F, 0.9F, 1F, 1F), t * Math.min(0.3F, flash * 0.3F));
        c.w = alpha;
        state.cloudColor = ARGB.colorFromVector4f(c);

        CloudStatus clouds = event.getOptionsRenderState().cloudStatus;
        // under a storm there's nothing to see. In plain rain the hills and the coast still show, best straight down
        float storm = Mth.clamp(in.getThunderLevel(pt), 0F, 1F), much = t * Math.min(1F, in.getRainLevel(pt) * 1.4F);
        float solid = Mth.lerp(storm, 0.34F, 0.88F) * much, edge = Mth.lerp(storm, 0.6F, 0.88F) * much;
        if (clouds == CloudStatus.OFF || solid < 0.02F || y < deck + 3) return;
        Vector4f grey = new Vector4f(c).mul(1.05F);
        Vector4f haze = event.getCamera().getFluidInCamera() == FogType.NONE ? new Vector4f(state.cameraRenderState.fogData.color) : grey;
        List<Glow> glows = new ArrayList<>();
        if (!mc.options.hideLightningFlash().get()) for (Flash f : FLASHES) {
            float strong = f.at(pt) * t;
            if (strong > 0.02F) glows.add(new Glow(f.x, f.z, strong));
        }
        boolean flat = clouds == CloudStatus.FAST;
        state.setRenderData(SEA, new Sea(flat ? deck - 0.4 : deck + 2.2, flat ? deck : deck + WeatherTop.THICK, solid, edge, rgb(grey), rgb(haze), (in.getGameTime() % 1000000L + pt) * 0.03, glows));
    }

    private static int rgb(Vector4f c) {
        return ARGB.colorFromFloat(1F, Mth.clamp(c.x, 0F, 1F), Mth.clamp(c.y, 0F, 1F), Mth.clamp(c.z, 0F, 1F)) & 0xFFFFFF;
    }

    /** It comes out of the clouds, not out of the air above them. */
    private static void cut(List<ColumnInstance> columns, int top) {
        for (Iterator<ColumnInstance> it = columns.iterator(); it.hasNext(); ) if (it.next().bottomY() >= top) it.remove();
        for (int i = 0; i < columns.size(); i++) {
            ColumnInstance c = columns.get(i);
            if (c.topY() > top) columns.set(i, new ColumnInstance(c.x(), c.z(), c.bottomY(), top, c.uOffset(), c.vOffset() + (c.topY() - top) * 0.25F, c.lightCoords()));
        }
    }

    @SubscribeEvent
    static void onFogColor(ViewportEvent.ComputeFogColor event) {
        Camera camera = event.getCamera();
        if (!here(camera) || blind(camera)) return;
        double y = camera.position().y;
        float t = out(y), b = inside(y);
        if (t <= 0 && b <= 0) return;
        Vector3f now = new Vector3f(event.getRed(), event.getGreen(), event.getBlue());
        if (t > 0) now.lerp(clearFog(camera, event.getPartialTick()), t);
        if (b > 0) now.lerp(new Vector3f(cloud.x, cloud.y, cloud.z).mul(0.62F), b);
        event.setRed(now.x);
        event.setGreen(now.y);
        event.setBlue(now.z);
    }

    /** The game's own sum for the colour of the distance, done with the weather left out. */
    private static Vector3f clearFog(Camera camera, float pt) {
        Vector3f c = new Vector3f(fog);
        int far = Minecraft.getInstance().options.getEffectiveRenderDistance();
        if (far >= 4) {
            float sun = camera.attributeProbe().getValue(EnvironmentAttributes.SUN_ANGLE, pt) * Mth.DEG_TO_RAD;
            float towards = camera.forwardVector().dot(Mth.sin(sun) > 0F ? -1F : 1F, 0F, 0F);
            if (towards > 0F && sunset.w > 0F) c.lerp(new Vector3f(sunset.x, sunset.y, sunset.z), towards * sunset.w);
        }
        float end = Math.min(camera.attributeProbe().getValue(EnvironmentAttributes.SKY_FOG_END_DISTANCE, pt) / 16F, far);
        return c.lerp((Vector3fc) sky, 1F - (float) Math.pow(Mth.clampedLerp(end / 32F, 0.25F, 1F), 0.25));
    }

    @SubscribeEvent
    static void onFog(ViewportEvent.RenderFog event) {
        Camera camera = event.getCamera();
        if (event.getType() != FogType.ATMOSPHERIC || !here(camera) || blind(camera) || Minecraft.getInstance().gui.hud.getBossOverlay().shouldCreateWorldFog()) return;
        double y = camera.position().y;
        float t = out(y), b = inside(y);
        if (t > 0) { // you can see for miles
            float pt = event.getPartialTick();
            event.setNearPlaneDistance(Mth.lerp(t, event.getNearPlaneDistance(), camera.attributeProbe().getValue(EnvironmentAttributes.FOG_START_DISTANCE, pt)));
            event.setFarPlaneDistance(Mth.lerp(t, event.getFarPlaneDistance(), camera.attributeProbe().getValue(EnvironmentAttributes.FOG_END_DISTANCE, pt)));
        }
        if (b > 0) { // and in the middle of it, about as far as its nose
            event.setNearPlaneDistance(Mth.lerp(b, event.getNearPlaneDistance(), 2F));
            event.setFarPlaneDistance(Math.min(event.getFarPlaneDistance(), Mth.lerp((float) Math.sqrt(b), Math.min(event.getFarPlaneDistance(), 260F), 34F)));
            event.getFogData().skyEnd = Mth.lerp(b, event.getFogData().skyEnd, 34F);
            event.getFogData().cloudEnd = Math.min(event.getFogData().cloudEnd, Mth.lerp((float) Math.sqrt(b), Math.min(event.getFogData().cloudEnd, 300F), 40F));
        }
    }

    private static boolean blind(Camera camera) {
        return camera.entity() instanceof LivingEntity e && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS));
    }

    // ================================================================ the floor, and the light under it

    @SubscribeEvent
    static void onSubmit(SubmitCustomGeometryEvent event) {
        LevelRenderState state = event.getLevelRenderState();
        Sea sea = state.getRenderData(SEA);
        if (sea == null || state.cameraRenderState.pos.y < sea.y + 0.6) return;
        // while it's thin you can see the water through it, and then it has to wait for the water (see LightOnCloud)
        if (thin(state) && !Minecraft.getInstance().gameRenderer.useImprovedTransparency()) return;
        // (first of all the see-through things: everything else up here is above it)
        event.getSubmitNodeCollector().order(-1).submitCustomGeometry(event.getPoseStack(), Mist.FLOOR, (pose, buffer) -> floor(pose, buffer, sea, state.cameraRenderState.pos));
    }

    static boolean thin(LevelRenderState state) {
        Sea sea = state.getRenderData(SEA);
        return sea != null && sea.solid <= 0.8F && state.cameraRenderState.pos.y >= sea.y + 0.6;
    }

    static void mist(LevelRenderState state, PoseStack.Pose pose, VertexConsumer buffer) {
        Sea sea = state.getRenderData(SEA);
        if (sea != null) floor(pose, buffer, sea, state.cameraRenderState.pos);
    }

    /** One that leaves no mark behind it, or the game would cut its clouds off where the mist is. */
    static RenderPipeline mistPipeline() {
        return RenderPipelines.DEBUG_QUADS;
    }

    static boolean glows(LevelRenderState state) {
        Sea sea = state.getRenderData(SEA);
        return sea != null && !sea.glows.isEmpty();
    }

    static void glow(LevelRenderState state, PoseStack.Pose pose, VertexConsumer buffer) {
        Sea sea = state.getRenderData(SEA);
        if (sea == null) return;
        Vec3 eye = state.cameraRenderState.pos;
        for (Glow g : sea.glows) glow(pose, buffer, g, eye, (float) (sea.top + 0.3 - eye.y));
    }

    private static void floor(PoseStack.Pose pose, VertexConsumer buffer, Sea sea, Vec3 eye) {
        // squares that stay where they are in the clouds, and go along with them
        int gx = Mth.floor((eye.x + sea.drift) / CELL), gz = Mth.floor(eye.z / CELL);
        float y = (float) (sea.y - eye.y);
        for (int i = -CELLS; i < CELLS; i++) {
            for (int k = -CELLS; k < CELLS; k++) {
                corner(pose, buffer, sea, eye, y, gx + i, gz + k);
                corner(pose, buffer, sea, eye, y, gx + i, gz + k + 1);
                corner(pose, buffer, sea, eye, y, gx + i + 1, gz + k + 1);
                corner(pose, buffer, sea, eye, y, gx + i + 1, gz + k);
            }
        }
        // and from there to where the sky begins
        float x0 = (float) ((gx - CELLS) * CELL - sea.drift - eye.x), x1 = x0 + 2 * REACH, z0 = (float) ((gz - CELLS) * CELL - eye.z), z1 = z0 + 2 * REACH, m = 1400F;
        int a = Math.round(sea.edge * 255);
        flat(buffer, pose, y, -m, -m, m, z0, sea.far, a);
        flat(buffer, pose, y, -m, z1, m, m, sea.far, a);
        flat(buffer, pose, y, -m, z0, x0, z1, sea.far, a);
        flat(buffer, pose, y, x1, z0, m, z1, sea.far, a);
    }

    private static void flat(VertexConsumer buffer, PoseStack.Pose pose, float y, float x0, float z0, float x1, float z1, int rgb, int a) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        buffer.addVertex(pose, x0, y, z0).setColor(r, g, b, a);
        buffer.addVertex(pose, x0, y, z1).setColor(r, g, b, a);
        buffer.addVertex(pose, x1, y, z1).setColor(r, g, b, a);
        buffer.addVertex(pose, x1, y, z0).setColor(r, g, b, a);
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer buffer, Sea sea, Vec3 eye, float y, int gx, int gz) {
        float x = (float) (gx * (double) CELL - sea.drift - eye.x), z = (float) (gz * (double) CELL - eye.z);
        float far = Mth.clamp(Mth.sqrt(x * x + z * z) / (REACH - CELL), 0F, 1F);
        int h = gx * 73428767 ^ gz * 912931;
        h = (h ^ h >>> 13) * 1274126177;
        float shade = Mth.lerp(far, 0.84F + 0.22F * ((h >>> 16 & 255) / 255F), 1F); // it isn't ironed
        far *= far;
        buffer.addVertex(pose, x, y, z).setColor(mix(sea, 16, far, shade), mix(sea, 8, far, shade), mix(sea, 0, far, shade), Math.round(Mth.lerp(far, sea.solid, sea.edge) * 255));
    }

    private static int mix(Sea sea, int shift, float far, float shade) {
        return Mth.clamp(Math.round(Mth.lerp(far, sea.near >> shift & 255, sea.far >> shift & 255) * shade), 0, 255);
    }

    private static void glow(PoseStack.Pose pose, VertexConsumer buffer, Glow g, Vec3 eye, float y) {
        float cx = (float) (g.x - eye.x), cz = (float) (g.z - eye.z);
        float[] far = {0F, 16F, 58F}, how = {0.75F, 0.42F, 0F};
        int n = 18;
        for (int i = 0; i < n; i++) {
            float a = i * Mth.TWO_PI / n, b = (i + 1) * Mth.TWO_PI / n;
            for (int ring = 0; ring < 2; ring++) {
                int in = Math.round(255 * Math.min(1F, g.strong) * how[ring]), out = Math.round(255 * Math.min(1F, g.strong) * how[ring + 1]);
                buffer.addVertex(pose, cx + Mth.cos(a) * far[ring], y, cz + Mth.sin(a) * far[ring]).setColor(150, 172, 255, in);
                buffer.addVertex(pose, cx + Mth.cos(b) * far[ring], y, cz + Mth.sin(b) * far[ring]).setColor(150, 172, 255, in);
                buffer.addVertex(pose, cx + Mth.cos(b) * far[ring + 1], y, cz + Mth.sin(b) * far[ring + 1]).setColor(150, 172, 255, out);
                buffer.addVertex(pose, cx + Mth.cos(a) * far[ring + 1], y, cz + Mth.sin(a) * far[ring + 1]).setColor(150, 172, 255, out);
            }
        }
    }

    /** The storm is bigger than the bit of it you can see: now and then there's lightning a long way off, and you hardly hear it. */
    private static void farOff(Minecraft mc, Vec3 eye) {
        RandomSource r = in.getRandom();
        if (rumbleIn > 0 && --rumbleIn == 0) mc.getSoundManager().play(new Muffled(0.13F, r));
        if (out(eye.y) < 0.4F || in.getThunderLevel(1F) < 0.5F || mc.options.hideLightningFlash().get() || r.nextInt(90) != 0) return;
        double a = r.nextDouble() * Math.PI * 2, far = 70 + r.nextDouble() * 190;
        FLASHES.add(new Flash(eye.x + Math.cos(a) * far, eye.z + Math.sin(a) * far, 0.45F + r.nextFloat() * 0.35F));
        if (rumbleIn == 0 && r.nextInt(3) == 0) rumbleIn = 20 + (int) (far * 0.25);
    }

    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() == in && event.getEntity() instanceof LightningBolt bolt && !Minecraft.getInstance().options.hideLightningFlash().get()) {
            FLASHES.add(new Flash(bolt.getX(), bolt.getZ(), 1F));
        }
    }

    // ================================================================ what you hear

    /** Thunder is under you now, with all that cloud in between. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onSound(PlaySoundEvent event) {
        if (!known || event.getSound() == null || !event.getName().equals("entity.lightning_bolt.thunder")) return;
        Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
        if (out(eye.y) > 0.5F && !(event.getSound() instanceof Muffled)) event.setSound(new Muffled(0.4F, RandomSource.createThreadLocalInstance()));
    }

    /** It stays under you, however fast you go. Left where it was struck it would be behind you before it had finished. */
    private static final class Muffled extends SimpleSoundInstance {
        Muffled(float volume, RandomSource r) {
            super(SoundEvents.LIGHTNING_BOLT_THUNDER.location(), SoundSource.WEATHER, volume, 0.5F + r.nextFloat() * 0.12F, r, false, 0, SoundInstance.Attenuation.NONE,
                    (r.nextDouble() - 0.5) * 8, -6, (r.nextDouble() - 0.5) * 8, true);
        }
    }

    // ================================================================ and with your hands off

    /** A dragon flying itself on a long way stays above the rain if that's where it is. It isn't stupid. */
    static double stayAbove(DragonEntity d, double wantY) {
        return in != null && in.getRainLevel(1F) > 0.2F && known && d.getY() > deck + WeatherTop.THICK ? Math.max(wantY, deck + 15) : wantY;
    }

    /** The floor hides what's behind it, water included; the game's own see-through quads don't. */
    private static final class Mist {
        static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
                .withLocation(Identifier.fromNamespaceAndPath(Skyborne.MODID, "pipeline/mist")).withDepthStencilState(DepthStencilState.DEFAULT).withCull(false).build();
        static final RenderType FLOOR = RenderType.create("skyborne_mist", RenderSetup.builder(PIPELINE).setOitPipelines(RenderPipelines.OIT_DEBUG_QUADS).sortOnUpload().createRenderSetup());
    }

    @EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        static void register(RegisterRenderPipelinesEvent event) {
            event.registerPipeline(Mist.PIPELINE);
        }
    }
}
