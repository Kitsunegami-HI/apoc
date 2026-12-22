package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * What the noise GameTests listen with: every {@link NoiseEvent} posted (each test picks out its own by source and
 * place), and a stand-in for another mod refusing to let a block be broken.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class NoiseTestHooks {
    private static final List<NoiseEvent> HEARD = new ArrayList<>();
    /** Breaks refused here, as a protection mod would. */
    static final Set<BlockPos> REFUSE_BREAKS = ConcurrentHashMap.newKeySet();

    private NoiseTestHooks() {}

    /** The noises heard since the server started. */
    static synchronized List<NoiseEvent> heard() {
        return List.copyOf(HEARD);
    }

    /** What is heard from here on is counted alone; only for a test in a batch of its own. */
    static synchronized void forget() {
        HEARD.clear();
    }

    @SubscribeEvent
    static synchronized void hear(NoiseEvent event) {
        HEARD.add(event);
        if (HEARD.size() > 4096) HEARD.subList(0, 2048).clear();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void refuse(BlockEvent.BreakEvent event) {
        if (REFUSE_BREAKS.contains(event.getPos())) event.setCanceled(true);
    }
}
