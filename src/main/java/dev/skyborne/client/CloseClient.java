package dev.skyborne.client;

import com.mojang.blaze3d.platform.InputConstants;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Carry;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.Shelter;
import dev.skyborne.entity.SkyLanternEntity;
import dev.skyborne.network.ClawPayload;
import dev.skyborne.network.NightPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.WeatherEffectRenderer.ColumnInstance;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The quiet half of the screen: rain that really does stop at the wing and goes dull while you're under it, a night that comes
 * down over your eyes with a dream in it, the little one on your head, and a camera that wanders once around the two of you.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class CloseClient {
    private static final Identifier NIGHT = Identifier.fromNamespaceAndPath(Skyborne.MODID, "night");
    /** The camera goes round by itself. Look, don't touch. H by default. */
    public static final KeyMapping CIRCLE_KEY = new KeyMapping("key.skyborne.circle", InputConstants.KEY_H, FlightClient.CATEGORY);

    /** Dragons near you with a wing out, as of this tick. */
    private static final List<DragonEntity> ROOFS = new ArrayList<>();
    private static final List<DragonEntity> HELD = new ArrayList<>();
    private static boolean under;
    private static int lanterns;

    private static boolean asleep;
    private static float dark, darkO;
    private static int nightTicks;
    private static @Nullable Component dream;

    private static boolean circling, hidHud;
    private static float round, roundO, ease, easeO;
    private static CameraType before = CameraType.FIRST_PERSON;

    private CloseClient() {}

    /** Enough lanterns up there for it to be that kind of night. */
    static boolean lanternNight() {
        return lanterns >= 4;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        ROOFS.clear();
        HELD.clear();
        if (me == null || mc.level == null) {
            if (circling) stopCircling(mc);
            asleep = under = false;
            dark = darkO = ease = easeO = 0;
            dream = null;
            return;
        }
        int lit = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof SkyLanternEntity) lit++;
            if (!(e instanceof DragonEntity d)) continue;
            if (d.getRoof() != Shelter.NONE && d.distanceToSqr(me) < 40 * 40) ROOFS.add(d);
            if (d.isCarried()) HELD.add(d);
        }
        lanterns = lit;
        under = false;
        for (DragonEntity d : ROOFS) under |= Shelter.sideOf(d, me.position(), 0.7) == d.getRoof();
        for (DragonEntity d : HELD) {
            if (!(d.getCarrier() instanceof net.minecraft.world.entity.player.Player p)) continue;
            if (p == me && Carry.falling(p, p.getDeltaMovement().y)) {
                Vec3 v = p.getDeltaMovement();
                p.setDeltaMovement(v.x, Math.max(v.y, Carry.slowest(d)), v.z);
                p.resetFallDistance();
            }
            // seen from inside, it sits a little further back: you get its chin when you look up, and not otherwise
            Carry.placeOnScreen(d, p, p == me && mc.options.getCameraType().isFirstPerson() ? 0.25 : 0);
        }
        tickNight(me);
        tickCircle(mc, me);
    }

    /** The claw key, when you're not on a dragon: pick the little one up, put it down again. */
    static void clawOnFoot(LocalPlayer me) {
        if (!me.isPassenger() && !me.isSpectator()) ClientPacketDistributor.sendToServer(ClawPayload.INSTANCE);
    }

    // ================================================================ rain

    /** Cut off every string of rain that would come through a wing. */
    @SubscribeEvent
    static void onExtract(ExtractLevelRenderStateEvent event) {
        if (ROOFS.isEmpty()) return;
        WeatherRenderState weather = event.getRenderState().weatherRenderState;
        if (weather.rainColumns.isEmpty() && weather.snowColumns.isEmpty()) return;
        for (DragonEntity d : ROOFS) {
            double top = d.getY() + 2.2;
            keepOff(weather.rainColumns, d, top);
            keepOff(weather.snowColumns, d, top);
        }
    }

    private static void keepOff(List<ColumnInstance> columns, DragonEntity d, double top) {
        for (int i = 0; i < columns.size(); i++) {
            ColumnInstance c = columns.get(i);
            if (c.bottomY() >= top || Shelter.sideOf(d, new Vec3(c.x() + 0.5, d.getY(), c.z() + 0.5), 0.35) != d.getRoof()) continue;
            int from = Math.min(c.topY(), Mth.ceil(top));
            columns.set(i, new ColumnInstance(c.x(), c.z(), from, c.topY(), c.uOffset(), c.vOffset(), c.lightCoords()));
        }
    }

    /** Heard from underneath, it's a different sound. */
    @SubscribeEvent
    static void onSound(PlaySoundEvent event) {
        if (!under || !event.getName().equals("weather.rain") || event.getSound() == null) return;
        var s = event.getSound();
        event.setSound(new SimpleSoundInstance(SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.WEATHER, 0.16F, 0.62F, net.minecraft.util.RandomSource.createThreadLocalInstance(), s.getX(), s.getY(), s.getZ()));
    }

    // ================================================================ the night

    public static void onNight(NightPayload msg) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return;
        asleep = msg.asleep();
        me.setForcedPose(asleep ? Pose.SLEEPING : null);
        if (asleep) {
            nightTicks = 0;
            dream = Component.translatable(msg.dream(), msg.dragon());
        }
    }

    private static void tickNight(LocalPlayer me) {
        if (asleep) nightTicks++;
        if (!asleep && dark <= 0 && me.getForcedPose() == Pose.SLEEPING) me.setForcedPose(null);
        darkO = dark;
        dark = Mth.clamp(dark + (asleep ? 0.03F : -0.022F), 0F, 1F);
        if (dark <= 0) dream = null;
    }

    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAboveAll(NIGHT, CloseClient::renderNight);
    }

    private static void renderNight(GuiGraphicsExtractor g, DeltaTracker delta) {
        if (dark <= 0 && darkO <= 0) return;
        float d = Mth.lerp(delta.getGameTimeDeltaPartialTick(true), darkO, dark), shut = d * d * (3 - 2 * d);
        int w = g.guiWidth(), h = g.guiHeight();
        // your eyes close: from the top, from the bottom, and then all of it
        int lid = (int) (h * 0.5F * Mth.clamp(shut * 1.15F, 0F, 1F)), black = 0x05060F;
        g.fill(0, 0, w, h, (int) (shut * 215) << 24 | black);
        g.fill(0, 0, w, lid, 0xFF000000 | black);
        g.fill(0, h - lid, w, h, 0xFF000000 | black);
        if (dream == null) return;
        float show = Mth.clamp((nightTicks - 34) / 16F, 0F, 1F) * (asleep ? 1F : Mth.clamp((d - 0.55F) * 3F, 0F, 1F));
        int alpha = (int) (show * 235);
        if (alpha < 8) return;
        Font font = Minecraft.getInstance().font;
        List<FormattedCharSequence> lines = font.split(dream, Math.min(230, w - 40));
        int y = h / 2 - lines.size() * 6;
        for (FormattedCharSequence line : lines) {
            g.text(font, line, (w - font.width(line)) / 2, y, alpha << 24 | 0xC9D4FF, false);
            y += 12;
        }
    }

    // ================================================================ once around

    private static void tickCircle(Minecraft mc, LocalPlayer me) {
        while (CIRCLE_KEY.consumeClick()) {
            if (circling) stopCircling(mc);
            else {
                circling = true;
                before = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                round = roundO = 0;
                if (!mc.gui.hud.isHidden()) {
                    mc.gui.hud.toggle();
                    hidHud = true;
                }
            }
        }
        if (circling && (me.hurtTime > 0 || !me.isAlive() || mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK)) stopCircling(mc);
        roundO = round;
        easeO = ease;
        ease = Mth.clamp(ease + (circling ? 0.025F : -0.1F), 0F, 1F);
        if (circling) round += 0.55F * ease;
    }

    private static void stopCircling(Minecraft mc) {
        circling = false;
        ease = easeO = 0;
        if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(before);
        if (hidHud && mc.gui.hud.isHidden()) mc.gui.hud.toggle();
        hidHud = false;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        if (!circling) return;
        float pt = (float) event.getPartialTick(), e = Mth.lerp(pt, easeO, ease), a = Mth.lerp(pt, roundO, round);
        e = e * e * (3 - 2 * e);
        event.setYaw(event.getYaw() + a);
        event.setPitch(Mth.lerp(e, event.getPitch(), 9F + 8F * Mth.sin(a * 0.013F)));
        event.setRoll(event.getRoll() * (1 - e));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void onDistance(CalculateDetachedCameraDistanceEvent event) {
        if (circling) event.setDistance(event.getDistance() + 2.2F * ease);
    }
}
