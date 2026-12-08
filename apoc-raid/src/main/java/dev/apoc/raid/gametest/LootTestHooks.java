package dev.apoc.raid.gametest;

import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** What the loot GameTests listen to: the region impacts a roll posts. */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class LootTestHooks {
    private static @Nullable List<RegionImpactEvent> impacts;

    private LootTestHooks() {}

    static void recordImpacts() {
        impacts = new ArrayList<>();
    }

    /** The impacts posted since {@link #recordImpacts}; stops recording. */
    static List<RegionImpactEvent> stopRecording() {
        List<RegionImpactEvent> out = impacts == null ? List.of() : impacts;
        impacts = null;
        return out;
    }

    @SubscribeEvent
    static void record(RegionImpactEvent event) {
        if (impacts != null) impacts.add(event);
    }
}
