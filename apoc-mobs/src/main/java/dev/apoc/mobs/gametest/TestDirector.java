package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.pending.ReinforcementEvent;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * For tests: stands in for apoc-raid's director, which is not installed here. While {@link #listening}, it records each
 * call for help it is sent and grants {@link #grant} of each.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class TestDirector {
    static boolean listening;
    static int grant;
    static final List<ReinforcementEvent> CALLS = new ArrayList<>();

    private TestDirector() {}

    static void start(int grant) {
        CALLS.clear();
        TestDirector.grant = grant;
        listening = true;
    }

    static void stop() {
        listening = false;
        CALLS.clear();
    }

    @SubscribeEvent
    static void called(ReinforcementEvent event) {
        if (!listening) return;
        CALLS.add(event);
        event.setGranted(Math.min(grant, event.size()));
    }
}
