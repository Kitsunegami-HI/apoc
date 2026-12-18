package dev.apoc.companion.squad;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-companion's server config ({@code serverconfig/apoc_companion-server.toml}), the module's one: the squad command
 * key's (how far a ping reaches and how long it shows; synced to clients, which aim as far as the server takes), and what
 * 千两 asks to join a player.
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
        BUILDER.push("recruit");
    }

    /**
     * What 千两 asks to join a player (design doc: the trader; the lead, 2026-12-18), in the wallet's unit: what a shop price
     * of the same number costs.
     */
    static final ModConfigSpec.LongValue RECRUIT_PRICE = BUILDER
            .comment("What Senryou asks to join a player, in the wallet's unit (a shop price of the same number costs as much).")
            .defineInRange("price", 30000L, 0L, Long.MAX_VALUE);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private SquadConfig() {}

    public static int range() {
        return SPEC.isLoaded() ? PING_RANGE.get() : PING_RANGE.getDefault();
    }

    /** What 千两 asks to join a player; the default until the server's config is read. */
    public static long recruitPrice() {
        return SPEC.isLoaded() ? RECRUIT_PRICE.get() : RECRUIT_PRICE.getDefault();
    }

    /** How long a ping shows, in ticks. */
    public static int pingTicks() {
        return 20 * (SPEC.isLoaded() ? PING_SECONDS.get() : PING_SECONDS.getDefault());
    }
}
