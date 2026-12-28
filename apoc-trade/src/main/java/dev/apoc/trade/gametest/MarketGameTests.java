package dev.apoc.trade.gametest;

import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.trade.buyback.Arbitrage;
import dev.apoc.trade.value.DisasterPrices;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With apoc-medical and whatever else is there (registered by {@link CompatTests}): prices and what is made from what, of all of them together. */
@PrefixGameTestTemplate(false)
public final class MarketGameTests {
    private MarketGameTests() {}

    /** As {@link BuybackTests#thereIsNoFreeMoney}, with the other mods' goods and recipes. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/empty")
    public static void thereIsNoFreeMoneyAmongThemAll(GameTestHelper h) {
        List<String> loops = Arbitrage.find(h.getLevel().getServer(), id -> !id.getPath().startsWith("gametest/"));
        h.assertTrue(loops.isEmpty(), loops.size() + " loops:\n" + String.join("\n", loops));
        h.succeed();
    }

    /** Medicine is dearer in the surge, and what is not medicine is not. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/empty", batch = "market_surge")
    public static void theSurgeMakesMedicineDearer(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ItemStack bandage = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("apoc_medical", "bandage")));
        h.assertTrue(DisasterPrices.factor(bandage) == 1, "a bandage in calm: " + DisasterPrices.factor(bandage));
        NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(server, SurgePhase.CALM, SurgePhase.WARNING, 1));
        try {
            h.assertTrue(DisasterPrices.factor(bandage) == 1.5, "a bandage in the surge: " + DisasterPrices.factor(bandage));
            h.assertTrue(DisasterPrices.factor(new ItemStack(Items.BREAD)) == 1, "bread in the surge");
        } finally {
            NeoForge.EVENT_BUS.post(new SurgeEvent.PhaseChanged(server, SurgePhase.WARNING, SurgePhase.CALM, 1));
        }
        h.succeed();
    }
}
