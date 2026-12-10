package dev.apoc.medical;

import java.util.ArrayList;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/** apoc-medical's client config ({@code apoc_medical-client.toml}). Holds no client classes, so it loads on any side. */
public final class MedicalClientConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static final ModConfigSpec.ConfigValue<List<? extends String>> KEYS_WHILE_DOWNED = BUILDER
            .comment("Keys that still work while downed: key names (key.chat) or key categories (key.categories.movement).",
                    "Everything else does nothing until the player is up again; the server refuses those actions anyway.",
                    "A pack adds its voice chat key here. Screenshot and fullscreen always work.")
            .defineListAllowEmpty("keysWhileDowned", MedicalClientConfig::defaultKeys, () -> "", o -> o instanceof String);

    static final ModConfigSpec.BooleanValue SHOW_BODY_HUD = BUILDER
            .comment("Show the body status HUD: the figure of the parts, wounds, pain, the downed and lethal clocks, and where",
                    "downed squad mates are.")
            .define("showBodyHud", true);

    /** Public so the dev HUD screenshots ({@code gametest/HudScenes}) can switch it. */
    public static final ModConfigSpec.DoubleValue BODY_HUD_SCALE = BUILDER
            .comment("How big the body status HUD's figure (and the panel behind it) is: 1 draws each pixel of its sprites as",
                    "one GUI pixel. Rounded so each sprite pixel covers a whole number of screen pixels, which keeps it sharp,",
                    "and made smaller where the screen is too short to keep it clear of the chat. The text beside it stays at the",
                    "game's GUI scale.")
            .defineInRange("bodyHudScale", 1.0, 0.5, 2.0);

    /** Public for the same reason. */
    public static final ModConfigSpec.BooleanValue BODY_HUD_COLOR_BLIND = BUILDER
            .comment("Colour the body status HUD's figure for colour blindness: sky blue, yellow, orange, magenta as a part is hurt",
                    "more, instead of green, yellow, red.")
            .define("bodyHudColorBlind", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MedicalClientConfig() {}

    /**
     * Crawling (the four directions and sneaking, no jumping or sprinting), using items and picking them from the hotbar
     * (the server lets only whitelisted ones through), dropping items, chat and commands, the player list, screenshots
     * and the camera view (design doc, medical; #2).
     */
    public static List<String> defaultKeys() {
        List<String> keys = new ArrayList<>(List.of("key.forward", "key.left", "key.back", "key.right", "key.sneak",
                "key.use", "key.drop", "key.chat", "key.command", "key.playerlist", "key.screenshot", "key.togglePerspective"));
        for (int slot = 1; slot <= 9; slot++) keys.add("key.hotbar." + slot);
        return List.copyOf(keys);
    }

    public static boolean showBodyHud() {
        return !SPEC.isLoaded() || SHOW_BODY_HUD.getAsBoolean();
    }

    public static double bodyHudScale() {
        return SPEC.isLoaded() ? BODY_HUD_SCALE.getAsDouble() : BODY_HUD_SCALE.getDefault();
    }

    public static boolean bodyHudColorBlind() {
        return SPEC.isLoaded() && BODY_HUD_COLOR_BLIND.getAsBoolean();
    }

    public static List<? extends String> keysWhileDowned() {
        return SPEC.isLoaded() ? KEYS_WHILE_DOWNED.get() : defaultKeys();
    }
}
