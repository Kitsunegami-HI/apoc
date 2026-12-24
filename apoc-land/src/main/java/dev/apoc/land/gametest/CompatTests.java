package dev.apoc.land.gametest;

import dev.apoc.land.ApocLand;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The GameTests with other mods there, a group of their own ({@link #NAMESPACE}) that the standalone check leaves out: {@code
 * ./gradlew :apoc-land:runGameTestServer -PcompatTests -PlandWith=apoc-mobs,apoc-raid,apoc-gear,apoc-companion}.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocLand.MODID, bus = EventBusSubscriber.Bus.MOD)
final class CompatTests {
    static final String NAMESPACE = "apoc_land_compat";

    private CompatTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("apoc_mobs") && ModList.get().isLoaded("apoc_raid")) event.register(SlopeCompatTests.class);
    }
}
