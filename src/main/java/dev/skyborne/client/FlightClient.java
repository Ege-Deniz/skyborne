package dev.skyborne.client;

import dev.skyborne.Skyborne;
import dev.skyborne.config.SkyborneClientConfig;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightInput;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightState;
import dev.skyborne.entity.DragonSkill;
import dev.skyborne.network.BreathPayload;
import dev.skyborne.network.SkillPayload;
import com.mojang.blaze3d.platform.InputConstants;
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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Everything that makes flying feel like flying, on the rider's screen: reading the controls, breathing fire,
 * the chase camera (pulled back with speed, leaning into turns, a smooth shake), the field of view stretching,
 * wind in your ears, speed lines, and a small HUD for stamina, flow, stunts and shots.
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

    private static DragonEntity steeredDragon() {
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
        autoCamera(mc, flying);
        wasFlying = flying;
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
        float camTarget = (flying ? 6.5F + (float) f.speed * 2.4F + (f.boosting ? 1.2F : 0F) + (f.surgeTicks > 0 ? 2.0F : 0F) + (LetGo.leading() ? 2.5F : 0F) : 5.5F) * (0.55F + 0.45F * size);
        f.camDist += (camTarget - f.camDist) * 0.1F;

        if (flying && (wind == null || wind.isStopped())) {
            wind = new WindSound(d);
            mc.getSoundManager().play(wind);
        }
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
        if (flying) return clawsUsed < 60 && dev.skyborne.entity.Claws.tempted(d, mc.player) ? Component.translatable("claws.skyborne.hint.grab", key) : null;
        var on = dev.skyborne.entity.Seats.friendOn(d);
        if (on != null) return Component.translatable("claws.skyborne.hint.off", key, on.getName());
        var near = dev.skyborne.entity.Seats.friendNear(d);
        return near == null ? null : Component.translatable("claws.skyborne.hint.on", key, near.getName());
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

    /** Takes you into third person when you take off and back to first person when you land, if you started there. */
    private static void autoCamera(Minecraft mc, boolean flying) {
        if (!SkyborneClientConfig.AUTO_THIRD_PERSON.get()) {
            switchedCamera = false;
            return;
        }
        if (flying && !wasFlying && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            switchedCamera = true;
        } else if (!flying && wasFlying && switchedCamera) {
            if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) mc.options.setCameraType(CameraType.FIRST_PERSON);
            switchedCamera = false;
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
        boolean claws = !flying || dev.skyborne.entity.Claws.heldBy(d) != null || dev.skyborne.entity.Claws.tempted(d, mc.player);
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
        if (d == null || !d.flight.flying) return;
        FlightState f = d.flight;
        float pt = (float) event.getPartialTick();
        float bank = Mth.lerp(pt, f.bankO, f.bank);
        event.setRoll(event.getRoll() + bank * SkyborneClientConfig.CAMERA_ROLL.get().floatValue());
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
            target = (float) Mth.clamp((f.speed - 0.7) * 0.1, 0.0, 0.24) + f.fovKick * 0.08F + (f.surgeTicks > 0 ? 0.06F : 0F);
        }
        fovExtra += (target - fovExtra) * 0.12F;
        if (fovExtra > 0.001F) event.setNewFovModifier(event.getNewFovModifier() * (1.0F + fovExtra));
    }

    @SubscribeEvent
    static void onCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        DragonEntity d = steeredDragon();
        if (d == null) return;
        float pt = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        event.setDistance(Math.max(event.getDistance(), Mth.lerp(pt, d.flight.camDistO, d.flight.camDist)));
    }

    // ------------------------------------------------------------------ HUD

    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.AIR_LEVEL, HUD_ID, FlightClient::renderHud);
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
        DragonEntity d = steeredDragon();
        Minecraft mc = Minecraft.getInstance();
        if (d == null || !SkyborneClientConfig.FLIGHT_HUD.get() || LetGo.leading()) return; // nothing to keep an eye on: look out of the window
        FlightState f = d.flight;
        Font font = mc.font;
        mc.gui.hud.rightHeight = Math.max(mc.gui.hud.rightHeight, 70); // and whatever the game has to say goes above all this
        float pt = delta.getGameTimeDeltaPartialTick(true);
        int w = g.guiWidth(), h = g.guiHeight();
        int cx = w / 2;
        int y = h - 62;

        if (f.flying && SkyborneClientConfig.SPEED_LINES.get()) speedLines(g, f, w, h);

        // stamina (boost fuel): the bar is longer when the dragon's aerie and rest give it more
        float cap = d.staminaCapacity();
        int full = (int) (100 * cap);
        int x0 = cx - full / 2;
        bar(g, x0, y, full, Mth.clamp(f.stamina / cap, 0, 1),
                f.stamina / cap < 0.2F ? 0xFFE0573A : f.thermal > 0 ? 0xFFF4F3EE : f.boosting ? 0xFF9CC8FF : 0xFF6EA4EA);

        // flow: fills as you fly well; full means Sprint fires a Surge
        float flow = Mth.lerp(pt, f.flowO, f.flow);
        boolean ready = flow >= 0.999F;
        int flowCol = ready ? ((d.tickCount / 4) % 2 == 0 ? 0xFFFFE28A : 0xFFFFC44D) : 0xFFE8A93A;
        bar(g, cx - 50, y - 6, 100, flow, flowCol);

        // breath: one pip per shot
        int shots = d.getShots();
        int max = d.getMaxShots();
        int hearts = Math.min(30, (int) (d.getMaxHealth() + 0.5F) / 2), px0 = hearts > 20 ? Math.min(cx - max * 4, cx + 6 - max * 8) : cx - max * 4; // out of the way of a third row of hearts
        for (int i = 0; i < max; i++) {
            int x = px0 + i * 8;
            g.fill(x, y + 6, x + 5, y + 9, i < shots ? 0xFF7FD7FF : 0x50000000);
        }

        // the bond: a small heart that glows warmer the closer you are. No numbers.
        int trust = d.getTrust();
        float warmth = Mth.clamp(trust / 100.0F, 0, 1);
        int heartCol = lerpColor(0xFF8A7F86, 0xFFFF7A9C, warmth);
        g.text(font, "\u2764", x0 - 12, y - 2, heartCol, true);

        // the species skill: its name glows when it's ready, and stays dim while it gathers itself
        DragonSkill skill = d.getSkill();
        if (trust >= DragonSkill.TRUST) {
            int sx = x0 - 17 - font.width(skill.displayName().getString()); // on the left: a big dragon's hearts come up this high on the right
            if (d.getSkillCooldown() > 0) {
                float back = 1 - d.getSkillCooldown() / (float) skill.cooldown;
                g.text(font, skill.displayName().getString(), sx, y - 2, lerpColor(0x60FFFFFF, 0xB0FFFFFF, back), true);
            } else {
                float glow = 0.5F + 0.5F * Mth.sin((d.tickCount + pt) * 0.15F);
                g.text(font, skill.displayName().getString(), sx, y - 2, lerpColor(0xFFFFC44D, 0xFFFFF0B8, glow), true);
            }
        }

        if (hint != null) g.text(font, hint, cx - font.width(hint) / 2, y - 36, 0xD0FFE9B8, true); // above the line the game itself writes on
        if (!f.flying) return;

        // stunts: a quiet word that drifts up and fades, not a score
        if (f.stuntTimer > 0 && !f.stunt.isEmpty()) {
            float life = (f.stuntTimer - pt) / 45.0F;
            int alpha = (int) (200 * Mth.clamp(life * 2.0F, 0, 1));
            if (alpha > 8) {
                String txt = sentenceCase(f.stunt);
                float rise = (1.0F - life) * 8.0F;
                g.text(font, txt, cx - font.width(txt) / 2, (int) (h / 2.0F + 22 - rise), (alpha << 24) | 0xFFF1D6, true);
            }
        }
    }

    private static String sentenceCase(String s) {
        String lower = s.toLowerCase(java.util.Locale.ROOT);
        return lower.isEmpty() ? lower : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static int lerpColor(int a, int b, float t) {
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int ca = a >>> sh & 255, cb = b >>> sh & 255;
            out |= Math.round(ca + (cb - ca) * t) << sh;
        }
        return out;
    }

    private static void bar(GuiGraphicsExtractor g, int x0, int y, int width, float fill, int color) {
        g.fill(x0 - 1, y - 1, x0 + width + 1, y + 4, 0x90000000);
        g.fill(x0, y, x0 + Math.round(width * fill), y + 3, color);
    }

    /** Thin streaks rushing in from the edges of the screen, stronger the faster you fly. */
    private static void speedLines(GuiGraphicsExtractor g, FlightState f, int w, int h) {
        float s = (float) f.speed + (f.surgeTicks > 0 ? 1.0F : 0F);
        float strength = Mth.clamp((s - 1.2F) / 1.6F, 0.0F, 1.0F);
        if (strength <= 0) return;
        RandomSource r = RandomSource.create(ticks * 31L);
        int lines = (int) (6 + 22 * strength);
        float cx = w / 2.0F, cy = h / 2.0F;
        float radius = Math.max(w, h) * 0.75F;
        for (int i = 0; i < lines; i++) {
            float a = r.nextFloat() * Mth.TWO_PI;
            float start = 0.55F + r.nextFloat() * 0.25F, len = 0.08F + 0.2F * strength * r.nextFloat();
            int alpha = (int) (25 + 70 * strength * r.nextFloat());
            float dx = Mth.cos(a), dy = Mth.sin(a);
            int segs = 10;
            for (int k = 0; k < segs; k++) {
                float t = start + len * k / segs;
                int x = (int) (cx + dx * radius * t), y = (int) (cy + dy * radius * t * 0.75F);
                g.fill(x, y, x + 2, y + 1, (alpha << 24) | 0xFFFFFF);
            }
        }
    }
}
