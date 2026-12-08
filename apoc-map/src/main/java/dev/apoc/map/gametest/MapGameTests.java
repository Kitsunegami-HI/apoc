package dev.apoc.map.gametest;

import dev.apoc.map.ApocMap;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Server-side checks of apoc-map. Run with {@code ./gradlew :apoc-map:runGameTestServer}. */
@GameTestHolder(ApocMap.MODID)
@PrefixGameTestTemplate(false)
public final class MapGameTests {
    private static final String EMPTY = "gametest/empty";

    /** The library loads on its own, next to apoc-lib only. */
    @GameTest(template = EMPTY)
    public static void loads(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocMap.MODID), "apoc_map is not loaded");
        h.succeed();
    }
}
