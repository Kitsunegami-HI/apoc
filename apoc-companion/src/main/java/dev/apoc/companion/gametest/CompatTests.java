package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The GameTests with another mod installed, a class for each. They are a group of their own ({@link #NAMESPACE}), which the
 * standalone check leaves out: {@code ./gradlew :apoc-companion:runGameTestServer -PcompatTests -PcompanionWith=apoc-trade}
 * runs those with apoc-trade alone, {@code -PcompanionWith=apoc-ark,apoc-map} those with apoc-ark, {@code
 * -PcompanionWith=apoc-anomaly} those with apoc-anomaly, {@code -PcompanionWith=apoc-raid} those with apoc-raid, {@code
 * -PcompanionWith=apoc-medical,apoc-raid} those with both, {@code -PcompanionWith=apoc-raid,apoc-trade} the field searches,
 * {@code -PcompanionWith=apoc-skills} those with apoc-skills, {@code -PcompanionWith=apoc-medical,apoc-skills} those with both, {@code
 * -PcompanionWith=apoc-trade,apoc-guns,apoc-medical,apoc-raid} the reserve's kits.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
final class CompatTests {
    static final String NAMESPACE = "apoc_companion_compat";

    private CompatTests() {}

    @SubscribeEvent
    static void register(RegisterGameTestsEvent event) {
        // With TaCZ there, those alone that let their players in with it.
        if (ModList.get().isLoaded("tacz")) {
            if (ModList.get().isLoaded("apoc_trade")) event.register(ReserveKitGameTests.class);
            return;
        }
        if (ModList.get().isLoaded("apoc_raid")) event.register(ResupplyGameTests.class);
        if (ModList.get().isLoaded("apoc_raid") && ModList.get().isLoaded("apoc_medical")) event.register(RoughMedicineGameTests.class);
        if (ModList.get().isLoaded("apoc_raid") && ModList.get().isLoaded("apoc_trade")) event.register(FieldSearchGameTests.class);
        if (ModList.get().isLoaded("apoc_skills")) event.register(SkillCompatGameTests.class);
        if (ModList.get().isLoaded("apoc_skills") && ModList.get().isLoaded("apoc_medical")) event.register(MedicSkillGameTests.class);
        if (ModList.get().isLoaded("starbloom_orchestra")) event.register(MusicGameTests.class);
        if (ModList.get().isLoaded("apoc_trade")) event.register(TruckGameTests.class);
        if (ModList.get().isLoaded("apoc_ark")) {
            event.register(RecoveryStoreTests.class);
            event.register(FerryGameTests.class);
            event.register(BoatGameTests.class);
        }
        if (ModList.get().isLoaded("apoc_ark") && ModList.get().isLoaded("apoc_medical")) event.register(PodGameTests.class);
        if (ModList.get().isLoaded("apoc_anomaly")) event.register(RelicGameTests.class);
    }
}
