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
}
