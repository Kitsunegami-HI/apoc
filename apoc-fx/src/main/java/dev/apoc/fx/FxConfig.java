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

    /** See {@link dev.apoc.fx.client.tone.WorldTone}. */
    public static final ModConfigSpec.BooleanValue WORLD_TONE = BUILDER
            .comment("Tone vanilla's and other mods' blocks, grass, leaves, water and sky to the colours of the pack's own blocks.",
                    "Read when the game loads its textures: after a change press F3+T or start the game anew.")
            .define("worldTone", true);

    /** See {@link dev.apoc.fx.atmosphere.AtmosphereProfile.Clouds}. */
    public static final ModConfigSpec.BooleanValue CLOUDS = BUILDER
            .comment("Clouds over the land in the open. Off, or under a shader pack, the sky is one tone of haze.",
                    "This and groundMist are the two to try first where the graphics card is slow, above all at 4K.")
            .define("clouds", true);

    /** See {@link dev.apoc.fx.atmosphere.AtmosphereProfile.Mist}. */
    public static final ModConfigSpec.BooleanValue GROUND_MIST = BUILDER
            .comment("Mist that lies on the ground and in the hollows of the land. Not drawn under a shader pack; coarser when the game's",
                    "graphics are on \"fast\". Nobody but you sees it, nor its absence.")
            .define("groundMist", true);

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

    /** Whether {@link #WORLD_TONE} is on; on until the file is read. */
    public static boolean worldTone() {
        return !SPEC.isLoaded() || WORLD_TONE.get();
    }

    /** Whether {@link #CLOUDS} is on; on until the file is read. */
    public static boolean clouds() {
        return !SPEC.isLoaded() || CLOUDS.get();
    }

    /** Whether {@link #GROUND_MIST} is on; on until the file is read. */
    public static boolean groundMist() {
        return !SPEC.isLoaded() || GROUND_MIST.get();
    }
}
