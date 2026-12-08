package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-mobs:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class MobsGameTests {
    /** The mod loads with the lib it embeds. */
    @GameTest(template = "gametest/empty")
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocMobs.MODID), "apoc-mobs is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-mobs");
        h.succeed();
    }
}
