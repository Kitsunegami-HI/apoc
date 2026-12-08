package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-raid:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class RaidGameTests {
    /** The mod loads with the lib it embeds. */
    @GameTest(template = "gametest/empty")
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocRaid.MODID), "apoc-raid is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-raid");
        h.succeed();
    }
}
