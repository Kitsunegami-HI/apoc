package dev.apoc.lib.gametest;

import dev.apoc.lib.ApocLib;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-lib:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocLib.MODID)
@PrefixGameTestTemplate(false)
public final class LibGameTests {
    @GameTest(template = "gametest/empty")
    public static void loads(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocLib.MODID), "apoc-lib is not loaded");
        h.succeed();
    }
}
