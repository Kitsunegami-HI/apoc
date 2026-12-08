package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-anomaly:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class AnomalyGameTests {
    /** The mod loads with the lib it embeds. */
    @GameTest(template = "gametest/empty")
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocAnomaly.MODID), "apoc-anomaly is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-anomaly");
        h.succeed();
    }
}
