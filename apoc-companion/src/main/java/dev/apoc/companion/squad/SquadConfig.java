package dev.apoc.companion.squad;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-companion's server config ({@code serverconfig/apoc_companion-server.toml}), the module's one: the squad command
 * key's (how far a ping reaches and how long it shows; synced to clients, which aim as far as the server takes), what
 * 千两 asks to join a player, and her rescue's (permanent death, the rest after revival).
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

    private static final ModConfigSpec.LongValue RESERVE_PRICE = BUILDER
            .comment("What a reserve operator costs beside her rank where nobody knows what her kit is worth (without apoc-trade), paid once per life in wallet units.")
            .defineInRange("reservePrice", 400L, 1L, Long.MAX_VALUE);
    private static final ModConfigSpec.DoubleValue RESERVE_MARKUP = BUILDER
            .comment("Where it is known: her kit for so many times what its things cost in the shops, and so much for herself.")
            .defineInRange("reserveMarkup", 1.08, 1, 10);
    private static final ModConfigSpec.LongValue RESERVE_HAND = BUILDER.defineInRange("reserveHand", 30L, 0L, Long.MAX_VALUE);
    private static final ModConfigSpec.ConfigValue<java.util.List<? extends Double>> RESERVE_OFF = BUILDER
            .comment("The share taken off for the reserve's trust, by its level from 1 on. Nobody pays less than her things cost.")
            .defineList("reserveOff", java.util.List.of(0.0, 0.05, 0.1, 0.15), () -> 0.0, o -> o instanceof Double d && d >= 0 && d < 1);
    private static final ModConfigSpec.IntValue MERIT_TRUST = BUILDER
            .comment("The reserve's trust for one brought home alive from a sortie that counts in full; what of it counts for her body;",
                    "the minutes on it under which it counts for nothing, and for it all; and what she has to have had her part in bringing",
                    "down for it all (the greatest health of each, her own in full, the squad's by two fifths). The lesser of the two counts.")
            .defineInRange("meritTrust", 120, 0, 1_000_000);
    private static final ModConfigSpec.DoubleValue MERIT_BODY = BUILDER.defineInRange("meritBody", 0.5, 0, 1);
    private static final ModConfigSpec.DoubleValue MERIT_LEAST = BUILDER.defineInRange("meritLeastMinutes", 3.0, 0, 1000);
    private static final ModConfigSpec.DoubleValue MERIT_FULL = BUILDER.defineInRange("meritFullMinutes", 15.0, 0.1, 1000);
    private static final ModConfigSpec.DoubleValue MERIT_SCORE = BUILDER.defineInRange("meritFullScore", 300.0, 1, 1_000_000);

    /** What bringing one of the reserve home is worth, as the config has it ({@code [recruit] merit...}). */
    public record Merit(int trust, double bodyShare, double leastMinutes, double fullMinutes, double fullScore) {}

    public static Merit merit() {
        return new Merit(got(MERIT_TRUST), got(MERIT_BODY), got(MERIT_LEAST), got(MERIT_FULL), got(MERIT_SCORE));
    }

    private static <T> T got(ModConfigSpec.ConfigValue<T> value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }

    public static double reserveMarkup() {
        return got(RESERVE_MARKUP);
    }

    public static long reserveHand() {
        return got(RESERVE_HAND);
    }

    public static double reserveOff(int trust) {
        java.util.List<? extends Double> off = got(RESERVE_OFF);
        return off.isEmpty() ? 0 : off.get(Math.min(off.size(), Math.max(1, trust)) - 1);
    }

    public static long reservePrice() {
        return SPEC.isLoaded() ? RESERVE_PRICE.get() : RESERVE_PRICE.getDefault();
    }

    static {
        BUILDER.pop();
        BUILDER.comment("A hired companion who would die waits to be rescued instead (design doc: companions, 倒下、待救和复活).").push("rescue");
    }

    /** Permanent death (the lead: a server switch the pack leaves off): she dies as she did before, and her hire with her. */
    static final ModConfigSpec.BooleanValue PERMADEATH = BUILDER
            .comment("Whether a hired companion dies for good, as other mobs do, and her hire ends with her. Off: she waits to be rescued instead.")
            .define("permadeath", false);

    /** How long she rests in the infirmary, revived or her rescue given up, before she may go out again (real minutes). */
    static final ModConfigSpec.IntValue REST_MINUTES = BUILDER
            .comment("How long a companion rests in the ark's infirmary, revived or her rescue given up, before she may go on duty again: real minutes.")
            .defineInRange("restMinutes", 30, 0, 100_000);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** For GameTests: permanent death on or off whatever the config says; null to go by it again. */
    private static volatile @javax.annotation.Nullable Boolean permadeathForTests;

    /** Whether hired companions die for good ({@code [rescue] permadeath}). */
    public static boolean permadeath() {
        Boolean test = permadeathForTests;
        if (test != null) return test;
        return SPEC.isLoaded() ? PERMADEATH.get() : PERMADEATH.getDefault();
    }

    /** For GameTests: {@link #permadeath} is {@code on} until called again with null. */
    public static void permadeathForTests(@javax.annotation.Nullable Boolean on) {
        permadeathForTests = on;
    }

    /** How long she rests ({@code [rescue] restMinutes}), in milliseconds of real time. */
    public static long restMillis() {
        return 60_000L * (SPEC.isLoaded() ? REST_MINUTES.get() : REST_MINUTES.getDefault());
    }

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
