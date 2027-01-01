package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.threat.Peril;
import net.minecraft.gametest.framework.GameTestServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/** GameTests stand millions of blocks from the origin: unless one says otherwise, its infected are as they are near it. */
@EventBusSubscriber(modid = ApocMobs.MODID)
final class NearOrigin {
    private NearOrigin() {}

    @SubscribeEvent
    static void start(ServerAboutToStartEvent event) {
        if (event.getServer() instanceof GameTestServer) Peril.everywhere(1);
    }
}
