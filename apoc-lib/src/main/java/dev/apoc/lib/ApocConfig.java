package dev.apoc.lib;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The lib's server config ({@code serverconfig/apoc-server.toml}). NeoForge sends a server config to each player as
 * they join, so clients count regions the same way.
 */
public final class ApocConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static final ModConfigSpec.IntValue REGION_SIZE_CHUNKS = BUILDER
            .comment("Server: the side of one region, in chunks (32 = 512 blocks). Every apoc mod counts regions with it.",
                    "Set it before the world first starts: changing it later moves every region boundary, and what was kept per region no longer lines up.")
            .defineInRange("regionSizeChunks", 32, 4, 256);

    static final ModConfigSpec.BooleanValue VIOLATION_LOG = BUILDER
            .comment("Server: log each time a guard turns something away (a spawn, a dimension change, a health change).",
                    "For load tests and audits; leave it off in play. The counts are kept either way.")
            .define("violationLog", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ApocConfig() {}

    /** The region side in chunks; the default until a world's config has loaded. */
    public static int regionSizeChunks() {
        return SPEC.isLoaded() ? REGION_SIZE_CHUNKS.getAsInt() : REGION_SIZE_CHUNKS.getDefault();
    }

    public static boolean violationLog() {
        return SPEC.isLoaded() && VIOLATION_LOG.getAsBoolean();
    }
}
