package dev.skyborne.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Per-world settings, synced from the server to every player.
 */
public final class SkyborneConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue DRAGON_GRIEFING = BUILDER
            .comment("If true, dragon breath can break and burn blocks. Off by default so dragons never wreck your base.")
            .translation("skyborne.configuration.dragonGriefing")
            .define("dragonGriefing", false);

    public static final ModConfigSpec.BooleanValue HAVEN = BUILDER
            .comment("If true, a dragon village called Haven stands somewhere in the world, well away from anywhere people have lived.",
                    "It is only built when somebody comes near it. Turn it off to keep the world exactly as it generates.")
            .translation("skyborne.configuration.haven")
            .define("haven", true);

    public static final ModConfigSpec.BooleanValue DRAGONS_CAN_DIE = BUILDER
            .comment("If true, a dragon you've tamed can be killed for good. Off by default: it goes down instead, and gets up again if you look after it.")
            .translation("skyborne.configuration.dragonsCanDie")
            .define("dragonsCanDie", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private SkyborneConfig() {}
}
