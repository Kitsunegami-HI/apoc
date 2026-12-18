package dev.apoc.companion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code apoc_companion-server.toml}. */
public final class CompanionConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.push("recruit");
    }

    /**
     * What 千两 asks to join a player (design doc: the trader; the lead, 2026-12-18), in the wallet's unit: what a shop
     * price of the same number costs.
     */
    public static final ModConfigSpec.LongValue PRICE = BUILDER
            .comment("What Senryou asks to join a player, in the wallet's unit (a shop price of the same number costs as much).")
            .defineInRange("price", 30000L, 0L, Long.MAX_VALUE);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private CompanionConfig() {}

    /** Her price; the default until the server's config is read (as in a test world before it loads). */
    public static long price() {
        return SPEC.isLoaded() ? PRICE.get() : PRICE.getDefault();
    }
}
