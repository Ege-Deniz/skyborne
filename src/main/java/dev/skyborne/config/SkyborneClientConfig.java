package dev.skyborne.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-player feel settings. */
public final class SkyborneClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.DoubleValue CAMERA_ROLL = BUILDER
            .comment("How much the camera leans into turns while flying. 0 = never (if banking makes you queasy), 1 = full bank. Negative flips it.")
            .translation("skyborne.configuration.cameraRoll")
            .defineInRange("cameraRoll", 0.75, -1.5, 1.5);

    public static final ModConfigSpec.BooleanValue CAMERA_SWING = BUILDER
            .comment("Let the camera trail after your dragon, so that it slides about in the picture when it turns or dives. Turn it off to keep your dragon in the middle.")
            .translation("skyborne.configuration.cameraSwing")
            .define("cameraSwing", true);

    public static final ModConfigSpec.BooleanValue SPEED_FOV = BUILDER
            .comment("Widen the field of view at high speed.")
            .translation("skyborne.configuration.speedFov")
            .define("speedFov", true);

    public static final ModConfigSpec.BooleanValue CAMERA_SHAKE = BUILDER
            .comment("Shake the camera on hard landings, sonic booms and burst wingbeats.")
            .translation("skyborne.configuration.cameraShake")
            .define("cameraShake", true);

    public static final ModConfigSpec.BooleanValue FLIGHT_HUD = BUILDER
            .comment("Show how long your dragon can sprint, its breath, its skill and how it feels about you while riding. It fades out when nothing on it changes.")
            .translation("skyborne.configuration.flightHud")
            .define("flightHud", true);

    public static final ModConfigSpec.BooleanValue AUTO_THIRD_PERSON = BUILDER
            .comment("Switch to the third-person chase camera when you take off, and back when you land.")
            .translation("skyborne.configuration.autoThirdPerson")
            .define("autoThirdPerson", true);

    public static final ModConfigSpec.BooleanValue SPEED_LINES = BUILDER
            .comment("Show wisps of air going past when flying fast.")
            .translation("skyborne.configuration.speedLines")
            .define("speedLines", true);

    public static final ModConfigSpec.BooleanValue HIGH_AIR_MUSIC = BUILDER
            .comment("Play a quiet piece of music now and then when you fly above the clouds.")
            .translation("skyborne.configuration.highAirMusic")
            .define("highAirMusic", true);

    public static final ModConfigSpec.BooleanValue LET_GO = BUILDER
            .comment("Let go of everything while flying and your dragon goes where it wants to, until you touch something again.")
            .translation("skyborne.configuration.letGo")
            .define("letGo", true);

    public static final ModConfigSpec.BooleanValue QUIET_TOP = BUILDER
            .comment("After a long dive, climb straight up with no keys held until the speed runs out, and your dragon hangs there for a moment. Any key ends it.")
            .translation("skyborne.configuration.quietTop")
            .define("quietTop", true);

    public static final ModConfigSpec.BooleanValue LANDING_HINT = BUILDER
            .comment("Say how to land the next time you fly low over the ground. It says it once and then turns this off by itself.")
            .translation("skyborne.configuration.landingHint")
            .define("landingHint", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private SkyborneClientConfig() {}
}
