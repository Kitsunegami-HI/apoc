package dev.apoc.raid.gametest;

import dev.apoc.lib.event.SortieEvent;
import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** What the sortie GameTests listen to: the sortie events posted. */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class SortieTestHooks {
    private static @Nullable List<SortieEvent> events;

    private SortieTestHooks() {}

    static void record() {
        events = new ArrayList<>();
    }

    /** The events posted since {@link #record}; stops recording. */
    static List<SortieEvent> stop() {
        List<SortieEvent> out = events == null ? List.of() : events;
        events = null;
        return out;
    }

    // The lib's SortieEvent is abstract, and the bus takes listeners for concrete events only.
    @SubscribeEvent
    static void onStart(SortieEvent.Start event) {
        if (events != null) events.add(event);
    }

    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        if (events != null) events.add(event);
    }

    @SubscribeEvent
    static void onFail(SortieEvent.Fail event) {
        if (events != null) events.add(event);
    }
}
