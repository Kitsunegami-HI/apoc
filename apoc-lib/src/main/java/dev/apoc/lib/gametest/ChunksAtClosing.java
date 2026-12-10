package dev.apoc.lib.gametest;

import dev.apoc.lib.ApocLib;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * Development only: has the GameTest server, in every module, finish the chunks round the last tests before it closes.
 * Vanilla may otherwise never close: it goes round and round unloading a chunk that is still being generated
 * ({@code ChunkMap.scheduleUnload}), and the generating waits for the thread going round.
 */
@EventBusSubscriber(modid = ApocLib.MODID)
public final class ChunksAtClosing {
    /** Milliseconds without anything to do for the chunks after which they are finished, and the most it takes. */
    private static final long QUIET = 300, MOST = 10_000;

    private ChunksAtClosing() {}

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        if (!(server instanceof GameTestServer)) return;
        long now = Util.getMillis(), end = now + MOST;
        for (long busy = now; now < end && now - busy < QUIET; now = Util.getMillis()) {
            for (ServerLevel level : server.getAllLevels()) if (level.getChunkSource().pollTask()) busy = now;
            if (busy != now) LockSupport.parkNanos(1_000_000);
        }
    }
}
