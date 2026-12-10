package dev.apoc.facility;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server configuration for apoc-facility ({@code serverconfig/apoc_facility-server.toml}). */
public final class FacilityConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("Access control doors, readers, and surge re-locking.").push("security");
    }

    public static final ModConfigSpec.IntValue DEFAULT_AUTO_CLOSE_SECONDS = BUILDER
            .comment("Default seconds before an unlocked security door or shutter automatically closes and re-locks (0 = stay open until surge).")
            .defineInRange("defaultAutoCloseSeconds", 8, 0, 600);

    public static final ModConfigSpec.BooleanValue RELOCK_ON_SURGE_AFTERMATH = BUILDER
            .comment("Whether opened security doors automatically close and re-lock when a surge enters AFTERMATH.")
            .define("relockOnSurgeAftermath", true);

    public static final ModConfigSpec.DoubleValue BLAST_DOOR_NOISE = BUILDER
            .comment("Noise loudness (blocks) posted to apoc-raid when a heavy blast airlock door or shutter opens.")
            .defineInRange("blastDoorNoise", 36.0, 0.0, 128.0);

    public static final ModConfigSpec.DoubleValue KEY_DOOR_NOISE = BUILDER
            .comment("Noise loudness (blocks) posted when unlocking a key door or swiping a keycard reader.")
            .defineInRange("keyDoorNoise", 12.0, 0.0, 128.0);

    static {
        BUILDER.pop();
        BUILDER.comment("Field fortifications and defensive obstacles.").push("military");
    }

    public static final ModConfigSpec.DoubleValue RAZOR_WIRE_DAMAGE = BUILDER
            .comment("Damage dealt by razor wire per movement tick interval (20 ticks).")
            .defineInRange("razorWireDamage", 1.0, 0.0, 20.0);

    public static final ModConfigSpec.DoubleValue RAZOR_WIRE_INJURY_SEVERITY = BUILDER
            .comment("Light-bleed injury severity applied via MedicalApi when moving through razor wire.")
            .defineInRange("razorWireInjurySeverity", 0.25, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private FacilityConfig() {}

    public static int defaultAutoCloseSeconds() {
        return SPEC.isLoaded() ? DEFAULT_AUTO_CLOSE_SECONDS.get() : 8;
    }

    public static boolean relockOnSurgeAftermath() {
        return !SPEC.isLoaded() || RELOCK_ON_SURGE_AFTERMATH.get();
    }

    public static float blastDoorNoise() {
        return (float) (SPEC.isLoaded() ? BLAST_DOOR_NOISE.get() : 36.0);
    }

    public static float keyDoorNoise() {
        return (float) (SPEC.isLoaded() ? KEY_DOOR_NOISE.get() : 12.0);
    }

    public static float razorWireDamage() {
        return (float) (SPEC.isLoaded() ? RAZOR_WIRE_DAMAGE.get() : 1.0);
    }

    public static float razorWireInjurySeverity() {
        return (float) (SPEC.isLoaded() ? RAZOR_WIRE_INJURY_SEVERITY.get() : 0.25);
    }
}
