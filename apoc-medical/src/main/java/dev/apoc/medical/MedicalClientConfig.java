package dev.apoc.medical;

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

    public static final ModConfigSpec SPEC = BUILDER.build();

    private MedicalClientConfig() {}

    /**
     * Crawling (the four directions and sneaking, no jumping or sprinting), dropping items, chat and commands, the
     * player list, screenshots and the camera view (design doc, medical; #2).
     */
    public static List<String> defaultKeys() {
        return List.of("key.forward", "key.left", "key.back", "key.right", "key.sneak", "key.drop",
                "key.chat", "key.command", "key.playerlist", "key.screenshot", "key.togglePerspective");
    }

    public static List<? extends String> keysWhileDowned() {
        return SPEC.isLoaded() ? KEYS_WHILE_DOWNED.get() : defaultKeys();
    }
}
