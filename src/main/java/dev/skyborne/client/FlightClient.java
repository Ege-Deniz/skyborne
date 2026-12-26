package dev.skyborne.client;

import dev.skyborne.Skyborne;
import dev.skyborne.config.SkyborneClientConfig;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightInput;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightPose;
import dev.skyborne.flight.FlightState;
import dev.skyborne.entity.DragonSkill;
import dev.skyborne.network.BreathPayload;
import dev.skyborne.network.SkillPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import dev.skyborne.network.RiderStatePayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Everything that makes flying feel like flying, on the rider's screen: reading the controls, breathing fire,
 * the chase camera (drawn out of the saddle, pulled back with speed, leaning into turns, a smooth shake), the field of
 * view stretching, wind in your ears, vapour off the wingtips, the air going past, and a small HUD that keeps out of the way
 * when it has nothing to say. There's no gauge for flying well. The view opens, the wind lifts and the wings leave a trail.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class FlightClient {
    private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath(Skyborne.MODID, "flight_hud");
    private static final int DOUBLE_TAP_TICKS = 7;

    private static float fovExtra;
    private static int ticks;
    private static int leftReleasedAt = -100, rightReleasedAt = -100;
    private static boolean leftWas, rightWas;
    private static int breathCooldown;
    private static boolean wasFlying;
    private static boolean switchedCamera;
    private static WindSound wind;
    private static int windAt;
    /** How far the camera has come out of the saddle, 0 to 1, and how far it leans. */
    private static float out = 1, outO = 1;
    private static float camRoll, camRollO, camRollV;
    /** The HUD: how much of it there is to see, how long nothing has changed, and what it was like then. */
    private static float shown, shownO;
    private static int quiet, was;
    private static int skillLock;
    private static int mountedTicks;

    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(Identifier.fromNamespaceAndPath(Skyborne.MODID, "dragons"));
    /** Your dragon's species skill. R by default. */
    public static final KeyMapping SKILL_KEY = new KeyMapping("key.skyborne.skill", InputConstants.KEY_R, CATEGORY);

    private static net.minecraft.sounds.@org.jspecify.annotations.Nullable Music highAir, tyrant, goatRun, lanterns;

    /** Above the clouds the game's own music gives way to a quieter one. */
    private static void selectMusic(net.neoforged.neoforge.client.event.SelectMusicEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (mc.level.dimension() == dev.skyborne.world.HollowRealm.KEY && mc.level.getGameTime() < dev.skyborne.entity.TyrantEntity.clientFightUntil) {
            if (tyrant == null) tyrant = new net.minecraft.sounds.Music(dev.skyborne.registry.ModSounds.TYRANT_MUSIC, 0, 0, true);
            event.setMusic(tyrant);
            return;
        }
        long left = runUntil - mc.level.getGameTime();
        if (left > 0 && left < 400) {
            if (goatRun == null) goatRun = new net.minecraft.sounds.Music(dev.skyborne.registry.ModSounds.GOAT_RUN_MUSIC, 0, 0, true);
            event.setMusic(goatRun);
            return;
        }
        if (CloseClient.lanternNight()) {
            if (lanterns == null) lanterns = new net.minecraft.sounds.Music(dev.skyborne.registry.ModSounds.LANTERN_MUSIC, 0, 20 * 60, true);
            event.setMusic(lanterns);
            return;
        }
        if (!SkyborneClientConfig.HIGH_AIR_MUSIC.get()) return;
        if (mc.player.getVehicle() instanceof DragonEntity d && d.flight.flying && d.getY() > 200 && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            if (highAir == null) highAir = new net.minecraft.sounds.Music(dev.skyborne.registry.ModSounds.HIGH_AIR, 20 * 20, 20 * 150, false);
            event.setMusic(highAir);
        }
    }

    /** Jump off in mid-air. Your dragon catches you; press it again to be caught sooner. B by default. */
    public static final KeyMapping LEAP_KEY = new KeyMapping("key.skyborne.leap", InputConstants.KEY_B, CATEGORY);
    /** Claws in the air: grab it, let go. On the ground: take somebody along. V by default. */
    public static final KeyMapping CLAW_KEY = new KeyMapping("key.skyborne.claws", InputConstants.KEY_V, CATEGORY);
    /** Game time until which there's a goat run on. */
    private static long runUntil;

    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(SKILL_KEY);
        event.register(LEAP_KEY);
        event.register(CLAW_KEY);
        event.register(CloseClient.CIRCLE_KEY);
    }

    private FlightClient() {}

    public static void init() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(FlightClient::selectMusic);
        FlightPhysics.clientSync = d -> ClientPacketDistributor.sendToServer(
                new RiderStatePayload(d.getId(), d.flight.flying, (byte) d.flight.pose.ordinal()));
        FlightPhysics.clientRoll = dir -> ClientPacketDistributor.sendToServer(new dev.skyborne.network.RollPayload(dir > 0));
        java.util.Set<String> sent = new java.util.HashSet<>();
        FlightPhysics.clientAchieve = id -> {
            DragonEntity ridden = steeredDragon(); // once per dragon: each of them has its own story to fill
            if (sent.add(id + (ridden == null ? "" : ridden.getUUID()))) ClientPacketDistributor.sendToServer(new dev.skyborne.network.AchievePayload(id));
        };
    }

    static DragonEntity steeredDragon() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && player.getVehicle() instanceof DragonEntity d && d.isLocallySteered()) return d;
        return null;
    }

    // ------------------------------------------------------------------ controls

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (breathCooldown > 0) breathCooldown--;
        if (skillLock > 0) skillLock--;
        DragonEntity d = steeredDragon();
        mountedTicks = d == null ? 0 : mountedTicks + 1;
        // one line with both ways off the ground, in place of the game's own, which only knows the one
        // (In the air there's nothing to say: that key is the way down, not the way off.)
        if (mountedTicks == 3) mc.gui.hud.setOverlayMessage(d.flight.flying ? Component.empty() : Component.translatable("ride.skyborne.mounted",
                mc.options.keyJump.getTranslatedKeyMessage(), mc.options.keyShift.getTranslatedKeyMessage()), false);
        while (SKILL_KEY.consumeClick()) {
            if (d != null) trySkill(mc, d);
        }
        boolean flying = d != null && d.flight.flying;
        while (LEAP_KEY.consumeClick()) {
            boolean freefall = d == null && mc.player != null && !mc.player.onGround() && mc.player.getDeltaMovement().y < 0;
            if (flying || freefall) ClientPacketDistributor.sendToServer(dev.skyborne.network.LeapPayload.INSTANCE);
        }
        while (CLAW_KEY.consumeClick()) {
            if (d != null) {
                ClientPacketDistributor.sendToServer(dev.skyborne.network.ClawPayload.INSTANCE);
                if (flying) d.flight.shake = Math.max(d.flight.shake, 0.25F);
            } else if (mc.player != null) {
                CloseClient.clawOnFoot(mc.player);
            }
        }
        if (ticks % 5 == 0) hint = d == null || mc.player == null ? null : clawHint(mc, d);
        autoCamera(mc, flying, d != null);
        wasFlying = flying;
        camRollO = camRoll;
        camRollV = (camRollV + ((flying ? d.flight.bank : 0F) - camRoll) * 0.16F) * 0.6F;
        camRoll += camRollV;
        Chase.tick(d, flying);
        attention(d);
        if (!mc.isPaused()) Air.tick(mc, flying ? d : null);
        if (d == null || mc.player == null) {
            FlightInput.local = FlightInput.NONE;
            if (LetGo.leading()) LetGo.stop();
            FlightInput.pendingBarrelRoll = 0;
            return;
        }
        LocalPlayer p = mc.player;
        FlightInput hands = new FlightInput(p.zza, p.xxa, mc.options.keyJump.isDown(), mc.options.keySprint.isDown(), mc.options.keyShift.isDown());
        FlightInput.local = LetGo.tick(p, d, hands, mc.level.getGameTime() < runUntil);
        if (!mc.options.keyUse.isDown()) used = false;

        // double-tap A or D for a barrel roll
        boolean left = mc.options.keyLeft.isDown(), right = mc.options.keyRight.isDown();
        if (flying) {
            if (left && !leftWas && ticks - leftReleasedAt <= DOUBLE_TAP_TICKS) FlightInput.pendingBarrelRoll = 1;
            if (right && !rightWas && ticks - rightReleasedAt <= DOUBLE_TAP_TICKS) FlightInput.pendingBarrelRoll = -1;
        }
        if (!left && leftWas) leftReleasedAt = ticks;
        if (!right && rightWas) rightReleasedAt = ticks;
        leftWas = left;
        rightWas = right;

        // chase camera distance, smoothed per tick and blended per frame
        FlightState f = d.flight;
        f.camDistO = f.camDist;
        float size = d.getScale();   // pull the camera back for bigger dragons
        float camTarget = (flying ? 4.7F + (float) f.speed * 1.7F + (f.boosting ? 1.2F : 0F) + (f.surgeTicks > 0 ? 2.0F : 0F) + (LetGo.leading() ? 2.5F : 0F) : 5.5F) * (0.55F + 0.45F * size);
        camTarget += f.top.room(f.speed) * (0.55F + 0.45F * size);
        f.camDist += (camTarget - f.camDist) * 0.1F;

        // (a sound the game had no room for never starts and never stops either, so look again now and then)
        if (flying && (wind == null || wind.isStopped() || ticks - windAt > 60 && !mc.getSoundManager().isActive(wind))) {
            windAt = ticks;
            wind = new WindSound(d);
            mc.getSoundManager().play(wind);
        }
        if (flying && !LetGo.leading()) landingHint(mc, d);
        else lowFor = 0;
    }

    /** Ticks spent low over dry ground without coming down, and ticks the one line about it still has to run. */
    private static int lowFor, telling;

    /** Said once, ever: the first time you hang about just above the ground without knowing how to get onto it. */
    private static void landingHint(Minecraft mc, DragonEntity d) {
        if (telling == 0 && !SkyborneClientConfig.LANDING_HINT.get()) return;
        FlightState f = d.flight;
        if (telling > 0) {
            if (f.settling) telling = 0; // there you go
            else if (--telling % 50 == 0 && telling > 0) sayHowToLand(mc, d);
            return;
        }
        double gap = FlightPhysics.gapBelow(d.level(), d.position(), 8);
        boolean low = gap < 6 && f.launch == 0 && hint == null && d.level().getFluidState(BlockPos.containing(d.getX(), d.getY() - gap - 0.5, d.getZ())).isEmpty();
        lowFor = low ? lowFor + 1 : 0;
        if (!f.settling && lowFor < 40) return;
        SkyborneClientConfig.LANDING_HINT.set(false);
        SkyborneClientConfig.LANDING_HINT.save();
        if (f.settling) return; // found it without being told
        telling = 100;
        sayHowToLand(mc, d);
    }

    private static void sayHowToLand(Minecraft mc, DragonEntity d) {
        mc.gui.hud.setOverlayMessage(Component.translatable("ride.skyborne.landing", mc.options.keyUp.getTranslatedKeyMessage(), d.getDisplayName()), false);
    }

    /** The HUD shows itself when something on it changes or runs low, and goes away again after a while. */
    private static void attention(@Nullable DragonEntity d) {
        int now = d == null ? 0 : Objects.hash(d.getId(), d.getShots(), d.getTrust(), d.getSkillCooldown() > 0);
        boolean busy = d != null && (d.flight.boosting || d.flight.stamina < d.staminaCapacity() * 0.97F || hint != null);
        quiet = now != was || busy ? 0 : quiet + 1;
        was = now;
        shownO = shown;
        shown += ((d != null && quiet < 140 ? 1F : 0F) - shown) * 0.12F;
    }

    public static void onSomewhere(dev.skyborne.network.SomewherePayload msg) {
        LetGo.onSomewhere(msg);
    }

    private static @org.jspecify.annotations.Nullable Component hint;
    /** The use button is still down from last time. */
    private static boolean used;
    private static int clawsUsed;

    /** One line about the claw key, only while it would do something, and in the air only until you've got the idea. */
    private static @org.jspecify.annotations.Nullable Component clawHint(Minecraft mc, DragonEntity d) {
        Component key = useKey(mc);
        boolean flying = d.flight.flying;
        if (dev.skyborne.entity.Claws.heldBy(d) != null) return clawsUsed < 60 && clawsUsed++ >= 0 ? Component.translatable("claws.skyborne.hint.drop", key) : null;
        if (flying) return clawsUsed < 60 && dev.skyborne.entity.Claws.first(d, mc.player) ? Component.translatable("claws.skyborne.hint.grab", key) : null;
        var on = dev.skyborne.entity.Seats.friendOn(d);
        if (on != null) return Component.translatable("claws.skyborne.hint.off", key, on.getName());
        var near = dev.skyborne.entity.Seats.friendNear(d);
        return near == null ? null : Component.translatable("claws.skyborne.hint.on", key, near.getName());
    }

    /** There's a goat run on, and nobody wants to look at the view. */
    static boolean racing(net.minecraft.world.level.Level level) {
        return level.getGameTime() < runUntil;
    }

    public static void onRun(int ticksLeft) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) runUntil = mc.level.getGameTime() + ticksLeft;
    }

    /** The skill key: checks the bond and cooldown here so the flight half starts with no delay. */
    private static void trySkill(Minecraft mc, DragonEntity d) {
        if (d.isBaby() || skillLock > 0 || mc.player == null) return;
        if (d.getTrust() < DragonSkill.TRUST) {
            mc.player.sendOverlayMessage(Component.translatable("bond.skyborne.need_skill", d.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return;
        }
        if (d.getSkillCooldown() > 0) return;
        skillLock = 20;
        FlightPhysics.startSkill(d);
        ClientPacketDistributor.sendToServer(SkillPayload.INSTANCE);
    }

    /** Draws you out into third person when you take off and back into the saddle when you land, if that's where you started. */
    private static void autoCamera(Minecraft mc, boolean flying, boolean riding) {
        outO = out;
        if (!SkyborneClientConfig.AUTO_THIRD_PERSON.get()) switchedCamera = false;
        if (SkyborneClientConfig.AUTO_THIRD_PERSON.get() && flying && !wasFlying && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            switchedCamera = true;
            out = outO = 0;
        }
        if (switchedCamera && mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) switchedCamera = false; // you've picked your own
        if (flying || !switchedCamera) {
            out = Math.min(1, out + 0.05F);
            return;
        }
        out = riding ? out - 0.08F : 0;
        if (out <= 0) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            switchedCamera = false;
            out = outO = 1;
        }
    }

    /** What to call the button that does the obvious thing. */
    private static Component useKey(Minecraft mc) {
        return mc.options.keyUse.isDefault() ? Component.translatable("hud.skyborne.right_click") : mc.options.keyUse.getTranslatedKeyMessage();
    }

    /**
     * One button for whatever makes sense just now, so that there's nothing to learn: let go of what it's holding, pick up what's
     * underneath, take along whoever is standing there, and otherwise the thing its kind can do. The separate keys still work.
     */
    private static void useInTheSaddle(Minecraft mc, DragonEntity d, InputEvent.InteractionKeyMappingTriggered event) {
        boolean flying = d.flight.flying;
        if (used) { // still held down from the last time
            if (flying) event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (d.isBaby() || mc.player == null || event.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (!flying && (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult || dev.skyborne.entity.Seats.friendOn(d) == null && dev.skyborne.entity.Seats.friendNear(d) == null)) return;
        if (Hands.busy(mc.player.getMainHandItem(), mc.player.getOffhandItem(), mc.player)) return;
        boolean claws = !flying || dev.skyborne.entity.Claws.heldBy(d) != null || dev.skyborne.entity.Claws.first(d, mc.player);
        if (claws) ClientPacketDistributor.sendToServer(dev.skyborne.network.ClawPayload.INSTANCE);
        else if (d.getTrust() >= DragonSkill.TRUST) trySkill(mc, d);
        used = true;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /** Attack while riding your dragon breathes fire instead of swinging your arm. Use does whatever is obvious. */
    @SubscribeEvent
    static void onAttack(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isUseItem() && steeredDragon() instanceof DragonEntity on) {
            useInTheSaddle(Minecraft.getInstance(), on, event);
            return;
        }
        if (!event.isAttack()) return;
        DragonEntity d = steeredDragon();
        if (d == null || d.isBaby()) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (breathCooldown > 0 || d.getShots() <= 0) return;
        breathCooldown = 7;
        ClientPacketDistributor.sendToServer(BreathPayload.INSTANCE);
        if (d.getTrust() < DragonEntity.TRUST_BREATH) return; // the server will say why
        d.flight.shake = Math.max(d.flight.shake, 0.35F);
        d.flight.fovKick = Math.max(d.flight.fovKick, 0.35F);
    }

    // ------------------------------------------------------------------ camera

    @SubscribeEvent
    static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        DragonEntity d = steeredDragon();
        if (d == null) return; // on the ground too: that's where you feel the landing
        FlightState f = d.flight;
        float pt = (float) event.getPartialTick();
        event.setRoll(event.getRoll() + Mth.lerp(pt, camRollO, camRoll) * SkyborneClientConfig.CAMERA_ROLL.get().floatValue());
        if (SkyborneClientConfig.CAMERA_SHAKE.get() && f.shake > 0.02F) {
            // smooth noise, not random jitter: a few sine waves at unrelated rates
            float t = (d.tickCount + pt) * 1.3F;
            float s = f.shake * f.shake * 1.4F;
            event.setYaw(event.getYaw() + (Mth.sin(t * 1.7F) + Mth.sin(t * 2.9F + 1.3F)) * 0.5F * s);
            event.setPitch(event.getPitch() + (Mth.sin(t * 2.3F + 0.7F) + Mth.sin(t * 3.7F)) * 0.5F * s);
        }
    }

    @SubscribeEvent
    static void onFov(ComputeFovModifierEvent event) {
        DragonEntity d = steeredDragon();
        float target = 0;
        if (d != null && d.flight.flying && SkyborneClientConfig.SPEED_FOV.get()) {
            FlightState f = d.flight;
            target = (float) Mth.clamp((f.speed - 0.7) * 0.1, 0.0, 0.24) + f.fovKick * 0.08F + (f.surgeTicks > 0 ? 0.06F : 0F) + f.bliss * 0.05F;
            target *= event.getFovScale(); // the game's own FOV Effects setting has the last word
        }
        fovExtra += (target - fovExtra) * 0.12F;
        if (fovExtra > 0.001F) event.setNewFovModifier(event.getNewFovModifier() * (1.0F + fovExtra));
    }

    @SubscribeEvent
    static void onCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        DragonEntity d = steeredDragon();
        if (d == null) return;
        float pt = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float full = Math.max(event.getDistance(), Mth.lerp(pt, d.flight.camDistO, d.flight.camDist));
        event.setDistance(Mth.lerp(Mth.smoothstep(Mth.clamp(Mth.lerp(pt, outO, out), 0F, 1F)), 1.4F, full));
    }

    // ------------------------------------------------------------------ HUD

    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.AIR_LEVEL, HUD_ID, FlightClient::renderHud);
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
        DragonEntity d = steeredDragon();
        Minecraft mc = Minecraft.getInstance();
        if (d == null || mc.gui.hud.isHidden() || !SkyborneClientConfig.FLIGHT_HUD.get() || LetGo.leading()) return; // nothing to keep an eye on: look out of the window
        FlightState f = d.flight;
        Font font = mc.font;
        mc.gui.hud.rightHeight = Math.max(mc.gui.hud.rightHeight, 70); // and whatever the game has to say goes above all this
        float pt = delta.getGameTimeDeltaPartialTick(true);
        int w = g.guiWidth(), h = g.guiHeight();
        int cx = w / 2;
        int y = h - 62;
        if (hint != null) g.text(font, hint, cx - font.width(hint) / 2, y - 36, 0xD0FFE9B8, true); // above the line the game itself writes on
        float see = Mth.lerp(pt, shownO, shown);
        if (see < 0.04F) return;

        // stamina (boost fuel): the bar is longer when the dragon's aerie and rest give it more
        float cap = d.staminaCapacity();
        int full = (int) (100 * cap);
        int x0 = cx - full / 2;
        int blue = f.stamina / cap < 0.2F ? 0xFFE0573A : f.thermal > 0 ? 0xFFF4F3EE : f.boosting ? 0xFF9CC8FF : 0xFF6EA4EA;
        bar(g, x0, y, full, Mth.clamp(f.stamina / cap, 0, 1), lerpColor(blue, 0xFFF3D9A0, f.bliss * 0.7F), see); // it warms a little when it's all going right

        // breath: one pip per shot
        int shots = d.getShots();
        int max = d.getMaxShots();
        int hearts = Math.min(30, (int) (d.getMaxHealth() + 0.5F) / 2), px0 = hearts > 20 ? Math.min(cx - max * 4, cx + 6 - max * 8) : cx - max * 4; // out of the way of a third row of hearts
        for (int i = 0; i < max; i++) {
            int x = px0 + i * 8;
            g.fill(x, y + 6, x + 5, y + 9, faded(i < shots ? 0xFF7FD7FF : 0x50000000, see));
        }

        // the bond: a small heart that glows warmer the closer you are. No numbers.
        int trust = d.getTrust();
        float warmth = Mth.clamp(trust / 100.0F, 0, 1);
        int heartCol = lerpColor(0xFF8A7F86, 0xFFFF7A9C, warmth);
        g.text(font, "\u2764", x0 - 12, y - 2, faded(heartCol, see), true);

        // the species skill: its name glows when it's ready, and stays dim while it gathers itself
        DragonSkill skill = d.getSkill();
        if (trust >= DragonSkill.TRUST) {
            int sx = x0 - 17 - font.width(skill.displayName().getString()); // on the left: a big dragon's hearts come up this high on the right
            if (d.getSkillCooldown() > 0) {
                float back = 1 - d.getSkillCooldown() / (float) skill.cooldown;
                g.text(font, skill.displayName().getString(), sx, y - 2, faded(lerpColor(0x60FFFFFF, 0xB0FFFFFF, back), see), true);
            } else {
                float glow = 0.5F + 0.5F * Mth.sin((d.tickCount + pt) * 0.15F);
                g.text(font, skill.displayName().getString(), sx, y - 2, faded(lerpColor(0xFFFFC44D, 0xFFFFF0B8, glow), see), true);
            }
        }
    }

    private static int faded(int color, float see) {
        return Math.round((color >>> 24) * Mth.clamp(see, 0F, 1F)) << 24 | color & 0xFFFFFF;
    }

    private static int lerpColor(int a, int b, float t) {
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int ca = a >>> sh & 255, cb = b >>> sh & 255;
            out |= Math.round(ca + (cb - ca) * t) << sh;
        }
        return out;
    }

    private static void bar(GuiGraphicsExtractor g, int x0, int y, int width, float fill, int color, float see) {
        g.fill(x0 - 1, y - 1, x0 + width + 1, y + 4, faded(0x90000000, see));
        g.fill(x0, y, x0 + Math.round(width * fill), y + 3, faded(color, see));
    }

    // ------------------------------------------------------------------ the air

    @SubscribeEvent
    static void onExtractLevel(ExtractLevelRenderStateEvent event) {
        event.getRenderState().setRenderData(Air.KEY, Air.ribbons(event.getLevel(), event.getDeltaTracker().getGameTimeDeltaPartialTick(true)));
    }

    @SubscribeEvent
    static void onSubmitGeometry(SubmitCustomGeometryEvent event) {
        net.minecraft.client.renderer.state.level.LevelRenderState state = event.getLevelRenderState();
        List<Air.Ribbon> ribbons = state.getRenderData(Air.KEY);
        if (ribbons == null || ribbons.isEmpty() || LightOnCloud.takesTheAir(state)) return;
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), RenderTypes.debugQuads(), (pose, buffer) -> air(state, pose, buffer));
    }

    static void air(net.minecraft.client.renderer.state.level.LevelRenderState state, com.mojang.blaze3d.vertex.PoseStack.Pose pose, com.mojang.blaze3d.vertex.VertexConsumer buffer) {
        List<Air.Ribbon> ribbons = state.getRenderData(Air.KEY);
        if (ribbons != null) for (Air.Ribbon ribbon : ribbons) ribbon.draw(pose, buffer, state.cameraRenderState.pos);
    }

    /**
     * Two things you can see the air by, both drawn as thin ribbons that stay where they are in the world while you fly on: the
     * vapour every flying dragon trails from its wingtips, and wisps that hang in your way and go past, more of them the
     * faster you are.
     */
    private static final class Air {
        static final ContextKey<List<Ribbon>> KEY = new ContextKey<>(Identifier.fromNamespaceAndPath(Skyborne.MODID, "air"));
        private static final int LONG = 46;
        private static final Map<Integer, Trail> TRAILS = new HashMap<>();
        private static final List<Wisp> WISPS = new ArrayList<>();
        private static final RandomSource RANDOM = RandomSource.create();
        private static @Nullable ClientLevel in;

        /** A strip through these points, this wide to either side, this solid (0 to 255). It turns to face you. */
        record Ribbon(Vec3[] at, float[] half, int[] solid) {
            void draw(PoseStack.Pose pose, VertexConsumer buffer, Vec3 eye) {
                Vec3 a0 = null, b0 = null;
                for (int i = 0; i < this.at.length; i++) {
                    Vec3 along = this.at[Math.min(i + 1, this.at.length - 1)].subtract(this.at[Math.max(i - 1, 0)]);
                    Vec3 here = this.at[i].subtract(eye), side = along.cross(here).normalize().scale(this.half[i]);
                    Vec3 a = here.add(side), b = here.subtract(side);
                    if (a0 != null && (this.solid[i] > 0 || this.solid[i - 1] > 0)) {
                        point(pose, buffer, a0, this.solid[i - 1]);
                        point(pose, buffer, b0, this.solid[i - 1]);
                        point(pose, buffer, b, this.solid[i]);
                        point(pose, buffer, a, this.solid[i]);
                    }
                    a0 = a;
                    b0 = b;
                }
            }

            private static void point(PoseStack.Pose pose, VertexConsumer buffer, Vec3 at, int solid) {
                buffer.addVertex(pose, (float) at.x, (float) at.y, (float) at.z).setColor(244, 248, 255, solid);
            }
        }

        /** Where a dragon's wingtips have been, newest first. */
        private static final class Trail {
            final Vec3[] left = new Vec3[LONG], right = new Vec3[LONG];
            final float[] strong = new float[LONG];
            int n, idle;
            float fold, strength, yaw;
            @Nullable Vec3 at;

            void follow(DragonEntity d) {
                this.idle = 0;
                Vec3 now = d.position(), v = this.at == null ? Vec3.ZERO : now.subtract(this.at);
                float turn = this.at == null ? 0 : Math.abs(Mth.wrapDegrees(d.getYRot() - this.yaw));
                this.at = now;
                this.yaw = d.getYRot();
                double s = v.length();
                if (s > 8) { // it didn't fly there
                    this.n = 0;
                    s = 0;
                }
                FlightState f = d.flight;
                FlightPose pose = d.getFlightPose();
                boolean mine = d.isLocallySteered();
                float want = (float) Mth.clamp((s - 1.3) / 1.1, 0.0, 0.8);
                if (s > 0.6) want = Math.max(want, Mth.clamp((turn - 2F) / 3.5F, 0F, 1F)); // it's the hard turns that wring it out of the air
                if (mine) want = Math.max(want, Math.max(Math.min(1F, f.wake / 20F), f.bliss * 0.5F));
                if (pose == FlightPose.FLAP || pose == FlightPose.CLIMB) want *= 0.4F; // the tips are all over the place
                if (mine && f.surgeTicks > 0) want = 1;
                if (s < 0.5 || pose == FlightPose.HOVER || d.isInWater()) want = 0;
                this.strength += (want - this.strength) * 0.2F;
                this.fold += ((pose == FlightPose.DIVE ? 1F : 0F) - this.fold) * 0.25F;

                // half its wingspan out to the side, less and further back with the wings drawn in, and round with it when it rolls
                double span = d.getSpecies().halfSpan * d.getScale() * d.getAgeScale();
                double across = span * Mth.lerp(this.fold, 1F, 0.56F), back = span * Mth.lerp(this.fold, 0.1F, 0.8F);
                double yawRad = Math.toRadians(this.yaw), roll = Math.toRadians(f.bank + f.barrel), l = 0, r = 0;
                if (d.limber != null) { // where the tips have bent to
                    var shape = d.limber.shape(1F);
                    l = shape.liftLeft + shape.bendLeft * 0.75;
                    r = shape.liftRight + shape.bendRight * 0.75;
                }
                Vec3 side = new Vec3(-Math.cos(yawRad), 0, -Math.sin(yawRad)), fwd = Vec3.directionFromRotation(d.getXRot(), this.yaw), up = side.cross(fwd);
                Vec3 arm = side.scale(Math.cos(roll) * across).subtract(up.scale(Math.sin(roll) * across));
                Vec3 mid = now.add(0, d.getBbHeight() * 0.62, 0).subtract(fwd.scale(back));
                Vec3 over = up.scale(Math.cos(roll) * across).add(side.scale(Math.sin(roll) * across));
                this.push(mid.subtract(arm.scale(Math.cos(l))).add(over.scale(Math.sin(l))), mid.add(arm.scale(Math.cos(r))).add(over.scale(Math.sin(r))), this.strength);
            }

            /** It has landed, or gone: what's in the air fades where it is. */
            void drift() {
                this.idle++;
                this.at = null;
                this.strength = 0;
                if (this.n > 0) this.push(this.left[0], this.right[0], 0);
            }

            private void push(Vec3 l, Vec3 r, float strong) {
                int keep = Math.min(this.n, LONG - 1);
                System.arraycopy(this.left, 0, this.left, 1, keep);
                System.arraycopy(this.right, 0, this.right, 1, keep);
                System.arraycopy(this.strong, 0, this.strong, 1, keep);
                this.left[0] = l;
                this.right[0] = r;
                this.strong[0] = strong;
                this.n = keep + 1;
            }

            void add(List<Ribbon> to, ClientLevel level, float pt) {
                float most = 0;
                for (int i = 0; i < this.n; i++) most = Math.max(most, this.strong[i]);
                if (this.n < 3 || most < 0.03F) return;
                float light = light(level, this.left[0]);
                float[] half = new float[this.n];
                int[] solid = new int[this.n];
                for (int i = 0; i < this.n; i++) {
                    float age = i == 0 ? 0 : i - 1 + pt, left = 1 - age / (LONG - 1);
                    half[i] = 0.025F + 0.006F * age; // it spreads as it goes
                    solid[i] = (int) (150 * light * this.strong[i] * Mth.clamp(left, 0F, 1F) * Math.min(1F, 0.35F + age * 0.3F));
                }
                to.add(new Ribbon(this.path(this.left, pt), half, solid));
                to.add(new Ribbon(this.path(this.right, pt), half, solid));
            }

            /** The dragon is drawn somewhere between the last tick and this one, so that's where its vapour has to start. */
            private Vec3[] path(Vec3[] tips, float pt) {
                Vec3[] path = new Vec3[this.n];
                System.arraycopy(tips, 0, path, 0, this.n);
                path[0] = tips[1].lerp(tips[0], pt);
                return path;
            }
        }

        /** A bit of air you can see. It doesn't move. You do. */
        private static final class Wisp {
            final Vec3 from, to;
            final float strong;
            float seen, seenO;

            Wisp(Vec3 from, Vec3 to, float strong) {
                this.from = from;
                this.to = to;
                this.strong = strong;
            }
        }

        static void tick(Minecraft mc, @Nullable DragonEntity riding) {
            if (mc.level != in) {
                in = mc.level;
                TRAILS.clear();
                WISPS.clear();
            }
            if (mc.level == null) return;
            Vec3 eye = mc.gameRenderer.mainCamera().position();
            for (Trail t : TRAILS.values()) t.idle++;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof DragonEntity d && d.isFlyingNow() && d.distanceToSqr(eye) < 110 * 110) TRAILS.computeIfAbsent(d.getId(), id -> new Trail()).follow(d);
            }
            TRAILS.values().removeIf(t -> {
                if (t.idle > 0) t.drift();
                return t.idle > LONG * 2;
            });
            wisps(riding);
        }

        private static void wisps(@Nullable DragonEntity d) {
            Vec3 v = d == null ? Vec3.ZERO : d.getDeltaMovement();
            double s = v.length();
            float strength = d == null || d.isInWater() || !SkyborneClientConfig.SPEED_LINES.get() ? 0 : (float) Mth.clamp((s - 1.15) / 1.6, 0.0, 1.0);
            Vec3 way = s > 0.01 ? v.scale(1 / s) : Vec3.ZERO, from = d == null ? Vec3.ZERO : d.position().add(0, 1.5, 0);
            for (var it = WISPS.iterator(); it.hasNext(); ) {
                Wisp w = it.next();
                Vec3 off = w.from.subtract(from);
                double ahead = off.dot(way), aside = off.subtract(way.scale(ahead)).length();
                boolean gone = strength == 0 || ahead < -10 || aside > 18;
                w.seenO = w.seen;
                w.seen += ((gone ? 0F : 1F) - w.seen) * (gone ? 0.35F : 0.2F);
                if (gone && w.seen < 0.03F || d != null && off.lengthSqr() > 90 * 90) it.remove();
            }
            if (strength == 0 || WISPS.size() >= 4 + (int) (24 * strength)) return;
            for (int i = 0; i < 1 + (int) (2 * strength); i++) {
                // well ahead, so that it's there before you notice it, and never right in your face
                Vec3 at = from.add(way.scale(12 + RANDOM.nextDouble() * 22 + s * 4)).add(FlightPhysics.perpendicular(way, RANDOM.nextDouble() * Math.PI * 2).scale(3.5 + RANDOM.nextDouble() * 9));
                double length = (0.7 + 1.1 * RANDOM.nextDouble()) * s;
                WISPS.add(new Wisp(at, at.add(way.scale(length)), (0.35F + 0.65F * RANDOM.nextFloat()) * (0.4F + 0.6F * strength)));
            }
        }

        static List<Ribbon> ribbons(ClientLevel level, float pt) {
            List<Ribbon> all = new ArrayList<>();
            if (level != in) return all;
            for (Trail t : TRAILS.values()) t.add(all, level, pt);
            if (WISPS.isEmpty()) return all;
            float light = light(level, WISPS.getFirst().from);
            for (Wisp w : WISPS) {
                int solid = (int) (80 * light * w.strong * Mth.lerp(pt, w.seenO, w.seen));
                if (solid < 2) continue;
                all.add(new Ribbon(new Vec3[] {w.from, w.from.lerp(w.to, 0.5), w.to}, new float[] {0.004F, 0.016F, 0.004F}, new int[] {0, solid, 0}));
            }
            return all;
        }

        /** White in the daytime, and hardly there at night. */
        private static float light(ClientLevel level, Vec3 at) {
            return 0.25F + 0.05F * level.getMaxLocalRawBrightness(BlockPos.containing(at));
        }
    }
}
