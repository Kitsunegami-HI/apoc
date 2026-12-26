package dev.apoc.trade.gametest;

import dev.apoc.trade.ApocTrade;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The GameTests with other apoc mods installed. They are a group of their own ({@link #NAMESPACE}), which the standalone
 * check leaves out: {@code ./gradlew :apoc-trade:runGameTestServer -PcompatTests -PtradeWith=apoc-facility,apoc-land} looks at
 * every spot of the places there; with apoc-medical and any others, {@link MarketGameTests} look for money from nothing among
 * the goods of them all; {@code -PtradeWith=apoc-facility,apoc-land,apoc-gear,apoc-guns,apoc-mobs} does the
 * samples too.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
final class CompatTests {
    static final String NAMESPACE = "apoc_trade_compat";

    private CompatTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("apoc_mobs")) event.register(BossBountyGameTests.class);
        if (ModList.get().isLoaded("apoc_facility") || ModList.get().isLoaded("apoc_land")) event.register(SpotGameTests.class);
        if (ModList.get().isLoaded("apoc_medical")) event.register(MarketGameTests.class);
        for (String mod : new String[] {"apoc_facility", "apoc_guns", "apoc_mobs", "apoc_gear", "tacz"}) if (!ModList.get().isLoaded(mod)) return;
        event.register(SampleGameTests.class);
    }
}
