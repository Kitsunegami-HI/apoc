package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-ark:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class ArkGameTests {
    /** The mod loads with the lib it embeds. */
    @GameTest(template = "gametest/empty")
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocArk.MODID), "apoc-ark is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-ark");
        h.succeed();
    }
}
