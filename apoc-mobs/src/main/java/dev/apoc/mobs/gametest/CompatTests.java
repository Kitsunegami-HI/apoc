package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The GameTests with other mods installed, a class for each. They are a group of their own ({@link #NAMESPACE}), which the
 * standalone check leaves out: {@code ./gradlew :apoc-mobs:runGameTestServer -PcompatTests} runs them alone, with the jars
 * put in {@code run/compat/mods}.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocMobs.MODID, bus = EventBusSubscriber.Bus.MOD)
final class CompatTests {
    static final String NAMESPACE = "apoc_mobs_compat";

    private CompatTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        if (!ModList.get().isLoaded("tacz")) return;
        event.register(TaczGameTests.class);
        if (ModList.get().isLoaded("touhou_little_maid")) event.register(MaidGameTests.class);
    }
}
