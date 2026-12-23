package dev.skyborne.client;

import dev.skyborne.config.SkyborneClientConfig;
import dev.skyborne.entity.CrossingEntity;
import dev.skyborne.entity.DragonEntity;
import dev.skyborne.entity.ElderEntity;
import dev.skyborne.flight.FlightInput;
import dev.skyborne.flight.FlightState;
import dev.skyborne.network.LetGoPayload;
import dev.skyborne.network.SomewherePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Hands off, and the dragon flies itself. It is flown by exactly what flies it when you do, a head that turns and a pair of
 * keys, so it feels the same and you see it the same way; it's just that the head and the keys are somebody else's for a while.
 * Touch anything and they're yours again, from right where you are.
 */
final class LetGo {
    private static final int WAIT = 90;                  // four and a half seconds of nothing at all
    private static final int SHY = 20 * 120;             // it was told no: it doesn't ask again for a bit
    private static final int LONG_ENOUGH = 20 * 60 * 5;  // nobody's there. It comes down and waits.

    private static int still, asked, led, shy, circled;
    private static float lastYaw, lastPitch, yawVel, pitchVel, nudge;
    private static @Nullable Vec3 to;
    private static float round;
    private static boolean land, there;
    private static double lap, angleWas, way;

    private LetGo() {}

    static boolean leading() {
        return to != null;
    }

    /** The answer to "well, where, then?" */
    static void onSomewhere(SomewherePayload msg) {
        if (asked == 0) return; // too late: they're flying again
        Vec3 at = new Vec3(msg.x(), msg.y(), msg.z());
        if (to == null || to.distanceToSqr(at) > 4) {
            there = false;
            lap = 0;
            circled = 0;
        }
        if (to == null) yawVel = pitchVel = nudge = 0;
        to = at;
        round = msg.round();
        land = msg.land();
    }

    static void stop() {
        // if they've left the game altogether, there's nobody to tell
        if (asked > 0 && Minecraft.getInstance().getConnection() != null) ClientPacketDistributor.sendToServer(new LetGoPayload(false));
        if (to != null && led < 160) shy = SHY;
        still = asked = led = 0;
        to = null;
    }

    /** Once a tick with what the player is pressing; gives back what the dragon should do. */
    static FlightInput tick(LocalPlayer p, DragonEntity d, FlightInput in, boolean busy) {
        FlightState f = d.flight;
        float moved = Math.abs(Mth.wrapDegrees(p.getYRot() - lastYaw)) + Math.abs(p.getXRot() - lastPitch);
        lastYaw = p.getYRot();
        lastPitch = p.getXRot();
        if (shy > 0) shy--;
        boolean hands = in.forward() != 0 || in.strafe() != 0 || in.jump() || in.sprint() || in.descend();
        nudge = nudge * 0.8F + moved;
        if (!f.flying || hands || busy || d.isNetted() || nudge > 5F || p.level().dimension() != Level.OVERWORLD || !SkyborneClientConfig.LET_GO.get()) {
            if (asked > 0 || to != null) stop();
            still = 0;
            return in;
        }
        if (to == null) {
            still = moved < 0.2F && !f.top.near(d) ? still + 1 : 0; // holding on to the top of a climb isn't letting go
            if (still < WAIT || shy > 0 || f.slamTicks + f.liftTicks + f.blinkTicks + f.barrelTicks + f.surgeTicks > 0) return in;
            if (asked > 0) {
                if (++asked > 100) asked = 0;
            } else if (still % 10 == 0 && !inCompany(d)) {
                asked = 1;
                ClientPacketDistributor.sendToServer(new LetGoPayload(true));
            }
            return in;
        }
        led++;
        if (led == LONG_ENOUGH) {
            to = new Vec3(d.getX(), ground(d, d.getX(), d.getZ()), d.getZ());
            round = 0;
            land = there = true;
        }
        if (there) circled++;
        // been round it, seen it: and what else is there? (Or it moves about, and wants looking for again.)
        if (led < LONG_ENOUGH && (there ? circled % 600 == 0 && !land : led % 400 == 0)) ClientPacketDistributor.sendToServer(new LetGoPayload(true));
        return fly(p, d, f);
    }

    /** Beside something that's better company than wherever it was thinking of. You can let go there as well; nothing happens, slowly. */
    private static boolean inCompany(DragonEntity d) {
        Level level = d.level();
        return CloseClient.lanternNight() || !level.getEntitiesOfClass(ElderEntity.class, d.getBoundingBox().inflate(110), e -> !e.isLight()).isEmpty()
                || !level.getEntitiesOfClass(CrossingEntity.class, d.getBoundingBox().inflate(160)).isEmpty()
                || !level.getEntitiesOfClass(DragonEntity.class, d.getBoundingBox().inflate(30), o -> o != d && !o.isTame() && o.isFlyingNow()).isEmpty();
    }

