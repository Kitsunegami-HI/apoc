package dev.apoc.fx;

import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-fx's client settings ({@code config/apoc_fx-client.toml}). */
public final class FxConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    /** See {@link dev.apoc.fx.client.SectionRedraw}. */
    public static final ModConfigSpec.BooleanValue REDRAW_AFTER_LEVEL_CHANGE = BUILDER
            .comment("Draw the chunk sections whose blocks changed in the first two seconds after a change of dimension or world once more.",
                    "With Sodium, and all the more with a shader pack, such a change could otherwise stay unseen until the section was drawn again",
                    "for another reason.")
            .define("redrawAfterLevelChange", true);

    /** See {@link dev.apoc.fx.client.light.LocalLights}. */
    public static final ModConfigSpec.BooleanValue LOCAL_LIGHTS = BUILDER
            .comment("Lamps of a colour, and lamps that flicker: tint and darken what they light. Off, they are white and steady.")
            .define("localLights", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private FxConfig() {}

    /** Whether {@link #REDRAW_AFTER_LEVEL_CHANGE} is on; on until the file is read. */
    public static boolean redrawAfterLevelChange() {
        return !SPEC.isLoaded() || REDRAW_AFTER_LEVEL_CHANGE.get();
    }

    /** Whether {@link #LOCAL_LIGHTS} is on; on until the file is read. */
    public static boolean localLights() {
        return !SPEC.isLoaded() || LOCAL_LIGHTS.get();
    }

}
