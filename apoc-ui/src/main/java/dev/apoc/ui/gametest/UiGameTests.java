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
import net.neoforged.neoforgespi.locating.IModFile;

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

    /**
     * Every skin in the jar has a style that reads without problems; the default's names every colour and size the
     * widgets use, and so does any other that ships sprites of its own (until then it is the default's).
     */
    @GameTest(template = EMPTY)
    public static void shipped_skins_are_complete(GameTestHelper h) {
        IModFile jar = ModList.get().getModFileById(ApocUi.MODID).getFile();
        for (ResourceLocation skin : Skins.BUILT_IN) {
            String style = Skins.styleFile(skin).getPath();
            Path file = jar.findResource("assets", skin.getNamespace(), style);
            h.assertTrue(Files.exists(file), "no assets/" + skin.getNamespace() + "/" + style + " in the mod");
            SkinSpec.Parsed parsed;
            try (Reader reader = Files.newBufferedReader(file)) {
                parsed = SkinSpec.parse(JsonParser.parseReader(reader));
            } catch (IOException e) {
                throw new AssertionError(style + " could not be read", e);
            }
            h.assertTrue(parsed.problems().isEmpty(), style + " problems: " + parsed.problems());
            boolean ownSprites = Files.exists(jar.findResource("assets", skin.getNamespace(),
                    Skins.spriteFile(Skins.sprite(skin, "panel")).getPath()));
            if (skin.equals(Skins.DEFAULT) || ownSprites) {
                h.assertTrue(parsed.spec().leftOut().isEmpty(), style + " leaves out " + parsed.spec().leftOut());
            }
        }
        h.succeed();
    }
}
