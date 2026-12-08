package dev.apoc.trade.gametest;

import dev.apoc.trade.ApocTrade;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-trade:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class TradeGameTests {
    /** The mod loads with the lib it embeds. */
    @GameTest(template = "gametest/empty")
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocTrade.MODID), "apoc-trade is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-trade");
        h.succeed();
    }
}
