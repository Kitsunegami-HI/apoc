package dev.apoc.raid.gametest;

import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.event.ReinforcementEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.nest.Nests;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** What the nest GameTests listen with: the waves nests call for, answered as the test says, and what their ends do to regions. */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class NestTestHooks {
    static final List<ReinforcementEvent> CALLS = new ArrayList<>();
    static final List<RegionImpactEvent> IMPACTS = new ArrayList<>();
    /** Whether calls are granted in full; none comes all the same. */
    static boolean grant = true;

    private NestTestHooks() {}

    /** The calls made within {@code reach} blocks of {@code at}. */
    static List<ReinforcementEvent> calls(BlockPos at, double reach) {
        return CALLS.stream().filter(c -> c.pos().closerThan(at, reach)).toList();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onCall(ReinforcementEvent event) {
        if (!event.cause().equals(Nests.NEST)) return;
        CALLS.add(event);
        if (grant) event.setGranted(event.size());
    }

    @SubscribeEvent
    static void onImpact(RegionImpactEvent event) {
        if (event.cause().equals(Nests.NEST)) IMPACTS.add(event);
    }
}
