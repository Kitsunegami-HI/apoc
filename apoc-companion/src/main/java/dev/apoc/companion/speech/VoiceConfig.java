package dev.apoc.companion.speech;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * apoc-companion's client config ({@code config/apoc_companion-client.toml}): whether the companions are heard (design
 * doc: companions, 配音). How loud is the game's own Voice/Speech slider: their voices and sounds play there.
 */
public final class VoiceConfig {
    /** What of the companions' voices this player hears. */
    public enum Heard {
        /** Their lines and the sounds they make. */
        ALL,
        /** Only the sounds they make (hit, down, breathing); their lines as subtitles only. */
        REACTIONS,
        /** Nothing: subtitles only. */
        NONE
    }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static final ModConfigSpec.EnumValue<Heard> HEARD = BUILDER
            .comment("What of the companions' voices you hear: ALL (their lines and the sounds they make), REACTIONS (only the sounds: hit, down, breathing),",
                    "or NONE (subtitles only). How loud: the Voice/Speech slider in Music & Sounds.")
            .defineEnum("voices", Heard.ALL);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private VoiceConfig() {}

    /** Whether their lines are heard. */
    public static boolean lines() {
        return SPEC.isLoaded() && HEARD.get() == Heard.ALL;
    }

    /** Whether the sounds they make are heard. */
    public static boolean reactions() {
        return SPEC.isLoaded() && HEARD.get() != Heard.NONE;
    }
}
