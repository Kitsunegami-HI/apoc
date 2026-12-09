package dev.apoc.ui.gametest;

import com.google.gson.JsonParser;
import dev.apoc.ui.ApocUi;
import dev.apoc.ui.SkinSpec;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Server-side checks of apoc-ui, a client library: it loads on a dedicated server without touching client classes,
 * and the skin it ships is complete. Run with {@code ./gradlew :apoc-ui:runGameTestServer}.
 */
@GameTestHolder(ApocUi.MODID)
@PrefixGameTestTemplate(false)
public final class UiGameTests {
    private static final String EMPTY = "gametest/empty";

    /** The library loads on a dedicated server, next to nothing else of ours (this server would not start otherwise). */
    @GameTest(template = EMPTY)
    public static void loads_on_a_dedicated_server(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocUi.MODID), "apoc_ui is not loaded");
        h.succeed();
    }

    /** The skin in the jar reads without problems and names every colour and size the widgets use. */
    @GameTest(template = EMPTY)
    public static void shipped_skin_is_complete(GameTestHelper h) {
        Path file = ModList.get().getModFileById(ApocUi.MODID).getFile().findResource("assets", ApocUi.MODID, "ui_style.json");
        h.assertTrue(Files.exists(file), "no assets/apoc_ui/ui_style.json in the mod");
        SkinSpec.Parsed parsed;
        try (Reader reader = Files.newBufferedReader(file)) {
            parsed = SkinSpec.parse(JsonParser.parseReader(reader));
        } catch (IOException e) {
            throw new AssertionError("ui_style.json could not be read", e);
        }
        h.assertTrue(parsed.problems().isEmpty(), "ui_style.json problems: " + parsed.problems());
        for (String key : SkinSpec.STANDARD_COLOURS.keySet()) h.assertTrue(parsed.spec().colours().containsKey(key), "ui_style.json has no colour " + key);
        for (String key : SkinSpec.STANDARD_METRICS.keySet()) h.assertTrue(parsed.spec().metrics().containsKey(key), "ui_style.json has no size " + key);
        h.assertTrue(parsed.spec().shadow().isPresent(), "ui_style.json does not say shadow");
        h.succeed();
    }
}
