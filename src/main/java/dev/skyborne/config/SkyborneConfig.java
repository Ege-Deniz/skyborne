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

    public static final ModConfigSpec SPEC = BUILDER.build();

    private SkyborneConfig() {}
}
