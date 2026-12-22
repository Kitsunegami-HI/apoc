package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.supply.Drop;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.supply.SupplyDrops;
import net.minecraft.gametest.framework.GameTestServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * On the GameTest server no supply drop comes by itself (its players are outside whenever a test says so, and a crate
 * would come down on another's), and none is left from the run before.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class SupplyTestHooks {
    private SupplyTestHooks() {}

    @SubscribeEvent
    static void started(ServerStartedEvent event) {
        if (!(event.getServer() instanceof GameTestServer server)) return;
        Supplies.paused = true;
        SupplyDrops all = SupplyDrops.of(server);
        for (Drop drop : all.all()) Supplies.end(server, all, drop);
    }
}
