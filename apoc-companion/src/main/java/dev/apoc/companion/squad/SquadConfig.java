package dev.apoc.companion.squad;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The squad command key's server config ({@code serverconfig/apoc_companion-server.toml}): how far a ping reaches and
 * how long it shows. Synced to clients, which aim as far as the server takes.
 */
public final class SquadConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("The squad command key: a tap marks what the crosshair is on (a ping), holding it opens the order wheel.").push("squad");
    }

    static final ModConfigSpec.IntValue PING_RANGE = BUILDER
            .comment("How far a ping or an order reaches, in blocks from the eyes.")
            .defineInRange("pingRange", 160, 8, 512);

    static final ModConfigSpec.IntValue PING_SECONDS = BUILDER
            .comment("How long a ping shows, in seconds. A player has one at a time: a new one takes the old one's place.")
            .defineInRange("pingSeconds", 10, 1, 600);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private SquadConfig() {}

    public static int range() {
        return SPEC.isLoaded() ? PING_RANGE.get() : PING_RANGE.getDefault();
    }

    /** How long a ping shows, in ticks. */
    public static int pingTicks() {
        return 20 * (SPEC.isLoaded() ? PING_SECONDS.get() : PING_SECONDS.getDefault());
    }
}
