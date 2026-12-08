package dev.apoc.jijtest;

import dev.apoc.lib.ApocLib;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.Wallet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforgespi.language.IModInfo;

/** The checker: see this project's build.gradle. */
@Mod(JijCheck.MODID)
@GameTestHolder(JijCheck.MODID)
@PrefixGameTestTemplate(false)
public final class JijCheck {
    public static final String MODID = "apoc_jijcheck";

    /** The newest embedded copy loads, once, and serves both probes. */
    @GameTest(template = "empty")
    public static void newestEmbeddedLibLoadsOnce(GameTestHelper h) {
        List<IModInfo> libs = ModList.get().getMods().stream().filter(m -> m.getModId().equals(ApocLib.MODID)).toList();
        h.assertTrue(libs.size() == 1, "expected one apoc-lib, found " + libs.size());
        String version = libs.get(0).getVersion().toString();
        h.assertTrue(version.equals("0.1.1"), "expected the newer embedded lib 0.1.1, loaded " + version);
        h.assertTrue(ModList.get().isLoaded("apoc_probe_a"), "the probe embedding the older lib did not load");
        h.assertTrue(ModList.get().isLoaded("apoc_probe_b"), "the probe embedding the newer lib did not load");
        h.succeed();
    }

    /** A service one mod provides reaches every other; the unprovided ones answer with their absent implementations. */
    @GameTest(template = "empty")
    public static void servicesCrossModsAndDegrade(GameTestHelper h) {
        h.assertTrue(ApocServices.present(RegionQuery.KEY), "probe b's region query is not there");
        float miasma = RegionQuery.get().at(h.getLevel(), h.absolutePos(BlockPos.ZERO)).miasma();
        h.assertTrue(miasma == 42, "expected probe b's answer (miasma 42), got " + miasma);
        h.assertTrue(!Wallet.present() && Wallet.get() == Wallet.ABSENT, "no probe provides a wallet, yet one is there");
        h.succeed();
    }
}
