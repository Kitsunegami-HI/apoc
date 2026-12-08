package dev.apoc.medical.gametest;

import dev.apoc.medical.ApocMedical;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-medical:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class MedicalGameTests {
    /** The mod loads with the lib it embeds. */
    @GameTest(template = "gametest/empty")
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocMedical.MODID), "apoc-medical is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-medical");
        h.succeed();
    }
}
