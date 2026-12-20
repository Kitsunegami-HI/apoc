package dev.apoc.gear;

import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-gear's server config ({@code serverconfig/apoc_gear-server.toml}), which clients are sent. */
public final class GearConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.push("inventory");
    }

    private static final ModConfigSpec.IntValue OPEN_ROWS = BUILDER
            .comment("How many of the three rows of the inventory above the hotbar are open; the others are locked and hidden",
                    "(the modpack: 1). Room beyond that is in a chest rig and a backpack. Creative mode locks nothing.")
            .defineInRange("openRows", 3, 0, 3);

    static {
        BUILDER.pop();
        BUILDER.push("ground");
    }

    private static final ModConfigSpec.IntValue BACKPACK_MINUTES = BUILDER
            .comment("Minutes a backpack lying on the ground stays before it is gone, with whatever is in it. Counted as a",
                    "dropped item's time is: only while its chunk is loaded.")
            .defineInRange("backpackMinutes", 30, 1, 100_000);

    private static final ModConfigSpec.IntValue CHEMLIGHT_MINUTES = BUILDER
            .comment("Minutes a chemlight a player puts down or throws glows before it goes out and is gone. Counted as a dropped",
                    "item's time is: only while its chunk is loaded. One a structure or a command put there glows for good.",
                    "A road flare burns for a minute and is gone.")
            .defineInRange("chemlightMinutes", 30, 1, 100_000);

    static {
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    private GearConfig() {}

    /** 3 too while there is no world, and so no config. */
    public static int openRows() {
        return SPEC.isLoaded() ? OPEN_ROWS.get() : 3;
    }

    /** For GameTests: sets it, and returns what it was. */
    public static int openRows(int rows) {
        int was = openRows();
        OPEN_ROWS.set(rows);
        return was;
    }

    /** Ticks a backpack lies on the ground before it is gone. */
    public static int backpackTicks() {
        return (SPEC.isLoaded() ? BACKPACK_MINUTES.get() : BACKPACK_MINUTES.getDefault()) * 60 * 20;
    }

    /** Ticks a chemlight glows before it is gone. */
    public static int chemlightTicks() {
        return (SPEC.isLoaded() ? CHEMLIGHT_MINUTES.get() : CHEMLIGHT_MINUTES.getDefault()) * 60 * 20;
    }
}
