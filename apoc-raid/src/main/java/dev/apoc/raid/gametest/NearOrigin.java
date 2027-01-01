package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.FarOut;
import net.minecraft.gametest.framework.GameTestServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/** GameTests stand millions of blocks from the origin: unless one says otherwise, the director does as it does near it. */
@EventBusSubscriber(modid = ApocRaid.MODID)
final class NearOrigin {
    private NearOrigin() {}

    @SubscribeEvent
    static void start(ServerAboutToStartEvent event) {
        if (event.getServer() instanceof GameTestServer) RaidConfig.setFarOutForTests(new FarOut(false, 1, 1, 1, 0));
    }
}
