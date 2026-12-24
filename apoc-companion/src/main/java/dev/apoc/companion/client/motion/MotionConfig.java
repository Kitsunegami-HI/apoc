package dev.apoc.companion.client.motion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client preferences, independent of the per-model settings supplied by the artist. */
public final class MotionConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();
    private static final ModConfigSpec.DoubleValue STRENGTH = BUILDER
            .comment("Additional motion over the original clips, from 0 (off) to 1 (full).")
            .defineInRange("strength", 1.0, 0.0, 1.0);
    private static final ModConfigSpec.IntValue RANGE = BUILDER
            .comment("Stop secondary motion at this many blocks. Fade over the last 40 percent.")
            .defineInRange("range", 40, 8, 64);
    private static final ModConfigSpec.BooleanValue CHEST = BUILDER
            .comment("Allow a small pitch of the chest panel when she has no chest armour or rig.")
            .define("chest", true);
    private static final ModConfigSpec.BooleanValue WETNESS = BUILDER
            .comment("Show wet colours, drops and retained water on companions.")
            .define("wetness", true);
    public static final ModConfigSpec SPEC = BUILDER.build();

    private MotionConfig() {}

    public static double weight(double distance) {
        return SPEC.isLoaded() ? STRENGTH.get() * fade(distance, RANGE.get()) : 0;
    }

    static double fade(double distance, int range) {
        return Math.clamp((range - distance) / (range * 0.4), 0, 1);
    }

    public static boolean wetness() {
        return SPEC.isLoaded() && WETNESS.get();
    }

    public static boolean chest() {
        return SPEC.isLoaded() && CHEST.get();
    }
}
