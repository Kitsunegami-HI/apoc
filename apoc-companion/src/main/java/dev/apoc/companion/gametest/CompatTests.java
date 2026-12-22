package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The GameTests with another mod installed, a class for each. They are a group of their own ({@link #NAMESPACE}), which the
 * standalone check leaves out: {@code ./gradlew :apoc-companion:runGameTestServer -PcompatTests -PcompanionWith=apoc-trade}
 * runs them alone.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
final class CompatTests {
    static final String NAMESPACE = "apoc_companion_compat";

    private CompatTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("apoc_trade")) event.register(TruckGameTests.class);
    }
}