    private static FlightInput fly(LocalPlayer p, DragonEntity d, FlightState f) {
        Vec3 at = d.position();
        double dx = to.x - at.x, dz = to.z - at.z, far = Math.hypot(dx, dz);
        double angle = Math.atan2(-dz, -dx);
        if (!there && far < round + 12) {
            there = true;
            angleWas = angle;
            Vec3 v = d.getDeltaMovement();
            way = -dx * v.z + dz * v.x >= 0 ? 1 : -1; // round it the way it's already leaning
        }
        boolean landing = there && land && (round == 0 || lap > Math.PI * 2 * 0.9);
        Vec3 aim = to;
        if (there && !landing) {
            lap += Math.abs(wrap(angle - angleWas));
            angleWas = angle;
            double ahead = angle + way * 0.6;
            aim = to.add(Math.cos(ahead) * round, 0, Math.sin(ahead) * round);
        }

        // ---- where to look
        float wantYaw = (float) Math.toDegrees(Math.atan2(-(aim.x - at.x), aim.z - at.z));
        if (!there && far > 120) wantYaw += 7F * Mth.sin(led * 0.021F); // it isn't on rails
        float off = Mth.wrapDegrees(wantYaw - p.getYRot());
        boolean over = landing && far < 6;
        boolean turn = landing && !over && far < 40 && Math.abs(off) > 40; // it's gone past: stop, and look round for it
        if (over) off = 0;
        Vec3 fwd = Vec3.directionFromRotation(0, p.getYRot());
        double under = ground(d, at.x, at.z), high = under;
        double steepest = -1;
        for (int i = 1; i <= 7; i++) {
            double k = i * 13, g = ground(d, at.x + fwd.x * k, at.z + fwd.z * k);
            if (i <= 4) high = Math.max(high, g);
            steepest = Math.max(steepest, (g + 7 - at.y) / k);
        }
        boolean water = water(d, at.x, at.z) && water(d, at.x + fwd.x * 40, at.z + fwd.z * 40);
        double low = high + (water ? 4 : 15) + 2.5 * Mth.sin(led * 0.034F);
        double near = 1 - Mth.clamp((far - round - 30) / 330, 0, 1);
        double wantY = Math.max(low, Mth.lerp(near * near * (3 - 2 * near), low, to.y + (land && round > 0 ? 25 : 13)));
        if (!landing && far > round + 200) wantY = OverTheWeather.stayAbove(d, wantY);
        if (landing) wantY = Math.max(to.y, ground(d, to.x, to.z)) + 3 + Math.max(0, far - 6) * 0.42; // over the roof, if it has one
        if (landing && far > 10) wantY = Math.max(wantY, Math.max(under, ground(d, at.x + fwd.x * 13, at.z + fwd.z * 13)) + 6);
        float wantPitch = (float) -Math.toDegrees(Math.atan2(wantY - at.y, landing ? 14 : 30));
        wantPitch = Mth.clamp(wantPitch, -40F, 28F);
        boolean cliff = !landing && steepest > 0.75;
        if (cliff) wantPitch = -58F;

        // ---- and turning to look at it, the way a person would
        yawVel = spring(yawVel, off, landing ? 0.02F : 0.0085F, landing ? 4F : 2.8F);
        pitchVel = spring(pitchVel, wantPitch - p.getXRot(), cliff ? 0.03F : 0.011F, cliff ? 4F : 2F);
        p.setYRot(p.getYRot() + yawVel);
        p.setXRot(Mth.clamp(p.getXRot() + pitchVel, -80F, 80F));
        lastYaw = p.getYRot();
        lastPitch = p.getXRot();

        if (landing) {
            if (over) return new FlightInput(-1, 0, false, false, true);                              // hang, and let itself down
            return new FlightInput(turn || f.speed > 0.62 ? -1 : 0, 0, false, false, false);          // slowly in
        }
        return new FlightInput(!there && far > 300 && !cliff ? 1 : 0, 0, cliff, false, false);
    }

    private static float spring(float vel, float off, float k, float most) {
        return Mth.clamp(vel + off * k - vel * 2 * Mth.sqrt(k), -most, most);
    }

    private static double wrap(double a) {
        return Math.IEEEremainder(a, Math.PI * 2);
    }

    private static double ground(DragonEntity d, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        int y = d.level().getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        // land that hasn't arrived yet is as high as this is; and an isle overhead isn't ground
        if (y <= d.level().getMinY() + 1) return d.getY() - 15;
        return y > d.getY() + 60 ? d.getY() - 15 : y;
    }

    private static boolean water(DragonEntity d, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z), y = d.level().getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
        return !d.level().getFluidState(new BlockPos(bx, y - 1, bz)).isEmpty();
    }
}
