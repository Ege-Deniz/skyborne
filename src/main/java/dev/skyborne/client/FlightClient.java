package dev.skyborne.client;

import dev.skyborne.Skyborne;
import dev.skyborne.config.SkyborneClientConfig;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.flight.FlightInput;
import dev.skyborne.flight.FlightPhysics;
import dev.skyborne.flight.FlightState;
import dev.skyborne.network.RiderStatePayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Everything that makes flying feel like flying, on the rider's screen: reading the controls, the camera leaning
 * into turns, the field of view stretching with speed, a pulled-back chase camera, wind in your ears, and a small HUD.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class FlightClient {
    private static final Identifier HUD_ID = Identifier.fromNamespaceAndPath(Skyborne.MODID, "flight_hud");
    private static final int DOUBLE_TAP_TICKS = 7;

    private static float fovExtra;
    private static float cameraDistance = 4.0F;
    private static int ticks;
    private static int leftReleasedAt = -100, rightReleasedAt = -100;
    private static boolean leftWas, rightWas;
    private static WindSound wind;

    private FlightClient() {}

    public static void init() {
        FlightPhysics.clientSync = d -> ClientPacketDistributor.sendToServer(
                new RiderStatePayload(d.getId(), d.flight.flying, (byte) d.flight.pose.ordinal()));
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
        DragonEntity d = steeredDragon();
        if (d == null || mc.player == null) {
            FlightInput.local = FlightInput.NONE;
            FlightInput.pendingBarrelRoll = 0;
            return;
        }
        Player p = mc.player;
        FlightInput.local = new FlightInput(p.zza, p.xxa, mc.options.keyJump.isDown(), mc.options.keySprint.isDown(), mc.options.keyShift.isDown());

        // double-tap A or D for a barrel roll
        boolean left = mc.options.keyLeft.isDown(), right = mc.options.keyRight.isDown();
        if (d.flight.flying) {
            if (left && !leftWas && ticks - leftReleasedAt <= DOUBLE_TAP_TICKS) FlightInput.pendingBarrelRoll = 1;
            if (right && !rightWas && ticks - rightReleasedAt <= DOUBLE_TAP_TICKS) FlightInput.pendingBarrelRoll = -1;
        }
        if (!left && leftWas) leftReleasedAt = ticks;
        if (!right && rightWas) rightReleasedAt = ticks;
        leftWas = left;
        rightWas = right;

        if (d.flight.flying && (wind == null || wind.isStopped())) {
            wind = new WindSound(d);
            mc.getSoundManager().play(wind);
        }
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
            float s = f.shake * f.shake * 1.6F;
            event.setYaw(event.getYaw() + (d.getRandom().nextFloat() - 0.5F) * s);
            event.setPitch(event.getPitch() + (d.getRandom().nextFloat() - 0.5F) * s);
        }
    }

    @SubscribeEvent
    static void onFov(ComputeFovModifierEvent event) {
        DragonEntity d = steeredDragon();
        float target = 0;
        if (d != null && d.flight.flying && SkyborneClientConfig.SPEED_FOV.get()) {
            target = (float) Mth.clamp((d.flight.speed - 0.6) * 0.11, 0.0, 0.22) + d.flight.fovKick * 0.08F;
        }
        fovExtra += (target - fovExtra) * 0.1F;
        if (fovExtra > 0.001F) event.setNewFovModifier(event.getNewFovModifier() * (1.0F + fovExtra));
    }

    @SubscribeEvent
    static void onCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        DragonEntity d = steeredDragon();
        float target = event.getDistance();
        if (d != null) {
            target = Math.max(target, (d.flight.flying ? 7.5F : 5.5F) + (float) d.flight.speed * 2.5F);
        }
        cameraDistance += (target - cameraDistance) * 0.08F;
        if (d != null) event.setDistance(cameraDistance);
    }

    // ------------------------------------------------------------------ HUD

    public static void registerHud(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, HUD_ID, FlightClient::renderHud);
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker delta) {
        DragonEntity d = steeredDragon();
        Minecraft mc = Minecraft.getInstance();
        if (d == null || !SkyborneClientConfig.FLIGHT_HUD.get()) return;
        FlightState f = d.flight;
        Font font = mc.font;
        int cx = g.guiWidth() / 2;
        int y = g.guiHeight() - 62;

        // stamina: one bar, its length grows with the dragon's capacity (a better aerie = a longer bar)
        float cap = d.staminaCapacity();
        int full = (int) (100 * cap);
        int w = Math.round(full * Mth.clamp(f.stamina / cap, 0, 1));
        int x0 = cx - full / 2;
        g.fill(x0 - 1, y - 1, x0 + full + 1, y + 4, 0x90000000);
        int col = f.stamina / cap < 0.2F ? 0xFFE0573A : f.thermal > 0 ? 0xFFF4F3EE : 0xFF6EA4EA;
        g.fill(x0, y, x0 + w, y + 3, col);
        for (int i = 1; i < (int) Math.ceil(cap * 4); i++) {
            int tx = x0 + i * 25;
            if (tx < x0 + full) g.fill(tx, y, tx + 1, y + 3, 0x60000000);
        }

        if (!f.flying) {
            String hint = "[ SPACE ] take off";
            g.text(font, hint, cx - font.width(hint) / 2, y - 11, 0xFFF4F3EE, true);
            return;
        }
        int speed = (int) Math.round(f.speed * 20);
        int alt = (int) Math.round(FlightPhysics.gapBelow(d.level(), d.position(), 256));
        String line = "[ " + f.pose.name() + " ]   " + speed + " m/s   ↑ " + alt + " m";
        g.text(font, line, cx - font.width(line) / 2, y - 11, 0xFFF4F3EE, true);
        int extraY = y - 22;
        if (f.ringChain > 1) {
            String chain = "RING CHAIN ×" + f.ringChain;
            g.text(font, chain, cx - font.width(chain) / 2, extraY, 0xFFFFC44D, true);
            extraY -= 10;
        }
        if (f.thermal > 0) {
            String th = "THERMAL";
            g.text(font, th, cx - font.width(th) / 2, extraY, 0xFFF4F3EE, true);
        }
    }
}
