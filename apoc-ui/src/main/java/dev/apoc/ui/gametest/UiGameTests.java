package dev.apoc.ui.gametest;

import com.google.gson.JsonParser;
import dev.apoc.ui.ApocUi;
import dev.apoc.ui.SkinSpec;
import dev.apoc.ui.Skins;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Server-side checks of apoc-ui, a client library: it loads on a dedicated server without touching client classes,
 * and the skins it ships are complete. Run with {@code ./gradlew :apoc-ui:runGameTestServer}.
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

    /** Every skin in the jar reads without problems, and the default one names every colour and size the widgets use. */
    @GameTest(template = EMPTY)
    public static void shipped_skins_are_complete(GameTestHelper h) {
        for (ResourceLocation skin : Skins.BUILT_IN) {
            ResourceLocation id = Skins.styleFile(skin);
            Path file = ModList.get().getModFileById(ApocUi.MODID).getFile().findResource("assets", id.getNamespace(), id.getPath());
            h.assertTrue(Files.exists(file), "no style " + id + " in the mod");
            SkinSpec.Parsed parsed;
            try (Reader reader = Files.newBufferedReader(file)) {
                parsed = SkinSpec.parse(JsonParser.parseReader(reader));
            } catch (IOException e) {
                throw new AssertionError(id + " could not be read", e);
            }
            h.assertTrue(parsed.problems().isEmpty(), id + " problems: " + parsed.problems());
            if (!skin.equals(Skins.DEFAULT)) continue;
            for (String key : SkinSpec.STANDARD_COLOURS.keySet()) h.assertTrue(parsed.spec().colours().containsKey(key), id + " has no colour " + key);
            for (String key : SkinSpec.STANDARD_METRICS.keySet()) h.assertTrue(parsed.spec().metrics().containsKey(key), id + " has no size " + key);
            h.assertTrue(parsed.spec().shadow().isPresent(), id + " does not say shadow");
        }
        h.succeed();
    }
}
